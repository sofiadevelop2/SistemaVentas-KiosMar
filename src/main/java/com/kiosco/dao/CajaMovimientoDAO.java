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

/**
 * DAO de los movimientos de caja (ingresos, egresos, retiros, ventas en efectivo) de un turno.
 * Las sumas alimentan el arqueo (cuadre del efectivo) que hace {@code CajaService}: al cerrar
 * el turno se compara el efectivo que debería haber en el cajón (apertura + ingresos - egresos)
 * con el efectivo realmente contado.
 * Los tipos de movimiento son los de {@code TipoMovimientoCaja}.
 * Usa JPA con un EntityManager (sesión con la base) y declara {@code throws SQLException}.
 */
public class CajaMovimientoDAO {

    /** Persiste el movimiento con el EntityManager de quien llama, para que forme parte de su transacción. */
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov);
    }

    /**
     * Suma de los movimientos de un tipo que se registraron por una misma referencia (por
     * ejemplo, los EGRESO de DEVOLUCION de una venta), dentro de la transacción de quien llama.
     */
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

    /** Movimientos de un turno (para la UI). Trae el usuario con JOIN FETCH. */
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

    /** Ingresos del turno: ventas en efectivo + ingresos manuales. */
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.ENTRAN);
    }

    /** Egresos del turno: retiros + egresos + pagos a proveedor (cuadra con CuentaPagarService). */
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.SALEN);
    }

    /**
     * Solo los ingresos MANUALES (INGRESO), sin las ventas en efectivo.
     * Es plata que entra al cajón y no es una venta: si no se muestra en su propia línea,
     * el arqueo no cierra (apertura + ventas − retiros ≠ efectivo esperado).
     */
    public BigDecimal sumarIngresosManualesPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.INGRESO));
    }

    /** Solo ventas en efectivo (los ingresos manuales se suman aparte). */
    public BigDecimal sumarVentasEfectivoPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.VENTA_EFECTIVO));
    }

    /**
     * Suma el monto de los movimientos del turno cuyos tipos están en la lista.
     * Devuelve cero (y no null) cuando no hay ninguno, porque {@code SUM} sobre cero filas es
     * NULL en SQL y los cálculos del arqueo necesitan un número.
     */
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

    /**
     * Sumas de varios turnos a la vez: para cada turno, el total de cada tipo de movimiento.
     * Una consulta agrupada (en lotes de 500 turnos) en lugar de varias consultas por turno;
     * la usa el Historial de Caja. Un turno sin movimientos de un tipo no trae ese tipo.
     *
     * @return turno id → (tipo de movimiento → suma)
     * @throws SQLException si falla la consulta
     */
    public Map<Integer, Map<String, BigDecimal>> sumarPorTurnoYTipo(Collection<Integer> turnoIds) throws SQLException {
        Map<Integer, Map<String, BigDecimal>> sumas = new HashMap<>();
        if (turnoIds == null || turnoIds.isEmpty()) return sumas;
        List<Integer> ids = new ArrayList<>(turnoIds);
        return BaseDeDatos.leer("Error sumando movimientos de caja por turno", em -> {
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<Object[]> filas = em.createQuery(
                    "SELECT m.cajaTurno.id, m.tipoMovimiento, SUM(m.monto) FROM CajaMovimiento m " +
                    "WHERE m.cajaTurno.id IN :ids GROUP BY m.cajaTurno.id, m.tipoMovimiento",
                    Object[].class).setParameter("ids", lote).getResultList();
                for (Object[] f : filas) {
                    sumas.computeIfAbsent((Integer) f[0], k -> new HashMap<>())
                         .put((String) f[1], f[2] != null ? (BigDecimal) f[2] : BigDecimal.ZERO);
                }
            }
            return sumas;
        });
    }
}
