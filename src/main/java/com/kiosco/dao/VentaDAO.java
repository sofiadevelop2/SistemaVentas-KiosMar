package com.kiosco.dao;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaSecuencia;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;

/**
 * Guarda y lee la cabecera de las ventas: número, fecha, cliente, usuario, turno, estado y total.
 * Ejemplo: V-00000124 · 23/11 18:30 · Ana Pérez · rocio · $3.000 · ACTIVA.
 * Los renglones y los pagos tienen su propio DAO (VentaDetalleDAO y VentaPagoDAO).
 * - Guardar usa la conexión de la venta (VentaService), así todo va junto.
 * - Leer abre su propia conexión.
 * Anular y devolver no se hacen acá: los hace VentaService.
 */
public class VentaDAO {

    /**
     * Guarda la cabecera, dentro de la transacción de la venta (no la abre ni la confirma).
     * 1) Tiene que tener turno de caja (el arqueo se calcula por turno). Si no, error.
     * 2) Si no tiene número, le da el siguiente (V-00000125).
     * 3) Si no tiene estado, ACTIVA.
     * 4) El total guardado = lo que se cobra (subtotal − descuento + deuda vieja que paga).
     * 5) flush: guarda ya, así la venta tiene su id para los renglones y los pagos.
     */
    public void insert(Venta venta, EntityManager em) {
        if (venta.getCajaTurnoId() == null && venta.getCajaTurno() == null) {
            throw new IllegalStateException(
                "No se puede guardar una venta sin un turno de caja activo.");
        }
        if (venta.getNumeroVenta() == null) {
            venta.setNumeroVenta(generarNumeroVenta(em));
        }
        if (venta.getEstadoVenta() == null) {
            venta.setEstadoVenta(EstadoVenta.ACTIVA);
        }
        // 4) Total guardado = Venta.getTotalFinal(), así la columna y la cuenta coinciden.
        venta.setTotalVenta(venta.getTotalFinal());

        em.persist(venta);
        em.flush(); // fuerza el INSERT y completa venta.id antes de guardar los detalles
    }

    /**
     * El siguiente número de venta, con forma V-00000125 (V- y 8 dígitos).
     * Sale de VentaSecuencia, una fila con el último número dado, que se lee BLOQUEADA hasta que
     * termina la venta: si dos ventas pasan a la vez, esperan en fila y no se repite el número.
     * (Con "el más alto + 1" dos ventas a la vez podían sacar el mismo y la segunda se perdía.)
     * Si la venta se deshace, el número también: no quedan números salteados.
     */
    private String generarNumeroVenta(EntityManager em) {
        VentaSecuencia secuencia = em.find(VentaSecuencia.class, VentaSecuencia.UNICA,
            LockModeType.PESSIMISTIC_WRITE);
        return "V-" + String.format("%08d", secuencia.siguiente());
    }

    // ─── Leer ───

    /**
     * Las ventas entre dos días (los dos incluidos), de la más nueva a la más vieja, con usuario y
     * cliente. Ejemplo: findByFecha(1/11, 23/11).
     * Se busca desde las 0:00 de "desde" hasta antes de las 0:00 del día siguiente a "hasta": así
     * entra completo el último día. Sin fechas → error.
     */
    public List<Venta> findByFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) throw new IllegalArgumentException("Fechas requeridas");
        return BaseDeDatos.leer("Error en findByFecha ventas", em ->
            em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "LEFT JOIN FETCH v.cajaTurno " +   // el detalle mira si es del turno abierto
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())
                .getResultList());
    }
}
