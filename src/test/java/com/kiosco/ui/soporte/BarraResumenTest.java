package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.JButton;

import static org.junit.Assert.*;

/** Pie común de los listados: datos unidos con "·" y etiqueta de alerta solo cuando hay algo. */
public class BarraResumenTest {

    @Test
    public void datos_seUnenConPuntoMedio() {
        BarraResumen b = new BarraResumen();
        b.setDatos("43 productos", "0 sin stock", "2 bajo mínimo");
        assertEquals("43 productos  ·  0 sin stock  ·  2 bajo mínimo", b.getDatos());
    }

    @Test
    public void alerta_seMuestraSoloConTexto() {
        BarraResumen b = new BarraResumen();
        assertNull("Sin alerta al crearla", b.getAlerta());
        b.setAlerta("13 anuladas");
        assertEquals("13 anuladas", b.getAlerta());
        b.setAlerta(null);
        assertNull("Con null se oculta", b.getAlerta());
        b.setAlerta("");
        assertNull("Con texto vacío se oculta", b.getAlerta());
    }

    @Test
    public void acciones_quedanDentroDeLaBarra() {
        BarraResumen b = new BarraResumen();
        JButton anular = new JButton("Anular");
        b.agregarAccion(anular);
        assertTrue(javax.swing.SwingUtilities.isDescendingFrom(anular, b));
    }
}
