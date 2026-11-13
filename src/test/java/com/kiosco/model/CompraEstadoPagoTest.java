package com.kiosco.model;

import com.kiosco.constants.EstadoCompra;

import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Un solo estado por compra, el que muestran el Historial de Compras y Cuentas a Pagar. */
public class CompraEstadoPagoTest {

    private static Compra compra(String total, String saldo, String estado) {
        Compra c = new Compra();
        c.setTotalCompra(new BigDecimal(total));
        c.setSaldoPendiente(new BigDecimal(saldo));
        c.setEstadoCompra(estado);
        return c;
    }

    @Test
    public void segunElSaldo_pagadaParcialOSinPagos() {
        assertEquals("Pagada", compra("1000", "0", EstadoCompra.RECIBIDA).getEstadoPago());
        assertEquals("Pago parcial", compra("1000", "400", EstadoCompra.RECIBIDA).getEstadoPago());
        assertEquals("Sin pagos", compra("1000", "1000", EstadoCompra.RECIBIDA).getEstadoPago());
    }

    /** Al anular, el saldo queda en cero, pero la compra no está "Pagada": está cancelada. */
    @Test
    public void cancelada_noDicePagada() {
        assertEquals("Cancelada", compra("1000", "0", EstadoCompra.CANCELADA).getEstadoPago());
    }

    /** Lo que se le debe al proveedor: el saldo, salvo que la compra se haya anulado. */
    @Test
    public void saldoQueSeDebe_esCeroSiSeAnulo() {
        assertEquals(0, new BigDecimal("400").compareTo(compra("1000", "400", EstadoCompra.RECIBIDA).getSaldoQueSeDebe()));
        Compra anulada = compra("1000", "400", EstadoCompra.CANCELADA);   // conserva un saldo viejo
        assertTrue(anulada.isCancelada());
        assertEquals(0, BigDecimal.ZERO.compareTo(anulada.getSaldoQueSeDebe()));
    }
}
