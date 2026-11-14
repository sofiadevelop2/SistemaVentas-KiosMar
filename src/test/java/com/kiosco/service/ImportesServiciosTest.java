package com.kiosco.service;

import static org.junit.Assert.*;

import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.PasswordUtils;

import java.math.BigDecimal;
import javax.persistence.EntityManager;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Pruebas de la validación de importes (dinero) en tres servicios:
 * {@code CuentaCorrienteService} (cobros de deuda y límite de crédito del cliente),
 * {@code CuentaPagarService} (pagos a proveedores) y {@code ProductoService} (precio de
 * venta y costo).
 *
 * <p>Reglas que se comprueban en cada importe:</p>
 * <ul>
 *   <li>Hasta 2 decimales: el dinero se maneja en centavos y un tercer decimal sería
 *       una fracción de centavo imposible de cobrar.</li>
 *   <li>No supera el máximo que entra en la columna de la base; si no, el guardado
 *       fallaría con un error técnico en lugar de un mensaje claro.</li>
 *   <li>Los montos de pago deben ser mayores a cero; el límite de crédito y el costo
 *       no pueden ser negativos.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}). Los tests usan el id 999, que no existe: la
 * validación del importe ocurre antes de buscar la cuenta o la compra, así que un mensaje
 * de importe (y no de "no encontrada") demuestra que se rechazó antes de tocar la base.
 * La limpieza se hace antes y después de cada test porque la base H2 se comparte con
 * las demás clases de test.</p>
 */
public class ImportesServiciosTest {

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass public static void h2() { System.setProperty("kiosco.env", "test"); }
    /** Parte de una base vacía. */
    @Before public void antes() { limpiar(); }
    /** Deja la base vacía para no afectar a otras clases de test. */
    @After public void despues() { limpiar(); }

    /**
     * Vacía todas las tablas que pueden tener datos de los tests, de las hijas a las
     * padres (por las claves foráneas). Se conservan los roles 1 a 3, que son los de fábrica.
     */
    private void limpiar() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (String t : new String[]{"auditoria", "venta_pagos", "cc_movimientos", "venta_detalles", "ventas",
                    "caja_movimientos", "caja_turnos", "compra_pagos", "compra_detalles", "compras",
                    "movimientos_stock", "cuentas_corrientes", "clientes", "productos", "proveedores", "usuarios"})
                em.createNativeQuery("DELETE FROM " + t).executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Crea un usuario ADMINISTRADOR (rol 1) con clave real hasheada, para pasar los controles de permiso. */
    private Usuario admin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("admin_imp");
            u.setPasswordHash(PasswordUtils.hashear("clave-admin-imp1"));
            u.setNombre("Test");
            u.setApellido("Admin");
            u.setRol(em.find(Rol.class, 1));
            u.setActivo(true);
            u.setDebeCambiarPassword(false);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /**
     * Ejecuta la acción y exige que lance {@code IllegalArgumentException} cuyo mensaje
     * contenga el fragmento indicado. Cualquier otro resultado hace fallar el test.
     */
    private static void rechaza(Runnable accion, String fragmento) {
        try {
            accion.run();
            fail("Debía rechazar (" + fragmento + ")");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(fragmento));
        }
    }

    /** Acción que puede lanzar excepciones verificadas (los services declaran {@code throws Exception}). */
    @FunctionalInterface private interface ConExcepcion { void run() throws Exception; }

    /**
     * Adapta una acción con excepciones verificadas a un {@code Runnable}. Las excepciones
     * de tipo {@code RuntimeException} (como {@code IllegalArgumentException}) pasan sin
     * cambios para que {@code rechaza} las vea; las demás se envuelven.
     */
    private static Runnable envolver(ConExcepcion c) {
        return () -> {
            try { c.run(); }
            catch (RuntimeException e) { throw e; }
            catch (Exception e) { throw new RuntimeException(e); }
        };
    }

    /**
     * Cuenta corriente (fiado): el cobro de deuda exige monto positivo, con 2 decimales y
     * dentro del máximo; el límite de crédito (tope de deuda del cliente) no puede ser
     * negativo ni tener más de 2 decimales ni superar el máximo.
     */
    @Test
    public void cuentaCorriente_pagoYLimiteConImportesInvalidos() {
        Usuario a = admin();
        CuentaCorrienteService cc = new CuentaCorrienteService();
        rechaza(envolver(() -> cc.registrarPagoDeuda(999, new BigDecimal("10.005"), "EFECTIVO", a)), "2 decimales");
        rechaza(envolver(() -> cc.registrarPagoDeuda(999, new BigDecimal("1E+15"), "EFECTIVO", a)), "máximo");
        rechaza(envolver(() -> cc.registrarPagoDeuda(999, new BigDecimal("-5"), "EFECTIVO", a)), "mayor a cero");
        rechaza(envolver(() -> cc.actualizarConfiguracion(999, new BigDecimal("1E+15"), a)), "máximo");
        rechaza(envolver(() -> cc.actualizarConfiguracion(999, new BigDecimal("100.999"), a)), "2 decimales");
        rechaza(envolver(() -> cc.actualizarConfiguracion(999, new BigDecimal("-1"), a)), "negativo");
    }

    /** Pago a proveedor: monto con 3 decimales, gigante, cero o nulo se rechaza antes de consultar la compra. */
    @Test
    public void pagoAProveedor_importesInvalidos_seRechazanAntesDeTocarLaBase() {
        Usuario a = admin();
        CuentaPagarService cp = new CuentaPagarService();
        rechaza(envolver(() -> cp.registrarPago(999, new BigDecimal("10.005"), "EFECTIVO", null, a)), "2 decimales");
        rechaza(envolver(() -> cp.registrarPago(999, new BigDecimal("1E+15"), "EFECTIVO", null, a)), "máximo");
        rechaza(envolver(() -> cp.registrarPago(999, BigDecimal.ZERO, "EFECTIVO", null, a)), "mayor a cero");
        rechaza(envolver(() -> cp.registrarPago(999, null, "EFECTIVO", null, a)), "mayor a cero");
    }

    /**
     * Producto: el precio de venta y el costo de compra se validan al guardar (2 decimales,
     * máximo, y costo no negativo). Se reutiliza el mismo producto cambiando un precio por vez
     * para ver que cada uno se controla por separado.
     */
    @Test
    public void producto_preciosInvalidos_seRechazan() {
        Usuario a = admin();
        ProductoService ps = new ProductoService();
        Producto p = new Producto();
        p.setNombre("Producto precios");
        p.setCategoria(DatosDePrueba.categoria());
        p.setStockActual(1);
        p.setActivo(true);

        p.setPrecioVenta(new BigDecimal("10.999"));
        rechaza(envolver(() -> ps.save(p, a)), "2 decimales");
        p.setPrecioVenta(new BigDecimal("100000000.00"));
        rechaza(envolver(() -> ps.save(p, a)), "máximo");
        p.setPrecioVenta(new BigDecimal("10.00"));
        p.setPrecioCompra(new BigDecimal("-1.00"));
        rechaza(envolver(() -> ps.save(p, a)), "costo es obligatorio y debe ser mayor a cero");
        p.setPrecioCompra(new BigDecimal("1.234"));
        rechaza(envolver(() -> ps.save(p, a)), "2 decimales");
    }
}
