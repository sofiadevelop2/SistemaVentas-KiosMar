package com.kiosco.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.Test;

/**
 * Pruebas de la regla que fija la fecha de vencimiento del fiado
 * ({@code CuentaCorriente.vencimientoTrasMovimiento}). No usan base de datos.
 */
public class CuentaCorrienteVencimientoTest {

    private static BigDecimal n(String v) { return new BigDecimal(v); }

    /** Al empezar la deuda (saldo 0 -> positivo) la fecha es hoy más el plazo. */
    @Test
    public void deudaNueva_fijaHoyMasPlazo() {
        assertEquals(LocalDate.now().plusDays(30),
            CuentaCorriente.vencimientoTrasMovimiento(n("0"), n("500"), null, 30));
    }

    /** Si ya se debía, otro fiado o un pago parcial no mueven la fecha de la deuda más vieja. */
    @Test
    public void deudaEnCurso_noMueveLaFecha() {
        LocalDate original = LocalDate.now().plusDays(5);
        assertEquals(original, CuentaCorriente.vencimientoTrasMovimiento(n("500"), n("800"), original, 30));
        assertEquals(original, CuentaCorriente.vencimientoTrasMovimiento(n("800"), n("300"), original, 30));
    }

    /** Al saldar la cuenta no hay vencimiento. */
    @Test
    public void cuentaSaldada_borraLaFecha() {
        assertNull(CuentaCorriente.vencimientoTrasMovimiento(n("300"), n("0"), LocalDate.now(), 30));
    }

    /** Una deuda anterior a esta regla (sin fecha) se completa con hoy más el plazo. */
    @Test
    public void deudaSinFecha_seCompleta() {
        assertEquals(LocalDate.now().plusDays(15),
            CuentaCorriente.vencimientoTrasMovimiento(n("300"), n("400"), null, 15));
    }
}
