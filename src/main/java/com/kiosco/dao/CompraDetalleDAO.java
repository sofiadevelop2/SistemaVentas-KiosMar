package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraDetalle;

import java.sql.SQLException;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LEE los productos de cada compra a proveedor: qué se compró, cuántos y a qué costo.
// Ej: compra 7 → 24 × Helado palito frutilla a $1.500
//
// Quién lo usa: CompraService (para el Detalle de Compra).
// Solo lee: guardarlos lo hace CompraService al registrar la compra.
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
public class CompraDetalleDAO {

    // Los productos de una compra, en el orden en que se cargaron.
    public List<CompraDetalle> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra detalles", em ->
            em.createQuery(
                "SELECT d FROM CompraDetalle d " +  // traer los productos de la compra...
                "JOIN FETCH d.producto " +  // ...con los datos de cada producto (para mostrar el nombre)
                "WHERE d.compra.id = :compraId " +  // solo los de esa compra
                "ORDER BY d.id",  // en el orden en que se cargaron
                CompraDetalle.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
