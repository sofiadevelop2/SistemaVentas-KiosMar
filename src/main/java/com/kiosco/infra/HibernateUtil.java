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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// CONECTA el programa con la base de datos MySQL.
//
// La CONEXIÓN con la base de datos MySQL. Todo el que necesita leer o guardar le pide acá un
// "em" (EntityManager), que es el objeto con el que se le habla a la base.
// Ej: EntityManager em = HibernateUtil.getEntityManager(); ... em.close();
// (En la práctica casi nadie lo pide directo: lo hace BaseDeDatos, que además lo cierra solo.)
//
// De dónde saca el usuario y la contraseña de MySQL:
// - Uso real: del archivo C:\Users\<usuario>\.kiosco-sistema\.env, FUERA del proyecto, así
//   la contraseña nunca viaja dentro del programa ni se sube a GitHub.
// - Pruebas automáticas: de db-test.properties, que usa H2 (una base de mentira en memoria).
//
// Quién lo usa: BaseDeDatos (y unos pocos services que manejan su propia transacción).
//
// PALABRAS QUE VAS A VER ACÁ
// - Hibernate: la herramienta que pasa los objetos Java (Producto, Venta...) a las tablas de MySQL.
// - EntityManager (em): la conexión abierta con la base. Quien la pide la tiene que cerrar.
// - EntityManagerFactory (emf): la "fábrica" de conexiones. Se crea UNA vez y entrega muchas.
// - pool (HikariCP): un grupo de conexiones ya abiertas que se reusan (abrir una cada vez es lento).
// - Properties: una lista de "nombre = valor" leída de un archivo. Ej: db.username = kiosco
// - static: que pertenece a la clase y no a un objeto: hay uno solo para todo el programa.
// - volatile / synchronized: cuidan que dos partes del programa a la vez no creen dos fábricas.
// - try (...) { }: abre algo y lo cierra solo al terminar (ej. un archivo).
// - throw new IllegalStateException(...): frena el programa con un mensaje que explica qué falta.
// ═══════════════════════════════════════════════════════════════════════════════
public class HibernateUtil {

    // ─── Crear la conexión (una sola vez) ───

    // La fábrica de conexiones. Arranca vacía y se crea la primera vez que alguien pide una.
    // ¿Por qué no al abrir el programa? Si MySQL estuviera apagado justo ahí, quedaría rota para
    // siempre. Así, si falla, el próximo intento vuelve a probar.
    private static volatile EntityManagerFactory emf;

    // Devuelve la fábrica; si todavía no existe, la crea.
    // 1) Si ya existe, la devuelve enseguida.
    // 2) Si no: "synchronized" hace pasar de a uno, y se vuelve a mirar (por si otro la creó
    //    mientras se esperaba). Así nunca se crean dos.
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

    // Crea la fábrica con los datos de conexión.
    // 1) Usuario, contraseña y dirección de MySQL (del .env).
    // 2) El "idioma" de la base (MySQL o H2) y qué hacer con las tablas.
    // 3) Cuántas conexiones tener abiertas y cuánto esperar una libre.
    // Si MySQL no responde o falta el .env, da error.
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

        // 2) Idioma y tablas. Uso real: MySQL + "validate" = solo revisa que las tablas estén bien,
        //    NUNCA las cambia. Pruebas: H2 + "create" = las crea de cero.
        overrides.put("hibernate.dialect",
            dbProps.getProperty("db.hibernate.dialect", "org.hibernate.dialect.MySQL8Dialect"));
        overrides.put("hibernate.hbm2ddl.auto",
            dbProps.getProperty("db.hibernate.hbm2ddl.auto", "validate"));

        // 3) Conexiones: hasta 10 abiertas, 2 siempre listas, y se espera 3 segundos una libre.
        //    Con MySQL apagado, falla a los 3 segundos en vez de dejar la pantalla trabada.
        overrides.put("hibernate.hikari.maximumPoolSize",
            dbProps.getProperty("db.pool.maximumPoolSize", "10"));
        overrides.put("hibernate.hikari.minimumIdle",
            dbProps.getProperty("db.pool.minimumIdle", "2"));
        overrides.put("hibernate.hikari.connectionTimeout",
            dbProps.getProperty("db.pool.connectionTimeout", "3000"));

