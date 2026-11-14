package com.kiosco.service;

import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de la edición de la ficha de un cliente (pantalla "Editar cliente").
 * <ul>
 *   <li>Destildar "Activo" ahí es dar de baja al cliente: tiene que respetar las mismas reglas
 *       que el botón de baja (no se da de baja a quien tiene deuda).</li>
 *   <li>Guardar la ficha no puede pisar la deuda: si mientras la pantalla estaba abierta se le
 *       fió algo, el saldo de su cuenta corriente tiene que quedar como estaba.</li>
 * </ul>
 */
public class ClienteServiceEdicionTest {

    private final ClienteService clienteService = new ClienteService();
    private final CuentaCorrienteService ccService = new CuentaCorrienteService();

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
            // Todo lo que apunta a clientes o usuarios, hijas antes que padres (otras clases de
            // test dejan ventas, turnos y compras al terminar).
            for (String t : new String[] {"venta_pagos", "venta_detalles", "cc_movimientos", "ventas",
                    "compra_pagos", "compra_detalles", "compras", "caja_movimientos", "caja_turnos",
                    "movimientos_stock", "auditoria", "cuentas_corrientes", "clientes", "productos", "usuarios"})
                em.createNativeQuery("DELETE FROM " + t).executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private Usuario crearAdmin() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario u = new Usuario();
            u.setUsername("admin_cli");
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido("Clientes");
            u.setRol(em.find(Rol.class, 1));
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /**
     * Le suma deuda a la cuenta por el mismo camino que una venta fiada:
     * {@code CuentaCorrienteService.aplicarMovimiento}, dentro de una transacción.
     */
    private void fiar(CuentaCorriente cuenta, BigDecimal monto, Usuario usuario) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            CuentaCorriente cuentaEnTransaccion = em.find(CuentaCorriente.class, cuenta.getId());
            ccService.aplicarMovimiento(cuentaEnTransaccion, TipoMovimientoCC.DEUDA, monto, null, "fiado", usuario, em);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    /** Crea un cliente con cuenta corriente y la deuda indicada (registrada como movimiento). */
    private Cliente crearClienteConDeuda(Usuario admin, String deuda) throws Exception {
        Cliente c = new Cliente("Ana", "Martinez");
        c.setDocumento("20000001");
        c.setTelefono("3764111111");
        c.setActivo(true);
        clienteService.save(c, admin); // nace con su cuenta para fiar
        CuentaCorriente cc = ccService.findByClienteId(c.getId());
        if (new BigDecimal(deuda).signum() > 0)
            fiar(cc, new BigDecimal(deuda), admin);
        return clienteService.findById(c.getId());
    }

    /**
     * Todo cliente registrado nace con su cuenta para fiar: activa, sin deuda y sin tope. Así se
     * le puede fiar en el punto de venta sin ningún paso extra, y editarlo no crea otra cuenta.
     */
    @Test
    public void alta_creaLaCuentaParaFiar_yEditarNoLaDuplica() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = new Cliente("Pedro", "Gimenez");
        c.setDocumento("20000009");
        c.setTelefono("3764222222");
        clienteService.save(c, admin);

        CuentaCorriente cc = ccService.findByClienteId(c.getId());
        assertNotNull("El alta deja la cuenta creada", cc);
        assertTrue(cc.isActiva());
        assertEquals(0, BigDecimal.ZERO.compareTo(cc.getSaldoDeuda()));
        assertEquals("Sin tope hasta que se fije uno", 0, BigDecimal.ZERO.compareTo(cc.getLimiteCredito()));

