package com.kiosco.dao;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.model.Venta;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * VentaDAO — JPA puro.
 *
 * La cabecera de la venta se persiste dentro de la transacción de la venta
 * (recibe el EntityManager del caller). Las lecturas abren su propio EM.
 * La anulación y la devolución viven en VentaService (transacciones JPA).
 */
public class VentaDAO {

    /**
     * Persiste la cabecera de la venta usando el EntityManager del caller
     * (que ya tiene una transacción activa).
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
        // total_venta = subtotal + deuda previa: el INSERT original escribía getTotalFinal().
        venta.setTotalVenta(venta.getTotalFinal());

        em.persist(venta);
        em.flush(); // fuerza el INSERT y popula venta.id antes de los detalles
    }

    /** Número correlativo V-%08d, mismo formato que la versión original. */
    private String generarNumeroVenta(EntityManager em) {
        Number max = (Number) em.createNativeQuery(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(numero_venta, 3) AS UNSIGNED)), 0) " +
                "FROM ventas WHERE numero_venta LIKE 'V-%'")
            .getSingleResult();
        long ultimo = max != null ? max.longValue() : 0;
        return "V-" + String.format("%08d", ultimo + 1);
    }

    // --- LECTURAS ---

    /**
     * Cuántas ventas se hicieron en un turno, sin contar las anuladas.
     *
     * Excluir ANULADA no es un detalle: es la misma regla que usa
     * {@code VentaPagoDAO.sumarPorFormaPagoPorTurno} para el importe que se
     * muestra al lado. Si el conteo las incluyera, el recuadro diría "12 ventas"
     * arriba de un importe que solo cubre 11.
     */
    public long contarPorTurno(Integer turnoId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(v) FROM Venta v " +
                "WHERE v.cajaTurno.id = :turnoId AND v.estadoVenta <> :anulada",
                Long.class)
                .setParameter("turnoId", turnoId)
                .setParameter("anulada", EstadoVenta.ANULADA)
                .getSingleResult();
        } catch (Exception e) {
            throw new SQLException("Error en contarPorTurno: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public List<Venta> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll ventas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public List<Venta> findByFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) throw new IllegalArgumentException("Fechas requeridas");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFecha ventas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
