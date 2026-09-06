package com.kiosco.dao;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.model.CajaTurno;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * CajaTurnoDAO — JPA puro.
 *
 * Solo lecturas: el alta/cierre del turno lo maneja CajaService con su propio
 * EntityManager (transacción JPA). CajaTurno.usuario es EAGER; se trae con
 * JOIN FETCH para poder navegarlo tras cerrar el EM.
 */
public class CajaTurnoDAO {

    /** Turno abierto más reciente (o null si no hay caja abierta). */
    public CajaTurno findTurnoActivo() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<CajaTurno> res = em.createQuery(
                "SELECT ct FROM CajaTurno ct " +
                "LEFT JOIN FETCH ct.usuario " +
                "WHERE ct.estado = :abierto " +
                "ORDER BY ct.fechaApertura DESC",
                CajaTurno.class)
                .setParameter("abierto", EstadoCaja.ABIERTO)
                .setMaxResults(1)
                .getResultList();
            return res.isEmpty() ? null : res.get(0);
        } catch (Exception e) {
            throw new SQLException("Error en findTurnoActivo: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * @return el turno, o null si no existe ese id.
     */
    public CajaTurno findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(CajaTurno.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById turno: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public List<CajaTurno> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ct FROM CajaTurno ct " +
                "LEFT JOIN FETCH ct.usuario " +
                "ORDER BY ct.fechaApertura DESC",
                CajaTurno.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll turnos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** La apertura más antigua registrada, o null si no hay ningún turno. */
    public LocalDateTime findFechaAperturaMasAntigua() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT MIN(ct.fechaApertura) FROM CajaTurno ct", LocalDateTime.class)
                .getSingleResult();
        } catch (Exception e) {
            throw new SQLException("Error en findFechaAperturaMasAntigua: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Turnos abiertos dentro de un rango de fechas, del más nuevo al más viejo.
     *
     * Filtra por {@code fechaApertura}, no por cierre: un turno se busca por el
     * día en que se trabajó. Un turno abierto el 31 a las 23:00 y cerrado el 1 a
     * las 02:00 aparece buscando el 31, que es donde el operador lo va a buscar.
     *
     * El {@code hasta} llega como fin del día (23:59:59.999) desde el Service: si
     * se pasara la medianoche, un turno abierto a las 09:00 de ese mismo día
     * quedaría afuera de su propia fecha.
     */
    public List<CajaTurno> findByFechaApertura(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ct FROM CajaTurno ct " +
                "LEFT JOIN FETCH ct.usuario " +
                "WHERE ct.fechaApertura BETWEEN :desde AND :hasta " +
                "ORDER BY ct.fechaApertura DESC",
                CajaTurno.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFechaApertura: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
