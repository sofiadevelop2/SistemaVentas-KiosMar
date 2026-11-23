package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CcMovimiento;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * Lee y escribe los movimientos del fiado (cuenta corriente): cada deuda y cada pago.
 * Ejemplo: Ana fía $2.000 → se agrega "DEUDA $2.000 (saldo 1.000 → 3.000)".
 * Lo que debe ahora está en la cuenta; estos movimientos son su historia.
 * Guardar usa la conexión de quien llama, así el movimiento y el cambio de deuda van juntos.
 */
public class CcMovimientoDAO {

    /** Guarda el movimiento dentro de la transacción de quien llama. */
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    /**
     * Cuánto pagó de deuda vieja el cliente junto con una venta (los PAGO de esa venta que empiezan
     * con ese texto). Ejemplo: 500 si con la venta pagó $500 de lo que debía; 0 si no.
     * Sirve al anular: ese dato no se guarda en la venta. Usa la transacción de quien llama.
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
     * La historia de una cuenta, para la pantalla. Trae también el cliente, la venta y el usuario
     * en la misma consulta, para poder mostrarlos después de cerrar la conexión.
     */
    public List<CcMovimiento> findByCuentaCorriente(Integer ccId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCuentaCorriente", em ->
            em.createQuery(
                "SELECT cm FROM CcMovimiento cm " +
                "LEFT JOIN FETCH cm.cuentaCorriente cc " +
                "LEFT JOIN FETCH cc.cliente " +
                "LEFT JOIN FETCH cm.venta " +
                "LEFT JOIN FETCH cm.usuario " +
                "WHERE cm.cuentaCorriente.id = :ccId " +
                "ORDER BY cm.fechaMovimiento DESC",
                CcMovimiento.class
            ).setParameter("ccId", ccId).getResultList());
    }
}
