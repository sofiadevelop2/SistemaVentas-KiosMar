package com.kiosco.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

import org.hibernate.JDBCException;
import org.hibernate.Session;

import com.kiosco.model.ConfiguracionItem;
import com.kiosco.util.HibernateUtil;

/**
 * ConfiguracionDAO — SQL nativo (tabla clave-valor) corrido por el EntityManager.
 *
 * Decisión Fase 4: se mantiene el SQL nativo tal cual (configuracion no es @Entity;
 * el upsert usa ON DUPLICATE KEY UPDATE de MySQL). Solo cambió la fuente de la
 * Connection: sale del EntityManager (Hibernate/HikariCP), no de DatabaseConnection.
 */
public class ConfiguracionDAO {

    @FunctionalInterface
    private interface SqlWork<T> {
        T execute(Connection conn) throws SQLException;
    }

    /** Lectura sobre la Connection del EntityManager; re-lanza la SQLException original. */
    private <T> T conEm(SqlWork<T> work) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.unwrap(Session.class).doReturningWork(work::execute);
        } catch (JDBCException e) {
            throw e.getSQLException();
        } finally {
            em.close();
        }
    }

    public List<ConfiguracionItem> findAll() throws SQLException {
        String sql = "SELECT clave, valor, descripcion FROM configuracion ORDER BY clave";
        return conEm(conn -> {
            List<ConfiguracionItem> list = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql);
                 ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    ConfiguracionItem it = new ConfiguracionItem();
                    it.setClave(rs.getString("clave"));
                    it.setValor(rs.getString("valor"));
                    it.setDescripcion(rs.getString("descripcion"));
                    list.add(it);
                }
            }
            return list;
        });
    }

    public Map<String, String> findAllAsMap() throws SQLException {
        String sql = "SELECT clave, valor FROM configuracion ORDER BY clave";
        return conEm(conn -> {
            Map<String, String> map = new LinkedHashMap<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql);
                 ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("clave"), rs.getString("valor"));
                }
            }
            return map;
        });
    }

    public String findValorByClave(String clave) throws SQLException {
        String sql = "SELECT valor FROM configuracion WHERE clave = ?";
        return conEm(conn -> {
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, clave);
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString("valor");
                    }
                }
            }
            return null;
        });
    }

    public void upsert(String clave, String valor, String descripcion) throws SQLException {
        if (clave == null || clave.trim().isEmpty()) {
            throw new IllegalArgumentException("clave requerida");
        }
        String sql = "INSERT INTO configuracion (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = VALUES(valor), descripcion = COALESCE(VALUES(descripcion), descripcion)";

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.unwrap(Session.class).doWork(conn -> {
                try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                    pstmt.setString(1, clave);
                    pstmt.setString(2, valor);
                    pstmt.setString(3, descripcion);
                    pstmt.executeUpdate();
                }
            });
            em.getTransaction().commit();
        } catch (JDBCException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e.getSQLException();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }
}
