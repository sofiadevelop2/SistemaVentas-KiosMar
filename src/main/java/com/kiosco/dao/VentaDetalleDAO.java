package com.kiosco.dao;

import com.kiosco.model.VentaDetalle;

import javax.persistence.EntityManager;

/**
 * VentaDetalleDAO — JPA puro.
 *
 * Los detalles se persisten dentro de la transacción de la venta
 * (VentaService.procesarVentaCompleta), por eso el método recibe el
 * EntityManager del caller en lugar de abrir el suyo.
 */
public class VentaDetalleDAO {

    /** Persiste el detalle con el EntityManager del caller (transacción de la venta). */
    public void insert(VentaDetalle detalle, EntityManager em) {
        em.persist(detalle);
    }
}
