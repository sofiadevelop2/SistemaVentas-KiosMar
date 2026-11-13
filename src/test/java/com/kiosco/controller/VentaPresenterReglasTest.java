package com.kiosco.controller;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.VentaService;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * COBRAR cuando el service rechaza la venta por una regla de negocio (descuento mayor al
 * subtotal, caja cerrada): el cajero ve el mensaje tal cual, sin "Error crítico", y el carrito
 * queda para que lo corrija. Antes, las IllegalArgumentException salían como "Error crítico".
 */
public class VentaPresenterReglasTest {

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /** VentaService con base, que rechaza la venta con la excepción indicada. */
    private static final class VentaServiceQueRechaza extends VentaService {
        private final RuntimeException rechazo;
        /** Cuántos ítems tenía el carrito cada vez que se intentó cobrar. */
        final List<Integer> itemsPorIntento = new ArrayList<>();
        VentaServiceQueRechaza(RuntimeException rechazo) { this.rechazo = rechazo; }
        @Override public boolean hayConexion() { return true; }
        @Override public String procesarVentaCompleta(Venta venta, Usuario usuario) {
            itemsPorIntento.add(venta.getDetalles().size());
            throw rechazo;
        }
    }

    private final List<String> errores = new ArrayList<>();

    /** Vista falsa: solo anota los errores que se le muestran. */
    private VentaView vista() {
        return (VentaView) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {VentaView.class},
            (proxy, metodo, args) -> {
                if (metodo.getName().equals("mostrarError")) errores.add((String) args[0]);
                return metodo.getReturnType() == boolean.class ? false : null;
            });
    }

    /** Arma una venta de un alfajor pagada en efectivo y la cobra. */
    private VentaPresenter cobrarCon(VentaServiceQueRechaza ventas) {
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), ventas, null, null, null);
        presenter.iniciarNuevaVenta();
        Producto p = new Producto();
        p.setId(1);
        p.setNombre("Alfajor");
        p.setPrecioVenta(new BigDecimal("900.00"));
        presenter.agregarProductoDirecto(p);
        presenter.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("900.00")));
        presenter.finalizarVenta();
        return presenter;
    }

    @Test
    public void reglaConIllegalArgument_muestraElMensajeTalCual_yElCarritoQueda() {
        String regla = "El descuento no puede superar el subtotal de la venta.";
        VentaServiceQueRechaza ventas = new VentaServiceQueRechaza(new IllegalArgumentException(regla));
        VentaPresenter presenter = cobrarCon(ventas);

        assertEquals(List.of(regla), errores);
        // Si se cobra de nuevo, el carrito sigue con su ítem: no se perdió la venta.
        presenter.finalizarVenta();
        assertEquals(List.of(1, 1), ventas.itemsPorIntento);
    }

    @Test
    public void reglaConIllegalState_muestraElMensajeTalCual() {
        String regla = "No hay una caja abierta.";
        cobrarCon(new VentaServiceQueRechaza(new IllegalStateException(regla)));

        assertEquals(List.of(regla), errores);
    }

    /**
     * Una falla técnica al guardar la venta (por ejemplo una restricción de la base): el cajero
     * ve "No se pudo guardar la venta" sin el texto de Hibernate, que puede nombrar tablas.
     */
    @Test
    public void fallaTecnica_noMuestraElTextoDeHibernate() {
        cobrarCon(new VentaServiceQueRechaza(new javax.persistence.PersistenceException(
            "could not execute statement: Duplicate entry '7' for key 'ventas.uq_numero_venta'")));

        assertEquals(List.of("No se pudo guardar la venta.\n\nEl detalle quedó en el registro del sistema."), errores);
    }

    /** ClienteService que rechaza el alta con la excepción indicada. */
    private static final class ClienteServiceQueRechaza extends com.kiosco.service.ClienteService {
        private final RuntimeException rechazo;
        ClienteServiceQueRechaza(RuntimeException rechazo) { this.rechazo = rechazo; }
        @Override public com.kiosco.model.Cliente save(com.kiosco.model.Cliente c, Usuario u) { throw rechazo; }
    }

    /** Alta de cliente desde el POS con una regla incumplida: el motivo se ve tal cual. */
    @Test
    public void altaDeClienteConRegla_muestraElMotivoTalCual() {
        String regla = "Ya existe un cliente con ese DNI.";
        VentaPresenter presenter = new VentaPresenter(vista(), new Usuario(), null, null,
            new ClienteServiceQueRechaza(new IllegalArgumentException(regla)), null);

        presenter.guardarNuevoClienteYSetear(new com.kiosco.model.Cliente());

        assertEquals(List.of(regla), errores);
    }
}
