package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CcMovimiento;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

public class CcMovimientoDAO {

    /** Variante JPA: persiste el movimiento con el EntityManager del caller. */
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    /**
     * Historial de movimientos de una cuenta (para la UI). Trae cuenta+cliente,
     * venta y usuario con JOIN FETCH para que la UI pueda navegarlos tras cerrar
     * el EntityManager.
     */
    public List<CcMovimiento> findByCuentaCorriente(Integer ccId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT cm FROM CcMovimiento cm " +
                "LEFT JOIN FETCH cm.cuentaCorriente cc " +
                "LEFT JOIN FETCH cc.cliente " +
                "LEFT JOIN FETCH cm.venta " +
                "LEFT JOIN FETCH cm.usuario " +
                "WHERE cm.cuentaCorriente.id = :ccId " +
                "ORDER BY cm.fechaMovimiento DESC",
                CcMovimiento.class
            ).setParameter("ccId", ccId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCuentaCorriente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
