package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CcMovimiento;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

// Lee y guarda los movimientos del fiado: cada deuda y cada pago.
// Ej: Ana fía $2.000 → "DEUDA $2.000 (debía 1.000 → ahora 3.000)".
// Lo que debe hoy está en la cuenta; estos movimientos son su historia.
// Camino: CuentaCorrienteService o VentaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class CcMovimientoDAO {

    // ─── Dentro de la operación (venta, cobro, anulación) ───

    // Guarda el movimiento, junto con el cambio de deuda (todo junto o nada).
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    // Cuánto pagó de deuda vieja el cliente con una venta. Ej: $500 si con la venta pagó $500 que debía.
    // Sirve al anular: ese dato no queda en la venta, se saca de acá.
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

    // ─── Leer ───

    // La historia de una cuenta, de lo más nuevo a lo más viejo (con cliente, venta y usuario).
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
