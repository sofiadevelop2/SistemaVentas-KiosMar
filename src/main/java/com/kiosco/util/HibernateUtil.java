package com.kiosco.util;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Fábrica de EntityManager.
 *
 * Las credenciales se leen de db.properties y sobreescriben los valores
 * de persistence.xml en runtime — persistence.xml no necesita credenciales reales.
 */
public class HibernateUtil {

    private static final EntityManagerFactory emf = buildEmf();

    private static EntityManagerFactory buildEmf() {
        Properties dbProps = loadDbProperties();

        Map<String, Object> overrides = new HashMap<>();
        overrides.put("javax.persistence.jdbc.url",
            dbProps.getProperty("db.url"));
        overrides.put("javax.persistence.jdbc.user",
            dbProps.getProperty("db.username"));
        overrides.put("javax.persistence.jdbc.password",
            dbProps.getProperty("db.password"));
        overrides.put("javax.persistence.jdbc.driver",
            dbProps.getProperty("db.driver"));

        // HikariCP pool
        overrides.put("hibernate.hikari.maximumPoolSize",
            dbProps.getProperty("db.pool.maximumPoolSize", "10"));
        overrides.put("hibernate.hikari.minimumIdle",
            dbProps.getProperty("db.pool.minimumIdle", "2"));
        overrides.put("hibernate.hikari.connectionTimeout",
            dbProps.getProperty("db.pool.connectionTimeout", "30000"));

        return Persistence.createEntityManagerFactory("kioscoPU", overrides);
    }

    private static Properties loadDbProperties() {
        Properties props = new Properties();
        try (InputStream in = HibernateUtil.class
                .getClassLoader()
                .getResourceAsStream("db.properties")) {
            if (in == null) {
                throw new ExceptionInInitializerError(
                    "db.properties no encontrado en el classpath.");
            }
            props.load(in);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        return props;
    }

    private HibernateUtil() {}

    public static EntityManager getEntityManager() {
        return emf.createEntityManager();
    }

    public static void shutdown() {
        if (emf != null && emf.isOpen()) emf.close();
    }
}
