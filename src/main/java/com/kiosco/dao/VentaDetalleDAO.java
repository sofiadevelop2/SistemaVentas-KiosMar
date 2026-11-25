package com.kiosco.dao;

import com.kiosco.model.VentaDetalle;

import javax.persistence.EntityManager;

// Guarda los productos de una venta: cada uno con su cantidad y su precio.
// Ej: 2 × Helado palito frutilla a $1.500.
// Va dentro de la venta: si algo falla, se deshace todo y no quedan productos sueltos.
// Camino: VentaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class VentaDetalleDAO {

    // Agrega el producto a la venta que se está guardando (se graba al confirmar la venta).
    public void insert(VentaDetalle detalle, EntityManager em) {
        em.persist(detalle);
    }
}
