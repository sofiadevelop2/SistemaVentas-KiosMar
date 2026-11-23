package com.kiosco.dao;

import com.kiosco.model.VentaDetalle;

import javax.persistence.EntityManager;

/**
 * Guarda los renglones de una venta: cada producto con su cantidad y su precio.
 * Ejemplo: 2 × Helado palito frutilla a $1.500.
 * Usa la conexión (EntityManager) de la venta: si algo falla después, se deshace todo y no
 * quedan renglones sueltos sin su venta.
 */
public class VentaDetalleDAO {

    /**
     * Agrega el renglón a la transacción de la venta. Se guarda de verdad al confirmar la venta.
     * El renglón ya tiene que tener su venta (con id).
     */
    public void insert(VentaDetalle detalle, EntityManager em) {
        em.persist(detalle);
    }
}
