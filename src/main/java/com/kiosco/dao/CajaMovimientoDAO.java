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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Guarda, lee y suma los MOVIMIENTOS DE CAJA: cada vez que entra o sale plata del cajón.
// Es lo que se ve en la pantalla "Control de Caja".
//
// Ejemplo de movimientos de un día (un "turno" = desde que se abre la caja hasta que se cierra):
//   APERTURA         $5.000   (la plata con la que se abrió)
//   VENTA_EFECTIVO   $1.500   "Venta V-00000124"
//   INGRESO          $2.000   "El dueño dejó cambio"
//   EGRESO             $800   "Compré bolsas"
//
// ¿Para qué se suman? Para el ARQUEO (contar la plata al cerrar):
//   tendría que haber = 5.000 + 1.500 + 2.000 − 800 = $7.700
//   si se contaron $7.600 → faltan $100.
//
// Quién lo usa: CajaService (abrir, cerrar, ingresos, retiros) y VentaService (cobrar, devolver).
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.persist(x): guardar x en la base.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("id", valor): completar un hueco de la pregunta (:id) con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (por ejemplo, una suma).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro y la cierra.
// - Map: una lista de pares "clave → valor", como un diccionario (ej. turno 12 → $7.700).
// ═══════════════════════════════════════════════════════════════════════════════
public class CajaMovimientoDAO {

    // ─── GUARDAR (mientras se hace una venta, devolución o retiro) ───

    // Guarda un movimiento de caja.
    // Recibe "em": la conexión que ya abrió quien lo llama (por ejemplo, la de la venta).
    // Así el movimiento y la venta se guardan JUNTOS: si la venta falla, el movimiento tampoco queda.
    // Ej: se cobra una venta en efectivo → se guarda "VENTA_EFECTIVO $1.500".
    public void save(CajaMovimiento mov, EntityManager em) {
        em.persist(mov); // guardar el movimiento
    }

    // ¿Cuánta plata ya salió del cajón por una misma venta?
    // Ej: de la venta 124 ya se devolvieron $1.500 en efectivo → devuelve $1.500.
    // Sirve para no devolver dos veces la misma plata.
    //   referenciaId   = de qué venta (ej. 124)
    //   referenciaTipo = por qué (ej. "DEVOLUCION")
    //   tipo           = qué movimiento (ej. "EGRESO", plata que salió)
    public BigDecimal sumarPorReferencia(Integer referenciaId, String referenciaTipo, String tipo,
                                         EntityManager em) {
        BigDecimal total = em.createQuery(
                "SELECT SUM(m.monto) FROM CajaMovimiento m WHERE m.referenciaId = :id "  // sumar la plata de los movimientos de esa venta...
                + "AND m.referenciaTipo = :rt AND m.tipoMovimiento = :t", BigDecimal.class)  // ...que fueron por ese motivo y de ese tipo
            .setParameter("id", referenciaId)    // :id → 124
            .setParameter("rt", referenciaTipo)  // :rt → "DEVOLUCION"
            .setParameter("t", tipo)             // :t  → "EGRESO"
            .getSingleResult();                  // preguntar: devuelve la suma
        // Si no había ningún movimiento, la base devuelve "nada" (null): en ese caso, $0.
        return total != null ? total : BigDecimal.ZERO;
    }

    // ─── LEER ───

    // Trae los movimientos de un turno, el más nuevo arriba (la tabla de "Control de Caja").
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

    // Todo lo que ENTRÓ en el turno: ventas en efectivo + ingresos a mano. Ej: 1.500 + 2.000 = $3.500.
    public BigDecimal sumarIngresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.ENTRAN);
    }

    // Todo lo que SALIÓ en el turno: retiros, gastos, pagos a proveedores, devoluciones. Ej: $800.
    public BigDecimal sumarEgresosPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, TipoMovimientoCaja.SALEN);
    }

    // Solo la plata que se puso a mano (sin las ventas). Ej: el dueño dejó $2.000 de cambio.
    // Se muestra aparte en el arqueo: si no, la cuenta no cierra.
    public BigDecimal sumarIngresosManualesPorTurno(Integer turnoId) throws SQLException {
        return sumarPorTipos(turnoId, List.of(TipoMovimientoCaja.INGRESO));
    }

    // Solo las ventas cobradas en efectivo. Ej: $1.500.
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

    // Las sumas de MUCHOS turnos juntos, para la pantalla "Historial de Caja".
    // Devuelve: turno → (tipo → suma). Ej:
    //   turno 12 → { VENTA_EFECTIVO: $1.500, INGRESO: $2.000, EGRESO: $800 }
    //   turno 13 → { VENTA_EFECTIVO: $9.200 }
    // (Si un turno no tuvo movimientos de un tipo, ese tipo no aparece.)
    // Se pregunta de a 500 turnos por vez, en vez de varias preguntas por cada turno (sería lento).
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
