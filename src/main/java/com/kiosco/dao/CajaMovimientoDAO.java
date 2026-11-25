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

// Lee, guarda y suma los movimientos de caja de un turno (apertura, ventas en efectivo,
// ingresos, egresos y cierre).
// Ej: sumarEgresosPorTurno(5) → $3.000 (todo lo que salió del cajón en ese turno).
// Las sumas sirven para el arqueo: lo que tendría que haber contra lo que se contó.
// Camino: CajaService o VentaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class CajaMovimientoDAO {

    // ─── Dentro de la operación (venta, devolución, retiro…) ───

    // Guarda el movimiento junto con la operación que lo causa (todo junto o nada).
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    // Suma los movimientos de un tipo que vienen de una misma cosa.
    // Ej: los EGRESO por devoluciones de la venta 124 → cuánto efectivo ya se devolvió.
    public BigDecimal sumarPorReferencia(Integer referenciaId, String referenciaTipo, String tipo,
                                         EntityManager em) {
        BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m WHERE m.referenciaId = :id "
                + "AND m.referenciaTipo = :rt AND m.tipoMovimiento = :t", BigDecimal.class)
            .setParameter("id", referenciaId)
            .setParameter("rt", referenciaTipo)
            .setParameter("t", tipo)
            .getSingleResult();
        return total != null ? total : BigDecimal.ZERO;
    }

    // ─── Leer ───

    // Los movimientos de un turno, del más nuevo al más viejo.
    public List<CajaMovimiento> findByTurno(Integer cajaTurnoId) throws SQLException {
        return BaseDeDatos.leer("Error en findByTurno", em ->
            em.createQuery(
                "SELECT m FROM CajaMovimiento m " +
                "LEFT JOIN FETCH m.usuario " +
                "WHERE m.cajaTurno.id = :turnoId " +
                "ORDER BY m.fechaMovimiento DESC",
                CajaMovimiento.class
            ).setParameter("turnoId", cajaTurnoId).getResultList());
    }

    // ─── Sumas para el arqueo ───

    // Lo que entró en el turno: ventas en efectivo + ingresos a mano.
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.ENTRAN);
    }

    // Lo que salió en el turno: retiros, gastos, pagos a proveedores y devoluciones.
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.SALEN);
    }

    // Solo lo que se puso a mano (sin las ventas). Va en su propia línea del arqueo.
    public BigDecimal sumarIngresosManualesPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.INGRESO));
    }

    // Solo las ventas en efectivo.
    public BigDecimal sumarVentasEfectivoPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.VENTA_EFECTIVO));
    }

    // Suma los movimientos del turno de esos tipos. Si no hay ninguno → $0 (no vacío).
    private BigDecimal sumarPorTipos(Integer turnoId, List<String> tipos) throws SQLException {
        return BaseDeDatos.leer("Error sumando movimientos de caja", em -> {
            BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m " +
                "WHERE m.cajaTurno.id = :turnoId AND m.tipoMovimiento IN :tipos",
                BigDecimal.class
            ).setParameter("turnoId", turnoId).setParameter("tipos", tipos).getSingleResult();
            return total != null ? total : BigDecimal.ZERO;
        });
    }

    // Las sumas de muchos turnos juntos: {turno → {tipo → suma}}. Lo usa el Historial de Caja.
    // Una consulta cada 500 turnos, en vez de varias por turno.
    public Map<Integer, Map<String, BigDecimal>> sumarPorTurnoYTipo(Collection<Integer> turnoIds) throws SQLException {
        // 1) Sin turnos → vacío.
        Map<Integer, Map<String, BigDecimal>> sumas = new HashMap<>();
        if (turnoIds == null || turnoIds.isEmpty()) return sumas;
        List<Integer> ids = new ArrayList<>(turnoIds);
        return BaseDeDatos.leer("Error sumando movimientos de caja por turno", em -> {
            // 2) De a 500 turnos: una consulta que suma por turno y tipo.
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<Object[]> filas = em.createQuery(
                    "SELECT m.cajaTurno.id, m.tipoMovimiento, SUM(m.monto) FROM CajaMovimiento m " +
                    "WHERE m.cajaTurno.id IN :ids GROUP BY m.cajaTurno.id, m.tipoMovimiento",
                    Object[].class).setParameter("ids", lote).getResultList();
                for (Object[] fila : filas) {
                    sumas.computeIfAbsent((Integer) fila[0], turnoId -> new HashMap<>())
                         .put((String) fila[1], fila[2] != null ? (BigDecimal) fila[2] : BigDecimal.ZERO);
                }
            }
            return sumas;
        });
    }
}
