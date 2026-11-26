package com.kiosco.dao;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CajaTurno;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LEE los turnos de caja (lo que se ve en Historial de Caja).
// Un turno es desde que se abre la caja hasta que se cierra.
// Ej: turno 12 · abrió Lucía 23/11 08:00 con $5.000 · cerró Martín 20:00 · ABIERTO o CERRADO
//
// Quién lo usa: CajaService. Solo lee: abrir y cerrar lo hace CajaService.
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - setMaxResults(n): traer como mucho n resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - BETWEEN :a AND :b: "entre a y b" (los dos incluidos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class CajaTurnoDAO {

    // ─── Leer ───

    // El turno abierto ahora, o null si la caja está cerrada (sin turno abierto no se vende).
    // Ej: abrió Lucía hoy a las 8:00 → ese turno.
    public CajaTurno findTurnoActivo() throws SQLException {
        return BaseDeDatos.leer("Error en findTurnoActivo", em -> {
            List<CajaTurno> res = em.createQuery(
                "SELECT ct FROM CajaTurno ct " +  // traer turnos...
                "LEFT JOIN FETCH ct.usuario " +  // ...con quién lo abrió
                "WHERE ct.estado = :abierto " +  // ...que estén ABIERTOS
                "ORDER BY ct.fechaApertura DESC",  // el más nuevo primero
                CajaTurno.class)
                .setParameter("abierto", EstadoCaja.ABIERTO)
                .setMaxResults(1)  // solo uno (si por error hubiera dos, el más nuevo)
                .getResultList();
            return res.isEmpty() ? null : res.get(0);
        });
    }

    // El turno con ese número, o null si no existe.
    public CajaTurno findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById turno", em ->
            em.find(CajaTurno.class, id));
    }

    // Todos los turnos, el más nuevo primero.
    public List<CajaTurno> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll turnos", em ->
            em.createQuery(
                "SELECT ct FROM CajaTurno ct " +  // traer turnos...
                "LEFT JOIN FETCH ct.usuario " +  // ...con quién lo abrió
                "ORDER BY ct.fechaApertura DESC",  // el más nuevo primero
                CajaTurno.class).getResultList());
    }

    // Cuándo se abrió el primer turno (para saber desde cuándo hay datos). Si no hay ninguno → null.
    public LocalDateTime findFechaAperturaMasAntigua() throws SQLException {
        return BaseDeDatos.leer("Error en findFechaAperturaMasAntigua", em ->
            em.createQuery(
                "SELECT MIN(ct.fechaApertura) FROM CajaTurno ct", LocalDateTime.class)  // la fecha de apertura más vieja
                .getSingleResult());
    }

    // Los turnos que se abrieron entre dos fechas, el más nuevo primero.
    // Cuenta el día en que se abrió: uno abierto el 31 a las 23:00 aparece buscando el 31.
    public List<CajaTurno> findByFechaApertura(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return BaseDeDatos.leer("Error en findByFechaApertura", em ->
            em.createQuery(
                "SELECT ct FROM CajaTurno ct " +  // traer turnos...
                "LEFT JOIN FETCH ct.usuario " +  // ...con quién lo abrió
                "WHERE ct.fechaApertura BETWEEN :desde AND :hasta " +  // abiertos entre esas fechas
                "ORDER BY ct.fechaApertura DESC",  // el más nuevo primero
                CajaTurno.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList());
    }
}
