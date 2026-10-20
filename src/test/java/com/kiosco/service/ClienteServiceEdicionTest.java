package com.kiosco.service;

import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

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
 *       fió algo, el espejo de la deuda ({@code clientes.deuda_total}) tiene que quedar al día.</li>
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
                    "movimientos_stock", "auditoria", "cuentas_corrientes", "clientes", "usuarios"})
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

    /** Crea un cliente con cuenta corriente y la deuda indicada (registrada como movimiento). */
    private Cliente crearClienteConDeuda(Usuario admin, String deuda) throws Exception {
        Cliente c = new Cliente("Ana", "Martinez");
        c.setDocumento("20000001");
        c.setTelefono("3764111111");
        c.setActivo(true);
        clienteService.save(c, admin);
        EntityManager em = HibernateUtil.getEntityManager();
        CuentaCorriente cc;
        try {
            em.getTransaction().begin();
            cc = new CuentaCorriente();
            cc.setCliente(em.find(Cliente.class, c.getId()));
            cc.setUsuario(em.find(Usuario.class, admin.getId()));
            cc.setLimiteCredito(new BigDecimal("50000.00"));
            cc.setSaldoDeuda(BigDecimal.ZERO);
            cc.setActiva(true);
            em.persist(cc);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        if (new BigDecimal(deuda).signum() > 0)
            ccService.registrarMovimiento(cc.getId(), new BigDecimal(deuda), TipoMovimientoCC.DEUDA, null, "fiado", admin);
        return clienteService.findById(c.getId());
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
        ccService.registrarMovimiento(cc.getId(), new BigDecimal("300.00"), TipoMovimientoCC.DEUDA, null, "fiado", admin);

        enPantalla.setTelefono("3764000000");
        clienteService.save(enPantalla, admin);

        Cliente enBase = clienteService.findById(enPantalla.getId());
        assertEquals("3764000000", enBase.getTelefono());
        assertEquals("La deuda no vuelve a $0", 0, new BigDecimal("300.00").compareTo(enBase.getDeudaTotal()));
    }
}
