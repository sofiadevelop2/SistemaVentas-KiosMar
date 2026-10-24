package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.JButton;

import static org.junit.Assert.*;

/** Barra de acciones de los listados: datos unidos con "·", etiqueta de alerta solo cuando hay algo y los datos a la derecha de los botones. */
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
    public void datos_quedanALaDerechaDeLosBotones() {
        BarraResumen b = new BarraResumen();
        JButton nuevo = new JButton("Nuevo");
        JButton reset = new JButton("Reset Pass");
        b.agregarAccion(nuevo);
        b.agregarAccion(reset);
        b.setDatos("5 usuarios");
        b.setSize(2000, 60);
        acomodar(b); // sin ventana, validate() no baja a los paneles internos
        javax.swing.JLabel datos = buscarEtiqueta(b, "5 usuarios");
        assertNotNull(datos);
        java.awt.Point pDatos = javax.swing.SwingUtilities.convertPoint(datos.getParent(), datos.getLocation(), b);
        java.awt.Point pReset = javax.swing.SwingUtilities.convertPoint(reset.getParent(), reset.getLocation(), b);
        java.awt.Point pNuevo = javax.swing.SwingUtilities.convertPoint(nuevo.getParent(), nuevo.getLocation(), b);
        assertTrue("Los botones mantienen su orden", pNuevo.x < pReset.x);
        assertTrue("Los datos van después del último botón", pReset.x + reset.getWidth() < pDatos.x);
        assertTrue("Los datos quedan pegados a la esquina derecha",
            b.getWidth() - (pDatos.x + datos.getWidth()) < 40);
    }

    private static void acomodar(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component hijo : c.getComponents())
            if (hijo instanceof java.awt.Container) acomodar((java.awt.Container) hijo);
    }

    private static javax.swing.JLabel buscarEtiqueta(java.awt.Container c, String texto) {
        for (java.awt.Component hijo : c.getComponents()) {
            if (hijo instanceof javax.swing.JLabel && texto.equals(((javax.swing.JLabel) hijo).getText()))
                return (javax.swing.JLabel) hijo;
            if (hijo instanceof java.awt.Container) {
                javax.swing.JLabel l = buscarEtiqueta((java.awt.Container) hijo, texto);
                if (l != null) return l;
            }
        }
        return null;
    }
}