        Cliente enPantalla = clienteService.findById(c.getId());
        enPantalla.setTelefono("3764333333");
        clienteService.save(enPantalla, admin);
        assertEquals(1L, cuentasDe(c.getId()));
    }

    /** Se le puede fiar apenas se lo registra: la venta fiada suma la deuda en su cuenta. */
    @Test
    public void clienteRecienRegistrado_puedeComprarFiado() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = new Cliente("Marta", "Ruiz");
        c.setDocumento("20000010");
        c.setTelefono("3764444444");
        clienteService.save(c, admin);

        com.kiosco.model.Producto p = new com.kiosco.model.Producto();
        p.setCodigoBarras("7790000088888");
        p.setNombre("Galletitas Fiado");
        p.setPrecioVenta(new BigDecimal("1500.00"));
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setCategoria(DatosDePrueba.categoria());
        p.setPrecioCompra(new BigDecimal("500.00"));
        p.setActivo(true);
        p = new ProductoService().save(p, admin);
        new CajaService().abrirCaja(admin, BigDecimal.ZERO);

        com.kiosco.model.Venta venta = new com.kiosco.model.Venta();
        venta.setCliente(clienteService.findById(c.getId()));
        venta.agregarDetalle(p, 1);
        venta.agregarPago(new com.kiosco.model.Pago(com.kiosco.constants.FormaPago.CUENTA_CORRIENTE, venta.getTotalFinal()));
        new VentaService().procesarVentaCompleta(venta, admin);

        assertEquals(0, new BigDecimal("1500.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));
    }

    /** Un cliente sin historial se puede borrar: su cuenta vacía se borra con él. */
    @Test
    public void borrarClienteSinHistorial_borraTambienSuCuentaVacia() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = new Cliente("Luis", "Diaz");
        c.setDocumento("20000011");
        c.setTelefono("3764555555");
        clienteService.save(c, admin);

        clienteService.deleteFisico(c.getId(), admin);

        assertNull(clienteService.findById(c.getId()));
        assertEquals(0L, cuentasDe(c.getId()));
    }

    /**
     * Cobrar fiado en efectivo con la caja cerrada se rechaza entero: el movimiento de caja y el
     * de la cuenta van en la misma transacción, así que la deuda no baja sin su ingreso de caja.
     * Con la caja abierta, el ingreso queda en la caja.
     */
    @Test
    public void cobroDeFiadoEnEfectivo_conCajaCerrada_noTocaNada_yAbiertaEntraALaCaja() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = crearClienteConDeuda(admin, "800.00");
        CuentaCorriente cc = ccService.findByClienteId(c.getId());
        try {
            ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("300.00"), com.kiosco.constants.FormaPago.EFECTIVO, admin);
            fail("Sin caja abierta no se puede recibir efectivo");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Caja cerrada"));
        }
        assertEquals(0, new BigDecimal("800.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));

        CajaService caja = new CajaService();
        caja.abrirCaja(admin, new BigDecimal("1000.00"));
        ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("300.00"), com.kiosco.constants.FormaPago.EFECTIVO, admin);
        assertEquals(0, new BigDecimal("500.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));
        assertEquals(0, new BigDecimal("1300.00").compareTo(caja.calcularEfectivoEsperado(caja.getTurnoActivo())));
    }

    /**
     * De punta a punta (lo tipeado en el POS → ArmadoPagos → venta guardada): total $1000,
     * Fiado $300 y el cliente da $1000 en efectivo. Entran $700 a la caja (el resto es vuelto)
     * y la deuda sube $300. Antes, con Fiado $300 y Efectivo $200, se guardaban $700 de
     * efectivo inexistente; ahora ese caso ni siquiera llega a guardarse.
     */
    @Test
    public void ventaConFiadoYEfectivo_laCajaRecibeLoQueFaltaYLaDeudaLoFiado() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = crearClienteConDeuda(admin, "0");
        com.kiosco.model.Producto p = new com.kiosco.model.Producto();
        p.setCodigoBarras("7790000077777");
        p.setNombre("Yerba Mixta");
        p.setPrecioVenta(new BigDecimal("1000.00"));
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setControlaStock(true);
        p.setControlaVencimiento(false);
        p.setCategoria(DatosDePrueba.categoria());
        p.setPrecioCompra(new BigDecimal("500.00"));
        p.setActivo(true);
        p = new ProductoService().save(p, admin);
        CajaService caja = new CajaService();
        caja.abrirCaja(admin, new BigDecimal("500.00"));

        com.kiosco.controller.ArmadoPagos.Resultado sinPlata = com.kiosco.controller.ArmadoPagos.armar(
            new BigDecimal("1000.00"), java.util.Arrays.asList(
                new com.kiosco.model.Pago(com.kiosco.constants.FormaPago.CUENTA_CORRIENTE, new BigDecimal("300.00")),
                new com.kiosco.model.Pago(com.kiosco.constants.FormaPago.EFECTIVO, new BigDecimal("200.00"))));
        assertFalse("Fiado 300 + efectivo 200 no cubren 1000", sinPlata.esValido());

        com.kiosco.controller.ArmadoPagos.Resultado armado = com.kiosco.controller.ArmadoPagos.armar(
            new BigDecimal("1000.00"), java.util.Arrays.asList(
                new com.kiosco.model.Pago(com.kiosco.constants.FormaPago.CUENTA_CORRIENTE, new BigDecimal("300.00")),
                new com.kiosco.model.Pago(com.kiosco.constants.FormaPago.EFECTIVO, new BigDecimal("1000.00"))));
        com.kiosco.model.Venta venta = new com.kiosco.model.Venta();
        venta.setCliente(clienteService.findById(c.getId()));
        venta.agregarDetalle(p, 1);
        armado.getPagos().forEach(venta::agregarPago);
        new VentaService().procesarVentaCompleta(venta, admin);

        assertEquals(0, new BigDecimal("1200.00").compareTo(caja.calcularEfectivoEsperado(caja.getTurnoActivo())));
        assertEquals(0, new BigDecimal("300.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));
    }

    /**
     * Pago de un fiado por transferencia: baja la deuda y no toca la caja (ni siquiera la
     * necesita abierta). Antes la pantalla lo registraba siempre como efectivo y la caja
     * esperaba plata que no estaba.
     */
    @Test
    public void cobroDeFiadoPorTransferencia_bajaLaDeuda_yNoTocaLaCaja() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = crearClienteConDeuda(admin, "800.00");
        CuentaCorriente cc = ccService.findByClienteId(c.getId());

        ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("300.00"),
            com.kiosco.constants.FormaPago.TRANSFERENCIA, admin); // con la caja cerrada
        assertEquals(0, new BigDecimal("500.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));

        CajaService caja = new CajaService();
        caja.abrirCaja(admin, new BigDecimal("1000.00"));
        ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("100.00"),
            com.kiosco.constants.FormaPago.TRANSFERENCIA, admin);
        assertEquals("La caja no se entera", 0,
            new BigDecimal("1000.00").compareTo(caja.calcularEfectivoEsperado(caja.getTurnoActivo())));
        assertEquals(0, new BigDecimal("400.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));
    }

    /** Un fiado no se paga con "Fiado": se rechaza y la deuda queda igual. */
    @Test
    public void cobroDeFiadoConFormaInvalida_seRechaza() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = crearClienteConDeuda(admin, "800.00");
        CuentaCorriente cc = ccService.findByClienteId(c.getId());
        try {
            ccService.registrarPagoDeuda(cc.getId(), new BigDecimal("300.00"),
                com.kiosco.constants.FormaPago.CUENTA_CORRIENTE, admin);
            fail("No se paga un fiado con fiado");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Fiado"));
        }
        assertEquals(0, new BigDecimal("800.00").compareTo(ccService.findByClienteId(c.getId()).getSaldoDeuda()));
    }

    private long cuentasDe(Integer clienteId) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return ((Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM cuentas_corrientes WHERE cliente_id = " + clienteId).getSingleResult()).longValue();
        } finally {
            em.close();
        }
    }

    @Test
    public void editar_destildarActivo_conDeuda_rechaza() throws Exception {
        Usuario admin = crearAdmin();
        Cliente enPantalla = crearClienteConDeuda(admin, "500.00");

        enPantalla.setActivo(false);
        try {
            clienteService.save(enPantalla, admin);
            fail("Un cliente con deuda no se puede dar de baja");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("deuda"));
        }
        assertTrue("Sigue activo", clienteService.findById(enPantalla.getId()).isActivo());
    }

    @Test
    public void editar_conFiadoMientrasEstabaAbierta_noPisaLaDeuda() throws Exception {
        Usuario admin = crearAdmin();
        Cliente enPantalla = crearClienteConDeuda(admin, "0");
        CuentaCorriente cc = ccService.findByClienteId(enPantalla.getId());

        // Con la ficha abierta, se le fía $300 desde el punto de venta.
        fiar(cc, new BigDecimal("300.00"), admin);

        enPantalla.setTelefono("3764000000");
        clienteService.save(enPantalla, admin);

        Cliente enBase = clienteService.findById(enPantalla.getId());
        assertEquals("3764000000", enBase.getTelefono());
        BigDecimal saldo = ccService.findByClienteId(enPantalla.getId()).getSaldoDeuda();
        assertEquals("La deuda no vuelve a $0", 0, new BigDecimal("300.00").compareTo(saldo));
    }

    /** Un nombre más largo que su columna se rechaza con un mensaje que nombra el campo. */
    @Test
    public void nombreMasLargoQueLaColumna_mensajeQueNombraElCampo() throws Exception {
        Usuario admin = crearAdmin();
        Cliente c = new Cliente();
        c.setNombre("a".repeat(101));
        c.setApellido("Largo");
        c.setDocumento("30111222");
        c.setTelefono("3764000000");
        try {
            clienteService.save(c, admin);
            fail("Un nombre de 101 caracteres no entra en la columna");
        } catch (IllegalArgumentException e) {
            assertEquals("El campo Nombre no debe superar los 100 caracteres.", e.getMessage());
        }
    }
}
