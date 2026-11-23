package com.kiosco.constants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Lo que ve el usuario en lugar del código guardado en la base. */
public class EstadoVentaTest {

    @Test
    public void activaSeVeVigente_yAnuladaComoAnulada() {
        assertEquals("Vigente", EstadoVenta.etiqueta(EstadoVenta.ACTIVA));
        assertEquals("Anulada", EstadoVenta.etiqueta(EstadoVenta.ANULADA));
        assertEquals("-", EstadoVenta.etiqueta(null));
        // Vigente en $0: se devolvió todo.
        assertEquals("Devuelta", EstadoVenta.etiqueta(EstadoVenta.ACTIVA, java.math.BigDecimal.ZERO));
        assertEquals("Vigente", EstadoVenta.etiqueta(EstadoVenta.ACTIVA, new java.math.BigDecimal("1500")));
        assertEquals("Anulada", EstadoVenta.etiqueta(EstadoVenta.ANULADA, java.math.BigDecimal.ZERO));
    }
}
