package com.kiosco.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.math.BigDecimal;

import org.junit.Test;

/**
 * Pruebas de {@code Formato.parsearImporte} e {@code importeOCero}: lectura de importes escritos a mano, con coma o
 * punto decimal y con punto de miles. No necesita base de datos.
 */
public class FormatoTest {

    /** Coma y punto decimal dan el mismo valor; "1.500,50" es el formato argentino con miles. */
    @Test
    public void parsearImporte_aceptaComaPuntoYMiles() {
        assertEquals(new BigDecimal("1500.50"), Formato.parsearImporte("1500,50"));
        assertEquals(new BigDecimal("1500.50"), Formato.parsearImporte("1500.50"));
        assertEquals(new BigDecimal("1500.50"), Formato.parsearImporte(" 1.500,50 "));
        assertEquals(new BigDecimal("2000"), Formato.parsearImporte("2000"));
    }

    /** Sin coma, un punto que separa grupos de 3 cifras es de miles ("1.500" = 1500); si no, es decimal. */
    @Test
    public void parsearImporte_puntoDeMilesSinComa() {
        assertEquals(new BigDecimal("1500"), Formato.parsearImporte("1.500"));
        assertEquals(new BigDecimal("12500000"), Formato.parsearImporte("12.500.000"));
        assertEquals(new BigDecimal("1.5"), Formato.parsearImporte("1.5"));
        assertEquals(new BigDecimal("1500.50"), Formato.parsearImporte("1500.50"));
        assertEquals(new BigDecimal("1500.500"), Formato.parsearImporte("1500.500"));
    }

    /** Texto vacío, nulo o no numérico se rechaza con NumberFormatException. */
    @Test
    public void parsearImporte_rechazaTextoInvalido() {
        for (String malo : new String[] {null, "", "  ", "abc", "12,3,4x"}) {
            try {
                Formato.parsearImporte(malo);
                fail("Debería rechazar: " + malo);
            } catch (NumberFormatException esperado) {
                // correcto
            }
        }
    }

    /**
     * Mientras se tipea un monto: el formato argentino con punto de miles se lee bien, y lo
     * vacío o inválido cuenta como cero. Antes las pantallas de cobro leían "1.500,50" como 0.
     */
    @Test
    public void importeOCero_leeMilesYDaCeroSiNoEsNumero() {
        assertEquals(new BigDecimal("1500.50"), Formato.importeOCero("1.500,50"));
        assertEquals(new BigDecimal("200"), Formato.importeOCero("200"));
        assertEquals(BigDecimal.ZERO, Formato.importeOCero(""));
        assertEquals(BigDecimal.ZERO, Formato.importeOCero("abc"));
        assertEquals(BigDecimal.ZERO, Formato.importeOCero(null));
    }

    /** Un negativo lleva el signo antes del símbolo: "-$500,00" (diagnóstico R2-03). */
    @Test
    public void moneda_negativo_conElSignoAdelante() {
        assertEquals("-$500,00", Formato.moneda(new java.math.BigDecimal("-500")));
        assertEquals("-$1.234,50", Formato.moneda(-1234.5));
        assertEquals("$0,00", Formato.moneda((java.math.BigDecimal) null));
        assertEquals("$200,00", Formato.moneda(new java.math.BigDecimal("200")));
    }
}
