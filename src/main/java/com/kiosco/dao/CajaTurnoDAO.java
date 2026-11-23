package com.kiosco.dao;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CajaTurno;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;


/**
 * Lee los turnos de caja (desde que se abre hasta que se cierra).
 * Ejemplo: findTurnoActivo() → el turno que abrió rocio hoy a las 8:00, o null si está cerrada.
 * Solo lee: abrir y cerrar lo hace CajaService. El usuario del turno se trae en la misma consulta,
 * para poder mostrarlo después de cerrar la conexión.
 */
public class CajaTurnoDAO {

    /**
     * El turno abierto (o null si la caja está cerrada). Sin turno abierto no se puede vender.
     * Si por un error hubiera dos, devuelve el más nuevo.
     */
    public CajaTurno findTurnoActivo() throws SQLException {
        return BaseDeDatos.leer("Error en findTurnoActivo", em -> {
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
        });
    }

    /** El turno con ese id, o null si no existe. */
    public CajaTurno findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById turno", em ->
            em.find(CajaTurno.class, id));
    }

    /** Todos los turnos con su usuario, del más nuevo al más viejo. */
    public List<CajaTurno> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll turnos", em ->
            em.createQuery(
                "SELECT ct FROM CajaTurno ct " +
                "LEFT JOIN FETCH ct.usuario " +
                "ORDER BY ct.fechaApertura DESC",
                CajaTurno.class).getResultList());
    }

    /** Cuándo se abrió el primer turno, o null si no hay ninguno. */
    public LocalDateTime findFechaAperturaMasAntigua() throws SQLException {
        return BaseDeDatos.leer("Error en findFechaAperturaMasAntigua", em ->
            em.createQuery(
                "SELECT MIN(ct.fechaApertura) FROM CajaTurno ct", LocalDateTime.class)
                .getSingleResult());
    }

    /**
     * Los turnos abiertos entre dos fechas, del más nuevo al más viejo.
     * Cuenta el día en que se abrió: uno abierto el 31 a las 23:00 y cerrado el 1 a las 2:00 aparece
     * buscando el 31. "hasta" llega como fin del día (23:59:59) para que entre todo ese día.
     */
    public List<CajaTurno> findByFechaApertura(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return BaseDeDatos.leer("Error en findByFechaApertura", em ->
            em.createQuery(
                "SELECT ct FROM CajaTurno ct " +
                "LEFT JOIN FETCH ct.usuario " +
                "WHERE ct.fechaApertura BETWEEN :desde AND :hasta " +
                "ORDER BY ct.fechaApertura DESC",
                CajaTurno.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList());
    }
}
