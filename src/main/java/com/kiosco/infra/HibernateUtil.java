package com.kiosco.infra;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;

/**
 * Fábrica de EntityManager (la sesión de persistencia de JPA, Java Persistence API, con
 * la que se leen y guardan las entidades en la base). Todos los DAO (clases que hacen las
 * consultas y los guardados) y varios services piden aquí su EntityManager.
 *
 * <ul>
 *   <li>Hibernate es la implementación de JPA que traduce las entidades Java a tablas MySQL.</li>
 *   <li>Las credenciales se leen de ~/.kiosco-sistema/.env y sobreescriben en tiempo de
 *       ejecución los valores de persistence.xml, que por eso no necesita credenciales reales.</li>
 *   <li>Con la propiedad {@code kiosco.env=test} se lee en cambio {@code db-test.properties}
 *       del classpath, que apunta a H2 (base en memoria) para las pruebas automáticas.</li>
 *   <li>Las conexiones se reutilizan mediante un pool (conjunto de conexiones abiertas
 *       que se prestan y devuelven) de HikariCP, porque abrir una conexión nueva por cada
 *       consulta sería lento.</li>
 * </ul>
 *
 * La fábrica (una por programa) se crea una sola vez; cada EntityManager que se pide es
 * liviano y de uso corto. Quien lo pide es responsable de cerrarlo.
 */
public class HibernateUtil {

    // Fábrica de conexiones (EntityManagerFactory), creada recién en el primer uso y no en
    // un inicializador estático ("= buildEmf()"), a propósito: si MySQL no responde en
    // ese momento, un inicializador estático haría que la JVM lance
    // ExceptionInInitializerError (un Error, que ningún catch (Exception) atrapa) y marque
    // la clase como fallida para siempre, así que la app seguiría rota aunque MySQL
    // volviera. Con inicialización perezosa, la falla es una RuntimeException común y un
    // intento posterior, con la base ya disponible, vuelve a intentar.
    private static volatile EntityManagerFactory emf;

    /**
     * Devuelve la fábrica única, creándola en el primer uso. El doble control con
     * {@code synchronized} ("double-checked locking") evita que dos hilos que llegan a la vez
     * creen dos fábricas, sin pagar el costo del bloqueo en cada llamada posterior; por eso el
     * campo es {@code volatile}.
     */
    private static EntityManagerFactory obtenerEmf() {
        EntityManagerFactory local = emf;
        if (local == null) {
            synchronized (HibernateUtil.class) {
                local = emf;
                if (local == null) {
                    local = buildEmf();
                    emf = local;
                }
            }
        }
        return local;
    }

    /**
     * Arma la fábrica a partir de la unidad de persistencia {@code kioscoPU}, pisando con los
     * valores del archivo de configuración la URL, usuario, contraseña y driver de la base,
     * el dialecto (el "idioma" SQL de cada motor), la estrategia de esquema y el tamaño del pool.
     * Lanza una excepción si MySQL no responde o falta la configuración.
     */
    private static EntityManagerFactory buildEmf() {
        Properties dbProps = loadDbProperties();

        Map<String, Object> overrides = new HashMap<>();
        overrides.put("javax.persistence.jdbc.url", conTiempoMaximo(dbProps.getProperty("db.url"),
            dbProps.getProperty("db.connectTimeout", "5000"),
            dbProps.getProperty("db.socketTimeout", "30000")));
        overrides.put("javax.persistence.jdbc.user",
            dbProps.getProperty("db.username"));
        overrides.put("javax.persistence.jdbc.password",
            dbProps.getProperty("db.password"));
        overrides.put("javax.persistence.jdbc.driver",
            dbProps.getProperty("db.driver"));

        // Dialecto y estrategia de esquema: por defecto los mismos de persistence.xml
        // (MySQL8Dialect / validate). db-test.properties los reemplaza (H2Dialect / create)
        // para los tests con H2 en memoria. "validate" sólo comprueba que las tablas existan con
        // las columnas esperadas y nunca las modifica; "create" las crea desde cero (sólo en tests).
        overrides.put("hibernate.dialect",
            dbProps.getProperty("db.hibernate.dialect", "org.hibernate.dialect.MySQL8Dialect"));
        overrides.put("hibernate.hbm2ddl.auto",
            dbProps.getProperty("db.hibernate.hbm2ddl.auto", "validate"));

        // Pool de conexiones HikariCP: máximo de conexiones abiertas, mínimo en espera
        // y milisegundos que se espera una conexión libre antes de fallar. Con MySQL en la
        // misma PC y una sola caja, conseguir una conexión es instantáneo: 3 s alcanzan de
        // sobra y, con MySQL apagado, cada consulta falla a los 3 s en vez de trabar la
        // pantalla más tiempo.
        overrides.put("hibernate.hikari.maximumPoolSize",
            dbProps.getProperty("db.pool.maximumPoolSize", "10"));
        overrides.put("hibernate.hikari.minimumIdle",
            dbProps.getProperty("db.pool.minimumIdle", "2"));
        overrides.put("hibernate.hikari.connectionTimeout",
            dbProps.getProperty("db.pool.connectionTimeout", "3000"));

        return Persistence.createEntityManagerFactory("kioscoPU", overrides);
    }

