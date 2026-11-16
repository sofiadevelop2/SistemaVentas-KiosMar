package com.kiosco.service;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Cliente;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.infra.HibernateUtil;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code VentaService}: el corazón del punto de venta (POS, "point of sale",
 * la caja registradora del kiosco). Cubren registrar una venta con
 * {@code procesarVentaCompleta}, anularla con {@code anularVenta} y las consultas de historial.
 *
 * <p>Reglas de negocio que se verifican:</p>
 * <ul>
 *   <li>Permisos que el service exige: {@code VENTAS_NUEVA}, {@code VENTAS_ANULAR} y
 *       {@code VENTAS_HISTORIAL}.</li>
 *   <li>Hace falta una caja abierta para vender.</li>
 *   <li>Stock: un vendedor no puede vender más de lo que hay; un administrador sí (puede
 *       forzar y el stock queda negativo, con una advertencia). El rol se compara por
 *       nombre exacto, sin confundir a un rol "ADMINISTRATIVO" con administrador.</li>
 *   <li>Fiado (cuenta corriente): el cliente necesita una cuenta habilitada, no puede
 *       superar su límite de crédito y la venta suma a su deuda.</li>
 *   <li>Pagos: cubren exactamente el total, cada uno es mayor a cero y tiene hasta 2 decimales.</li>
 *   <li>Cantidades mayores a cero y descuento no negativo, no mayor al subtotal y dentro del
 *       tope porcentual de la configuración (el administrador no tiene tope).</li>
 *   <li>Anular: devuelve el stock y reembolsa el efectivo con un egreso de caja; no se
 *       anula dos veces ni una venta de un turno de caja ya cerrado.</li>
 *   <li>Todo o nada: cuando una venta se rechaza, no cambia el stock ni queda ninguna
 *       fila (la operación corre en una transacción que se deshace ante el error).</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}). Los roles son los de la carga inicial
 * ({@code src/test/resources/import.sql}, igual a {@code database/schema.sql}):
 * 1 = ADMINISTRADOR, 2 = VENDEDOR y 3 = ENCARGADO. VENDEDOR no tiene {@code VENTAS_ANULAR}
 * (la matriz real solo lo asigna a los roles 1 y 3): esa regla prueba el permiso denegado en
 * {@code anularVenta}. Los tres roles tienen {@code VENTAS_NUEVA}, así que el caso "sin permiso"
 * de {@code procesarVentaCompleta} usa un rol creado en el test que no tiene ninguna fila en
 * {@code roles_permisos} (id mayor a 3; se borra antes de cada test). Cada test arma sus
 * propios usuarios, productos y caja, y la base se vacía antes de cada uno.</p>
 */
public class VentaServiceTest {

    /** Id del rol ADMINISTRADOR en los datos iniciales. */
    private static final int ROL_ADMIN = 1;
    /** Id del rol VENDEDOR: puede vender pero no anular, y tiene tope de descuento y de stock. */
    private static final int ROL_VENDEDOR = 2;

    /** Servicio bajo prueba. */
    private final VentaService ventaService = new VentaService();
    /** Para abrir y cerrar caja y consultar el efectivo esperado. */
    private final CajaService cajaService = new CajaService();

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** Deja la base vacía antes de cada test (ver los comentarios dentro sobre el orden de borrado). */
    @Before
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // auditoria.usuario_id referencia usuarios: cada procesarVentaCompleta/
            // anularVenta llama a AuditoriaService.registrarAccion, así que hay que
            // borrarla antes o el DELETE FROM usuarios rompe por FK.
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
            // Roles 1-3 son fijos (sembrados por import.sql); los sintéticos
            // "sin permisos" que crean algunos tests quedan con id > 3.
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    // ── Helpers de setup ─────────────────────────────────────────────────────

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

    /** Crea y guarda un cliente (apellido fijo); no tiene cuenta corriente hasta que se la crea aparte. */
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
     * Crea la cuenta corriente (fiado) activa del cliente, con el límite de crédito (tope
     * de deuda permitido) y la deuda inicial indicados.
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
    private Integer stockActualDe(Integer productoId) throws SQLException {
        return new com.kiosco.dao.ProductoDAO().findById(productoId).getStockActual();
    }

    // ── procesarVentaCompleta ────────────────────────────────────────────────