        return Persistence.createEntityManagerFactory("kioscoPU", overrides);  // crear la fábrica ("kioscoPU" está en persistence.xml)
    }

    // ─── Leer los datos de conexión ───

    // Una COPIA de los datos de conexión. La usa el respaldo de la base (BackupService) para
    // conectarse a la misma base. Es copia: quien la recibe no puede cambiar la del programa.
    public static Properties propiedadesConexion() {
        Properties copia = new Properties();
        copia.putAll(loadDbProperties());  // copiar todo
        return copia;
    }

    // Los datos ya leídos (para no leer el archivo en cada consulta) y si son de pruebas o reales.
    private static volatile Properties propiedadesLeidas;
    private static volatile String modoLeido;

    // Los datos de conexión: se leen una vez y se recuerdan. Si cambia el modo (pruebas o real),
    // se vuelven a leer.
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

    // Elige de dónde leer: en pruebas, db-test.properties (H2); si no, el .env de la PC.
    private static Properties leerDbProperties() {
        if ("test".equals(System.getProperty("kiosco.env"))) {
            return loadDesdeClasspath("db-test.properties");
        }
        return loadDesdeEnv();
    }

    // Lee un archivo que viene dentro del programa. Ej: "db-test.properties". Si no está, error.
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

    // Lee los datos reales de conexión del .env. Ej en Windows: C:\Users\Usuario\.kiosco-sistema\.env
    // 1) Si no existe, avisa cómo crearlo.
    // 2) Lo lee.
    // 3) Revisa que la contraseña no sea la de ejemplo.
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

    // ─── Cuidados ───

    // Contraseñas de ejemplo que trae el proyecto. Como cualquiera las puede ver, no sirven para
    // una base real. Ej: "COMPLETAR" (la del .env.example).
    private static final java.util.List<String> PASSWORDS_DE_EJEMPLO =
        java.util.List.of("COMPLETAR", "CAMBIAR_ESTA_PASSWORD");

    // Si la contraseña es una de ejemplo, no deja arrancar y avisa qué cambiar y dónde.
    // Ej: password=COMPLETAR → "La contraseña de la base de datos sigue siendo la de ejemplo".
    static void exigirPasswordPropia(String password, Path archivo) {
        if (password != null && PASSWORDS_DE_EJEMPLO.contains(password.trim())) {
            throw new IllegalStateException(
                "La contraseña de la base de datos sigue siendo la de ejemplo (" + password.trim()
                + ").\n\nElegí una contraseña propia, cambiala en MySQL y en " + archivo
                + "\n(ver README.md, sección \"Puesta en marcha\").");
        }
    }

    // Le agrega a la dirección de MySQL cuánto esperar como máximo (si no lo tiene).
    // Ej: "jdbc:mysql://localhost/kiosco" → "...kiosco?connectTimeout=5000&socketTimeout=30000"
    // - connectTimeout: cuánto esperar para conectarse (5 segundos).
    // - socketTimeout: cuánto esperar la respuesta (30 segundos). Sin esto, un MySQL colgado
    //   dejaría la caja congelada para siempre.
    // Si no es MySQL (H2 en las pruebas), la devuelve igual.
    static String conTiempoMaximo(String url, String connectTimeout, String socketTimeout) {
        if (url == null || !url.startsWith("jdbc:mysql:")) return url;
        String resultado = url;
        if (!resultado.contains("connectTimeout="))
            resultado += (resultado.contains("?") ? "&" : "?") + "connectTimeout=" + connectTimeout;
        if (!resultado.contains("socketTimeout="))
            resultado += "&socketTimeout=" + socketTimeout;
        return resultado;
    }

    // ¿MySQL contesta? Prueba rápida antes de cobrar, para avisar enseguida si está apagado.
    // Ej: MySQL apagado → false al instante; colgado → false a los 2 segundos.
    // 1) Si no es MySQL (H2 en las pruebas), true.
    // 2) Abre una conexión de prueba (2 segundos como máximo) y la cierra.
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

    // Nadie crea objetos de esta clase: se usa directo, HibernateUtil.getEntityManager().
    private HibernateUtil() {}

    // ─── Pedir una conexión ───

    // Entrega una conexión nueva. Quien la pide la tiene que cerrar con close() (si no, queda ocupada).
    // Ej: EntityManager em = HibernateUtil.getEntityManager(); try { ... } finally { em.close(); }
    // La primera vez tarda un poco más (crea la fábrica) y falla si MySQL está apagado.
    public static EntityManager getEntityManager() {
        return obtenerEmf().createEntityManager();
    }

}