    /**
     * Datos de conexión que usa la aplicación (los mismos de {@link #getEntityManager()}):
     * {@code ~/.kiosco-sistema/.env} en uso real, {@code db-test.properties} en los tests.
     * Los usa también {@code BackupService} para conectar mysqldump a la misma base.
     */
    public static Properties propiedadesConexion() {
        Properties copia = new Properties();
        copia.putAll(loadDbProperties()); // copia: quien la use no puede alterar la de la app
        return copia;
    }

    /** Datos de conexión ya leídos, y de qué modo ("test" o real) se leyeron. */
    private static volatile Properties propiedadesLeidas;
    private static volatile String modoLeido;

    /**
     * Lee los datos de conexión una sola vez y los guarda: el chequeo de conexión de COBRAR y
     * de los permisos los pide en cada operación, y leer el .env del disco cada vez sería
     * lento. Si cambia el modo (tests), se vuelven a leer.
     */
    private static Properties loadDbProperties() {
        String modo = String.valueOf(System.getProperty("kiosco.env"));
        Properties p = propiedadesLeidas;
        if (p == null || !modo.equals(modoLeido)) {
            p = leerDbProperties();
            propiedadesLeidas = p;
            modoLeido = modo;
        }
        return p;
    }

    private static Properties leerDbProperties() {
        // Con -Dkiosco.env=test (lo fija el propio test) se lee db-test.properties del
        // CLASSPATH: es configuración de test contra H2, nunca credenciales reales, así
        // que puede ir empaquetada.
        if ("test".equals(System.getProperty("kiosco.env"))) {
            return loadDesdeClasspath("db-test.properties");
        }
        return loadDesdeEnv();
    }

