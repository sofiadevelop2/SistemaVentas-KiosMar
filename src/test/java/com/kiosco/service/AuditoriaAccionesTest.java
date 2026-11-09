package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Las acciones que antes no quedaban en Auditoría / Logs: desactivar un usuario, ingresos y
 * retiros de caja, cambios de configuración, pagos a proveedor y la anulación de una venta
 * (que antes figuraba como un "UPDATE" genérico).
 */
public class AuditoriaAccionesTest {

    private static final int ROL_ADMIN = 1;

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** Base vacía antes de cada test; los DELETE van de tablas hijas a padres. */
    @Before
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (String t : new String[]{"auditoria", "venta_pagos", "cc_movimientos", "venta_detalles",
                    "ventas", "caja_movimientos", "caja_turnos", "compra_pagos", "compra_detalles",
                    "compras", "movimientos_stock", "cuentas_corrientes", "clientes", "productos",
                    "proveedores", "usuarios"}) {
                em.createNativeQuery("DELETE FROM " + t).executeUpdate();
            }
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearAdmin(String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(em.find(Rol.class, ROL_ADMIN));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private <T> T persistir(T entidad) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.persist(entidad);
            em.getTransaction().commit();
            return entidad;
        } finally {
            em.close();
        }
    }

    private Producto crearProducto(int stock) {
        Producto p = new Producto();
        p.setNombre("Producto auditado");
        p.setPrecioVenta(new BigDecimal("500.00"));
        p.setStockActual(stock);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setActivo(true);
        return persistir(p);
    }

    /** Acciones registradas en la auditoría, en el orden en que se hicieron. */
    @SuppressWarnings("unchecked")
    private List<String> acciones() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createNativeQuery("SELECT accion FROM auditoria ORDER BY id").getResultList();
        } finally {
            em.close();
        }
    }

    @Test
    public void desactivarYActivarUsuario_quedaEnLaAuditoria() throws Exception {
        Usuario admin = crearAdmin("admin_aud1");
        Usuario otro = crearAdmin("vendedor_aud1");
        UsuarioService usuarioService = new UsuarioService();

        usuarioService.cambiarEstado(otro.getId(), false, admin);
        usuarioService.cambiarEstado(otro.getId(), true, admin);

        List<String> a = acciones();
        assertTrue(a.toString(), a.contains("DESACTIVAR_USUARIO"));
        assertTrue(a.toString(), a.contains("ACTIVAR_USUARIO"));
    }

    @Test
    public void ingresoYRetiroDeCaja_quedanEnLaAuditoria() throws Exception {
        Usuario admin = crearAdmin("admin_aud2");
        CajaService caja = new CajaService();
        caja.abrirCaja(admin, new BigDecimal("1000.00"));

        caja.registrarIngreso(new BigDecimal("200.00"), "Cambio", admin);
        caja.registrarEgreso(new BigDecimal("300.00"), "Pago de luz", admin);

        List<String> a = acciones();
        assertTrue(a.toString(), a.contains("INGRESO_CAJA"));
        assertTrue(a.toString(), a.contains("RETIRO_CAJA"));
    }

    /** Guardar Configuración escribe todas las opciones: solo se audita la que cambió. */
    @Test
    public void cambioDeConfiguracion_soloSeAuditaSiCambia() throws Exception {
        Usuario admin = crearAdmin("admin_aud3");
        ConfiguracionService cfg = new ConfiguracionService();

        try {
            cfg.set(ConfiguracionService.DIAS_PLAZO_FIADO, "15", "Plazo", admin);
            cfg.set(ConfiguracionService.DIAS_PLAZO_FIADO, "15", "Plazo", admin); // mismo valor

            long cambios = acciones().stream().filter("CAMBIO_CONFIGURACION"::equals).count();
            assertEquals("Una sola fila: el segundo guardado no cambió nada", 1, cambios);
        } finally {
            // La base H2 la comparten todos los tests: sin borrar la fila, los tests de fiado que
            // corran después leerían plazo 15 en vez del de por defecto (30).
            EntityManager em = HibernateUtil.getEntityManager();
            try {
                em.getTransaction().begin();
                em.createNativeQuery("DELETE FROM configuracion WHERE clave = :c")
                    .setParameter("c", ConfiguracionService.DIAS_PLAZO_FIADO).executeUpdate();
                em.getTransaction().commit();
            } finally {
                em.close();
            }
        }
    }

    @Test
    public void pagoAProveedorYSuAnulacion_quedanEnLaAuditoria() throws Exception {
        Usuario admin = crearAdmin("admin_aud4");
        Proveedor prov = new Proveedor();
        prov.setNombre("Proveedor auditado");
        prov.setActivo(true);
        persistir(prov);
        Producto prod = crearProducto(5);

        Compra compra = new Compra();
        compra.setProveedor(prov);
        compra.setNumeroFactura("AUD-1");
        compra.setFechaVencimiento(java.time.LocalDate.now().plusDays(30));
        CompraDetalle d = new CompraDetalle();
        d.setProducto(prod);
        d.setCantidad(1);
        d.setPrecioUnitario(new BigDecimal("1000.00"));
        compra.getDetalles().add(d);
        new CompraService().registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        CuentaPagarService cuentas = new CuentaPagarService();
        cuentas.registrarPago(compra.getId(), new BigDecimal("400.00"), FormaPago.TRANSFERENCIA, "", admin);
        Integer pagoId = ((Number) HibernateUtil.getEntityManager()
            .createNativeQuery("SELECT MAX(id) FROM compra_pagos").getSingleResult()).intValue();
        cuentas.anularPago(pagoId, admin);

        List<String> a = acciones();
        assertTrue(a.toString(), a.contains("PAGO_PROVEEDOR"));
        assertTrue(a.toString(), a.contains("ANULAR_PAGO_PROVEEDOR"));
    }

    @Test
    public void anularVenta_quedaComoAnularVenta() throws Exception {
        Usuario admin = crearAdmin("admin_aud5");
        Producto prod = crearProducto(5);
        new CajaService().abrirCaja(admin, new BigDecimal("1000.00"));
        VentaService ventas = new VentaService();

        Venta venta = new Venta();
        venta.agregarDetalle(prod, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventas.procesarVentaCompleta(venta, admin);
        ventas.anularVenta(venta.getId(), admin, "Prueba");

        List<String> a = acciones();
        assertTrue(a.toString(), a.contains("ANULAR_VENTA"));
        assertFalse("Ya no se guarda como un UPDATE genérico", a.contains("UPDATE"));
    }
}
