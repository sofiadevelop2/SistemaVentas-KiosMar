package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CcMovimiento;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * DAO de los movimientos de cuenta corriente (CC: el "fiado" de un cliente): deudas, pagos
 * y compras a cuenta. Usa JPA con un EntityManager (sesión con la base).
 *
 * Cada vez que un cliente se lleva algo fiado o paga parte de su deuda se agrega una fila;
 * el saldo actual vive en la cuenta corriente y estos movimientos son su historial.
 * El alta ({@link #save}) recibe el EntityManager de quien llama para que el movimiento y la
 * actualización del saldo se confirmen o se deshagan juntos en la misma transacción.
 */
public class CcMovimientoDAO {

    /** Persiste el movimiento con el EntityManager de quien llama, para que forme parte de su transacción. */
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    /**
     * Suma lo que el cliente pagó de deuda vieja junto con una venta: los movimientos PAGO de esa
     * venta cuya descripción empieza con el texto indicado. Sirve para reconstruir la "deuda
     * previa agregada", que no se guarda en la venta (es un dato transitorio de pantalla).
     * Corre con el EntityManager de quien llama, dentro de su transacción.
     *
     * @return el total cobrado, o cero si la venta no incluyó cobro de deuda anterior
     */
    public java.math.BigDecimal sumarPagosPorDescripcion(Integer ventaId, String prefijoDescripcion, EntityManager em) {
        java.math.BigDecimal total = em.createQuery(
            "SELECT SUM(cm.monto) FROM CcMovimiento cm " +
            "WHERE cm.venta.id = :v AND cm.tipoMovimiento = :t AND cm.descripcion LIKE :d",
            java.math.BigDecimal.class)
            .setParameter("v", ventaId)
            .setParameter("t", com.kiosco.constants.TipoMovimientoCC.PAGO)
            .setParameter("d", prefijoDescripcion + "%")
            .getSingleResult();
        return total != null ? total : java.math.BigDecimal.ZERO;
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
