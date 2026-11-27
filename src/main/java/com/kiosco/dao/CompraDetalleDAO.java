package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraDetalle;

import java.sql.SQLException;
import java.util.List;

// LEE los productos de cada compra a proveedor: qué se compró, cuántos y a qué costo.0

// Quién lo usa: CompraService (para el Detalle de Compra).
// Solo LEE: guardarlos lo hace CompraService al registrar la compra.

public class CompraDetalleDAO {

    // Los productos de una compra, en el orden en que se cargaron.
    public List<CompraDetalle> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra detalles", em ->
            em.createQuery(
                "SELECT d FROM CompraDetalle d " +  // trae los productos de la compra...
                "JOIN FETCH d.producto " +  // ...con los datos de cada producto (para mostrar el nombre)
                "WHERE d.compra.id = :compraId " +  // solo los de esa compra
                "ORDER BY d.id",  // en el orden en que se cargaron
                CompraDetalle.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