    /**
     * Caso feliz: venta de 2 unidades de $1000 en efectivo. Debe bajar el stock de 10 a 8,
     * el total debe ser $2000, no debe haber advertencia de stock negativo y el efectivo
     * esperado de la caja debe subir de $5000 (apertura) a $7000.
     */
    @Test
    public void procesarVenta_happyPath_efectivo_descuentaStockYRegistraMovimientoCaja() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin1");
        Producto producto = crearProducto("Coca 500ml", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));

        ventaService.procesarVentaCompleta(venta, admin);

        assertEquals("Vendió 2 de 10: debe quedar 8", Integer.valueOf(8), stockActualDe(producto.getId()));
        assertEquals(new BigDecimal("2000.00"), venta.getTotalVenta());
        assertNull("No forzó nada: no debe haber advertencia de stock negativo",
            venta.getAdvertenciaStockNegativo());

        CajaTurno turno = cajaService.getTurnoActivo();
        BigDecimal esperado = cajaService.calcularEfectivoEsperado(turno);
        assertEquals("5000 apertura + 2000 de la venta en efectivo",
            new BigDecimal("7000.00"), esperado);
    }

    /** El permiso {@code VENTAS_NUEVA} se exige en el service y es lo primero que se controla. */
    @Test(expected = SinPermisoException.class)
    public void procesarVenta_sinPermisoVentasNueva_rechaza() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos1");
        Producto producto = crearProducto("Agua", new BigDecimal("500.00"), 10);
        // Ni siquiera hace falta caja abierta: el chequeo de permiso es lo primero.
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));

        ventaService.procesarVentaCompleta(venta, sinPermisos);
    }

    /** Sin caja abierta no se vende: el dinero cobrado no tendría turno donde registrarse. */
    @Test
    public void procesarVenta_sinCajaAbierta_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin2");
        Producto producto = crearProducto("Alfajor", new BigDecimal("300.00"), 10);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));

        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("Debía rechazar por caja cerrada");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("abrir la caja"));
        }
    }

    /** Un vendedor no puede vender más unidades de las que hay; el stock queda intacto. */
    @Test
    public void procesarVenta_stockInsuficiente_vendedorNoAdmin_seBloquea() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend1");
        Producto producto = crearProducto("Chocolate", new BigDecimal("200.00"), 1);
        cajaService.abrirCaja(vendedor, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 5); // pide 5, hay 1
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));

        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Un vendedor no puede vender en negativo");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Stock insuficiente"));
        }
        assertEquals("El stock no debe haberse tocado", Integer.valueOf(1), stockActualDe(producto.getId()));
    }

    /**
     * El administrador puede vender sin stock suficiente (por ejemplo, cuando el stock
     * cargado está desactualizado): el stock queda negativo (1 - 5 = -4) y la venta trae una
     * advertencia que nombra el producto.
     */
    @Test
    public void procesarVenta_stockInsuficiente_adminFuerzaYQuedaNegativoConAdvertencia() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin3");
        Producto producto = crearProducto("Chicle", new BigDecimal("100.00"), 1);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 5); // pide 5, hay 1 — admin puede forzar
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));

        ventaService.procesarVentaCompleta(venta, admin);

        assertEquals("1 - 5 = -4: el admin puede dejarlo en negativo",
            Integer.valueOf(-4), stockActualDe(producto.getId()));
        assertNotNull("Debe avisar que quedó en negativo", venta.getAdvertenciaStockNegativo());
        assertTrue(venta.getAdvertenciaStockNegativo().contains("Chicle"));
    }

    /** Vender fiado a un cliente que no tiene cuenta corriente habilitada se rechaza. */
    @Test
    public void procesarVenta_fiado_sinCuentaCorriente_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin4");
        Producto producto = crearProducto("Fideos", new BigDecimal("800.00"), 10);
        Cliente cliente = crearCliente("Juan"); // sin CuentaCorriente
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));

        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("No tiene cuenta corriente habilitada");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("cuenta corriente"));
        }
    }

    /**
     * Un producto desactivado no se vende, aunque llegue al carrito (por ejemplo escaneando su
     * código, o si se desactivó mientras se cobraba). La venta no se guarda y el stock no cambia.
     */
    @Test
    public void procesarVenta_productoDesactivado_rechazaYNoTocaStock() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "adminInact1");
        Producto producto = crearProducto("Gaseosa discontinuada", new BigDecimal("700.00"), 5);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ejecutarEnOtraVentana("UPDATE productos SET activo = false WHERE id = " + producto.getId());
        long ventasAntes = contarVentas();

        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("Un producto desactivado no se puede vender");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("desactivado"));
        }
        assertEquals("No se guardó la venta", ventasAntes, contarVentas());
        assertEquals("El stock queda igual", Integer.valueOf(5), stockActualDe(producto.getId()));
    }

    /** A un cliente desactivado no se le fía: la venta no se guarda y su deuda no cambia. */
    @Test
    public void procesarVenta_fiado_clienteDesactivado_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "adminInact2");
        Producto producto = crearProducto("Yerba", new BigDecimal("1500.00"), 10);
        Cliente cliente = crearCliente("Ramiro");
        crearCuentaCorriente(cliente, admin, new BigDecimal("10000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        ejecutarEnOtraVentana("UPDATE clientes SET activo = false WHERE id = " + cliente.getId());

        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("A un cliente desactivado no se le vende");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("desactivado"));
        }
        CuentaCorriente cc = new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId());
        assertEquals("La deuda no cambia", 0, cc.getSaldoDeuda().signum());
        assertEquals("El stock queda igual", Integer.valueOf(10), stockActualDe(producto.getId()));
    }

    /** Una venta fiada de $1800 suma exactamente $1800 a la deuda (saldo) del cliente. */
    @Test
    public void procesarVenta_fiado_conCuentaCorriente_sumaLaDeuda() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin5");
        Producto producto = crearProducto("Arroz", new BigDecimal("900.00"), 10);
        Cliente cliente = crearCliente("Maria");
        crearCuentaCorriente(cliente, admin, new BigDecimal("10000.00"), BigDecimal.ZERO);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 2); // $1800
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));

        ventaService.procesarVentaCompleta(venta, admin);

        CuentaCorriente ccRecargada = new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId());
        assertEquals(new BigDecimal("1800.00"), ccRecargada.getSaldoDeuda());
    }

    /** Si la venta fiada haría pasar la deuda del cliente por encima de su límite de crédito, se rechaza. */
    @Test
    public void procesarVenta_fiado_superaLimiteCredito_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin6");
        Producto producto = crearProducto("Notebook", new BigDecimal("500000.00"), 10);
        Cliente cliente = crearCliente("Pedro");
        crearCuentaCorriente(cliente, admin, new BigDecimal("1000.00"), BigDecimal.ZERO); // límite chico
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1); // $500.000 >> límite de $1.000
        venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));

        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("Supera el límite de crédito");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("límite de crédito"));
        }
    }

    // ── anularVenta ──────────────────────────────────────────────────────────

    /** Registra una venta simple pagada en efectivo y devuelve su id. */
    private Integer registrarVentaEfectivoSimple(Usuario usuario, Producto producto, int cantidad) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(producto, cantidad);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, usuario);
        return venta.getId();
    }

    /**
     * Anular una venta en efectivo: el stock vuelve (7 a 10), la venta queda ANULADA con el
     * motivo guardado, y la caja registra un egreso por el mismo monto, de modo que el
     * efectivo esperado vuelve al valor de apertura ($1000).
     */
    @Test
    public void anularVenta_happyPath_revierteStockYRegistraEgreso() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin7");
        Producto producto = crearProducto("Yerba", new BigDecimal("2000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Integer ventaId = registrarVentaEfectivoSimple(admin, producto, 3); // stock 10 -> 7

        assertEquals(Integer.valueOf(7), stockActualDe(producto.getId()));

        ventaService.anularVenta(ventaId, admin, "Cliente se arrepintió");

        assertEquals("Stock vuelve a 10", Integer.valueOf(10), stockActualDe(producto.getId()));

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Venta anulada = em.find(Venta.class, ventaId);
            assertEquals(EstadoVenta.ANULADA, anulada.getEstadoVenta());
            assertEquals("Cliente se arrepintió", anulada.getMotivoAnulacion());
        } finally {
            em.close();
        }

        CajaTurno turno = cajaService.getTurnoActivo();
        // Apertura 1000, venta efectivo +6000, reembolso (egreso) -6000 = 1000 otra vez
        assertEquals(new BigDecimal("1000.00"), cajaService.calcularEfectivoEsperado(turno));
    }

    /**
     * Venta por transferencia / QR: el dinero no pasa por el cajón, así que ni cobrarla ni
     * anularla cambia el efectivo esperado (y anularla no exige efectivo disponible).
     */
    @Test
    public void transferencia_ventaYAnulacion_noTocanLaCaja() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_transf");
        Producto producto = crearProducto("Alfajor", new BigDecimal("800.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("100.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.TRANSFERENCIA, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        assertEquals(new BigDecimal("100.00"), cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));

        ventaService.anularVenta(venta.getId(), admin, "Prueba");
        assertEquals(Integer.valueOf(10), stockActualDe(producto.getId()));
        assertEquals(new BigDecimal("100.00"), cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));
    }

    /** Un código en minúscula se acepta pero se guarda exacto: entra a la caja y suma en la misma fila de reportes. */
    @Test
    public void procesarVenta_codigoEnMinuscula_seGuardaExacto() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_minus");
        Producto producto = crearProducto("Caramelos", new BigDecimal("300.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("100.00"));
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago("efectivo", venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);
        assertEquals("EFECTIVO", leer("SELECT forma_pago FROM venta_pagos WHERE venta_id = " + venta.getId()));
        assertEquals(new BigDecimal("400.00"), cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo()));
    }

    /** Débito ya no se ofrece: queda en el historial, pero una venta nueva con ese código se rechaza. */
    @Test
    public void procesarVenta_formaDePagoVieja_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_debito");
        Producto producto = crearProducto("Galletitas", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.DEBITO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("Débito ya no se acepta en ventas nuevas");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Débito"));
        }
        assertEquals(0L, contarVentas());
    }

    /** Un VENDEDOR no tiene {@code VENTAS_ANULAR}: anular es una decisión de encargado o administrador. */
    @Test(expected = SinPermisoException.class)
    public void anularVenta_vendedorSinPermiso_rechaza() throws Exception {
        // Matriz real: VENDEDOR (rol 2) NO tiene VENTAS_ANULAR (permiso 5) —
        // ver roles_permisos en database/schema.sql y en import.sql.
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend2");
        Producto producto = crearProducto("Pan", new BigDecimal("400.00"), 10);
        cajaService.abrirCaja(vendedor, new BigDecimal("1000.00"));
        Integer ventaId = registrarVentaEfectivoSimple(vendedor, producto, 1);

        ventaService.anularVenta(ventaId, vendedor, "motivo");
    }

    /** Anular dos veces se rechaza; si no, el stock y el dinero se devolverían dos veces. */
    @Test
    public void anularVenta_yaAnulada_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin8");
        Producto producto = crearProducto("Galletitas", new BigDecimal("600.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Integer ventaId = registrarVentaEfectivoSimple(admin, producto, 1);

        ventaService.anularVenta(ventaId, admin, "primera anulación");
        BigDecimal cajaTrasAnular = cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo());
        try {
            ventaService.anularVenta(ventaId, admin, "segunda anulación");
            fail("No se puede anular dos veces");
        } catch (IllegalStateException e) {
            // Regla de negocio: llega tal cual, para que la pantalla la muestre como aviso.
            assertTrue(e.getMessage().contains("ya está anulada"));
        }
        assertEquals("La caja no se movió", 0,
            cajaTrasAnular.compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertEquals("El stock volvió una sola vez", 10,
            stockActualDe(producto.getId()).intValue());
    }

    /**
     * No se anulan ventas de un turno de caja ya cerrado: el arqueo (conteo del dinero) de
     * ese turno ya se hizo y modificarlo lo dejaría descuadrado.
     */
    @Test
    public void anularVenta_turnoYaCerrado_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin9");
        Producto producto = crearProducto("Cigarrillos", new BigDecimal("3000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Integer ventaId = registrarVentaEfectivoSimple(admin, producto, 1);

        cajaService.cerrarCaja(new BigDecimal("4000.00"), "cierre normal", admin);

        try {
            ventaService.anularVenta(ventaId, admin, "motivo");
            fail("No se puede anular una venta de un turno cerrado");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("turno de caja cerrado"));
        }
    }

    /**
     * El cobro de deuda vieja hecho junto con una venta forma parte de ella (mismo pago en
     * efectivo, mismo total): anular la venta devuelve todo el efectivo y la deuda vieja vuelve
     * a quedar como estaba. Antes la caja devolvía los $1500 pero la deuda quedaba en $0.
     */
    @Test
    public void anularVenta_conCobroDeDeudaPrevia_restauraLaDeuda() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_anul_dprev");
        Producto producto = crearProducto("Yerba", new BigDecimal("1000.00"), 10);
        Cliente cliente = crearCliente("Juan");
        crearCuentaCorriente(cliente, admin, BigDecimal.ZERO, new BigDecimal("500.00"));
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.setDeudaPreviaAgregada(new BigDecimal("500.00"));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal())); // 1000 + 500
        ventaService.procesarVentaCompleta(venta, admin);

        com.kiosco.dao.CuentaCorrienteDAO ccDAO = new com.kiosco.dao.CuentaCorrienteDAO();
        assertEquals(0, BigDecimal.ZERO.compareTo(ccDAO.findByClienteId(cliente.getId()).getSaldoDeuda()));

        ventaService.anularVenta(venta.getId(), admin, "error de carga");

        assertEquals("Se devuelven los $1500 cobrados", 0, BigDecimal.ZERO
            .compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        assertEquals("La deuda vieja vuelve a $500", 0, new BigDecimal("500.00")
            .compareTo(ccDAO.findByClienteId(cliente.getId()).getSaldoDeuda()));
    }

    // ── Datos viejos de la pantalla (tanda 36) ───────────────────────────────

    /** Ejecuta un UPDATE directo, como si el cambio lo hubiera hecho otra ventana de la app. */
    private void ejecutarEnOtraVentana(String sql) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery(sql).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Lee un valor suelto de la base. */
    private Object leer(String sql) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createNativeQuery(sql).getSingleResult();
        } finally {
            em.close();
        }
    }

    /**
     * El carrito tiene el producto como estaba al escanearlo. Si mientras tanto, en otra
     * ventana, entra mercadería y se le cambia el precio, cobrar no puede volver a poner el
     * stock y el precio viejos: la venta descuenta 1 del stock NUEVO y el precio queda el nuevo.
     */
    @Test
    public void procesarVenta_productoCambiadoEnOtraVentana_noPisaStockNiPrecio() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_viejo1");
        Producto producto = crearProducto("Coca", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ejecutarEnOtraVentana("UPDATE productos SET stock_actual = 50, stock_minimo = 7 WHERE id = " + producto.getId());

        ventaService.procesarVentaCompleta(venta, vendedor);

        assertEquals("50 que hay ahora - 1 vendido", Integer.valueOf(49), stockActualDe(producto.getId()));
        assertEquals("El dato nuevo no se pisa con el del carrito", 7,
            ((Number) leer("SELECT stock_minimo FROM productos WHERE id = " + producto.getId())).intValue());
    }

    /**
     * Si el precio cambió entre que se escaneó el producto y se cobra, la venta se rechaza:
     * el cliente vio un total y se le cobraría otro. Hay que quitarlo y volver a agregarlo.
     */
    @Test
    public void procesarVenta_precioCambiadoDesdeQueSeEscaneo_rechazaSinTocarNada() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_precio");
        Producto producto = crearProducto("Galletitas", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ejecutarEnOtraVentana("UPDATE productos SET precio_venta = 1500 WHERE id = " + producto.getId());

        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Debe avisar que el precio cambió");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("cambió"));
        }
        assertEquals(Integer.valueOf(10), stockActualDe(producto.getId()));
        assertEquals(0, contarVentas());
    }

    /** La deuda previa no puede ser negativa: funcionaría como un descuento que esquiva el tope. */
    @Test
    public void procesarVenta_deudaPreviaNegativa_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_dneg");
        Producto producto = crearProducto("Vino", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.setDeudaPreviaAgregada(new BigDecimal("-990.00"));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal())); // cobraría $10
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Una deuda previa negativa tiene que rechazarse");
        } catch (IllegalArgumentException e) {
            // esperado
        }
        assertEquals(0, contarVentas());
    }

    /** Cobrar deuda previa exige un cliente con cuenta corriente. */
    @Test
    public void procesarVenta_deudaPreviaSinCliente_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_dsin");
        Producto producto = crearProducto("Té", new BigDecimal("100.00"), 10);
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.setDeudaPreviaAgregada(new BigDecimal("50.00"));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Sin cliente no hay deuda que cobrar");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("cliente"));
        }
        assertEquals(0, contarVentas());
    }

    /**
     * Si el cliente pagó parte de su deuda en otra ventana después de elegirlo en el punto de
     * venta, no se le puede cobrar la deuda vieja completa: quedaría con deuda negativa.
     */
    @Test
    public void procesarVenta_deudaPreviaMayorALaDeudaReal_rechazaSinTocarNada() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_dmay");
        Producto producto = crearProducto("Arroz", new BigDecimal("100.00"), 10);
        Cliente cliente = crearCliente("Ana");
        crearCuentaCorriente(cliente, vendedor, BigDecimal.ZERO, new BigDecimal("50.00"));
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);

        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.agregarDetalle(producto, 1);
        venta.setDeudaPreviaAgregada(new BigDecimal("500.00"));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("No se puede cobrar más deuda de la que hay");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("deuda"));
        }
        assertEquals(0, contarVentas());
        assertEquals(0, new BigDecimal("50.00").compareTo(
            new com.kiosco.dao.CuentaCorrienteDAO().findByClienteId(cliente.getId()).getSaldoDeuda()));
        assertEquals(Integer.valueOf(10), stockActualDe(producto.getId()));
    }

    /**
     * Un usuario dado de baja mientras tenía la sesión abierta ya no puede vender, y su
     * sesión vieja no puede reactivarlo (antes la venta copiaba el usuario de la sesión sobre
     * la base y lo volvía a dejar activo).
     */
    @Test
    public void procesarVenta_usuarioDesactivadoConSesionAbierta_rechazaYNoLoReactiva() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_baja");
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_baja");
        Producto producto = crearProducto("Agua", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);

        new UsuarioService().cambiarEstado(vendedor.getId(), false, admin);

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor); // "vendedor" es la sesión vieja
            fail("Un usuario dado de baja no puede vender");
        } catch (SinPermisoException e) {
            // esperado
        }
        assertEquals("Sigue dado de baja", Boolean.FALSE, toBoolean(leer(
            "SELECT activo FROM usuarios WHERE id = " + vendedor.getId())));
        assertEquals("No se vendió nada", Integer.valueOf(10), stockActualDe(producto.getId()));
    }

    /**
     * Si el administrador le cambia la contraseña a alguien que tiene la sesión abierta, la
     * próxima venta de esa sesión no puede devolverle la contraseña vieja.
     */
    @Test
    public void procesarVenta_contrasenaCambiadaConSesionAbierta_noVuelveALaVieja() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_clave");
        Producto producto = crearProducto("Pan", new BigDecimal("300.00"), 10);
        cajaService.abrirCaja(vendedor, BigDecimal.ZERO);
        ejecutarEnOtraVentana("UPDATE usuarios SET password = 'HASH_NUEVO', debe_cambiar_password = TRUE WHERE id = " + vendedor.getId());

        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, vendedor);

        assertEquals("HASH_NUEVO", leer("SELECT password FROM usuarios WHERE id = " + vendedor.getId()));
    }

    /** H2 y MySQL devuelven los booleanos con tipos distintos; se normaliza para comparar. */
    private static Boolean toBoolean(Object valor) {
        if (valor instanceof Boolean) return (Boolean) valor;
        return ((Number) valor).intValue() != 0;
    }

    // ── Validaciones del service ─────────────────────────────────────────────
    // El service rechaza cantidades negativas, pagos que no coinciden con el total y
    // ventas sin pagos. Todas son todo-o-nada: no tocan stock ni dejan filas.

    /** Cuenta las filas de {@code ventas}: sirve para comprobar que un rechazo no dejó nada guardado. */
    private long contarVentas() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM ventas").getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    /**
     * Una cantidad negativa se rechaza aunque el total siga siendo positivo (aquí 2 x $1000
     * y -3 x $100). Si pasara, el producto B ganaría stock sin haberse comprado. Ningún
     * producto debe cambiar su stock.
     */
    @Test
    public void procesarVenta_cantidadNegativa_rechazaYNoTocaStock() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1a");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1a");
        Producto a = crearProducto("Producto A", new BigDecimal("1000.00"), 10);
        Producto b = crearProducto("Producto B", new BigDecimal("100.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 2);
        venta.agregarDetalle(b, -3); // el total sigue positivo, pero la cantidad negativa debe rechazarse
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Una cantidad negativa no puede registrarse");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("mayor a cero"));
        }
        assertEquals(Integer.valueOf(10), stockActualDe(a.getId()));
        assertEquals("El stock de B no debe subir", Integer.valueOf(10), stockActualDe(b.getId()));
        assertEquals(0L, contarVentas());
    }

    /** Un renglón con cantidad cero es un error de carga y se rechaza toda la venta. */
    @Test
    public void procesarVenta_cantidadCero_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1b");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1b");
        Producto a = crearProducto("Producto A", new BigDecimal("1000.00"), 10);
        Producto b = crearProducto("Producto B", new BigDecimal("100.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 1);
        venta.agregarDetalle(b, 0);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Una cantidad 0 no puede registrarse");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("mayor a cero"));
        }
        assertEquals(0L, contarVentas());
    }

    /** Los pagos deben sumar el total: pagar $10 de $1000 no registra la venta ni toca el stock. */
    @Test
    public void procesarVenta_pagoInsuficiente_rechazaYNoTocaStock() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1c");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1c");
        Producto a = crearProducto("Producto A", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("10.00"))); // paga $10 de $1000
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Un pago que no cubre el total no puede registrarse");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("no coinciden con el total"));
        }
        assertEquals(Integer.valueOf(10), stockActualDe(a.getId()));
        assertEquals(0L, contarVentas());
    }

    /** Los pagos tampoco pueden superar el total: el vuelto no se registra como un pago. */
    @Test
    public void procesarVenta_pagoMayorAlTotal_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1d");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1d");
        Producto a = crearProducto("Producto A", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("1500.00")));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("El pago registrado debe coincidir con el total (el vuelto no se registra como pago)");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("no coinciden con el total"));
        }
        assertEquals(0L, contarVentas());
    }

    /** Una venta sin ningún pago no se registra. */
    @Test
    public void procesarVenta_sinPagos_rechazaYNoTocaStock() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1e");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1e");
        Producto a = crearProducto("Producto A", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 1);
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Una venta sin pagos no puede registrarse");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("no tiene pagos"));
        }
        assertEquals(Integer.valueOf(10), stockActualDe(a.getId()));
        assertEquals(0L, contarVentas());
    }

    /** Cada pago debe ser mayor a cero: un pago de $0 por transferencia junto a uno válido igual se rechaza. */
    @Test
    public void procesarVenta_pagoConMontoCero_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_h1f");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h1f");
        Producto a = crearProducto("Producto A", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Venta venta = new Venta();
        venta.agregarDetalle(a, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        venta.agregarPago(new Pago(FormaPago.TRANSFERENCIA, BigDecimal.ZERO));
        try {
            ventaService.procesarVentaCompleta(venta, vendedor);
            fail("Un pago de $0 no tiene sentido");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("monto mayor a cero"));
        }
        assertEquals(0L, contarVentas());
    }

    // ── Roles.esAdministrador: comparación exacta ────────────────────────────

    /**
     * {@code Roles.esAdministrador} compara el nombre del rol completo, sin distinguir
     * mayúsculas ni espacios en los bordes. Se prueban nombres que contienen "ADMIN" sin ser
     * el rol administrador: no deben recibir los privilegios del administrador (stock
     * negativo, descuentos sin tope).
     */
    @Test
    public void esAdministrador_soloElRolAdministradorExacto() {
        assertTrue(com.kiosco.util.Roles.esAdministrador("ADMINISTRADOR"));
        assertTrue("sin distinguir mayúsculas", com.kiosco.util.Roles.esAdministrador("administrador"));
        assertTrue("tolera espacios", com.kiosco.util.Roles.esAdministrador(" ADMINISTRADOR "));
        assertFalse("antes daba true por contains(\"ADMIN\")", com.kiosco.util.Roles.esAdministrador("ADMINISTRATIVO"));
        assertFalse(com.kiosco.util.Roles.esAdministrador("SUBADMIN"));
        assertFalse(com.kiosco.util.Roles.esAdministrador("NO_ADMIN"));
        assertFalse(com.kiosco.util.Roles.esAdministrador("VENDEDOR"));
        assertFalse(com.kiosco.util.Roles.esAdministrador(null));
    }

    /**
     * Prueba de punta a punta de lo anterior: se crea un rol "ADMINISTRATIVO" con los
     * mismos permisos que VENDEDOR (copiando sus filas de {@code roles_permisos}) y se
     * intenta vender 5 unidades con stock 1. No debe tratarse como administrador: la venta
     * se rechaza por stock insuficiente y el stock sigue en 1. Al terminar se borran las filas
     * copiadas de {@code roles_permisos}.
     */
    @Test
    public void rolAdministrativo_conPermisosDeVendedor_noPuedeVenderSinStock() throws Exception {
        // Un rol "ADMINISTRATIVO" (con permisos de VENDEDOR) no debe tratarse como
        // administrador: si lo fuera, podría vender 5 con stock 1 y dejarlo en -4.
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h2");
        EntityManager em = HibernateUtil.getEntityManager();
        int rolId;
        try {
            em.getTransaction().begin();
            Rol rol = new Rol();
            rol.setNombre("ADMINISTRATIVO");
            em.persist(rol);
            em.flush();
            rolId = rol.getId();
            em.createNativeQuery("INSERT INTO roles_permisos (rol_id, permiso_id) "
                    + "SELECT :nuevo, permiso_id FROM roles_permisos WHERE rol_id = :vendedor")
                .setParameter("nuevo", rolId)
                .setParameter("vendedor", ROL_VENDEDOR)
                .executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        try {
            Usuario administrativo = crearUsuario(rolId, "administrativa");
            Producto p = crearProducto("Producto F", new BigDecimal("100.00"), 1);
            cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

            Venta venta = new Venta();
            venta.agregarDetalle(p, 5);
            venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
            try {
                ventaService.procesarVentaCompleta(venta, administrativo);
                fail("ADMINISTRATIVO no es administrador: no puede dejar stock negativo");
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage().contains("Stock insuficiente"));
            }
            assertEquals(Integer.valueOf(1), stockActualDe(p.getId()));
        } finally {
            // roles_permisos no es entidad ni la limpia limpiarBD(): se borra acá
            // para no dejar filas sueltas de un rol que limpiarBD() sí elimina.
            EntityManager em2 = HibernateUtil.getEntityManager();
            try {
                em2.getTransaction().begin();
                em2.createNativeQuery("DELETE FROM roles_permisos WHERE rol_id = :id")
                    .setParameter("id", rolId).executeUpdate();
                em2.getTransaction().commit();
            } finally {
                em2.close();
            }
        }
    }

    // ── findByFecha: permiso VENTAS_HISTORIAL (se exige en el service) ─

    /** El historial de ventas (búsqueda por rango de fechas) exige {@code VENTAS_HISTORIAL}. */
    @Test(expected = SinPermisoException.class)
    public void findByFecha_sinPermiso_rechaza() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos_hist2");
        ventaService.findByFecha(
            java.time.LocalDate.now().minusDays(7), java.time.LocalDate.now(), sinPermisos);
    }

    /** Con permiso, el historial por fechas incluye la venta registrada. */
    @Test
    public void findByFecha_conPermiso_incluyeLaVenta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_hist1");
        Producto producto = crearProducto("Yerba", new BigDecimal("2000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Integer ventaId = registrarVentaEfectivoSimple(admin, producto, 1);

        // fecha_venta es insertable=false/updatable=false (Venta.java): en MySQL
        // la completa el DEFAULT CURRENT_TIMESTAMP de la columna (database/schema.sql),
        // pero el H2 de test se genera desde las anotaciones JPA (hbm2ddl.auto=create,
        // ver db-test.properties) y ese default no se traslada: la columna queda NULL
        // hasta que se completa con SQL nativo. Sin este UPDATE, findByFecha() nunca
        // encontraría la venta bajo H2 aunque el permiso esté bien chequeado.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("UPDATE ventas SET fecha_venta = CURRENT_TIMESTAMP WHERE id = :id")
                .setParameter("id", ventaId)
                .executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        assertFalse(ventaService.findByFecha(
            java.time.LocalDate.now().minusDays(1), java.time.LocalDate.now(), admin).isEmpty());
    }

    // ── Tope de descuento ────────────────────────────────────────────────────

    /**
     * VentaService con el tope de descuento fijado en el porcentaje indicado, sin depender
     * de la tabla de configuración (se redefine {@code porcentajeDescuentoMaximo}, que es
     * {@code protected} justamente para esto).
     */
    private static VentaService conTope(int porcentaje) {
        return new VentaService() {
            @Override protected int porcentajeDescuentoMaximo() { return porcentaje; }
        };
    }

    /**
     * Arma (sin guardar) una venta de un renglón con un descuento en PESOS (no en
     * porcentaje), pagada completa en efectivo por el total ya descontado.
     */
    private Venta ventaConDescuento(Producto p, int cantidad, String descuento) {
        Venta venta = new Venta();
        venta.agregarDetalle(p, cantidad);
        venta.setDescuento(new BigDecimal(descuento));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        return venta;
    }

    /** Con tope del 10 %, un vendedor que pide $990 de descuento sobre $1000 (99 %) es rechazado y no se registra nada. */
    @Test
    public void descuento_vendedorSuperaElTope_rechazaYNoRegistra() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_desc1");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc1");
        Producto p = crearProducto("Producto D1", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        try {
            conTope(10).procesarVentaCompleta(ventaConDescuento(p, 1, "990.00"), vendedor); // 99 %
            fail("Un vendedor no puede pasar el tope");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("supera el máximo permitido (10 %"));
        }
        assertEquals(0L, contarVentas());
        assertEquals(Integer.valueOf(10), stockActualDe(p.getId()));
    }

    /** El tope es inclusivo: un descuento del 10 % exacto ($100 sobre $1000) con tope 10 % se acepta. */
    @Test
    public void descuento_justoEnElTope_vendedorPuede() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_desc2");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc2");
        Producto p = crearProducto("Producto D2", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        conTope(10).procesarVentaCompleta(ventaConDescuento(p, 1, "100.00"), vendedor); // 10 % exacto
        assertEquals(1L, contarVentas());
    }

    /** El administrador queda exento del tope: un 50 % pasa con tope configurado en 10 %. */
    @Test
    public void descuento_adminNoTieneTope() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc3");
        Producto p = crearProducto("Producto D3", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        conTope(10).procesarVentaCompleta(ventaConDescuento(p, 1, "500.00"), admin); // 50 %
        assertEquals(1L, contarVentas());
    }

    /** Un tope configurado en 100 % equivale a no tener tope, también para el vendedor. */
    @Test
    public void descuento_conTopeCien_noHayLimiteParaElVendedor() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_desc4");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc4");
        Producto p = crearProducto("Producto D4", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        conTope(100).procesarVentaCompleta(ventaConDescuento(p, 1, "900.00"), vendedor);
        assertEquals(1L, contarVentas());
    }

    /**
     * Dos descuentos inválidos para cualquier usuario, incluso el administrador: uno
     * negativo (sería un recargo disfrazado) y uno mayor al subtotal (dejaría el total
     * en negativo).
     */
    @Test
    public void descuento_negativoOMayorAlSubtotal_rechazaAunqueSeaAdmin() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc5");
        Producto p = crearProducto("Producto D5", new BigDecimal("1000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        for (String d : new String[]{"-50.00", "1500.00"}) {
            Venta venta = new Venta();
            venta.agregarDetalle(p, 1);
            venta.setDescuento(new BigDecimal(d));
            venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("1000.00")));
            try {
                ventaService.procesarVentaCompleta(venta, admin);
                fail("Descuento " + d + " no es válido");
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("descuento"));
            }
        }
        assertEquals(0L, contarVentas());
    }

    /**
     * Cálculo del descuento máximo en pesos: 15 % de $1000 = $150 para el vendedor;
     * {@code null} (sin tope) para el administrador o con tope 100 %; $0 con tope 0 %.
     */
    @Test
    public void descuentoMaximoPermitido_calculaSegunUsuarioYTope() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_desc6");
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_desc6");
        assertEquals(new BigDecimal("150.00"), conTope(15).descuentoMaximoPermitido(vendedor, new BigDecimal("1000.00")));
        assertNull(conTope(15).descuentoMaximoPermitido(admin, new BigDecimal("1000.00")));
        assertNull(conTope(100).descuentoMaximoPermitido(vendedor, new BigDecimal("1000.00")));
        assertEquals(new BigDecimal("0.00"), conTope(0).descuentoMaximoPermitido(vendedor, new BigDecimal("1000.00")));
    }

    /** Un pago de $100.004 se rechaza: el dinero admite hasta 2 decimales (centavos). */
    @Test
    public void procesarVenta_pagoConTresDecimales_seRechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_imp_v");
        Producto p = crearProducto("Producto IV", new BigDecimal("100.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        Venta venta = new Venta();
        venta.agregarDetalle(p, 1);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("100.004")));
        try {
            ventaService.procesarVentaCompleta(venta, admin);
            fail("Un pago con 3 decimales no es válido");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("2 decimales"));
        }
        assertEquals(0L, contarVentas());
        assertEquals(Integer.valueOf(10), stockActualDe(p.getId()));
    }

    // ── Movimientos de stock ─────────────────────────────────────────────────

    /** Movimientos de stock del producto, del más viejo al más nuevo. */
    private List<MovimientoStock> movimientosDe(Integer productoId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery("SELECT m FROM MovimientoStock m WHERE m.producto.id = :id ORDER BY m.id",
                    MovimientoStock.class).setParameter("id", productoId).getResultList();
        } finally {
            em.close();
        }
    }

    /**
     * Vender, devolver y anular quedan en Movimientos de Stock: la venta es una SALIDA y lo que
     * vuelve al stock (devolución y anulación) es una ENTRADA, cada una con el stock de antes y
     * de después y la venta como referencia.
     */
    @Test
    public void venderDevolverYAnular_quedanEnMovimientosDeStock() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "adminMov");
        Producto producto = crearProducto("Alfajor", new BigDecimal("500.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Integer anulada = registrarVentaEfectivoSimple(admin, producto, 3);          // 10 -> 7
        ventaService.anularVenta(anulada, admin, "error");                             // 7 -> 10
        // Una venta con ítems devueltos ya no se anula: la devolución va en otra venta.
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 2);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, admin);                              // 10 -> 8
        ventaService.devolverItem(venta.getId(), venta.getDetalles().get(0).getId(), 1, admin); // 8 -> 9

        List<MovimientoStock> movs = movimientosDe(producto.getId());
        assertEquals(4, movs.size());
        verificarMovimiento(movs.get(0), "SALIDA", 3, 10, 7, "VENTA", anulada);
        verificarMovimiento(movs.get(1), "ENTRADA", 3, 7, 10, "ANULACION", anulada);
        verificarMovimiento(movs.get(2), "SALIDA", 2, 10, 8, "VENTA", venta.getId());
        verificarMovimiento(movs.get(3), "ENTRADA", 1, 8, 9, "DEVOLUCION", venta.getId());
        assertEquals(Integer.valueOf(9), stockActualDe(producto.getId()));
    }

    private void verificarMovimiento(MovimientoStock m, String tipo, int cantidad, int antes, int despues,
                                     String referenciaTipo, Integer ventaId) {
        assertEquals(tipo, m.getTipoMovimiento());
        assertEquals(Integer.valueOf(cantidad), m.getCantidad());
        assertEquals(Integer.valueOf(antes), m.getStockAnterior());
        assertEquals(Integer.valueOf(despues), m.getStockNuevo());
        assertEquals(referenciaTipo, m.getReferenciaTipo());
        assertEquals(ventaId, m.getReferenciaId());
    }

    /**
     * Tope de descuento configurado en 10 %: el vendedor da hasta 10 %, más se rechaza, y el
     * administrador no tiene tope (diagnóstico R2-10). Al final se vuelve a 100 % (sin tope)
     * para no afectar a los demás tests.
     */
    @Test
    public void topeDeDescuento_rigeParaElVendedor_noParaElAdministrador() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_tope");
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vend_tope");
        Producto producto = crearProducto("Fernet Tope", new BigDecimal("1000.00"), 20);
        cajaService.abrirCaja(admin, BigDecimal.ZERO);
        ConfiguracionService cfg = new ConfiguracionService();
        cfg.set(ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE, "10", "Tope de descuento", admin);
        try {
            vender(vendedor, producto, "100.00");                   // 10 %: se puede
            try {
                vender(vendedor, producto, "200.00");               // 20 %: no
                fail("El vendedor no debía poder dar 20 % con tope de 10 %");
            } catch (IllegalArgumentException esperado) {
                assertTrue(esperado.getMessage(), esperado.getMessage().contains("supera el máximo permitido"));
            }
            vender(admin, producto, "500.00");                      // 50 % el administrador: sí
        } finally {
            cfg.set(ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE, "100", "Tope de descuento", admin);
        }
    }

    private void vender(Usuario quien, Producto producto, String descuento) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(producto, 1);
        venta.setDescuento(new BigDecimal(descuento));
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, quien);
    }
}
