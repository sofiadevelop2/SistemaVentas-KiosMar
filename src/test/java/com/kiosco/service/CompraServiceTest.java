package com.kiosco.service;

import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.FormaPago;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code CompraService}, el servicio que registra las compras de mercadería
 * a proveedores y las cancela.
 *
 * <p>Qué se verifica:</p>
 * <ul>
 *   <li>Registrar una compra: la mercadería entra al stock, la compra queda RECIBIDA y
 *       lo que no se paga en el acto queda como saldo pendiente (deuda con el proveedor).</li>
 *   <li>Pagos: solo el efectivo sale de la caja (genera un egreso); transferencia, débito
 *       o crédito no tocan el cajón. Los pagos no pueden superar el total.</li>
 *   <li>Todo o nada: si algo falla (por ejemplo, pago en efectivo sin caja abierta), la
 *       transacción se deshace (rollback) y no queda ni compra ni cambio de stock.</li>
 *   <li>Cancelar una compra: devuelve el stock y marca la compra CANCELADA; no se puede
 *       cancelar dos veces.</li>
 *   <li>Permisos que el service exige: {@code COMPRAS_NUEVA}, {@code COMPRAS_ANULAR} y
 *       {@code COMPRAS_HISTORIAL}.</li>
 *   <li>Importes: se rechazan más de dos decimales, valores fuera de rango y precios nulos.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las pruebas
 * (se activa con {@code kiosco.env=test}). Los roles son los reales de la base inicial
 * (la misma carga que {@code database/schema.sql}): 1 = ADMINISTRADOR, que tiene todos los
 * permisos de compras, y 2 = VENDEDOR, que no tiene {@code COMPRAS_NUEVA},
 * {@code COMPRAS_ANULAR} ni {@code COMPRAS_HISTORIAL} (ver {@code PermissionMatrixTest}).
 * Así el permiso denegado se prueba con la regla real y no con un rol inventado.</p>
 *
 * <p>La limpieza se hace antes y después de cada test: estos tests dejan filas en
 * {@code compras}, {@code compra_pagos} y {@code movimientos_stock} atadas a usuarios, y
 * Surefire (el ejecutor de tests de Maven) no garantiza el orden entre clases. Si no se
 * limpiara al terminar, el {@code DELETE FROM usuarios} de otra clase podría fallar por
 * clave foránea (FK, el vínculo que impide borrar un registro que otro todavía usa).</p>
 */
public class CompraServiceTest {

    /** Id del rol ADMINISTRADOR: tiene todos los permisos de compras. */
    private static final int ROL_ADMIN = 1;
    /** Id del rol VENDEDOR: no puede registrar, cancelar ni ver el historial de compras. */
    private static final int ROL_VENDEDOR = 2;

    /** Servicio bajo prueba. */
    private final CompraService compraService = new CompraService();
    /** Se usa para abrir caja y comprobar cuánto efectivo esperado queda tras pagar una compra. */
    private final CajaService cajaService = new CajaService();

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** Parte de una base vacía. */
    @Before
    public void antes() { limpiarBD(); }

    /** Deja la base vacía para no molestar a las pruebas de otras clases (ver el comentario de la clase). */
    @After
    public void despues() { limpiarBD(); }

