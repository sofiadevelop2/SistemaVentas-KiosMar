package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;
import com.kiosco.infra.HibernateUtil;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code VentaService.devolverItem}: la devolución de uno o varios artículos
 * de una venta ya cobrada (el cliente se arrepiente de parte de la compra).
 *
 * <p>Qué debe pasar en una devolución, y se verifica acá:</p>
 * <ul>
 *   <li>Las unidades vuelven al stock y el renglón guarda cuántas se devolvieron
 *       ({@code cantidad_devuelta}); el total de la venta se recalcula con lo que queda.</li>
 *   <li>El dinero se reembolsa según cómo se pagó: si fue en efectivo, sale un egreso de
 *       la caja abierta; si fue fiado (cuenta corriente), baja la deuda del cliente.</li>
 *   <li>Se rechaza devolver más de lo disponible, cantidades cero o negativas, ítems de
 *       una venta anulada y reembolsos en efectivo sin caja abierta.</li>
 *   <li>Es todo o nada: si la devolución se rechaza, no cambia ni el stock ni la cantidad
 *       devuelta (la operación corre en una sola transacción y se deshace ante el error).</li>
 *   <li>Se exige el permiso {@code DEVOLVER_VENTAS} en el service.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}), con la misma matriz de roles y permisos que
 * {@code VentaServiceTest}. IDs de rol: 1 = ADMINISTRADOR, 2 = VENDEDOR, 3 = ENCARGADO. Los
 * tres tienen {@code DEVOLVER_VENTAS} (permiso 22 en {@code roles_permisos}, ver
 * {@code schema.sql}), por eso el caso "sin permiso" usa un rol creado en el test que no tiene
 * ninguna fila en {@code roles_permisos}. Cada test arma su propia venta real con
 * {@code procesarVentaCompleta} y la base se vacía antes de cada uno.</p>
 */
public class VentaServiceDevolucionTest {

    /** Id del rol ADMINISTRADOR en los datos iniciales. */
    private static final int ROL_ADMIN = 1;

    /** Servicio bajo prueba (también se usa para crear y anular las ventas de cada escenario). */
    private final VentaService ventaService = new VentaService();
    /** Para abrir y cerrar caja y consultar el efectivo esperado. */
    private final CajaService cajaService = new CajaService();

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /**
     * Deja la base vacía antes de cada test. El orden respeta las claves foráneas: primero
     * las tablas hijas (pagos, detalles, movimientos) y al final usuarios y roles. Los roles
     * 1 a 3 son los de fábrica y se conservan.
     */
    @Before
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM cuentas_corrientes").executeUpdate();
            em.createNativeQuery("DELETE FROM clientes").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    // ── Helpers ─────────────────────────

    /** Crea y guarda un usuario activo con el rol indicado (el hash de clave es de relleno). */
    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = em.find(Rol.class, rolId);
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

