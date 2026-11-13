package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.CajaTurno;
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
 * Las operaciones que mueven plata (anulación, devolución, cierre de caja, ingresos y retiros)
 * guardan su auditoría en la MISMA transacción: o quedan la operación y su registro en Logs, o
 * ninguno (diagnóstico F3-01).
 * <p>
 * Para que la auditoría falle de verdad en la base, cada test le agrega a la tabla una
 * restricción CHECK que rechaza esa acción, y se verifica que la operación no se hizo.
 */
public class AuditoriaEnLaTransaccionTest {

    private static final int ROL_ADMIN = 1;

    private final CajaService cajaService = new CajaService();
    private final VentaService ventaService = new VentaService();

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    @Before
    @After
    public void limpiarBD() {
        sql("ALTER TABLE auditoria DROP CONSTRAINT IF EXISTS chk_test_auditoria_falla");
        for (String tabla : new String[] {"auditoria", "venta_pagos", "cc_movimientos", "venta_detalles",
                "movimientos_stock", "ventas", "caja_movimientos", "caja_turnos", "productos", "usuarios"}) {
            sql("DELETE FROM " + tabla);
        }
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

    private long contar(String consulta) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery(consulta).getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    /** A partir de acá, la base rechaza cualquier fila de auditoría con esa acción. */
    private void hacerFallarLaAuditoriaDe(String accion) {
        sql("ALTER TABLE auditoria ADD CONSTRAINT chk_test_auditoria_falla CHECK (accion <> '" + accion + "')");
    }

    private Usuario crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("admin_audit_tx");
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido("Auditoria");
            u.setRol(em.find(Rol.class, ROL_ADMIN));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    private Producto crearProducto() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre("Fernet Auditoria");
            p.setPrecioVenta(new BigDecimal("2000.00"));
            p.setStockActual(10);
            p.setControlaStock(true);
            p.setControlaVencimiento(false);
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    private Venta venderEfectivo(Usuario admin, Producto producto, int cantidad) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(producto, cantidad);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        return venta;
    }

    @Test
    public void anulacion_siLaAuditoriaFalla_laVentaNoSeAnula() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto();
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Venta venta = venderEfectivo(admin, producto, 2);
        BigDecimal esperadoAntes = cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo());
        hacerFallarLaAuditoriaDe("ANULAR_VENTA");

        try {
            ventaService.anularVenta(venta.getId(), admin, "Prueba");
            fail("Sin auditoría, la anulación no debía hacerse");
        } catch (java.sql.SQLException esperado) {
            // correcto
        }

        assertEquals(0, contar("SELECT COUNT(*) FROM ventas WHERE estado_venta = 'ANULADA'"));
        assertEquals(8, contar("SELECT stock_actual FROM productos WHERE id = " + producto.getId()));
        assertEquals(esperadoAntes, cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));
    }

    @Test
    public void devolucion_siLaAuditoriaFalla_noSeDevuelveNada() throws Exception {
        Usuario admin = crearAdmin();
        Producto producto = crearProducto();
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Venta venta = venderEfectivo(admin, producto, 3);
        BigDecimal esperadoAntes = cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo());
        hacerFallarLaAuditoriaDe("DEVOLUCION_ITEM");

        try {
            ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin);
            fail("Sin auditoría, la devolución no debía hacerse");
        } catch (RuntimeException esperado) {
            // correcto
        }

        assertEquals(7, contar("SELECT stock_actual FROM productos WHERE id = " + producto.getId()));
        assertEquals(0, contar("SELECT COALESCE(SUM(cantidad_devuelta), 0) FROM venta_detalles"));
        assertEquals(esperadoAntes, cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));
    }

    @Test
    public void cierre_siLaAuditoriaFalla_laCajaSigueAbierta() throws Exception {
        Usuario admin = crearAdmin();
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        hacerFallarLaAuditoriaDe("CERRAR_CAJA");

        try {
            cajaService.cerrarCaja(new BigDecimal("1000.00"), null, admin);
            fail("Sin auditoría, el cierre no debía hacerse");
        } catch (java.sql.SQLException esperado) {
            // correcto
        }

        assertNotNull("La caja sigue abierta", cajaService.getTurnoActivo());
        assertEquals(0, contar("SELECT COUNT(*) FROM caja_movimientos WHERE tipo_movimiento = 'CIERRE'"));
    }

    @Test
    public void retiro_siLaAuditoriaFalla_noSaleLaPlata_yConAuditoriaQuedanLosDos() throws Exception {
        Usuario admin = crearAdmin();
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        hacerFallarLaAuditoriaDe("RETIRO_CAJA");

        try {
            cajaService.registrarEgreso(new BigDecimal("300.00"), "Bolsas", admin);
            fail("Sin auditoría, el retiro no debía hacerse");
        } catch (java.sql.SQLException esperado) {
            // correcto
        }
        CajaTurno turno = cajaService.getTurnoActivo();
        assertEquals(0, new BigDecimal("1000.00").compareTo(cajaService.calcularEfectivoEsperado(turno)));

        // Con la base normal, el retiro y su registro quedan juntos.
        sql("ALTER TABLE auditoria DROP CONSTRAINT chk_test_auditoria_falla");
        cajaService.registrarEgreso(new BigDecimal("300.00"), "Bolsas", admin);
        assertEquals(0, new BigDecimal("700.00").compareTo(cajaService.calcularEfectivoEsperado(turno)));
        assertEquals(1, contar("SELECT COUNT(*) FROM auditoria WHERE accion = 'RETIRO_CAJA'"));
    }
}
