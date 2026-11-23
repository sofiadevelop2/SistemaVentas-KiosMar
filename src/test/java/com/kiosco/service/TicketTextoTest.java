package com.kiosco.service;

import com.kiosco.model.Producto;
import com.kiosco.model.Venta;

import org.junit.BeforeClass;
import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas del texto del ticket ({@link TicketTexto#armar}): con 2 o más unidades de un
 * producto se agrega una línea con el precio unitario; con 1 no, porque el subtotal ya es el precio.
 * <p>
 * Usa H2 ({@code kiosco.env=test}) porque el ticket lee la configuración del negocio; sin filas
 * cargadas toma los valores por defecto (símbolo "$").
 */
public class TicketTextoTest {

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
        String ticket = TicketTexto.armar(ventaDe(2), null);
        // Formato argentino, sin depender del idioma de la PC.
        assertTrue(ticket, ticket.contains("2 x $500,00"));
    }

    @Test
    public void ticket_diceQueNoEsFactura() {
        String ticket = TicketTexto.armar(ventaDe(1), null);
        assertTrue(ticket, ticket.contains("NO VALIDO COMO FACTURA"));
    }

    @Test
    public void unaUnidad_noRepiteElPrecio() {
        String ticket = TicketTexto.armar(ventaDe(1), null);
        assertFalse(ticket, ticket.contains(" x $"));
    }
}