    /** Crea un usuario con un rol nuevo sin ninguna fila en roles_permisos: {@code tienePermiso()} siempre da false. */
    private Usuario crearUsuarioSinPermisos(String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = new Rol();
            rol.setNombre("SIN_PERMISOS_" + username);
            em.persist(rol);
            em.flush();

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

    /** Crea un producto activo que controla stock, con el precio y el stock inicial indicados. */
    private Producto crearProducto(String nombre, BigDecimal precio, int stock) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre(nombre);
            p.setPrecioVenta(precio);
            p.setStockActual(stock);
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

    /** Crea y guarda un cliente (apellido fijo), necesario para vender en cuenta corriente. */
    private Cliente crearCliente(String nombre) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Cliente c = new Cliente(nombre, "Apellido");
            em.persist(c);
            em.getTransaction().commit();
            return c;
        } finally {
            em.close();
        }
    }

    /**
     * Crea la cuenta corriente (fiado) activa del cliente, con el límite de crédito y la
     * deuda inicial indicados.
     */
    private CuentaCorriente crearCuentaCorriente(Cliente cliente, Usuario usuario,
                                                  BigDecimal limite, BigDecimal saldoInicial) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Cliente cGestionado = em.merge(cliente);
            Usuario uGestionado = em.merge(usuario);
            CuentaCorriente cc = new CuentaCorriente();
            cc.setCliente(cGestionado);
            cc.setUsuario(uGestionado);
            cc.setLimiteCredito(limite);
            cc.setSaldoDeuda(saldoInicial);
            cc.setActiva(true);
            em.persist(cc);
            em.getTransaction().commit();
            return cc;
        } finally {
            em.close();
        }
    }

    /** Lee el stock actual del producto desde la base (consulta nueva, sin datos en caché). */
    private Integer stockActualDe(Integer productoId) throws Exception {
        return new com.kiosco.dao.ProductoDAO().findById(productoId).getStockActual();
    }

    /**
     * Vuelve a leer la venta con sus renglones desde la base. {@code LEFT JOIN FETCH}
     * trae los detalles en la misma consulta, porque fuera de la sesión no se pueden
     * cargar después (carga perezosa, LAZY).
     */
    private Venta recargarVentaConDetalles(Integer ventaId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT DISTINCT v FROM Venta v LEFT JOIN FETCH v.detalles WHERE v.id = :id",
                Venta.class).setParameter("id", ventaId).getSingleResult();
        } finally {
            em.close();
        }
    }

    // ── devolverItem ─────────────────────────────────────────────────────────

    /**
     * Caso base: se venden 3 unidades de $2000 en efectivo y se devuelve 1. Debe subir el
     * stock en 1, el renglón debe quedar con 1 devuelta y 2 disponibles, el total de la
     * venta debe pasar de $6000 a $4000, y el efectivo esperado de la caja debe bajar
     * $2000 (el dinero se le devuelve al cliente desde el cajón).
     */
    @Test
    public void devolverItem_efectivo_revierteStockYDescuentaCaja() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev1");
        Producto producto = crearProducto("Fernet", new BigDecimal("2000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 3);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        assertEquals("Vendió 3 de 10: debe quedar 7", Integer.valueOf(7), stockActualDe(producto.getId()));

        VentaDetalle detalle = venta.getDetalles().get(0);
        CajaTurno turnoAntes = cajaService.getTurnoActivo();
        BigDecimal esperadoAntes = cajaService.calcularEfectivoEsperado(turnoAntes);
        assertEquals("5000 apertura + 6000 de la venta", new BigDecimal("11000.00"), esperadoAntes);

        // Devuelve 1 de las 3 unidades.
        ventaService.devolverItem(venta.getId(), detalle.getId(), 1, admin);

        assertEquals("Stock vuelve a subir en 1", Integer.valueOf(8), stockActualDe(producto.getId()));

        Venta ventaRecargada = recargarVentaConDetalles(venta.getId());
        VentaDetalle detalleRecargado = ventaRecargada.getDetalles().get(0);
        assertEquals(Integer.valueOf(1), detalleRecargado.getCantidadDevuelta());
        assertEquals(Integer.valueOf(2), detalleRecargado.getCantidadDisponible());
        // Total recalculado: quedan 2 unidades disponibles × $2000 = $4000.
        assertEquals(new BigDecimal("4000.00"), ventaRecargada.getTotalVenta());

        CajaTurno turnoDespues = cajaService.getTurnoActivo();
        BigDecimal esperadoDespues = cajaService.calcularEfectivoEsperado(turnoDespues);
        assertEquals("Se devolvió $2000 en efectivo: 11000 - 2000 = 9000",
            new BigDecimal("9000.00"), esperadoDespues);
    }

    /**
     * Venta con descuento general: 4 unidades de $1000 con $400 de descuento (10 %) se cobran
     * $3600. Al devolver 2 unidades se reembolsa lo que realmente se pagó por ellas ($1800),
     * no el precio de lista ($2000); si no, el cliente recibiría más de lo que pagó.
     */
    @Test
    public void devolverItem_conDescuento_reembolsaLoRealmentePagado() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev_desc");
        Producto producto = crearProducto("Gaseosa", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 4);
        venta.setDescuento(new BigDecimal("400.00"));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        CajaTurno turno = cajaService.getTurnoActivo();
        assertEquals("5000 apertura + 3600 cobrados", new BigDecimal("8600.00"),
            cajaService.calcularEfectivoEsperado(turno));

        VentaDetalle detalle = venta.getDetalles().get(0);
        ventaService.devolverItem(venta.getId(), detalle.getId(), 2, admin);

        assertEquals("Se reembolsa 2 x 1000 x 0,9 = 1800: 8600 - 1800 = 6800",
            new BigDecimal("6800.00"), cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));
        assertEquals("Quedan 2 unidades con el mismo descuento proporcional",
            new BigDecimal("1800.00"), recargarVentaConDetalles(venta.getId()).getTotalVenta());
    }

    /**
     * Venta fiada (cuenta corriente) de 2 unidades de $3000: la deuda del cliente es $6000.
     * Al devolver las 2 unidades el stock vuelve completo, la deuda baja a cero y el total de
     * la venta queda en cero. No se devuelve dinero en mano porque el cliente nunca pagó.
     */
    @Test
    public void devolverItem_fiado_bajaLaDeudaDelCliente() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev2");
        Producto producto = crearProducto("Yerba 1kg", new BigDecimal("3000.00"), 10);
        Cliente cliente = crearCliente("Ana");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        // Registrar una venta exige caja abierta aunque sea fiada (la validación previa
        // no distingue por forma de pago). En cambio, el reembolso de una devolución
        // por cuenta corriente no necesita turno abierto, porque no mueve dinero físico.
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        CuentaCorriente ccAntes = new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId());
        assertEquals(new BigDecimal("6000.00"), ccAntes.getSaldoDeuda());

        VentaDetalle detalle = venta.getDetalles().get(0);
        // Devuelve las 2 unidades (la devolución completa de este ítem).
        ventaService.devolverItem(venta.getId(), detalle.getId(), 2, admin);

        assertEquals("Stock de las 2 unidades vuelve", Integer.valueOf(10), stockActualDe(producto.getId()));

        CuentaCorriente ccDespues = new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId());
        assertEquals("Se reembolsaron los $6000 a la cuenta corriente",
            BigDecimal.ZERO.setScale(2), ccDespues.getSaldoDeuda().setScale(2));

        Venta ventaRecargada = recargarVentaConDetalles(venta.getId());
        assertEquals(BigDecimal.ZERO.setScale(2), ventaRecargada.getTotalVenta().setScale(2));
    }

    /**
     * Ver el ticket de una venta y consultar los movimientos de stock exigen permiso en el
     * service (VENTAS_HISTORIAL y PRODUCTOS_STOCK): no alcanza con ocultar el botón en el menú.
     */
    @Test
    public void ticketYMovimientosDeStock_sinPermiso_rechazan() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sin_perm_consultas");
        try {
            ventaService.generarTextoTicket(1, sinPermisos);
            fail("Debería exigir VENTAS_HISTORIAL");
        } catch (SinPermisoException ex) {
            assertEquals("VENTAS_HISTORIAL", ex.getPermiso());
        }
        try {
            new ProductoService().getMovimientosStock(sinPermisos,
                java.time.LocalDateTime.now().minusDays(1), java.time.LocalDateTime.now());
            fail("Debería exigir PRODUCTOS_STOCK");
        } catch (SinPermisoException ex) {
            assertEquals("PRODUCTOS_STOCK", ex.getPermiso());
        }
    }

    /**
     * Vencimiento del fiado: al fiar, la cuenta recibe fecha de vencimiento = hoy + plazo de
     * fiado (30 días por defecto); un segundo fiado NO la corre (manda la deuda más vieja); y al
     * quedar la cuenta saldada la fecha se borra.
     */
    @Test
    public void fiado_fijaElVencimientoYLoBorraAlSaldar() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_venc");
        Producto producto = crearProducto("Alfajor", new BigDecimal("1000.00"), 20);
        Cliente cliente = crearCliente("Beto");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));
        com.kiosco.dao.CuentaCorrienteDAO ccDao = new com.kiosco.dao.CuentaCorrienteDAO();

        Venta v1 = new Venta();
        v1.setCliente(cliente);
        v1.agregarDetalle(producto, 2);
        v1.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, v1.getTotalFinal()));
        ventaService.procesarVentaCompleta(v1, admin);
        assertEquals(java.time.LocalDate.now().plusDays(30),
            ccDao.findByClienteId(cliente.getId()).getFechaVencimiento());

        // Se simula que la deuda viene de hace unos días: el segundo fiado no debe correr la fecha.
        java.time.LocalDate original = java.time.LocalDate.now().plusDays(10);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createQuery("UPDATE CuentaCorriente cc SET cc.fechaVencimiento = :f WHERE cc.cliente.id = :c")
                .setParameter("f", original).setParameter("c", cliente.getId()).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        Venta v2 = new Venta();
        v2.setCliente(cliente);
        v2.agregarDetalle(producto, 1);
        v2.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, v2.getTotalFinal()));
        ventaService.procesarVentaCompleta(v2, admin);
        assertEquals("El segundo fiado no mueve la fecha", original,
            ccDao.findByClienteId(cliente.getId()).getFechaVencimiento());

        // Se devuelve todo: la cuenta queda en cero y la fecha se borra.
        ventaService.devolverItem(v1.getId(), v1.getDetalles().get(0).getId(), 2, admin);
        ventaService.devolverItem(v2.getId(), v2.getDetalles().get(0).getId(), 1, admin);
        CuentaCorriente saldada = ccDao.findByClienteId(cliente.getId());
        assertEquals(0, saldada.getSaldoDeuda().signum());
        assertNull("Sin deuda no hay vencimiento", saldada.getFechaVencimiento());
    }

    /** No se pueden devolver más unidades que las vendidas; el rechazo no cambia stock ni cantidad devuelta. */
    @Test
    public void devolverItem_masQueLoDisponible_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev3");
        Producto producto = crearProducto("Gaseosa", new BigDecimal("1500.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        VentaDetalle detalle = venta.getDetalles().get(0);
        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), 3, admin); // solo hay 2
            fail("Debería haber rechazado devolver más de lo disponible");
        } catch (IllegalStateException ex) {
            assertTrue(ex.getMessage().contains("disponible"));
        }

        // Todo-o-nada: no debe haber tocado stock ni cantidad_devuelta.
        assertEquals(Integer.valueOf(8), stockActualDe(producto.getId()));
        Venta ventaRecargada = recargarVentaConDetalles(venta.getId());
        assertEquals(Integer.valueOf(0), ventaRecargada.getDetalles().get(0).getCantidadDevuelta());
    }

    /** Sin {@code DEVOLVER_VENTAS} la devolución se rechaza con {@code SinPermisoException} y el stock no cambia. */
    @Test
    public void devolverItem_sinPermiso_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev4");
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos_dev");
        Producto producto = crearProducto("Chocolate", new BigDecimal("800.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        VentaDetalle detalle = venta.getDetalles().get(0);
        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), 1, sinPermisos);
            fail("Debería haber rechazado por falta de permiso");
        } catch (SinPermisoException ex) {
            // esperado
        }

        assertEquals("No se tocó el stock", Integer.valueOf(9), stockActualDe(producto.getId()));
    }

    /**
     * Un ítem de una venta anulada no se puede devolver: la anulación ya devolvió el stock
     * y el dinero, y devolver de nuevo lo duplicaría.
     */
    @Test
    public void devolverItem_ventaYaAnulada_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev5");
        Producto producto = crearProducto("Snack", new BigDecimal("600.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        VentaDetalle detalle = venta.getDetalles().get(0);
        ventaService.anularVenta(venta.getId(), admin, "Anulada para el test");

        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), 1, admin);
            fail("Debería haber rechazado devolver un ítem de una venta anulada");
        } catch (IllegalStateException ex) {
            assertTrue(ex.getMessage().toLowerCase().contains("anulada"));
        }
    }

    /** La cantidad a devolver debe ser positiva: cero y negativos se rechazan. */
    @Test
    public void devolverItem_cantidadInvalida_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev6");
        Producto producto = crearProducto("Caramelos", new BigDecimal("200.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        VentaDetalle detalle = venta.getDetalles().get(0);
        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), 0, admin);
            fail("Debería haber rechazado cantidad 0");
        } catch (IllegalArgumentException ex) {
            // esperado
        }
        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), -1, admin);
            fail("Debería haber rechazado cantidad negativa");
        } catch (IllegalArgumentException ex) {
            // esperado
        }
    }

    /**
     * Si la venta fue en efectivo pero la caja ya está cerrada, no hay de dónde sacar el
     * reembolso: se rechaza y no queda a medias (el stock y la cantidad devuelta no se
     * modifican). Se cierra la caja con $5900 contados (apertura 5000 + venta 900).
     */
    @Test
    public void devolverItem_efectivoSinCajaAbierta_rechazaYNoTocaNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev7");
        Producto producto = crearProducto("Pilas", new BigDecimal("900.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        // Se cierra la caja: el reembolso en efectivo exige turno abierto.
        cajaService.cerrarCaja(new BigDecimal("5900.00"), "cierre para el test", admin);

        VentaDetalle detalle = venta.getDetalles().get(0);
        try {
            ventaService.devolverItem(venta.getId(), detalle.getId(), 1, admin);
            fail("Debería haber rechazado la devolución en efectivo sin caja abierta");
        } catch (IllegalStateException ex) {
            assertTrue(ex.getMessage().contains("caja abierta"));
        }

        // Todo-o-nada: no debe haber tocado stock ni cantidad_devuelta.
        assertEquals(Integer.valueOf(9), stockActualDe(producto.getId()));
        Venta ventaRecargada = recargarVentaConDetalles(venta.getId());
        assertEquals(Integer.valueOf(0), ventaRecargada.getDetalles().get(0).getCantidadDevuelta());
    }

    /**
     * Si el cliente aprovechó la venta para pagar deuda vieja, esa parte sigue formando el total
     * de la venta aunque se devuelva un ítem: solo baja lo devuelto.
     */
    @Test
    public void devolverItem_conDeudaPrevia_noPierdeLaDeudaCobrada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dprev");
        Producto producto = crearProducto("Gaseosa", new BigDecimal("1000.00"), 20);
        Cliente cliente = crearCliente("Carla");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), new BigDecimal("500.00"));
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta v = new Venta();
        v.setCliente(cliente);
        v.agregarDetalle(producto, 2);
        v.setDeudaPreviaAgregada(new BigDecimal("500.00"));
        v.agregarPago(new Pago(FormaPago.EFECTIVO, v.getTotalFinal())); // 2000 + 500
        ventaService.procesarVentaCompleta(v, admin);

        ventaService.devolverItem(v.getId(), v.getDetalles().get(0).getId(), 1, admin);

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            BigDecimal total = em.find(Venta.class, v.getId()).getTotalVenta();
            assertEquals("1 unidad (1000) + deuda previa cobrada (500)", 0,
                new BigDecimal("1500.00").compareTo(total));
        } finally {
            em.close();
        }
    }

    /** Saldo de deuda actual del cliente, leído de la base. */
    private BigDecimal deudaDe(Cliente cliente) throws Exception {
        return new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId()).getSaldoDeuda();
    }

    /**
     * Pago mixto: $900 en efectivo y $100 fiado. Al devolver el ítem, primero baja la deuda
     * (hasta los $100 fiados) y el resto ($900) sale de la caja. Antes iba todo a la cuenta
     * corriente y la deuda quedaba en -$900, sin devolver el efectivo.
     */
    @Test
    public void devolverItem_pagoMixto_reembolsaFiadoPrimeroYElRestoEnEfectivo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_mixto1");
        Producto producto = crearProducto("Queso", new BigDecimal("1000.00"), 10);
        Cliente cliente = crearCliente("Leo");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("900.00")));
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, new BigDecimal("100.00")));
        ventaService.procesarVentaCompleta(venta, admin);

        ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin);

        assertEquals("Los $100 fiados se descuentan de la deuda", 0,
            BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("Los $900 en efectivo salen de la caja", 0,
            BigDecimal.ZERO.compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /**
     * Pago mixto devuelto en dos veces: lo fiado se reembolsa una sola vez. La primera
     * devolución ($1000) cubre los $500 fiados y $500 en efectivo; la segunda va entera a caja.
     */
    @Test
    public void devolverItem_pagoMixto_dosDevoluciones_noReembolsaFiadoDosVeces() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_mixto2");
        Producto producto = crearProducto("Salame", new BigDecimal("1000.00"), 10);
        Cliente cliente = crearCliente("Mara");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("1500.00")));
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, new BigDecimal("500.00")));
        ventaService.procesarVentaCompleta(venta, admin);
        Integer detalleId = venta.getDetalles().get(0).getId();

        ventaService.devolverItem(venta.getId(), detalleId, 1, admin);
        assertEquals(0, BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("1500 cobrados - 500 devueltos", 0, new BigDecimal("1000.00")
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));

        ventaService.devolverItem(venta.getId(), detalleId, 1, admin);
        assertEquals("La deuda no queda negativa", 0, BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("Todo el efectivo devuelto", 0, BigDecimal.ZERO
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /**
     * Si el cliente ya pagó la deuda de una venta mixta, devolver el ítem no puede dejarle la
     * deuda en negativo: lo que no se puede descontar de la deuda se devuelve en efectivo.
     */
    @Test
    public void devolverItem_fiadoYaPagado_reembolsaEnEfectivo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_mixto3");
        Producto producto = crearProducto("Vino", new BigDecimal("1000.00"), 10);
        Cliente cliente = crearCliente("Teo");
        CuentaCorriente cc = crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("600.00")));
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, new BigDecimal("400.00")));
        ventaService.procesarVentaCompleta(venta, admin);
        // El cliente salda los $400 en efectivo: la caja queda en 1000.
        new CuentaCorrienteService().registrarPagoDeuda(cc.getId(), new BigDecimal("400.00"), FormaPago.EFECTIVO, admin);

        ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin);

        assertEquals("La deuda sigue en cero", 0, BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("Se devuelven los $1000 en efectivo", 0, BigDecimal.ZERO
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /**
     * Venta toda fiada que el cliente ya pagó en efectivo: al devolver, no hay deuda que bajar,
     * así que el reembolso sale de la caja (antes la deuda quedaba negativa).
     */
    @Test
    public void devolverItem_fiadoSaldado_reembolsaEnEfectivo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_mixto4");
        Producto producto = crearProducto("Aceite", new BigDecimal("800.00"), 10);
        Cliente cliente = crearCliente("Sol");
        CuentaCorriente cc = crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        new CuentaCorrienteService().registrarPagoDeuda(cc.getId(), new BigDecimal("800.00"), FormaPago.EFECTIVO, admin);

        ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin);

        assertEquals("La deuda sigue en cero", 0, BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("Los $800 que pagó se devuelven por caja", 0, BigDecimal.ZERO
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /**
     * Anular una venta fiada que el cliente ya pagó en parte (ensayo de la demo): la deuda baja
     * hasta cero y lo que ya había pagado se le devuelve en efectivo. Antes esos $1000 se perdían.
     */
    @Test
    public void anularVenta_fiadoPagadoEnParte_devuelveLoPagadoEnEfectivo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_anula_fiado");
        Producto producto = crearProducto("Fernet", new BigDecimal("1700.00"), 10);
        Cliente cliente = crearCliente("Ana");
        CuentaCorriente cc = crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        // Paga $1000 de los $1700: debe $700 y la caja tiene $1000.
        new CuentaCorrienteService().registrarPagoDeuda(cc.getId(), new BigDecimal("1000.00"), FormaPago.EFECTIVO, admin);

        String resumen = ventaService.anularVenta(venta.getId(), admin, "Anulada para el test");

        assertEquals("La deuda queda en cero", 0, BigDecimal.ZERO.compareTo(deudaDe(cliente)));
        assertEquals("Los $1000 que pagó salen de la caja", 0, BigDecimal.ZERO
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertTrue("El resumen lo dice: " + resumen, resumen.startsWith("Venta anulada.")
            && resumen.contains("700") && resumen.contains("1.000"));
        assertEquals("El stock vuelve", Integer.valueOf(10), stockActualDe(producto.getId()));
    }

    /** Un renglón solo se puede devolver desde su propia venta (si no, se reembolsaría la plata de otra). */
    @Test
    public void devolverItem_renglonDeOtraVenta_rechazaSinTocarNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_otra");
        Producto caro = crearProducto("Caro", new BigDecimal("5000.00"), 10);
        Producto barato = crearProducto("Barato", new BigDecimal("10.00"), 10);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        Venta v1 = new Venta();
        v1.agregarDetalle(caro, 1);
        v1.agregarPago(new Pago(FormaPago.EFECTIVO, v1.getTotalFinal()));
        ventaService.procesarVentaCompleta(v1, admin);
        Venta v2 = new Venta();
        v2.agregarDetalle(barato, 1);
        v2.agregarPago(new Pago(FormaPago.EFECTIVO, v2.getTotalFinal()));
        ventaService.procesarVentaCompleta(v2, admin);

        try {
            ventaService.devolverItem(v2.getId(), v1.getDetalles().get(0).getId(), 1, admin);
            fail("El renglón es de otra venta");
        } catch (IllegalArgumentException e) {
            // esperado
        }
        assertEquals("No salió plata de la caja", 0, new BigDecimal("5010.00")
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertEquals(Integer.valueOf(9), stockActualDe(caro.getId()));
    }

    /**
     * Si se retiró el efectivo de la caja, una devolución en efectivo no puede dejarla en
     * negativo: se rechaza todo (ni stock ni total cambian).
     */
    @Test
    public void devolverItem_efectivoMayorALaCaja_rechazaSinTocarNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev_caja");
        Producto producto = crearProducto("Whisky", new BigDecimal("5000.00"), 10);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        cajaService.registrarEgreso(new BigDecimal("4500.00"), "retiro a banco", admin); // quedan 500

        try {
            ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin);
            fail("En la caja hay $500 y hay que devolver $5000");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("disponible"));
        }
        assertEquals(Integer.valueOf(9), stockActualDe(producto.getId()));
    }

    /**
     * Venta mixta: 2 unidades de $500 = $1000, pagadas $200 en efectivo y $800 por
     * transferencia. La reversa espeja lo cobrado: de la caja salen como máximo los $200 que
     * entraron en efectivo (sumando todas las devoluciones de la venta), y el resto se indica
     * para devolver por transferencia. Antes salía todo de la caja.
     */
    @Test
    public void devolverVentaMixta_efectivoSoloHastaLoCobradoEnEfectivo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_mixta");
        Producto producto = crearProducto("Galletitas", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("200.00")));
        venta.agregarPago(new Pago(FormaPago.TRANSFERENCIA, new BigDecimal("800.00")));
        ventaService.procesarVentaCompleta(venta, admin);
        Integer detalleId = recargarVentaConDetalles(venta.getId()).getDetalles().get(0).getId();
        // 5000 de apertura + 200 en efectivo
        assertEquals(0, new BigDecimal("5200.00").compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));

        String primera = ventaService.devolverItem(venta.getId(), detalleId, 1, admin); // $500
        assertEquals("Salen solo los 200 de efectivo", 0,
            new BigDecimal("5000.00").compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertTrue(primera, primera.contains("200") && primera.contains("300") && primera.contains("transferencia"));

        String segunda = ventaService.devolverItem(venta.getId(), detalleId, 1, admin); // otros $500
        assertEquals("El efectivo ya se devolvió entero: la caja no se toca", 0,
            new BigDecimal("5000.00").compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertTrue(segunda, segunda.contains("500") && segunda.contains("transferencia"));
        assertFalse(segunda, segunda.contains("efectivo de la caja"));
    }

    /** La lectura de pagos por lote agrupa por venta y respeta el orden de carga (la usa el historial de ventas). */
    @Test
    public void pagosPorLote_agrupaPorVenta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_lote");
        Producto producto = crearProducto("Chicle", new BigDecimal("1000.00"), 20);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta v1 = new Venta();
        v1.agregarDetalle(producto, 2); // 2000
        v1.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("1500.00")));
        v1.agregarPago(new Pago(FormaPago.TRANSFERENCIA, new BigDecimal("500.00")));
        ventaService.procesarVentaCompleta(v1, admin);
        Venta v2 = new Venta();
        v2.agregarDetalle(producto, 1);
        v2.agregarPago(new Pago(FormaPago.EFECTIVO, v2.getTotalFinal()));
        ventaService.procesarVentaCompleta(v2, admin);

        java.util.Map<Integer, java.util.List<com.kiosco.model.VentaPago>> mapa =
            new com.kiosco.dao.VentaPagoDAO().findByVentaIds(java.util.Arrays.asList(v1.getId(), v2.getId()));
        assertEquals(2, mapa.get(v1.getId()).size());
        assertEquals(1, mapa.get(v2.getId()).size());
        assertTrue(new com.kiosco.dao.VentaPagoDAO().findByVentaIds(new java.util.ArrayList<Integer>()).isEmpty());
    }

    // ── Reglas por rol (diagnóstico R2-04 y R2-05) ───────────────────────────

    /** Vende 1 unidad en efectivo y devuelve la venta. */
    private Venta venderUnoEfectivo(Usuario quien, Producto producto) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, quien);
        return venta;
    }

    /**
     * El Vendedor devuelve solo ventas del turno abierto; una de un turno ya cerrado la devuelve
     * quien puede anular (Encargado). Decisión de Sofia, R2-04.
     */
    @Test
    public void vendedor_noDevuelveVentasDeUnTurnoCerrado_elEncargadoSi() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dev_rol");
        Usuario vendedor = crearUsuario(2, "vend_dev_rol");
        Usuario encargado = crearUsuario(3, "enc_dev_rol");
        Producto producto = crearProducto("Alfajor Rol", new BigDecimal("900.00"), 10);

        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));
        Venta deAyer = venderUnoEfectivo(admin, producto);
        cajaService.cerrarCaja(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()), null, admin);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));
        Venta deHoy = venderUnoEfectivo(admin, producto);

        try {
            ventaService.devolverItem(deAyer.getId(), deAyer.getDetalles().get(0).getId(), 1, vendedor);
            fail("El vendedor no debía poder devolver una venta de un turno cerrado");
        } catch (SinPermisoException esperado) {
            assertTrue(esperado.getMessage(), esperado.getMessage().contains("turno de caja abierto"));
        }
        ventaService.devolverItem(deHoy.getId(), deHoy.getDetalles().get(0).getId(), 1, vendedor);
        ventaService.devolverItem(deAyer.getId(), deAyer.getDetalles().get(0).getId(), 1, encargado);
        assertEquals("Volvieron las dos unidades", Integer.valueOf(10), stockActualDe(producto.getId()));
    }

    /**
     * El Vendedor cobra deuda de fiado desde la pantalla de Fiado (igual que desde el punto de
     * venta), pero no cambia el límite de crédito. Decisión de Sofia, R2-05.
     */
    @Test
    public void vendedor_cobraFiado_peroNoCambiaElLimite() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cc_rol");
        Usuario vendedor = crearUsuario(2, "vend_cc_rol");
        Producto producto = crearProducto("Yerba Rol", new BigDecimal("3000.00"), 10);
        Cliente cliente = crearCliente("Rolando");
        crearCuentaCorriente(cliente, admin, new BigDecimal("50000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));
        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);

        CuentaCorriente cc = new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId());
        CuentaCorrienteService ccService = new CuentaCorrienteService();
        ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("1000.00"), FormaPago.EFECTIVO, vendedor);
        assertEquals(0, new BigDecimal("2000.00").compareTo(
            new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId()).getSaldoDeuda()));
        try {
            ccService.actualizarConfiguracion(cc.getId(), new BigDecimal("99000.00"), vendedor);
            fail("El vendedor no debía poder cambiar el límite de crédito");
        } catch (SinPermisoException esperado) {
            // correcto
        }
    }
}
