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

// Lee y guarda la cabecera de las ventas: número, fecha, cliente, cajero, turno, estado y total.
// Ej: V-00000124 · 23/11 18:30 · Ana Pérez · rocio · $3.000 · ACTIVA.
// Los productos y los pagos de la venta tienen su propio DAO (VentaDetalleDAO y VentaPagoDAO).
// Camino: VentaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class VentaDAO {

    // ─── Guardar (dentro de la venta) ───

    // Guarda la cabecera, dentro de la venta que está guardando VentaService (todo junto o nada).
    // 1) Sin turno de caja → error.  2) Le da el número siguiente.  3) Estado ACTIVA.
    // 4) Total = lo que se cobra.  5) Se guarda ya, para tener el id de la venta.
    public void insert(Venta venta, EntityManager em) {
        // 1) Turno.
        if (venta.getCajaTurnoId() == null && venta.getCajaTurno() == null) {
            throw new IllegalStateException(
                "No se puede guardar una venta sin un turno de caja activo.");
        }
        // 2) Número.
        if (venta.getNumeroVenta() == null) {
            venta.setNumeroVenta(generarNumeroVenta(em));
        }
        // 3) Estado.
        if (venta.getEstadoVenta() == null) {
            venta.setEstadoVenta(EstadoVenta.ACTIVA);
        }
        // 4) Total.
        venta.setTotalVenta(venta.getTotalFinal());

        // 5) Guardar ya.
        em.persist(venta);
        em.flush(); // así la venta ya tiene su id
    }

    // El número siguiente. Ej: V-00000125 ("V-" y 8 dígitos).
    // Sale de una fila con el último número dado, que se traba mientras se guarda la venta:
    // si dos cajas cobran a la vez, una espera y nunca se repite el número.
    private String generarNumeroVenta(EntityManager em) {
        VentaSecuencia secuencia = em.find(VentaSecuencia.class, VentaSecuencia.UNICA,
            LockModeType.PESSIMISTIC_WRITE);
        return "V-" + String.format("%08d", secuencia.siguiente());
    }

    // ─── Leer ───

    // Las ventas entre dos días (los dos incluidos), de la más nueva a la más vieja.
    // Ej: findByFecha(1/11, 23/11) → todas las de noviembre hasta el 23, incluido el 23 entero.
    public List<Venta> findByFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) throw new IllegalArgumentException("Fechas requeridas");
        return BaseDeDatos.leer("Error en findByFecha ventas", em ->
            em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "LEFT JOIN FETCH v.cajaTurno " +   // para saber si es del turno abierto
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())
                .getResultList());
    }
}
