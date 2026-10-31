package com.kiosco.ui.soporte;

import com.kiosco.model.Producto;
import com.kiosco.model.Venta;

import org.junit.BeforeClass;
import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas del texto del ticket ({@link TicketPrinter#buildTicket}): con 2 o más unidades de un
 * producto se agrega una línea con el precio unitario; con 1 no, porque el subtotal ya es el precio.
 * <p>
 * Usa H2 ({@code kiosco.env=test}) porque el ticket lee la configuración del negocio; sin filas
 * cargadas toma los valores por defecto (símbolo "$").
 */
public class TicketPrinterTest {

    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    private static Venta ventaDe(int cantidad) {
        Producto p = new Producto();
        p.setNombre("Coca 500ml");
        p.setPrecioVenta(new BigDecimal("500.00"));
        Venta v = new Venta();
        v.agregarDetalle(p, cantidad);
        return v;
    }

    @Test
    public void dosUnidades_muestraElPrecioUnitario() {
        String ticket = TicketPrinter.buildTicket(ventaDe(2), null);
        // Mismo formato que usa el ticket, para no depender del idioma de la PC.
        assertTrue(ticket, ticket.contains("2 x $" + String.format("%,.2f", new BigDecimal("500.00"))));
    }

    @Test
    public void unaUnidad_noRepiteElPrecio() {
        String ticket = TicketPrinter.buildTicket(ventaDe(1), null);
        assertFalse(ticket, ticket.contains(" x $"));
    }
}