    /**
     * Lee un archivo de propiedades empaquetado dentro de la aplicación (classpath).
     *
     * @throws IllegalStateException si el recurso no existe o no se puede leer
     */
    private static Properties loadDesdeClasspath(String resourceName) {
        Properties props = new Properties();
        try (InputStream in = HibernateUtil.class
                .getClassLoader()
                .getResourceAsStream(resourceName)) {
            if (in == null) {
                throw new IllegalStateException(
                    resourceName + " no encontrado en el classpath.");
            }
            props.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + resourceName + ".", e);
        }
        return props;
    }

    /**
     * Lee las credenciales reales desde ~/.kiosco-sistema/.env, que queda FUERA del
     * proyecto y del classpath a propósito: si estuvieran en un archivo dentro de
     * src/main/resources, Maven las copiaría y quedarían en texto plano dentro del .jar
     * que se entrega (.gitignore protege el repositorio, no lo que empaqueta el build).
     * Al estar en el home del usuario que corre la app (igual que los logs y la
     * configuración de la aplicación), el build nunca las incluye.
     *
     * @throws IllegalStateException si el archivo no existe (el mensaje indica cómo crearlo) o no se puede leer
     */
    private static Properties loadDesdeEnv() {
        Path archivo = Path.of(System.getProperty("user.home"), ".kiosco-sistema", ".env");
        if (!Files.exists(archivo)) {
            throw new IllegalStateException(
                archivo + " no existe. Copiá .env.example a esa ruta y completá "
                + "tus valores de conexión (ver README.md, sección \"Puesta en marcha\").");
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(archivo)) {
            props.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + archivo + ".", e);
        }
        exigirPasswordPropia(props.getProperty("db.password"), archivo);
        return props;
    }

    /**
     * Contraseñas de ejemplo que trae el repositorio: COMPLETAR en .env.example y
     * CAMBIAR_ESTA_PASSWORD en la migración que crea el usuario kiosmar_app. Están
     * publicadas, así que una base que las use la puede abrir cualquiera que tenga acceso a
     * la PC, sin pasar por el login ni por la auditoría.
     */
    private static final java.util.List<String> PASSWORDS_DE_EJEMPLO =
        java.util.List.of("COMPLETAR", "CAMBIAR_ESTA_PASSWORD");

    /**
     * La app no arranca con la contraseña de ejemplo: avisa qué cambiar y dónde, en vez de
     * funcionar con una contraseña que figura en el repositorio.
     *
     * @throws IllegalStateException si {@code db.password} es una de las contraseñas de ejemplo
     */
    static void exigirPasswordPropia(String password, Path archivo) {
        if (password != null && PASSWORDS_DE_EJEMPLO.contains(password.trim())) {
            throw new IllegalStateException(
                "La contraseña de la base de datos sigue siendo la de ejemplo (" + password.trim()
                + ").\n\nElegí una contraseña propia, cambiala en MySQL y en " + archivo
                + "\n(ver README.md, sección \"Puesta en marcha\").");
        }
    }

    /**
     * Agrega a una URL de MySQL los tiempos máximos de espera, si no los trae ya:
     * <ul>
     *   <li>{@code connectTimeout}: cuánto esperar para conectar (MySQL apagado o PC
     *       equivocada).</li>
     *   <li>{@code socketTimeout}: cuánto esperar la respuesta de una consulta. Sin él, un
     *       MySQL colgado (que no se apagó pero no contesta) deja la caja congelada sin límite;
     *       con él, la operación falla con un aviso y se puede reintentar.</li>
     * </ul>
     * Los valores salen de {@code db.connectTimeout} y {@code db.socketTimeout} del .env (en
     * milisegundos). Otras bases (H2 en los tests) no se tocan.
     */
    static String conTiempoMaximo(String url, String connectTimeout, String socketTimeout) {
        if (url == null || !url.startsWith("jdbc:mysql:")) return url;
        String resultado = url;
        if (!resultado.contains("connectTimeout="))
            resultado += (resultado.contains("?") ? "&" : "?") + "connectTimeout=" + connectTimeout;
        if (!resultado.contains("socketTimeout="))
            resultado += "&socketTimeout=" + socketTimeout;
        return resultado;
    }

    /**
     * Prueba rápida de que MySQL responde, sin pasar por el pool: abre una conexión directa
     * con 2 s de tiempo máximo y la descarta. Si MySQL está apagado, el rechazo es inmediato;
     * si está colgado, a los 2 s. Sirve para avisar al instante antes de una operación que
     * haría varias consultas seguidas (cada una esperaría el tiempo del pool).
     *
     * <p>Con otra base (H2 en los tests) devuelve true: no hay servidor que pueda caerse.</p>
     */
    public static boolean baseResponde() {
        Properties p = loadDbProperties();
        String url = p.getProperty("db.url");
        if (url == null || !url.startsWith("jdbc:mysql:")) return true;
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(
                conTiempoMaximo(url, "2000", "2000"), p.getProperty("db.username"), p.getProperty("db.password"))) {
            return c.isValid(2);
        } catch (java.sql.SQLException e) {
            return false;
        }
    }

    private HibernateUtil() {}

    /**
     * Entrega un EntityManager nuevo para una unidad de trabajo (una consulta o una transacción).
     * La primera llamada del programa abre la conexión con la base y puede tardar o fallar si
     * MySQL no está disponible.
     *
     * Quien lo pide debe cerrarlo con {@code close()} al terminar (típicamente en un
     * {@code finally}); si no, quedaría ocupada una conexión del pool.
     */
    public static EntityManager getEntityManager() {
        return obtenerEmf().createEntityManager();
    }

}
