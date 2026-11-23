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
 * La conexión con la base de datos. Todo el que necesita leer o guardar le pide aquí un
 * EntityManager (el objeto con el que se habla con la base).
 * Ejemplo: EntityManager em = HibernateUtil.getEntityManager(); ... em.close();
 *
 * Mapa del archivo:
 * - getEntityManager: entrega un EntityManager nuevo (quien lo pide lo cierra).
 * - obtenerEmf / buildEmf: crean, una sola vez, la "fábrica" de EntityManager.
 * - loadDbProperties y los load...: leen los datos de conexión (URL, usuario, contraseña).
 * - exigirPasswordPropia: no deja arrancar con la contraseña de ejemplo.
 * - conTiempoMaximo / baseResponde: para no quedarse colgado si MySQL no contesta.
 * - propiedadesConexion: copia de los datos de conexión (la usa el respaldo).
 *
 * De dónde salen los datos de conexión:
 * - Uso real: del archivo ~/.kiosco-sistema/.env (fuera del proyecto, así nunca viaja la
 *   contraseña dentro del programa).
 * - Tests (kiosco.env=test): de db-test.properties, que apunta a H2, una base en memoria.
 *
 * Hibernate es la herramienta que pasa los objetos Java (Producto, Venta...) a las tablas
 * de MySQL. Las conexiones se reusan (pool de HikariCP): abrir una nueva para cada consulta
 * sería lento.
 */
public class HibernateUtil {

    /**
     * La fábrica de EntityManager. Arranca vacía y se crea la primera vez que se pide.
     * ¿Por qué no al arrancar el programa? Si MySQL estuviera apagado justo en ese momento, la
     * clase quedaría rota para siempre, aunque después se prenda MySQL. Así, si falla, el
     * próximo intento vuelve a probar.
     */
    private static volatile EntityManagerFactory emf;

