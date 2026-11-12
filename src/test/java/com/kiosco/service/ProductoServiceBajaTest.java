package com.kiosco.service;

import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import java.math.BigDecimal;

import javax.persistence.EntityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Eliminar un producto: solo si no tiene nada vinculado (ventas, compras ni movimientos de
 * stock). Si tiene algo, se rechaza y su historial de stock queda intacto; se lo desactiva.
 */
public class ProductoServiceBajaTest {

    private static final int ROL_ADMIN = 1;

    private final ProductoService productoService = new ProductoService();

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
            for (String tabla : new String[] {"auditoria", "movimientos_stock", "productos", "usuarios"}) {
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

    @Test
    public void conMovimientosDeStock_noSeElimina_yElHistorialQuedaIntacto() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto(admin, 5);          // movimiento STOCK INICIAL
        producto.setStockActual(0);                            // "se rompieron": ajuste manual
        productoService.save(producto, 5, admin);
        assertEquals(2, movimientosDe(producto.getId()));

        try {
            productoService.delete(producto.getId(), admin);
            fail("Un producto con movimientos de stock no se elimina");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("movimientos de stock"));
        }

        assertNotNull("El producto sigue", productoService.findById(producto.getId()));
        assertEquals("No se borró ningún movimiento", 2, movimientosDe(producto.getId()));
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
