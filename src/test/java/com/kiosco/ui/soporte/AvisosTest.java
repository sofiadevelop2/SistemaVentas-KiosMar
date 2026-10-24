package com.kiosco.ui.soporte;

import org.junit.Assume;
import org.junit.Test;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;

/**
 * Prueba que el cartel de éxito de {@code Avisos} se puede mostrar sin errores, tanto sobre
 * una ventana visible como sin padre. Los diálogos modales ({@code info}, {@code advertencia},
 * {@code error}) no se prueban acá porque esperan a que alguien los cierre.
 * Se omite si el entorno no tiene pantalla.
 */
public class AvisosTest {

    /** Con una ventana visible el cartel se arma y se ubica sin lanzar excepciones. */
    @Test
    public void exito_sobreVentanaVisible_noFalla() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        final JFrame[] marco = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            marco[0] = new JFrame("prueba");
            marco[0].setSize(400, 300);
            marco[0].setVisible(true);
        });
        try {
            SwingUtilities.invokeAndWait(() -> Avisos.exito(marco[0].getContentPane(), "Cliente guardado."));
        } finally {
            SwingUtilities.invokeAndWait(() -> marco[0].dispose());
        }
    }

    /** Sin padre (o con padre oculto) no hace nada y no falla. */
    @Test
    public void exito_sinPadre_noFalla() throws Exception {
        SwingUtilities.invokeAndWait(() -> Avisos.exito(null, "Listo"));
        SwingUtilities.invokeAndWait(() -> Avisos.exito(new JFrame(), "Listo"));
    }
}
