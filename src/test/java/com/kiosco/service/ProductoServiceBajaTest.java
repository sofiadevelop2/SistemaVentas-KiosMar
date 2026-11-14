package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;

import java.math.BigDecimal;

import javax.persistence.EntityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Eliminar un producto: se permite si no tiene ventas ni compras, aunque tenga movimientos de
 * stock administrativos (un producto cargado por error), y la auditoría deja constancia. Con
 * una venta se rechaza y su historial queda intacto; se lo desactiva.
 */
public class ProductoServiceBajaTest {

    private static final int ROL_ADMIN = 1;

    private final ProductoService productoService = new ProductoService();
    private final VentaService ventaService = new VentaService();
    private final CajaService cajaService = new CajaService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    @After
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (String tabla : new String[] {"auditoria", "movimientos_stock", "venta_pagos",
                    "cc_movimientos", "venta_detalles", "ventas", "caja_movimientos", "caja_turnos",
                    "productos", "usuarios"}) {
                em.createNativeQuery("DELETE FROM " + tabla).executeUpdate();
            }
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("admin_baja");
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido("Baja");
            u.setRol(em.find(Rol.class, ROL_ADMIN));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private Producto crearProducto(Usuario admin, int stock) throws Exception {
        Producto p = new Producto();
        p.setNombre("Galletitas Baja");
        p.setPrecioVenta(new BigDecimal("1000.00"));
        p.setStockActual(stock);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setCategoria(DatosDePrueba.categoria());
        p.setPrecioCompra(new BigDecimal("500.00"));
        p.setActivo(true);
        Producto guardado = productoService.save(p, admin);
        return productoService.findById(guardado.getId());
    }

    private long movimientosDe(Integer productoId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM movimientos_stock WHERE producto_id = " + productoId)
                .getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    private String detalleDeAuditoria(String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return (String) em.createNativeQuery(
                "SELECT valores_nuevos FROM auditoria WHERE accion = '" + accion + "'")
                .getSingleResult();
        } finally {
            em.close();
        }
    }

    @Test
    public void cargadoPorError_conStockYAjuste_seElimina_yQuedaEnLaAuditoria() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 5);          // movimiento STOCK INICIAL
        producto.setStockActual(0);                            // corrección: AJUSTE MANUAL
        productoService.save(producto, 5, admin);
        assertEquals(2, movimientosDe(producto.getId()));

        productoService.delete(producto.getId(), admin);

        assertNull(productoService.findById(producto.getId()));
        assertEquals(0, movimientosDe(producto.getId()));
        String detalle = detalleDeAuditoria("ELIMINAR_PRODUCTO");
        assertTrue(detalle, detalle.contains("Galletitas Baja"));
        assertTrue(detalle, detalle.contains("movimientos de stock borrados: 2"));
    }

    @Test
    public void conUnaVenta_noSeElimina_yElHistorialQuedaIntacto() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 5);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        Venta venta = new Venta();
        venta.agregarDetalle(productoService.findById(producto.getId()), 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        long movimientos = movimientosDe(producto.getId());

        try {
            productoService.delete(producto.getId(), admin);
            fail("Un producto vendido no se elimina");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("ventas o compras"));
        }

        assertNotNull("El producto sigue", productoService.findById(producto.getId()));
        assertEquals("No se borró ningún movimiento", movimientos, movimientosDe(producto.getId()));
    }

    @Test
    public void sinNadaVinculado_seElimina() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 0);           // stock 0: sin movimientos
        assertEquals(0, movimientosDe(producto.getId()));

        productoService.delete(producto.getId(), admin);

        assertNull(productoService.findById(producto.getId()));
    }
}
