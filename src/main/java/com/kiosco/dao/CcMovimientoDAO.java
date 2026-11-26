package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CcMovimiento;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE los movimientos del fiado: cada vez que la deuda de un cliente sube o baja.
// Cada fila dice: de quién, cuánto, si fue DEUDA (sube) o PAGO (baja), y cuánto debía antes y después.
// Ej: Ana fía $2.000 → "DEUDA $2.000 · debía $1.000 → ahora $3.000"
// Lo que debe HOY está en la cuenta (CuentaCorrienteDAO); acá está la historia.
//
// Quién lo usa: CuentaCorrienteService y VentaService.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - SUM(...): sumar. Si no hay nada que sumar, la base devuelve null (por eso se cambia por $0).
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class CcMovimientoDAO {

    // ─── Guardar ───

    // Guarda un movimiento, JUNTO con el cambio de deuda (o los dos, o ninguno).
    public void save(CcMovimiento mov, EntityManager em) {
        em.persist(mov);  // se guarda
    }

    // ¿Cuánto pagó de deuda vieja el cliente junto con una venta?
    // Ej: con la venta 124 Ana pagó $500 que debía → $500. Si no pagó nada → $0.
    // Se usa al anular: esa deuda tiene que volver, y no queda anotada en la venta sino acá.
    public java.math.BigDecimal sumarPagosPorDescripcion(Integer ventaId, String prefijoDescripcion, EntityManager em) {
        java.math.BigDecimal total = em.createQuery(
            "SELECT SUM(cm.monto) FROM CcMovimiento cm " +  // sumar los montos...
            "WHERE cm.venta.id = :v AND cm.tipoMovimiento = :t AND cm.descripcion LIKE :d",  // ...de esa venta, de tipo PAGO, cuyo texto empieza así
            java.math.BigDecimal.class)
            .setParameter("v", ventaId)
            .setParameter("t", com.kiosco.constants.TipoMovimientoCC.PAGO)
            .setParameter("d", prefijoDescripcion + "%")  // "%" = "y lo que siga"
            .getSingleResult();
        return total != null ? total : java.math.BigDecimal.ZERO;  // si no hay ninguno → $0
    }

    // ─── Buscar ───

    // La historia de la cuenta de un cliente, para la pantalla Fiado. La más nueva arriba.
    public List<CcMovimiento> findByCuentaCorriente(Integer ccId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCuentaCorriente", em ->
            em.createQuery(
                "SELECT cm FROM CcMovimiento cm " +  // traer los movimientos...
                "LEFT JOIN FETCH cm.cuentaCorriente cc " +  // ...con su cuenta
                "LEFT JOIN FETCH cc.cliente " +  // ...el cliente
                "LEFT JOIN FETCH cm.venta " +  // ...la venta (si vino de una)
                "LEFT JOIN FETCH cm.usuario " +  // ...y quién lo registró
                "WHERE cm.cuentaCorriente.id = :ccId " +  // solo los de esa cuenta
                "ORDER BY cm.fechaMovimiento DESC",  // el más nuevo primero
                CcMovimiento.class
            ).setParameter("ccId", ccId).getResultList());
    }
}
