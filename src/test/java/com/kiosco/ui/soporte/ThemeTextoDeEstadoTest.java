package com.kiosco.ui.soporte;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Los estados se muestran con mayúscula inicial y el resto en minúscula. */
public class ThemeTextoDeEstadoTest {

    @Test
    public void codigosEnMayusculas_seVenConMayusculaInicial() {
        assertEquals("Al día", Theme.textoDeEstado("AL DÍA"));
        assertEquals("Vencida", Theme.textoDeEstado("VENCIDA"));
        assertEquals("Stock bajo", Theme.textoDeEstado("STOCK BAJO"));
        assertEquals("Abierto", Theme.textoDeEstado("ABIERTO"));
    }

    @Test
    public void textosYaEscritos_quedanIgual() {
        assertEquals("Pago parcial", Theme.textoDeEstado("Pago parcial"));
        assertEquals("Vigente", Theme.textoDeEstado("Vigente"));
        assertEquals("", Theme.textoDeEstado(null));
    }
}
