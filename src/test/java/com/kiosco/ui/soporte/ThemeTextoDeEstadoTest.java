package com.kiosco.ui.soporte;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/**
 * Los estados se muestran con mayúscula inicial y el resto en minúscula, y cada estado de una
 * compra o venta tiene el color de su badge.
 */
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

    @Test
    public void estadosDeCompraYVenta_tienenSuColorDeBadge() {
        assertArrayEquals(new java.awt.Color[]{Theme.BADGE_WARNING_BG, Theme.BADGE_WARNING_TEXT}, Theme.coloresPara("Pago parcial"));
        assertArrayEquals(new java.awt.Color[]{Theme.BADGE_DANGER_BG, Theme.BADGE_DANGER_TEXT}, Theme.coloresPara("Sin pagos"));
        assertArrayEquals(new java.awt.Color[]{Theme.BADGE_NEUTRAL_BG, Theme.BADGE_NEUTRAL_TEXT}, Theme.coloresPara("Cancelada"));
        assertArrayEquals(new java.awt.Color[]{Theme.BADGE_ACTIVE_BG, Theme.BADGE_ACTIVE_TEXT}, Theme.coloresPara("Pagada"));
        assertArrayEquals(new java.awt.Color[]{Theme.BADGE_ACTIVE_BG, Theme.BADGE_ACTIVE_TEXT}, Theme.coloresPara("Vigente"));
    }
}