    /**
     * Devuelve la fábrica; la primera vez la crea.
     * 1) Si ya existe, la devuelve enseguida.
     * 2) Si no: synchronized hace pasar de a uno, y se vuelve a mirar (por si otro la creó
     *    mientras se esperaba). Así nunca se crean dos.
     */
    private static EntityManagerFactory obtenerEmf() {
        // 1) ¿Ya existe?
        EntityManagerFactory local = emf;
        if (local == null) {
            // 2) No: de a uno, y mirar otra vez.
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
     * Crea la fábrica con los datos de conexión.
     * 1) Lee los datos (URL, usuario, contraseña) y los pone en vez de los de persistence.xml.
     * 2) Elige el "idioma" SQL (MySQL o H2) y si se revisan o se crean las tablas.
     * 3) Cuántas conexiones se tienen abiertas y cuánto se espera una libre.
     * Si MySQL no responde o falta el .env, lanza un error.
     */
    private static EntityManagerFactory buildEmf() {
        // 1) Datos de conexión.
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

        // 2) Idioma SQL y tablas. Uso real: MySQL + "validate" (solo revisa que las tablas estén
        //    bien, nunca las cambia). Tests: H2 + "create" (las crea de cero).
        overrides.put("hibernate.dialect",
            dbProps.getProperty("db.hibernate.dialect", "org.hibernate.dialect.MySQL8Dialect"));
        overrides.put("hibernate.hbm2ddl.auto",
            dbProps.getProperty("db.hibernate.hbm2ddl.auto", "validate"));

        // 3) Conexiones: hasta 10 abiertas, 2 siempre listas, y se espera 3 segundos una libre.
        //    Con MySQL apagado, cada consulta falla a los 3 s en vez de trabar la pantalla.
        overrides.put("hibernate.hikari.maximumPoolSize",
            dbProps.getProperty("db.pool.maximumPoolSize", "10"));
        overrides.put("hibernate.hikari.minimumIdle",
            dbProps.getProperty("db.pool.minimumIdle", "2"));
        overrides.put("hibernate.hikari.connectionTimeout",
            dbProps.getProperty("db.pool.connectionTimeout", "3000"));

        return Persistence.createEntityManagerFactory("kioscoPU", overrides);
    }

    /**
     * Una copia de los datos de conexión (URL, usuario, contraseña).
     * La usa BackupService para que el respaldo se conecte a la misma base.
     * Es una copia: quien la reciba no puede cambiar la del programa.
     */
    public static Properties propiedadesConexion() {
        Properties copia = new Properties();
        copia.putAll(loadDbProperties()); // copia: quien la use no puede alterar la de la app
        return copia;
    }

    /** Los datos de conexión ya leídos, y si se leyeron para tests o para uso real. */
    private static volatile Properties propiedadesLeidas;
    private static volatile String modoLeido;

    /**
     * Los datos de conexión, leídos una sola vez y recordados (leer el disco en cada consulta
     * sería lento). Si cambia el modo (tests o real), se vuelven a leer.
     */
    private static Properties loadDbProperties() {
        String modo = String.valueOf(System.getProperty("kiosco.env"));
        Properties propiedades = propiedadesLeidas;
        if (propiedades == null || !modo.equals(modoLeido)) {
            propiedades = leerDbProperties();
            propiedadesLeidas = propiedades;
            modoLeido = modo;
        }
        return propiedades;
    }

    /**
     * Elige de dónde leer: en tests, db-test.properties (H2, sin contraseñas reales);
     * si no, el .env de la PC.
     */
    private static Properties leerDbProperties() {
        if ("test".equals(System.getProperty("kiosco.env"))) {
            return loadDesdeClasspath("db-test.properties");
        }
        return loadDesdeEnv();
    }

    /**
     * Lee un archivo que viene dentro del programa. Ejemplo: "db-test.properties".
     * Si no está o no se puede leer, lanza un error.
     */
    private static Properties loadDesdeClasspath(String resourceName) {
        Properties props = new Properties();
        try (InputStream entrada = HibernateUtil.class
                .getClassLoader()
                .getResourceAsStream(resourceName)) {
            if (entrada == null) {
                throw new IllegalStateException(
                    resourceName + " no encontrado en el classpath.");
            }
            props.load(entrada);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + resourceName + ".", e);
        }
        return props;
    }

    /**
     * Lee los datos reales de conexión desde ~/.kiosco-sistema/.env.
     * Ejemplo en Windows: C:\Users\Usuario\.kiosco-sistema\.env
     * 1) Si el archivo no existe, avisa cómo crearlo.
     * 2) Lo lee.
     * 3) Revisa que la contraseña no sea la de ejemplo.
     * Está fuera del proyecto a propósito: así la contraseña nunca queda dentro del .jar.
     */
    private static Properties loadDesdeEnv() {
        Path archivo = Path.of(System.getProperty("user.home"), ".kiosco-sistema", ".env");
        // 1) ¿Existe?
        if (!Files.exists(archivo)) {
            throw new IllegalStateException(
                archivo + " no existe. Copiá .env.example a esa ruta y completá "
                + "tus valores de conexión (ver README.md, sección \"Puesta en marcha\").");
        }
        // 2) Leerlo.
        Properties props = new Properties();
        try (InputStream entrada = Files.newInputStream(archivo)) {
            props.load(entrada);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + archivo + ".", e);
        }
        // 3) ¿Contraseña de ejemplo?
        exigirPasswordPropia(props.getProperty("db.password"), archivo);
        return props;
    }

    /**
     * Contraseñas de ejemplo que trae el proyecto. Como cualquiera las puede ver, no sirven
     * para una base real. Ejemplo: "COMPLETAR" (del .env.example).
     */
    private static final java.util.List<String> PASSWORDS_DE_EJEMPLO =
        java.util.List.of("COMPLETAR", "CAMBIAR_ESTA_PASSWORD");

    /**
     * Si la contraseña es una de ejemplo, no deja arrancar y avisa qué cambiar y dónde.
     * Ejemplo: password=COMPLETAR → error "sigue siendo la de ejemplo".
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
     * Le agrega a la dirección de MySQL cuánto esperar como máximo, si no lo tiene.
     * Ejemplo: "jdbc:mysql://localhost/kiosco" → "...kiosco?connectTimeout=5000&socketTimeout=30000".
     * - connectTimeout: cuánto esperar para conectarse.
     * - socketTimeout: cuánto esperar la respuesta de una consulta. Sin esto, un MySQL colgado
     *   dejaría la caja congelada para siempre.
     * Si no es MySQL (H2 en los tests), la devuelve igual.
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
     * ¿MySQL contesta? Prueba rápida antes de cobrar, para avisar enseguida si está apagado.
     * Ejemplo: MySQL apagado → false al instante; colgado → false a los 2 segundos.
     * 1) Si no es MySQL (H2 en los tests), true: no hay servidor que se pueda caer.
     * 2) Abre una conexión de prueba con 2 segundos de máximo y la cierra.
     * Si no se pudo conectar → false.
     */
    public static boolean baseResponde() {
        Properties propiedades = loadDbProperties();
        String url = propiedades.getProperty("db.url");
        // 1) ¿Es MySQL?
        if (url == null || !url.startsWith("jdbc:mysql:")) return true;
        // 2) Conexión de prueba.
        try (java.sql.Connection conexion = java.sql.DriverManager.getConnection(
                conTiempoMaximo(url, "2000", "2000"), propiedades.getProperty("db.username"), propiedades.getProperty("db.password"))) {
            return conexion.isValid(2);
        } catch (java.sql.SQLException e) {
            return false;
        }
    }

    private HibernateUtil() {}

    /**
     * Entrega un EntityManager nuevo, para una consulta o un guardado.
     * Ejemplo: EntityManager em = HibernateUtil.getEntityManager(); try { ... } finally { em.close(); }
     * Quien lo pide tiene que cerrarlo con close(); si no, la conexión queda ocupada.
     * La primera vez tarda un poco más (crea la fábrica) y falla si MySQL está apagado.
     */
    public static EntityManager getEntityManager() {
        return obtenerEmf().createEntityManager();
    }

}
