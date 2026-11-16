package com.kiosco.service;

import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Categoria;
import com.kiosco.model.Cliente;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import javax.persistence.EntityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Al editar un cliente, proveedor, categoría o usuario, Logs dice qué cambió, de cuánto a cuánto
 * (diagnóstico R2-15). Lo que no cambió no se repite, y la contraseña nunca aparece.
 */
public class AuditoriaEdicionesTest {

    private Usuario admin;

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    public void crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("adm_" + Long.toString(System.nanoTime(), 36));
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido("Auditoria");
            u.setRol(em.find(Rol.class, 1));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            admin = u;
        } finally {
            em.close();
        }
    }

    /**
     * Deja la base vacía al terminar: los clientes nacen con su cuenta corriente, que apunta al
     * usuario que la creó, y las demás clases de test borran usuarios en su limpieza.
     */
    @After
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (String t : new String[] {"auditoria", "venta_pagos", "cc_movimientos", "venta_detalles", "ventas",
                    "caja_movimientos", "caja_turnos", "compra_pagos", "compra_detalles", "compras",
                    "movimientos_stock", "cuentas_corrientes", "clientes", "productos", "proveedores", "usuarios"})
                em.createNativeQuery("DELETE FROM " + t).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private String ultimo(String accion) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return (String) em.createNativeQuery("SELECT valores_nuevos FROM auditoria WHERE accion = '" + accion
                + "' ORDER BY id DESC").setMaxResults(1).getSingleResult();
        } finally {
            em.close();
        }
    }

    /** Un DNI de 8 cifras distinto en cada corrida. */
    private static String dni() {
        return String.valueOf(30000000 + (System.nanoTime() / 1000) % 9000000);
    }

    @Test
    public void cliente_telefono() throws Exception {
        ClienteService cs = new ClienteService();
        Cliente c = new Cliente("Ana", "Logs");
        c.setDocumento(dni());
        c.setTelefono("376 400-1111");
        c.setActivo(true);
        c = cs.save(c, admin);
        c.setTelefono("376 400-2222");
        cs.save(c, admin);
        String d = ultimo("EDITAR_CLIENTE");
        assertTrue(d, d.contains("Teléfono: 376 400-1111 → 376 400-2222"));
        assertFalse(d, d.contains("Apellido:"));
    }

    @Test
    public void proveedor_emailVacioACargado() throws Exception {
        ProveedorService ps = new ProveedorService();
        Proveedor p = new Proveedor();
        p.setNombre("Distribuidora Logs " + Long.toString(System.nanoTime(), 36).replaceAll("[0-9]", "x"));
        p.setCuit("30-70000002-4");
        p.setTelefono("376 400-3333");
        p.setActivo(true);
        p = ps.save(p, admin);
        p.setEmail("ventas@logs.com");
        ps.save(p, admin);
        assertTrue(ultimo("EDITAR_PROVEEDOR"), ultimo("EDITAR_PROVEEDOR").contains("Email: (vacío) → ventas@logs.com"));
    }

    @Test
    public void categoria_nombre() throws Exception {
        CategoriaService cs = new CategoriaService();
        String base = "Logs " + Long.toString(System.nanoTime(), 36).replaceAll("[0-9]", "x");
        Categoria c = new Categoria();
        c.setNombre(base);
        c.setActiva(true);
        c = cs.save(c, admin);
        c.setNombre(base + " Nuevo");
        cs.save(c, admin);
        assertTrue(ultimo("EDITAR_CATEGORIA"), ultimo("EDITAR_CATEGORIA").contains("Nombre: " + base + " → " + base + " Nuevo"));
    }

    @Test
    public void usuario_apellido_sinContrasena() throws Exception {
        UsuarioService us = new UsuarioService();
        Usuario u = new Usuario();
        u.setUsername("logs_" + Long.toString(System.nanoTime(), 36).substring(0, 6));
        u.setNombre("Laura");
        u.setApellido("Antes");
        u.setActivo(true);
        u.setRol(admin.getRol());
        u = us.save(u, "Clave.Inicial26", admin);
        u.setApellido("Despues");
        us.save(u, null, admin);
        String d = ultimo("EDITAR_USUARIO");
        assertTrue(d, d.contains("Apellido: Antes → Despues"));
        assertFalse(d, d.toLowerCase().contains("clave") || d.toLowerCase().contains("contraseña"));
    }

    /** El cambio de límite de fiado dice el cliente y de cuánto a cuánto; cero es "Sin tope". */
    @Test
    public void limiteDeFiado_antesYAhora() throws Exception {
        Cliente c = new Cliente("Beto", "Limite");
        c.setDocumento(dni());
        c.setTelefono("376 400-4444");
        c.setActivo(true);
        c = new ClienteService().save(c, admin);
        CuentaCorrienteService ccs = new CuentaCorrienteService();
        Integer ccId = ccs.findByClienteId(c.getId()).getId();

        ccs.actualizarConfiguracion(ccId, new java.math.BigDecimal("50000"), admin);
        ccs.actualizarConfiguracion(ccId, new java.math.BigDecimal("70000"), admin);
        String d = ultimo("UPDATE_LIMITE_CC");
        assertTrue(d, d.contains("Cliente: Beto Limite") && d.contains("Límite: $50.000,00 → $70.000,00"));

        ccs.actualizarConfiguracion(ccId, java.math.BigDecimal.ZERO, admin);
        assertTrue(ultimo("UPDATE_LIMITE_CC"), ultimo("UPDATE_LIMITE_CC").contains("Límite: $70.000,00 → Sin tope"));
    }

    /** La salida del sistema queda en Logs, con cómo salió. */
    @Test
    public void cierreDeSesion_quedaEnLogs() {
        new UsuarioService().registrarCierreSesion(admin, "Cerró sesión");
        String d = ultimo("CIERRE_SESION");
        assertTrue(d, d.contains("Usuario: " + admin.getUsername()) && d.contains("Cerró sesión"));
    }
}
