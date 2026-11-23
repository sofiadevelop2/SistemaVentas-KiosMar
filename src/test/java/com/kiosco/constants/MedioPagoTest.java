package com.kiosco.constants;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/** Medios de pago: qué hace cada uno y cómo se muestran los códigos viejos del historial. */
public class MedioPagoTest {

    @Test
    public void ventas_ofrecenEfectivoTransferenciaYFiado_enEseOrden() {
        assertEquals(Arrays.asList(MedioPago.EFECTIVO, MedioPago.TRANSFERENCIA, MedioPago.FIADO),
            MedioPago.paraVentas());
    }

    @Test
    public void compras_ofrecenEfectivoYTransferencia_sinFiado() {
        assertEquals(Arrays.asList(MedioPago.EFECTIVO, MedioPago.TRANSFERENCIA), MedioPago.paraCompras());
    }

    @Test
    public void comportamientoDeCadaMedio() {
        assertTrue(MedioPago.afectaCaja(FormaPago.EFECTIVO));
        assertFalse(MedioPago.generaDeuda(FormaPago.EFECTIVO));

        assertFalse("La transferencia no pasa por el cajón", MedioPago.afectaCaja(FormaPago.TRANSFERENCIA));
        assertFalse(MedioPago.generaDeuda(FormaPago.TRANSFERENCIA));

        assertFalse(MedioPago.afectaCaja(FormaPago.CUENTA_CORRIENTE));
        assertTrue(MedioPago.generaDeuda(FormaPago.CUENTA_CORRIENTE));
        assertTrue(MedioPago.requiereCliente(FormaPago.CUENTA_CORRIENTE));
    }

    @Test
    public void codigosDeCompras_noSonMediosDePago_peroSeMuestranBien() {
        for (String codigo : new String[] {FormaPago.CREDITO, FormaPago.MIXTO}) {
            assertNull(codigo, MedioPago.desdeCodigo(codigo));
            assertFalse(codigo, MedioPago.afectaCaja(codigo));
            assertFalse(codigo, MedioPago.generaDeuda(codigo));
        }
        assertEquals("Crédito", FormaPago.etiqueta(FormaPago.CREDITO));
        assertEquals("Mixto", FormaPago.etiqueta(FormaPago.MIXTO));
    }

    @Test
    public void etiquetas_actualesNulasYDesconocidas() {
        assertEquals("Efectivo", FormaPago.etiqueta(FormaPago.EFECTIVO));
        assertEquals("Transferencia / QR", FormaPago.etiqueta(FormaPago.TRANSFERENCIA));
        assertEquals("Fiado", FormaPago.etiqueta(FormaPago.CUENTA_CORRIENTE));
        assertEquals("", FormaPago.etiqueta(null));
        assertEquals("Un código que el sistema no conoce se ve tal cual", "BITCOIN", FormaPago.etiqueta("BITCOIN"));
        assertNull(MedioPago.desdeCodigo(null));
    }
}
