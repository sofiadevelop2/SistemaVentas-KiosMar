package com.kiosco.model;

import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Límite de crédito de la cuenta corriente: en cero significa "sin tope" (así nace la cuenta de
 * todo cliente), así que una deuda sin tope nunca está "EXCEDIDA". No necesita base de datos.
 */
public class CuentaCorrienteLimiteTest {

    private static CuentaCorriente cuenta(String limite, String deuda) {
        CuentaCorriente cuenta = new CuentaCorriente();
        cuenta.setActiva(true);
        cuenta.setLimiteCredito(new BigDecimal(limite));
        cuenta.setSaldoDeuda(new BigDecimal(deuda));
        return cuenta;
    }

    @Test
    public void limiteCero_esSinTope_yLaDeudaNoLaExcede() {
        CuentaCorriente cuenta = cuenta("0", "500");
        assertFalse(cuenta.tieneTope());
        assertNull("Sin tope no hay un disponible que mostrar", cuenta.getCreditoDisponible());
        assertEquals("CON DEUDA", cuenta.getEstado());
    }

    @Test
    public void conTope_deudaMayorAlLimite_estaExcedida() {
        CuentaCorriente cuenta = cuenta("1000", "1200");
        assertTrue(cuenta.tieneTope());
        assertEquals(0, new BigDecimal("-200").compareTo(cuenta.getCreditoDisponible()));
        assertEquals("EXCEDIDA", cuenta.getEstado());
    }

    @Test
    public void conTope_dentroDelLimite_muestraLoQueQueda() {
        CuentaCorriente cuenta = cuenta("1000", "300");
        assertEquals(0, new BigDecimal("700").compareTo(cuenta.getCreditoDisponible()));
        assertEquals("CON DEUDA", cuenta.getEstado());
    }

    @Test
    public void sinTopeNiDeuda_estaAlDia() {
        assertEquals("AL DÍA", cuenta("0", "0").getEstado());
    }
}
