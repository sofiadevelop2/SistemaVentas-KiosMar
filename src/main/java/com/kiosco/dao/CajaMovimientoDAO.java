package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

public class CajaMovimientoDAO {

    /** Variante JPA: persiste el movimiento con el EntityManager del caller. */
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov);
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
