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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de ventas: la "cabecera" de cada venta.
// Cada fila dice: número, fecha, cliente, cajero, turno de caja, estado y total.
// Ej: V-00000124 · 23/11 18:30 · Ana Pérez · rocio · $3.000 · ACTIVA
// Los productos y los pagos de cada venta están en otras tablas (VentaDetalleDAO, VentaPagoDAO).
//
// Quién lo usa: VentaService (que revisa las reglas antes de guardar).
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - List: una lista de cosas, en orden.
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class VentaDAO {

    // ─── Guardar una venta ───

    // Guarda la cabecera de una venta nueva, JUNTO con sus productos y pagos (o todo, o nada).
    // Ej: se cobra → queda "V-00000125 · hoy · Ana Pérez · $3.000 · ACTIVA".
    public void insert(Venta venta, EntityManager em) {
        // 1) Sin caja abierta no se vende: toda venta pertenece a un turno.
        if (venta.getCajaTurnoId() == null && venta.getCajaTurno() == null) {
            throw new IllegalStateException(
                "No se puede guardar una venta sin un turno de caja activo.");
        }
        // 2) Le da el número que sigue (V-00000125).
        if (venta.getNumeroVenta() == null) {
            venta.setNumeroVenta(generarNumeroVenta(em));
        }
        // 3) Arranca vigente (ACTIVA).
        if (venta.getEstadoVenta() == null) {
            venta.setEstadoVenta(EstadoVenta.ACTIVA);
        }
        // 4) El total = lo que se cobró.
        venta.setTotalVenta(venta.getTotalFinal());

        // 5) Se guarda ya, así la venta tiene su número interno (id) para los productos y pagos.
        em.persist(venta);
        em.flush();  // se escribe en la base ahora
    }

    // El número de venta que sigue. Ej: si la última fue V-00000124 → V-00000125.
    // El último número está guardado en una fila aparte, que se "traba" mientras se guarda la venta:
    // si dos cajas cobran a la vez, una espera a la otra y nunca salen dos ventas con el mismo número.
    private String generarNumeroVenta(EntityManager em) {
        VentaSecuencia secuencia = em.find(VentaSecuencia.class, VentaSecuencia.UNICA,  // leer el último número (y trabarlo)
            LockModeType.PESSIMISTIC_WRITE);
        return "V-" + String.format("%08d", secuencia.siguiente());  // "V-" + el número con 8 cifras
    }

    // ─── Buscar ventas ───

    // Busca las ventas entre dos días, para el Historial de Ventas.
    // Ej: del 1/11 al 23/11 → todas esas ventas, la más nueva arriba (el 23 entra entero).
    public List<Venta> findByFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) throw new IllegalArgumentException("Fechas requeridas");  // sin fechas no se busca
        return BaseDeDatos.leer("Error en findByFecha ventas", em ->
            em.createQuery(
                "SELECT v FROM Venta v " +  // traer ventas...
                "LEFT JOIN FETCH v.usuario " +  // ...con el cajero
                "LEFT JOIN FETCH v.cliente " +  // ...con el cliente (si tiene)
                "LEFT JOIN FETCH v.cajaTurno " +  // ...y su turno (para saber si es del turno abierto)
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +  // solo entre esas fechas
                "ORDER BY v.fechaVenta DESC",  // la más nueva primero
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())  // hasta las 0:00 del día siguiente: así el último día entra entero
                .getResultList());
    }
}
