package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.infra.HibernateUtil;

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
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT m FROM CajaMovimiento m " +
                "LEFT JOIN FETCH m.usuario " +
                "WHERE m.cajaTurno.id = :turnoId " +
                "ORDER BY m.fechaMovimiento DESC",
                CajaMovimiento.class
            ).setParameter("turnoId", cajaTurnoId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByTurno: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Ingresos del turno: ventas en efectivo + ingresos manuales. */
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId,
            List.of(TipoMovimientoCaja.VENTA_EFECTIVO, TipoMovimientoCaja.INGRESO));
    }

    /** Egresos del turno: retiros + egresos + pagos a proveedor (cuadra con CuentaPagarService). */
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId,
            List.of(TipoMovimientoCaja.RETIRO, TipoMovimientoCaja.EGRESO,
                    TipoMovimientoCaja.PAGO_PROVEEDOR));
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
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m " +
                "WHERE m.cajaTurno.id = :turnoId AND m.tipoMovimiento IN :tipos",
                BigDecimal.class
            ).setParameter("turnoId", turnoId).setParameter("tipos", tipos).getSingleResult();
            return total != null ? total : BigDecimal.ZERO;
        } catch (Exception e) {
            throw new SQLException("Error sumando movimientos de caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
