package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CompraPago;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * CompraPagoDAO — JPA puro.
 *
 * Solo lectura. El alta/borrado de pagos lo maneja CuentaPagarService con su
 * propio EntityManager (transacción JPA).
 */
public class CompraPagoDAO {

    /** Historial de pagos de una compra, con el usuario traído por JOIN FETCH. */
    public List<CompraPago> findByCompra(Integer compraId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT cp FROM CompraPago cp " +
                "LEFT JOIN FETCH cp.usuario " +
                "WHERE cp.compra.id = :compraId " +
                "ORDER BY cp.fechaPago DESC",
                CompraPago.class
            ).setParameter("compraId", compraId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCompra pagos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
