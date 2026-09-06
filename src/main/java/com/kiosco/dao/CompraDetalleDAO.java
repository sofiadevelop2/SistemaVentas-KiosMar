package com.kiosco.dao;

import com.kiosco.model.CompraDetalle;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * CompraDetalleDAO — JPA puro.
 *
 * Solo lectura para la vista de detalle. El alta de detalles al crear una compra
 * la maneja CompraService con su propio EntityManager (dirty-checking sobre el
 * Producto gestionado), no este DAO.
 */
public class CompraDetalleDAO {

    /** Detalles de una compra, con el producto (EAGER) traído por JOIN FETCH. */
    public List<CompraDetalle> findByCompra(Integer compraId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT d FROM CompraDetalle d " +
                "JOIN FETCH d.producto " +
                "WHERE d.compra.id = :compraId " +
                "ORDER BY d.id",
                CompraDetalle.class
            ).setParameter("compraId", compraId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCompra detalles: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
