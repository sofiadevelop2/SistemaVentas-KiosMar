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

// Guarda, lee y suma los MOVIMIENTOS DE CAJA (Control de Caja)
// QUIÉN LO USA: CajaService (abrir, cerrar, ingresos, retiros) y VentaService (cobrar, devolver).

public class CajaMovimientoDAO {

    // Guarda un movimiento de caja.
    // Recibe "em": la conexión que ya abrió quien lo llama (por ejemplo, la de la venta).
    // Así el movimiento y la venta se guardan JUNTOS: si la venta falla, el movimiento tampoco queda.
    // Ej: se cobra una venta efectivo → se guarda "VENTA_EFECTIVO $1.500".
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov); // guardar el movimiento
    }

    // Sirve para no devolver dos veces la misma plata.
    public BigDecimal sumarPorReferencia(Integer referenciaId, String referenciaTipo, String tipo,
                                         EntityManager em) {
        BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m WHERE m.referenciaId = :id "  // sumar la plata de los mov de esa venta...
                + "AND m.referenciaTipo = :rt AND m.tipoMovimiento = :t", BigDecimal.class)  // ...que fueron por ese motivo y de ese tipo
            .setParameter("id", referenciaId)    // :id → 124
            .setParameter("rt", referenciaTipo)  // :rt → "DEVOLUCION"
            .setParameter("t", tipo)             // :t  → "EGRESO"
            .getSingleResult();                  // preguntar: devuelve la suma
        // Si no había ningún movimiento, la base devuelve "nada" (null): en ese caso, $0.
        return total != null ? total : BigDecimal.ZERO;
    }

    // Trae mov de un turno, el más nuevo arriba.
    // Ej: turno 12 → [EGRESO $800 18:30, VENTA_EFECTIVO $1.500 17:10, APERTURA $5.000 08:00]
    public List<CajaMovimiento> findByTurno(Integer cajaTurnoId) throws SQLException {
        return BaseDeDatos.leer("Error en findByTurno", em ->
            em.createQuery(
                "SELECT m FROM CajaMovimiento m " +  // traer movimientos...
                "LEFT JOIN FETCH m.usuario " +  // ...con el usuario que hizo cada uno
                "WHERE m.cajaTurno.id = :turnoId " +  // solo los de ese turno
                "ORDER BY m.fechaMovimiento DESC",  // el más nuevo primero (DESC = de mayor a menor)
                CajaMovimiento.class
            ).setParameter("turnoId", cajaTurnoId).getResultList());  // :turnoId → 12, y traer la lista
    }

    // ─── SUMAS PARA EL ARQUEO ───
    // Todas usan sumarPorTipos (más abajo), cambiando QUÉ tipos se suman.

    // Todo lo que ENTRÓ
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.ENTRAN);
    }

    // Todo lo que SALIÓ 
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.SALEN);
    }

    // Solo la plata que se puso a mano.
    // Se muestra aparte en el arqueo: si no, la cuenta no cierra.
    public BigDecimal sumarIngresosManualesPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.INGRESO));
    }

    // Solo ventas en efectivo.
    public BigDecimal sumarVentasEfectivoPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.VENTA_EFECTIVO));
    }

    // Suma la plata de un turno, solo de los tipos pedidos.
    // Ej: turno 12, tipos [INGRESO] → $2.000. Si no hay ninguno → $0.
    private BigDecimal sumarPorTipos(Integer turnoId, List<String> tipos) throws SQLException {
        return BaseDeDatos.leer("Error sumando movimientos de caja", em -> {
            BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m " +  // sumar la plata de los movimientos...
                "WHERE m.cajaTurno.id = :turnoId AND m.tipoMovimiento IN :tipos",  // ...de ese turno, cuyo tipo esté en la lista
                BigDecimal.class
            ).setParameter("turnoId", turnoId).setParameter("tipos", tipos).getSingleResult();  // completar y preguntar
            // Sin movimientos la base devuelve "nada" (null): se cambia por $0.
            return total != null ? total : BigDecimal.ZERO;
        });
    }

    // suma de MUCHOS turnos juntos, para la pantalla "Historial de Caja".
    // Devuelve: Ej:
    //   turno 12 → { VENTA_EFECTIVO: $1.500, INGRESO: $2.000, EGRESO: $800 }
    //   turno 13 → { VENTA_EFECTIVO: $9.200 }
    // (Si un turno no tuvo movimientos de un tipo, ese tipo no aparece.)

    public Map<Integer, Map<String, BigDecimal>> sumarPorTurnoYTipo(Collection<Integer> turnoIds) throws SQLException {
        // 1) Si no hay turnos, se devuelve vacío.
        Map<Integer, Map<String, BigDecimal>> sumas = new HashMap<>();
        if (turnoIds == null || turnoIds.isEmpty()) return sumas;
        List<Integer> ids = new ArrayList<>(turnoIds);
        return BaseDeDatos.leer("Error sumando movimientos de caja por turno", em -> {
            // 2) De a 500 turnos: desde = 0, 500, 1000...
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));  // los próximos 500 (o menos)
                List<Object[]> filas = em.createQuery(
                    "SELECT m.cajaTurno.id, m.tipoMovimiento, SUM(m.monto) FROM CajaMovimiento m " +  // por cada turno y tipo, la suma de la plata...
                    "WHERE m.cajaTurno.id IN :ids GROUP BY m.cajaTurno.id, m.tipoMovimiento",  // ...de esos turnos (GROUP BY = "agrupar por")
                    Object[].class).setParameter("ids", lote).getResultList();
                // 3) Cada fila que vuelve es [turno, tipo, suma]. Ej: [12, "EGRESO", 800].
                //    Se guarda en su turno: si el turno todavía no estaba, se crea su lista.
                for (Object[] fila : filas) {
                    sumas.computeIfAbsent((Integer) fila[0], turnoId -> new HashMap<>())
                         .put((String) fila[1], fila[2] != null ? (BigDecimal) fila[2] : BigDecimal.ZERO);
                }
            }
            return sumas;
        });
    }
}
