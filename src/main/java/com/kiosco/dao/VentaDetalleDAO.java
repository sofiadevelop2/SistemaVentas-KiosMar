package com.kiosco.dao;

import com.kiosco.model.VentaDetalle;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE los productos de cada venta (los "renglones" del ticket).
// Cada fila dice: qué producto, cuántos y a qué precio.
// Ej: venta V-00000124 → 2 × Helado palito frutilla a $1.500
//
// Quién lo usa: VentaService, mientras guarda la venta.
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.persist(x): guardar x en la base (una fila nueva).
// ═══════════════════════════════════════════════════════════════════════════════
public class VentaDetalleDAO {

    // Guarda un producto de la venta, JUNTO con la venta (o todo, o nada).
    // Ej: 2 × Helado palito frutilla a $1.500.
    public void insert(VentaDetalle detalle, EntityManager em) {
        em.persist(detalle);  // se guarda (queda escrito al confirmar la venta)
    }
}
