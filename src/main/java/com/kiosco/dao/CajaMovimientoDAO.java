package com.kiosco.dao;

import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CajaMovimiento;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

// ESCRIBE, LEE y SUMA los movimientos de caja (lo que se ve en Control de Caja).
// Cada fila es plata que entró o salió del cajón en un turno: apertura, venta en efectivo,
// ingreso, egreso o cierre.
// Ej: turno 12 · VENTA_EFECTIVO $1.500 "Venta V-00000124" · EGRESO $800 "Bolsas"
// Las sumas sirven para el arqueo: cuánto tendría que haber en el cajón contra lo que se contó.
//
// Quién lo usa: CajaService y VentaService.
public class CajaMovimientoDAO {

    // ─── Mientras se hace una venta, devolución o retiro ───

    // Guarda un movimiento JUNTO con la operación que lo causa (o los dos, o ninguno).
    // Ej: se cobra una venta en efectivo → "VENTA_EFECTIVO $1.500".
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov);  // se guarda
    }

    // Suma la plata de un tipo de movimiento que salió por una misma venta.
    // Ej: los EGRESO por devoluciones de la venta 124 → cuánto efectivo ya se le devolvió ($1.500).
    public BigDecimal sumarPorReferencia(Integer referenciaId, String referenciaTipo, String tipo,
                                         EntityManager em) {
        BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m WHERE m.referenciaId = :id "  // sumar la plata de los movimientos de esa venta...
                + "AND m.referenciaTipo = :rt AND m.tipoMovimiento = :t", BigDecimal.class)  // ...que vinieron de eso (ej. DEVOLUCION) y son de ese tipo
            .setParameter("id", referenciaId)
            .setParameter("rt", referenciaTipo)
            .setParameter("t", tipo)
            .getSingleResult();
        return total != null ? total : BigDecimal.ZERO;
    }

    // ─── Leer ───

    // Los movimientos de un turno, el más nuevo arriba (la tabla de Control de Caja).
    public List<CajaMovimiento> findByTurno(Integer cajaTurnoId) throws SQLException {
        return BaseDeDatos.leer("Error en findByTurno", em ->
            em.createQuery(
                "SELECT m FROM CajaMovimiento m " +  // traer los movimientos...
                "LEFT JOIN FETCH m.usuario " +  // ...con quién los hizo
                "WHERE m.cajaTurno.id = :turnoId " +  // solo los de ese turno
                "ORDER BY m.fechaMovimiento DESC",  // el más nuevo primero
                CajaMovimiento.class
            ).setParameter("turnoId", cajaTurnoId).getResultList());
    }

    // ─── Sumas para el arqueo ───

    // Todo lo que ENTRÓ en el turno: ventas en efectivo + ingresos a mano. Ej: $12.300.
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.ENTRAN);
    }

    // Todo lo que SALIÓ en el turno: retiros, gastos, pagos a proveedores y devoluciones. Ej: $800.
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.SALEN);
    }

    // Solo la plata que se puso a mano (sin las ventas). Ej: el dueño dejó $2.000 de cambio.
    public BigDecimal sumarIngresosManualesPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.INGRESO));
    }

    // Solo las ventas en efectivo. Ej: $10.300.
    public BigDecimal sumarVentasEfectivoPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.VENTA_EFECTIVO));
    }

    // Suma la plata de un turno, de los tipos pedidos. Si no hay ninguno → $0.
    private BigDecimal sumarPorTipos(Integer turnoId, List<String> tipos) throws SQLException {
        return BaseDeDatos.leer("Error sumando movimientos de caja", em -> {
            BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m " +  // sumar la plata...
                "WHERE m.cajaTurno.id = :turnoId AND m.tipoMovimiento IN :tipos",  // ...de ese turno y de esos tipos
                BigDecimal.class
            ).setParameter("turnoId", turnoId).setParameter("tipos", tipos).getSingleResult();
            return total != null ? total : BigDecimal.ZERO;
        });
    }

    // Las sumas de muchos turnos juntos, para el Historial de Caja.
    // Ej: turno 12 → VENTA_EFECTIVO $10.300 · EGRESO $800 · turno 13 → ...
    // Pregunta de a 500 turnos por vez, en vez de varias preguntas por cada turno (sería lento).
    public Map<Integer, Map<String, BigDecimal>> sumarPorTurnoYTipo(Collection<Integer> turnoIds) throws SQLException {
        // 1) Sin turnos → vacío.
        Map<Integer, Map<String, BigDecimal>> sumas = new HashMap<>();
        if (turnoIds == null || turnoIds.isEmpty()) return sumas;
        List<Integer> ids = new ArrayList<>(turnoIds);
        return BaseDeDatos.leer("Error sumando movimientos de caja por turno", em -> {
            // 2) De a 500 turnos: una pregunta que suma por turno y tipo.
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<Object[]> filas = em.createQuery(
                    "SELECT m.cajaTurno.id, m.tipoMovimiento, SUM(m.monto) FROM CajaMovimiento m " +  // por cada turno y tipo, la suma de la plata...
                    "WHERE m.cajaTurno.id IN :ids GROUP BY m.cajaTurno.id, m.tipoMovimiento",  // ...de esos turnos (GROUP BY = "agrupar por")
                    Object[].class).setParameter("ids", lote).getResultList();
                // 3) Cada suma, en su turno.
                for (Object[] fila : filas) {
                    sumas.computeIfAbsent((Integer) fila[0], turnoId -> new HashMap<>())
                         .put((String) fila[1], fila[2] != null ? (BigDecimal) fila[2] : BigDecimal.ZERO);
                }
            }
            return sumas;
        });
    }
}
