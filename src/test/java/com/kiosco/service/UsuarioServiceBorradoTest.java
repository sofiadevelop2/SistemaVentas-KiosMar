package com.kiosco.service;

import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code UsuarioService.delete}: un usuario con cualquier operación registrada no
 * se borra (se desactiva), aunque esa operación no haya dejado auditoría. Usa H2 en memoria.
 */
public class UsuarioServiceBorradoTest {

    private static final int ROL_ADMIN = 1;

    private final UsuarioService usuarioService = new UsuarioService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    public void antes() { limpiarBD(); }

    @After
    public void despues() { limpiarBD(); }

    private void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearUsuario(String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario usuario = new Usuario();
            usuario.setUsername(username);
            usuario.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            usuario.setNombre("Test");
            usuario.setApellido(username);
            usuario.setRol(em.find(Rol.class, ROL_ADMIN));
            usuario.setActivo(true);
            em.persist(usuario);
            em.getTransaction().commit();
            return usuario;
        } finally {
            em.close();
        }
    }

    /** Deja un movimiento de stock a nombre del usuario, sin pasar por la auditoría. */
    private void registrarMovimientoDeStock(Usuario usuario) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto producto = new Producto();
            producto.setNombre("Alfajor");
            producto.setPrecioVenta(new BigDecimal("500.00"));
            producto.setStockActual(10);
            producto.setControlaStock(true);
            producto.setControlaVencimiento(false);
            producto.setActivo(true);
            em.persist(producto);
            em.persist(new MovimientoStock(producto, TipoMovimientoStock.ENTRADA, 10, 0, 10,
                "Stock inicial", em.find(Usuario.class, usuario.getId()), null, null));
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    @Test
    public void conUnMovimientoDeStock_noSeBorraYDiceQueLoDesactive() throws Exception {
        Usuario admin = crearUsuario("admin_borra");
        Usuario cajero = crearUsuario("cajero_con_stock");
        registrarMovimientoDeStock(cajero);

        try {
            usuarioService.delete(cajero.getId(), admin);
            fail("No debería poder borrarse un usuario con operaciones registradas");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Desactivalo"));
        }
        assertNotNull("Sigue en la base", usuarioService.findById(cajero.getId()));
    }

    @Test
    public void sinNingunaOperacion_seBorra() throws Exception {
        Usuario admin = crearUsuario("admin_borra2");
        Usuario nuevo = crearUsuario("recien_creado");

        usuarioService.delete(nuevo.getId(), admin);

        assertNull(usuarioService.findById(nuevo.getId()));
    }

    @Test
    public void desactivarse_aSiMismo_rechazaPorElBotonYPorLaFicha() throws Exception {
        Usuario admin = crearUsuario("admin_se_desactiva");
        try {
            usuarioService.cambiarEstado(admin.getId(), false, admin);
            fail("Uno mismo no se puede desactivar: quedaría afuera del sistema");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("tu propio usuario"));
        }
        Usuario ficha = usuarioService.findById(admin.getId());
        ficha.setActivo(false);
        try {
            usuarioService.save(ficha, null, admin);
            fail("Por la ficha tampoco");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("tu propio usuario"));
        }
    }

    @Test
    public void desactivar_aQuienTieneLaCajaAbierta_rechaza() throws Exception {
        Usuario admin = crearUsuario("admin_desactiva_cajero");
        Usuario cajero = crearUsuario("cajero_con_caja");
        new CajaService().abrirCaja(cajero, new java.math.BigDecimal("1000.00"));
        try {
            usuarioService.cambiarEstado(cajero.getId(), false, admin);
            fail("Con la caja abierta no se desactiva");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("caja abierta"));
        }
    }

    /**
     * Un usuario nuevo queda obligado a cambiar la contraseña en su primer ingreso: la inicial
     * la eligió el administrador (decisión de Sofia).
     */
    @Test
    public void usuarioNuevo_debeCambiarLaContrasenaAlEntrar() throws Exception {
        Usuario admin = crearUsuario("admin_alta_nueva");
        Usuario nuevo = new Usuario();
        nuevo.setUsername("cajera_nueva");
        nuevo.setNombre("Laura");
        nuevo.setApellido("Benitez");
        nuevo.setActivo(true);
        nuevo.setRol(admin.getRol());
        Usuario guardado = usuarioService.save(nuevo, "Clave.Inicial26", admin);

        Usuario logueado = usuarioService.autenticar("cajera_nueva", "Clave.Inicial26");
        assertEquals(guardado.getId(), logueado.getId());
        assertTrue("Tiene que cambiarla al entrar", logueado.isDebeCambiarPassword());
    }
}
