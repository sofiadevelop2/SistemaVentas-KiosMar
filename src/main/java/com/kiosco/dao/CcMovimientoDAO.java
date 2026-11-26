package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CcMovimiento;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

// ESCRIBE y LEE los movimientos del fiado: cada vez que la deuda de un cliente sube o baja.
// Cada fila dice: de quién, cuánto, si fue DEUDA (sube) o PAGO (baja), y cuánto debía antes y después.
// Lo que debe HOY está en la cuenta (CuentaCorrienteDAO); acá está la historia.
// Quién lo usa: CuentaCorrienteService y VentaService.

public class CcMovimientoDAO {

    // Guarda un mov JUNTO con el cambio de deuda (o los dos, o ninguno).
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov); // se guarda
    }

    // ¿Cuánto pagó de deuda vieja el cliente junto con una venta?
    // Ej: venta 124 Ana pagó $500 que debía → $500. Si no pagó nada → $0.
    // Se usa al anular si esa deuda tiene que volver, y no queda anotada en la
    // venta sino acá.
    public java.math.BigDecimal sumarPagosPorDescripcion(Integer ventaId, String prefijoDescripcion, EntityManager em) {
        java.math.BigDecimal total = em.createQuery(
                "SELECT SUM(cm.monto) FROM CcMovimiento cm " + // sumar los montos...
                        "WHERE cm.venta.id = :v AND cm.tipoMovimiento = :t AND cm.descripcion LIKE :d", // ...de esa
                                                                                                        // venta, de
                                                                                                        // tipo PAGO,
                                                                                                        // cuyo texto
                                                                                                        // empieza así
                java.math.BigDecimal.class)
                .setParameter("v", ventaId)
                .setParameter("t", com.kiosco.constants.TipoMovimientoCC.PAGO)
                .setParameter("d", prefijoDescripcion + "%") // "%" = "y lo que siga"
                .getSingleResult();
        return total != null ? total : java.math.BigDecimal.ZERO; // si no hay ninguno → $0
    }

    // La historia de la cuenta de un cliente, para la pantalla Fiado.
    public List<CcMovimiento> findByCuentaCorriente(Integer ccId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCuentaCorriente", em -> em.createQuery(
                "SELECT cm FROM CcMovimiento cm " + // traer los movimientos...
                        "LEFT JOIN FETCH cm.cuentaCorriente cc " + // ...con su cuenta
                        "LEFT JOIN FETCH cc.cliente " + // ...el cliente
                        "LEFT JOIN FETCH cm.venta " + // ...la venta (si vino de una)
                        "LEFT JOIN FETCH cm.usuario " + // ...y quién lo registró
                        "WHERE cm.cuentaCorriente.id = :ccId " + // solo los de esa cuenta
                        "ORDER BY cm.fechaMovimiento DESC", // el más nuevo primero
                CcMovimiento.class).setParameter("ccId", ccId).getResultList());
    }
}