    /**
     * Borra los datos que usan estos tests. El orden respeta las claves foráneas: primero
     * las tablas hijas (pagos, detalles, movimientos) y al final usuarios y roles. Los roles
     * 1 a 3 son los de fábrica y se conservan.
     */
    private void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM compra_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM compra_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM compras").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM cuentas_corrientes").executeUpdate();
            em.createNativeQuery("DELETE FROM clientes").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM proveedores").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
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

    /** Crea y guarda un proveedor activo (la compra exige un proveedor activo). */
    private Proveedor crearProveedor(String nombre) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = new Proveedor();
            p.setNombre(nombre);
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    /** Crea un producto activo que controla stock, con el stock inicial indicado y precio de venta fijo. */
    private Producto crearProducto(String nombre, int stock) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre(nombre);
            p.setPrecioVenta(new BigDecimal("2000.00"));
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

    /** Numerador de facturas para que cada compra de prueba tenga la suya (es obligatoria). */
    private static int ultimaFactura = 0;

    /** Compra de un solo renglón: cantidad x precio. Total = cantidad * precio. */
    private Compra nuevaCompra(Proveedor proveedor, Producto producto, int cantidad, String precio) {
        Compra c = new Compra();
        c.setProveedor(proveedor);
        c.setNumeroFactura("T-" + (++ultimaFactura));
        CompraDetalle d = new CompraDetalle();
        d.setProducto(producto);
        d.setCantidad(cantidad);
        d.setPrecioUnitario(new BigDecimal(precio));
        c.getDetalles().add(d);
        return c;
    }

    /** Arma un pago (sin guardar) con la forma de pago ({@code FormaPago.*}) y el monto indicados. */
    private CompraPago pago(String forma, String monto) {
        CompraPago p = new CompraPago();
        p.setFormaPago(forma);
        p.setMonto(new BigDecimal(monto));
        return p;
    }

    /** Lee el stock actual del producto desde la base (sesión nueva, sin datos en caché). */
    private Integer stockDe(Integer productoId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Producto.class, productoId).getStockActual();
        } finally {
            em.close();
        }
    }

    /** Cuenta las filas de {@code compras}: sirve para comprobar que un rechazo no dejó nada guardado. */
    private long contarCompras() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM compras").getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    /** Vuelve a leer la compra desde la base, para verificar lo que realmente quedó guardado. */
    private Compra compraPorId(Integer id) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Compra.class, id);
        } finally {
            em.close();
        }
    }

    // ── registrarCompra ──────────────────────────────────────────────────────

    /**
     * Compra sin pagos (crédito puro): el stock entra igual (10 + 5), la compra queda
     * RECIBIDA y todo el total queda como deuda con el proveedor. Por eso exige fecha de
     * vencimiento: es el día en que hay que pagarle.
     */
    @Test
    public void registrarCompra_aCredito_ingresaStockYDejaTodoComoSaldo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c1");
        Proveedor prov = crearProveedor("Distribuidora Norte");
        Producto prod = crearProducto("Gaseosa", 10);

        Compra compra = nuevaCompra(prov, prod, 5, "300.00"); // total 1500
        compra.setFechaVencimiento(LocalDate.now().plusDays(30)); // crédito puro exige vencimiento
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        assertEquals("Stock 10 + 5", Integer.valueOf(15), stockDe(prod.getId()));
        Compra guardada = compraPorId(compra.getId());
        assertEquals(EstadoCompra.RECIBIDA, guardada.getEstadoCompra());
        assertEquals(0, new BigDecimal("1500.00").compareTo(guardada.getTotalCompra()));
        assertEquals("Sin pagos: todo queda como deuda",
            0, new BigDecimal("1500.00").compareTo(guardada.getSaldoPendiente()));
        assertEquals(FormaPago.CREDITO, guardada.getFormaPago());
    }

    /** Sin número de factura no se registra la compra, y el stock no cambia. */
    @Test
    public void registrarCompra_sinFactura_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_fact1");
        Proveedor prov = crearProveedor("Distribuidora Factura Uno");
        Producto prod = crearProducto("Galletitas", 10);

        Compra compra = nuevaCompra(prov, prod, 5, "300.00");
        compra.setNumeroFactura("   ");
        compra.setFechaVencimiento(LocalDate.now().plusDays(30));
        try {
            compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);
            fail("Sin factura no se registra");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("número de factura"));
        }
        assertEquals("El stock no cambia", Integer.valueOf(10), stockDe(prod.getId()));
    }

    /**
     * La misma factura no se carga dos veces para el mismo proveedor (stock y deuda
     * duplicados), pero otro proveedor sí puede tener ese mismo número.
     */
    @Test
    public void registrarCompra_facturaRepetida_mismoProveedorRechaza_otroProveedorPermite() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_fact2");
        Proveedor prov = crearProveedor("Distribuidora Factura Dos");
        Proveedor otro = crearProveedor("Distribuidora Factura Tres");
        Producto prod = crearProducto("Yerba compra", 10);

        Compra primera = nuevaCompra(prov, prod, 1, "100.00");
        primera.setNumeroFactura("A-0001-00000123");
        primera.setFechaVencimiento(LocalDate.now().plusDays(30));
        compraService.registrarCompra(primera, new ArrayList<CompraPago>(), admin);

        Compra repetida = nuevaCompra(prov, prod, 1, "100.00");
        repetida.setNumeroFactura("A-0001-00000123");
        repetida.setFechaVencimiento(LocalDate.now().plusDays(30));
        try {
            compraService.registrarCompra(repetida, new ArrayList<CompraPago>(), admin);
            fail("La misma factura del mismo proveedor no se carga dos veces");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Ya hay una compra con la factura"));
        }

        Compra deOtro = nuevaCompra(otro, prod, 1, "100.00");
        deOtro.setNumeroFactura("A-0001-00000123");
        deOtro.setFechaVencimiento(LocalDate.now().plusDays(30));
        compraService.registrarCompra(deOtro, new ArrayList<CompraPago>(), admin);

        assertEquals("Entraron solo las 2 compras válidas", Integer.valueOf(12), stockDe(prod.getId()));
    }

    /**
     * Pago total en efectivo: la deuda queda en cero y el efectivo esperado de la caja baja
     * en lo pagado (5000 - 1000), porque el dinero salió del cajón.
     */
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

    /**
     * La pantalla de compra tiene el producto como estaba al agregarlo. Si mientras se arma la
     * compra se vende desde el punto de venta (el stock baja de 10 a 7), registrar la compra
     * de 5 tiene que dejar 7 + 5 = 12, no 10 + 5 = 15 (antes se perdían las ventas del medio).
     */
    @Test
    public void registrarCompra_conVentasMientrasSeArmaba_sumaSobreElStockActual() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_viejo");
        Proveedor prov = crearProveedor("Distribuidora Oeste");
        Producto prod = crearProducto("Fideos", 10);

        Compra compra = nuevaCompra(prov, prod, 5, "300.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(30));
        ejecutarEnOtraVentana("UPDATE productos SET stock_actual = 7 WHERE id = " + prod.getId());

        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        assertEquals("7 que había + 5 comprados", Integer.valueOf(12), stockDe(prod.getId()));
    }

    @Test
    public void registrarCompra_pagoEfectivoTotal_descuentaDeLaCajaYSaldoCero() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c2");
        Proveedor prov = crearProveedor("Mayorista Sur");
        Producto prod = crearProducto("Galletitas", 0);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Compra compra = nuevaCompra(prov, prod, 4, "250.00"); // total 1000
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.EFECTIVO, "1000.00"));
        compraService.registrarCompra(compra, pagos, admin);

        assertEquals(Integer.valueOf(4), stockDe(prod.getId()));
        assertEquals(0, BigDecimal.ZERO.compareTo(compraPorId(compra.getId()).getSaldoPendiente()));
        assertEquals("Egreso en efectivo: 5000 - 1000",
            0, new BigDecimal("4000.00").compareTo(
                cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /** Un pago por transferencia no mueve el cajón: la caja solo registra salidas de efectivo. */
    @Test
    public void registrarCompra_pagoEnTransferencia_noToccaLaCaja() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c3");
        Proveedor prov = crearProveedor("Lácteos SA");
        Producto prod = crearProducto("Leche", 0);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Compra compra = nuevaCompra(prov, prod, 10, "100.00"); // total 1000
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.TRANSFERENCIA, "1000.00"));
        compraService.registrarCompra(compra, pagos, admin);

        assertEquals("Solo el efectivo genera egreso de caja",
            0, new BigDecimal("5000.00").compareTo(
                cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    /**
     * Pago en efectivo sin caja abierta: se rechaza y no queda nada a medias. El egreso de
     * caja se arma dentro de la misma transacción que el stock y la compra, así que el
     * error deshace todo (el stock sigue en 10 y no hay compras guardadas).
     */
    @Test
    public void registrarCompra_efectivoSinCajaAbierta_rechazaTodoONada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c4");
        Proveedor prov = crearProveedor("Proveedor X");
        Producto prod = crearProducto("Yerba", 10);

        Compra compra = nuevaCompra(prov, prod, 5, "200.00");
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.EFECTIVO, "1000.00"));
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("Sin caja abierta no se puede pagar en efectivo");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Caja cerrada"));
        }
        assertEquals("Rollback: el stock no se movió", Integer.valueOf(10), stockDe(prod.getId()));
        assertEquals("Rollback: no quedó ninguna compra", 0L, contarCompras());
    }

    /** La suma de los pagos no puede superar el total de la compra (no se puede pagar de más). */
    @Test
    public void registrarCompra_pagosMayoresAlTotal_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c5");
        Proveedor prov = crearProveedor("Proveedor Y");
        Producto prod = crearProducto("Café", 0);

        Compra compra = nuevaCompra(prov, prod, 2, "500.00"); // total 1000
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.TRANSFERENCIA, "1500.00"));
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("Los pagos no pueden superar el total");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("no puede superar el total"));
        }
        assertEquals(Integer.valueOf(0), stockDe(prod.getId()));
        assertEquals(0L, contarCompras());
    }

    /** El permiso {@code COMPRAS_NUEVA} se exige en el service: un VENDEDOR no puede registrar compras. */
    @Test(expected = SinPermisoException.class)
    public void registrarCompra_sinPermiso_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vendedor_c1"); // VENDEDOR no tiene COMPRAS_NUEVA
        Proveedor prov = crearProveedor("Proveedor Z");
        Producto prod = crearProducto("Azúcar", 0);
        Compra compra = nuevaCompra(prov, prod, 1, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(10));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), vendedor);
    }

    // ── cancelarCompra ───────────────────────────────────────────────────────

    /** Cancelar una compra recibida saca del stock lo que había entrado y deja la compra CANCELADA. */
    @Test
    public void cancelarCompra_revierteElStockYMarcaCancelada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c6");
        Proveedor prov = crearProveedor("Proveedor W");
        Producto prod = crearProducto("Fideos", 10);
        Compra compra = nuevaCompra(prov, prod, 5, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);
        assertEquals(Integer.valueOf(15), stockDe(prod.getId()));

        compraService.cancelarCompra(compra.getId(), admin);

        assertEquals("Stock vuelve a 10", Integer.valueOf(10), stockDe(prod.getId()));
        assertEquals(EstadoCompra.CANCELADA, compraPorId(compra.getId()).getEstadoCompra());
    }

    /**
     * Si ya se vendió parte de lo que entró con la compra (entraron 5, el stock bajó de 15 a 12
     * y quedan solo 2 de esas 5 encima de las 10 de antes... en total hay menos de 5 libres),
     * cancelar no puede dejar el stock inventado: se rechaza con aviso y no se toca nada.
     */
    @Test
    public void cancelarCompra_conUnidadesYaVendidas_rechazaSinTocarNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_vend");
        Proveedor prov = crearProveedor("Proveedor V");
        Producto prod = crearProducto("Arroz", 0);
        Compra compra = nuevaCompra(prov, prod, 10, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);
        ejecutarEnOtraVentana("UPDATE productos SET stock_actual = 3 WHERE id = " + prod.getId()); // se vendieron 7

        try {
            compraService.cancelarCompra(compra.getId(), admin);
            fail("No se puede cancelar: ya se vendieron 7 de las 10");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("quedan 3"));
        }
        assertEquals(Integer.valueOf(3), stockDe(prod.getId()));
        assertEquals(EstadoCompra.RECIBIDA, compraPorId(compra.getId()).getEstadoCompra());
    }

    /** Un pago a proveedor en efectivo desde Cuentas a Pagar tampoco puede dejar la caja en negativo. */
    @Test
    public void cuentaPagar_pagoEfectivoMayorALaCaja_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cp_caja");
        Proveedor prov = crearProveedor("Proveedor CP");
        Producto prod = crearProducto("Azucar", 0);
        Compra compra = nuevaCompra(prov, prod, 10, "100.00"); // 1000 a crédito
        compra.setFechaVencimiento(LocalDate.now().plusDays(30));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);
        cajaService.abrirCaja(admin, new BigDecimal("300.00"));

        try {
            new CuentaPagarService().registrarPago(compra.getId(), new BigDecimal("1000.00"), FormaPago.EFECTIVO, null, admin);
            fail("En la caja hay $300");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("disponible"));
        }
        assertEquals(0, new BigDecimal("1000.00").compareTo(compraPorId(compra.getId()).getSaldoPendiente()));
    }

    /** Pago parcial sin fecha de vencimiento: el saldo a deber la necesita; se rechaza sin tocar nada. */
    @Test
    public void registrarCompra_pagoParcialSinVencimiento_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_venc");
        Proveedor prov = crearProveedor("Proveedor Venc");
        Producto prod = crearProducto("Harina", 2);
        Compra compra = nuevaCompra(prov, prod, 10, "100.00"); // total 1000
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.TRANSFERENCIA, "400.00"));
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("Quedan $600 a deber sin vencimiento");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("vencimiento"));
        }
        assertEquals(0L, contarCompras());
        assertEquals(Integer.valueOf(2), stockDe(prod.getId()));
    }

    /** Dos pagos en efectivo en la misma compra se rechazan (y un código en minúscula se guarda exacto). */
    @Test
    public void registrarCompra_formasRepetidas_rechaza_yCodigoSeNormaliza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_rep");
        Proveedor prov = crearProveedor("Proveedor Rep");
        Producto prod = crearProducto("Polenta", 0);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Compra repetida = nuevaCompra(prov, prod, 10, "100.00");
        List<CompraPago> dos = new ArrayList<>();
        dos.add(pago(FormaPago.EFECTIVO, "500.00"));
        dos.add(pago(FormaPago.EFECTIVO, "500.00"));
        try {
            compraService.registrarCompra(repetida, dos, admin);
            fail("Dos pagos en efectivo");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("dos pagos"));
        }

        Compra compra = nuevaCompra(prov, prod, 10, "100.00");
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago("transferencia", "1000.00"));
        compraService.registrarCompra(compra, pagos, admin);
        assertEquals(FormaPago.TRANSFERENCIA, compraPorId(compra.getId()).getFormaPago());
    }

    /** Débito ya no se ofrece para pagar a proveedores: una compra nueva con ese pago se rechaza entera. */
    @Test
    public void registrarCompra_formaDePagoVieja_rechazaSinTocarNada() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_vieja");
        Proveedor prov = crearProveedor("Proveedor V");
        Producto prod = crearProducto("Fideos", 3);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));

        Compra compra = nuevaCompra(prov, prod, 10, "100.00");
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.DEBITO, "1000.00"));
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("Débito ya no se acepta");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Débito"));
        }
        assertEquals(0L, contarCompras());
        assertEquals(Integer.valueOf(3), stockDe(prod.getId()));
    }

    /** Al proveedor no se le paga "fiado": Cuentas a Pagar solo acepta los medios de compras. */
    @Test
    public void cuentaPagar_pagoConFiado_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cp_fiado");
        Proveedor prov = crearProveedor("Proveedor F");
        Producto prod = crearProducto("Arroz", 0);
        Compra compra = nuevaCompra(prov, prod, 10, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(30));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        try {
            new CuentaPagarService().registrarPago(compra.getId(), new BigDecimal("100.00"),
                FormaPago.CUENTA_CORRIENTE, null, admin);
            fail("Fiado no es un medio para pagar a proveedores");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Fiado"));
        }
        assertEquals(0, new BigDecimal("1000.00").compareTo(compraPorId(compra.getId()).getSaldoPendiente()));
    }

    /** Anular un pago de una compra cancelada le volvería a poner deuda a algo que ya no se debe. */
    @Test
    public void cuentaPagar_anularPagoDeCompraCancelada_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_cp_anul");
        Proveedor prov = crearProveedor("Proveedor AN");
        Producto prod = crearProducto("Sal", 0);
        Compra compra = nuevaCompra(prov, prod, 10, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(30));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);
        CuentaPagarService cp = new CuentaPagarService();
        cp.registrarPago(compra.getId(), new BigDecimal("400.00"), FormaPago.TRANSFERENCIA, "ref", admin);
        compraService.cancelarCompra(compra.getId(), admin);
        Integer pagoId = cp.getPagosDeCompra(compra.getId()).get(0).getId();

        try {
            cp.anularPago(pagoId, admin);
            fail("La compra está cancelada");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("cancelada"));
        }
        assertEquals("Sigue sin deuda", 0, BigDecimal.ZERO.compareTo(compraPorId(compra.getId()).getSaldoPendiente()));
    }

    /** Pagar una compra en efectivo con más plata de la que hay en la caja se rechaza. */
    @Test
    public void registrarCompra_pagoEfectivoMayorALaCaja_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c_caja");
        Proveedor prov = crearProveedor("Proveedor Caja");
        Producto prod = crearProducto("Harina", 0);
        cajaService.abrirCaja(admin, new BigDecimal("500.00"));
        Compra compra = nuevaCompra(prov, prod, 10, "100.00"); // 1000
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.EFECTIVO, "1000.00"));
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("En la caja hay $500");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("disponible"));
        }
        assertEquals(Integer.valueOf(0), stockDe(prod.getId()));
        assertEquals(0, contarCompras());
    }

    /**
     * Cancelar una compra parcialmente pagada: el saldo con el proveedor queda en cero (ya no se
     * le debe nada) y el método informa cuánto se había pagado, que el proveedor debe reintegrar.
     * No se mueve la caja automáticamente.
     */
    @Test
    public void cancelarCompra_conPagos_saldoEnCeroEInformaLoPagado() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c6b");
        Proveedor prov = crearProveedor("Proveedor X");
        Producto prod = crearProducto("Arroz", 10);
        Compra compra = nuevaCompra(prov, prod, 5, "100.00");   // total 500
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        List<CompraPago> pagos = new ArrayList<CompraPago>();
        pagos.add(pago(FormaPago.TRANSFERENCIA, "200.00"));
        compraService.registrarCompra(compra, pagos, admin);
        assertEquals(new BigDecimal("300.00"), compraPorId(compra.getId()).getSaldoPendienteOCero());

        BigDecimal pagado = compraService.cancelarCompra(compra.getId(), admin);

        assertEquals("Informa lo ya pagado", new BigDecimal("200.00"), pagado);
        assertEquals("Ya no se debe nada", 0,
            compraPorId(compra.getId()).getSaldoPendienteOCero().compareTo(BigDecimal.ZERO));
    }

    /** Cancelar dos veces se rechaza; si no, el stock se descontaría dos veces. */
    @Test
    public void cancelarCompra_yaCancelada_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c7");
        Proveedor prov = crearProveedor("Proveedor V");
        Producto prod = crearProducto("Arroz", 0);
        Compra compra = nuevaCompra(prov, prod, 3, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        compraService.cancelarCompra(compra.getId(), admin);
        try {
            compraService.cancelarCompra(compra.getId(), admin);
            fail("No se puede cancelar dos veces");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("ya está cancelada"));
        }
        assertEquals("El segundo intento no revierte stock de nuevo",
            Integer.valueOf(0), stockDe(prod.getId()));
    }

    /** Cancelar exige {@code COMPRAS_ANULAR}: la compra la registra un ADMINISTRADOR y la intenta cancelar un VENDEDOR. */
    @Test(expected = SinPermisoException.class)
    public void cancelarCompra_sinPermiso_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c8");
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vendedor_c2"); // sin COMPRAS_ANULAR
        Proveedor prov = crearProveedor("Proveedor U");
        Producto prod = crearProducto("Sal", 0);
        Compra compra = nuevaCompra(prov, prod, 1, "100.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        compraService.cancelarCompra(compra.getId(), vendedor);
    }

    // ── findByFecha: permiso COMPRAS_HISTORIAL (se exige en el service) ──────

    /** El historial de compras por rango de fechas exige {@code COMPRAS_HISTORIAL}. */
    @Test(expected = SinPermisoException.class)
    public void findByFecha_sinPermiso_rechaza() throws Exception {
        Usuario vendedor = crearUsuario(ROL_VENDEDOR, "vendedor_c3"); // sin COMPRAS_HISTORIAL
        compraService.findByFecha(
            LocalDateTime.now().minusDays(7), LocalDateTime.now(), vendedor);
    }

    /** Con permiso, buscar entre el inicio y el fin del día de hoy devuelve la compra recién registrada. */
    @Test
    public void findByFecha_conPermiso_devuelveLaCompraDeHoy() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_c9");
        Proveedor prov = crearProveedor("Proveedor T");
        Producto prod = crearProducto("Aceite", 0);
        Compra compra = nuevaCompra(prov, prod, 2, "400.00");
        compra.setFechaVencimiento(LocalDate.now().plusDays(15));
        compraService.registrarCompra(compra, new ArrayList<CompraPago>(), admin);

        List<Compra> encontradas = compraService.findByFecha(
            LocalDate.now().atStartOfDay(), LocalDate.now().atTime(23, 59, 59), admin);
        assertEquals(1, encontradas.size());
        assertEquals(compra.getId(), encontradas.get(0).getId());
    }

    // ── Importes ─────────────────────────────────────────────────────────────

    /**
     * Verifica que {@code registrarCompra} lance {@code IllegalArgumentException} con un
     * mensaje que contenga el fragmento indicado y que la cantidad de compras guardadas
     * no cambie.
     */
    private void assertCompraRechazada(Compra compra, List<CompraPago> pagos, Usuario admin, String fragmento) throws Exception {
        long antes = contarCompras();
        try {
            compraService.registrarCompra(compra, pagos, admin);
            fail("Debía rechazar la compra");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(fragmento));
        }
        assertEquals("No debe registrarse nada", antes, contarCompras());
    }

    /**
     * El precio unitario admite hasta 2 decimales (el dinero se maneja en centavos) y un
     * máximo acotado. Un rechazo no debe mover el stock.
     */
    @Test
    public void registrarCompra_precioConTresDecimales_oFueraDeRango_seRechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_imp1");
        Proveedor prov = crearProveedor("Prov Importes");
        Producto prod = crearProducto("Producto Importes", 0);
        assertCompraRechazada(nuevaCompra(prov, prod, 1, "10.555"), new ArrayList<CompraPago>(), admin, "2 decimales");
        assertCompraRechazada(nuevaCompra(prov, prod, 1, "100000000.00"), new ArrayList<CompraPago>(), admin, "máximo");
        assertEquals(Integer.valueOf(0), stockDe(prod.getId()));
    }

    /** Un precio nulo produce un mensaje claro para el usuario y no un {@code NullPointerException}. */
    @Test
    public void registrarCompra_precioNull_dejaUnErrorClaroEnVezDeNPE() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_imp2");
        Proveedor prov = crearProveedor("Prov Null");
        Producto prod = crearProducto("Producto Null", 0);
        Compra c = nuevaCompra(prov, prod, 1, "1.00");
        c.getDetalles().get(0).setPrecioUnitario(null);
        assertCompraRechazada(c, new ArrayList<CompraPago>(), admin, "precio unitario");
    }

    /** El monto de un pago también se limita a 2 decimales, aunque el precio del producto sea válido. */
    @Test
    public void registrarCompra_pagoConTresDecimales_seRechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_imp3");
        Proveedor prov = crearProveedor("Prov Pago");
        Producto prod = crearProducto("Producto Pago", 0);
        cajaService.abrirCaja(admin, new BigDecimal("5000.00"));
        List<CompraPago> pagos = new ArrayList<>();
        pagos.add(pago(FormaPago.EFECTIVO, "100.005"));
        assertCompraRechazada(nuevaCompra(prov, prod, 1, "200.00"), pagos, admin, "2 decimales");
    }
}
