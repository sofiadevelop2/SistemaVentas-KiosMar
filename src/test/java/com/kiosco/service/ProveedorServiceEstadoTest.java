package com.kiosco.service;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.ArrayList;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code ProveedorService.cambiarEstado}, la baja y reactivación de proveedores que
 * usa la pantalla de Proveedores al elegir "Desactivar".
 * <p>
 * Comprueban que la baja exige permiso, se rechaza si el proveedor tiene compras pendientes,
 * deja registro en la auditoría y es reversible. Usan H2 en memoria ({@code kiosco.env=test}).
 */
public class ProveedorServiceEstadoTest {

    private static final int ROL_ADMIN = 1;
    private static final int ROL_VENDEDOR = 2;

    private final ProveedorService proveedorService = new ProveedorService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    public void antes() { limpiarBD(); }

    @After
    public void despues() { limpiarBD(); }

    /** Vacía las tablas que tocan estos tests, hijas primero; conserva los roles de fábrica (1 a 3). */
    private void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM compra_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM compra_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM compras").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM proveedores").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, rolId));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private Proveedor crearProveedor(String nombre) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = new Proveedor();
            p.setNombre(nombre);
            p.setTelefono("376 400-0000");   // obligatorio desde la tanda 282
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    private boolean estaActivo(Integer id) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Proveedor.class, id).isActivo();
        } finally {
            em.close();
        }
    }

    private long auditorias(String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM auditoria WHERE accion = :a")
                .setParameter("a", accion).getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    /** Sin compras pendientes la baja se concreta, queda auditada y se puede revertir. */
    @Test
    public void desactivarYReactivar_sinPendientes_cambiaElEstadoYAudita() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_prov");
        Proveedor p = crearProveedor("Proveedor Uno");

        proveedorService.cambiarEstado(p.getId(), false, admin);
        assertFalse(estaActivo(p.getId()));
        assertEquals(1, auditorias("DESACTIVAR_PROVEEDOR"));

        proveedorService.cambiarEstado(p.getId(), true, admin);
        assertTrue(estaActivo(p.getId()));
        assertEquals(1, auditorias("ACTIVAR_PROVEEDOR"));
    }

    /**
     * Con una compra impaga (recibida, con saldo pendiente: así queda toda compra a crédito)
     * la baja se rechaza y el proveedor sigue activo.
     */
    @Test
    public void desactivar_conCompraImpaga_seRechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_prov2");
        Proveedor p = crearProveedor("Proveedor Dos");
        Producto prod = new Producto();
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            prod.setNombre("Prod");
            prod.setPrecioVenta(new BigDecimal("10.00"));
            prod.setStockActual(0);
            prod.setControlaStock(true);
            prod.setControlaVencimiento(false);
            prod.setActivo(true);
            em.persist(prod);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        Compra c = new Compra();
        c.setProveedor(p);
        c.setNumeroFactura("T-ESTADO-1");
        c.setFechaVencimiento(java.time.LocalDate.now().plusDays(30)); // compra a crédito exige vencimiento
        CompraDetalle d = new CompraDetalle();
        d.setProducto(prod);
        d.setCantidad(1);
        d.setPrecioUnitario(new BigDecimal("10.00"));
        c.getDetalles().add(d);
        new CompraService().registrarCompra(c, new ArrayList<CompraPago>(), admin);

        try {
            proveedorService.cambiarEstado(p.getId(), false, admin);
            fail("Debía rechazar la baja");
        } catch (IllegalStateException esperado) {
            assertTrue(esperado.getMessage().contains("pendientes"));
        }
        assertTrue(estaActivo(p.getId()));
        assertEquals(0, auditorias("DESACTIVAR_PROVEEDOR"));
    }

    /** Un vendedor no tiene PROVEEDORES_GESTION: no puede dar de baja y no cambia nada. */
    @Test
    public void desactivar_sinPermiso_seRechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_prov");
        Proveedor p = crearProveedor("Proveedor Tres");
        try {
            proveedorService.cambiarEstado(p.getId(), false, vendedor);
            fail("Debía lanzar SinPermisoException");
        } catch (SinPermisoException esperado) {
            // correcto
        }
        assertTrue(estaActivo(p.getId()));
    }

    @Test
    public void findActivos_noOfreceLosDesactivados() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_prov_activos");
        Proveedor activo = crearProveedor("Proveedor para elegir");
        Proveedor deBaja = crearProveedor("Proveedor de baja");
        proveedorService.cambiarEstado(deBaja.getId(), false, admin);

        java.util.List<Proveedor> activos = proveedorService.findActivos();
        assertTrue(activos.contains(activo));
        assertFalse("Un proveedor desactivado no se ofrece para elegir", activos.contains(deBaja));
    }

    /** Deja un producto activo asignado al proveedor. */
    private void asignarProductoActivo(Proveedor proveedor) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre("Producto de " + proveedor.getNombre());
            p.setCodigoBarras("P" + System.nanoTime());
            p.setPrecioVenta(new BigDecimal("100.00"));
            p.setStockActual(0);
            p.setProveedor(em.find(Proveedor.class, proveedor.getId()));
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    @Test
    public void desactivar_conProductoActivo_seRechazaPorElBotonYPorLaFicha() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_prov_en_uso");
        Proveedor proveedor = crearProveedor("Proveedor en uso");
        asignarProductoActivo(proveedor);
        try {
            proveedorService.cambiarEstado(proveedor.getId(), false, admin);
            fail("Con productos activos no se desactiva");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("productos activos"));
        }
        Proveedor ficha = proveedorService.findById(proveedor.getId());
        ficha.setCuit("20-12345678-6");
        ficha.setActivo(false);   // destildar "Activo" en la ficha
        try {
            proveedorService.save(ficha, admin);
            fail("Por la ficha tampoco");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("productos activos"));
        }
        assertTrue(estaActivo(proveedor.getId()));
    }

    /** Teléfono obligatorio y email opcional (decisión de Sofia: muchos usan solo WhatsApp). */
    @Test
    public void sinTelefono_rechaza_ySinEmail_acepta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_prov_tel");
        Proveedor p = new Proveedor();
        p.setNombre("Distribuidora Sin Telefono");
        p.setCuit("30-70000001-6");
        p.setActivo(true);
        try {
            proveedorService.save(p, admin);
            fail("Sin teléfono debía rechazarse");
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("Teléfono es obligatorio"));
        }
        p.setTelefono("376 442-1890");
        assertNotNull("Sin email se guarda", proveedorService.save(p, admin).getId());
    }
}
