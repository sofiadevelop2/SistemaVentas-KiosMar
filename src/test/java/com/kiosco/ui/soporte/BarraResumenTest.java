package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.JButton;

import static org.junit.Assert.*;

/** Barra de acciones de los listados: datos unidos con "·", etiqueta de alerta solo cuando hay algo y botones antes de los datos. */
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

    @Test
    public void botones_vanAntesDeLosDatos_enElOrdenAgregado() {
        BarraResumen b = new BarraResumen();
        JButton nuevo = new JButton("Nuevo");
        JButton reset = new JButton("Reset Pass");
        b.agregarAccion(nuevo);
        b.agregarAccion(reset);
        b.setDatos("5 usuarios");
        b.setSize(2000, 40);
        b.doLayout();
        javax.swing.JLabel datos = null;
        for (java.awt.Component c : b.getComponents())
            if (c instanceof javax.swing.JLabel && "5 usuarios".equals(((javax.swing.JLabel) c).getText()))
                datos = (javax.swing.JLabel) c;
        assertNotNull(datos);
        assertTrue(nuevo.getX() < reset.getX());
        assertTrue("Los datos siguen al último botón", reset.getX() < datos.getX());
    }
}
