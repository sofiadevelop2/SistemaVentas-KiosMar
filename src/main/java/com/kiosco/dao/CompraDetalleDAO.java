package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraDetalle;

import java.sql.SQLException;
import java.util.List;

// Lee los productos de una compra: qué se compró, cuántos y a qué costo.
// Ej: findByCompra(7) → [24 × Helado palito frutilla a $1.500].
// Solo lee: guardarlos lo hace CompraService al registrar la compra.
// Camino: CompraService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class CompraDetalleDAO {

    // Los productos de una compra, en el orden en que se cargaron.
    // Trae el producto en la misma consulta, así se puede mostrar su nombre.
    public List<CompraDetalle> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra detalles", em ->
            em.createQuery(
                "SELECT d FROM CompraDetalle d " +
                "JOIN FETCH d.producto " +
                "WHERE d.compra.id = :compraId " +
                "ORDER BY d.id",
                CompraDetalle.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
