package com.kiosco.service;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import java.math.BigDecimal;
import java.util.List;

import javax.persistence.EntityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Ajuste masivo de precios por porcentaje: cambia el precio de muchos productos de una vez, así
 * que se prueba la cuenta (con su redondeo), que la vista previa coincida con lo que se guarda,
 * que la auditoría guarde los precios anteriores (la única forma de deshacerlo) y que se rechace
 * un porcentaje que dejaría los precios en cero o sin el permiso.
 */
public class ProductoServiceAjustePreciosTest {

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
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Guarda un usuario con el rol indicado; si el rol es null, crea uno sin ningún permiso. */
    private Usuario crearUsuario(String username, Integer rolId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol;
            if (rolId != null) {
                rol = em.find(Rol.class, rolId);
            } else {
                rol = new Rol();
                rol.setNombre("SIN_PERMISOS_" + username);
                em.persist(rol);
            }
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(rol);
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private Producto crearProducto(String nombre, String precio, boolean activo) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre(nombre);
            p.setPrecioVenta(new BigDecimal(precio));
            p.setStockActual(10);
            p.setControlaStock(true);
            p.setControlaVencimiento(false);
            p.setActivo(activo);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    private BigDecimal precioDe(Producto p) throws Exception {
        return productoService.findById(p.getId()).getPrecioVenta();
    }

    /** Devuelve {valores_anteriores, valores_nuevos} de la única fila de auditoría con esa acción. */
    private Object[] auditoria(String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return (Object[]) em.createNativeQuery(
                "SELECT valores_anteriores, valores_nuevos FROM auditoria WHERE accion = '" + accion + "'")
                .getSingleResult();
        } finally {
            em.close();
        }
    }

    private long filasDeAuditoria(String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM auditoria WHERE accion = ?1")
                .setParameter(1, accion).getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    private long filasDeAuditoria() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM auditoria")
                .getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    @Test
    public void subeDiezPorCiento_redondeaAlCentavo_yGuardaLosPreciosAnteriores() throws Exception {
        Usuario admin = crearUsuario("admin_precios", ROL_ADMIN);
        Producto yerba = crearProducto("Yerba Ajuste", "100.05", true);
        Producto azucar = crearProducto("Azucar Ajuste", "1000.00", true);
        Producto inactivo = crearProducto("Discontinuado Ajuste", "500.00", false);

        // La vista previa muestra lo mismo que después se guarda.
        List<ProductoService.AjustePrecio> previa =
            productoService.previsualizarAjustePrecios(null, null, 10d);
        assertEquals(2, previa.size());

        int modificados = productoService.actualizarPreciosPorPorcentaje(null, null, 10d, admin);

        assertEquals(2, modificados);
        assertEquals(new BigDecimal("110.06"), precioDe(yerba));     // 100,05 + 10 % = 110,055 → 110,06
        assertEquals(new BigDecimal("1100.00"), precioDe(azucar));
        assertEquals("El inactivo no se toca", new BigDecimal("500.00"), precioDe(inactivo));
        for (ProductoService.AjustePrecio a : previa) {
            assertEquals(a.precioNuevo, precioDe(a.producto));
        }

        Object[] fila = auditoria("UPDATE_MASIVO");
        String anteriores = (String) fila[0];
        assertTrue(anteriores, anteriores.contains(yerba.getId() + ":100.05"));
        assertTrue(anteriores, anteriores.contains(azucar.getId() + ":1000.00"));
        assertFalse(anteriores, anteriores.contains(inactivo.getId() + ":"));
        assertTrue((String) fila[1], ((String) fila[1]).contains("sobre 2 producto(s)"));
    }

    @Test
    public void bajaDeMasDelTope_seRechaza_yNoCambiaNingunPrecio() throws Exception {
        Usuario admin = crearUsuario("admin_precios2", ROL_ADMIN);
        Producto yerba = crearProducto("Yerba Tope", "100.00", true);

        try {
            productoService.actualizarPreciosPorPorcentaje(null, null, -99.5d, admin);
            fail("Debía rechazar una baja mayor al 99 %");
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("99"));
        }
        assertEquals(new BigDecimal("100.00"), precioDe(yerba));
        assertEquals(0, filasDeAuditoria());
    }

    @Test
    public void sinElPermiso_seRechaza_yNoCambiaNingunPrecio() throws Exception {
        Usuario sinPermiso = crearUsuario("sin_permiso_precios", null);
        Producto yerba = crearProducto("Yerba Permiso", "100.00", true);

        try {
            productoService.actualizarPreciosPorPorcentaje(null, null, 10d, sinPermiso);
            fail("Debía exigir el permiso PRODUCTOS_PRECIOS");
        } catch (SinPermisoException esperado) {
            // correcto
        }
        assertEquals(new BigDecimal("100.00"), precioDe(yerba));
        // En Logs queda solo el intento rechazado, para que el dueño lo vea; ningún ajuste.
        assertEquals(1, filasDeAuditoria());
        assertEquals(1, filasDeAuditoria("ACCESO_DENEGADO"));
    }

    /**
     * Si la auditoría no se puede escribir, ningún precio cambia: sin los precios anteriores
     * el ajuste no se podría deshacer (diagnóstico F3-01). La falla se provoca en la base con
     * una restricción CHECK que rechaza esa acción.
     */
    @Test
    public void siLaAuditoriaFalla_ningunPrecioCambia() throws Exception {
        Usuario admin = crearUsuario("admin_precios_tx", ROL_ADMIN);
        Producto yerba = crearProducto("Yerba Tx", "100.00", true);
        Producto azucar = crearProducto("Azucar Tx", "200.00", true);
        sql("ALTER TABLE auditoria ADD CONSTRAINT chk_test_sin_update_masivo CHECK (accion <> 'UPDATE_MASIVO')");
        try {
            productoService.actualizarPreciosPorPorcentaje(null, null, 10d, admin);
            fail("Sin auditoría, el ajuste no debía aplicarse");
        } catch (java.sql.SQLException esperado) {
            // correcto
        } finally {
            sql("ALTER TABLE auditoria DROP CONSTRAINT chk_test_sin_update_masivo");
        }
        assertEquals(new BigDecimal("100.00"), precioDe(yerba));
        assertEquals(new BigDecimal("200.00"), precioDe(azucar));
    }

    private void sql(String sentencia) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery(sentencia).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }
}
