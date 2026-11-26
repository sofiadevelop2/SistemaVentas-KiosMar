package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraPago;

import java.sql.SQLException;
import java.util.List;


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LEE los pagos que se le hicieron al proveedor por cada compra (se puede pagar en varias veces).
// Ej: compra 7 → 23/11 $10.000 en efectivo · 20/11 $5.000 por transferencia
//
// Quién lo usa: CuentaPagarService (Cuentas a Pagar).
// Solo lee: pagar lo hace CuentaPagarService, porque además baja la deuda y mueve la caja.
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - List: una lista de cosas, en orden.
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// ═══════════════════════════════════════════════════════════════════════════════
public class CompraPagoDAO {

    // Los pagos de una compra, del más nuevo al más viejo.
    public List<CompraPago> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra pagos", em ->
            em.createQuery(
                "SELECT cp FROM CompraPago cp " +  // traer los pagos...
                "LEFT JOIN FETCH cp.usuario " +  // ...con quién los registró
                "WHERE cp.compra.id = :compraId " +  // solo los de esa compra
                "ORDER BY cp.fechaPago DESC",  // el más nuevo primero
                CompraPago.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
