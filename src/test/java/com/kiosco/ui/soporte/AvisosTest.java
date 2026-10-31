package com.kiosco.ui.soporte;

import org.junit.Assume;
import org.junit.Test;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Window;

import static org.junit.Assert.*;

/**
 * Prueba que el aviso de éxito de {@code Avisos} abre una ventana "Listo" con el mensaje, que
 * espera a que la cierren. Se omite si el entorno no tiene pantalla.
 */
public class AvisosTest {

    @Test
    public void exito_abreUnaVentanaListo() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        JFrame[] marco = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            marco[0] = new JFrame("prueba");
            marco[0].setSize(400, 300);
            marco[0].setVisible(true);
        });
        try {
            // La ventana es modal (espera el "Aceptar"): se abre aparte para no trabar el test.
            SwingUtilities.invokeLater(() -> Avisos.exito(marco[0].getContentPane(), "Cliente guardado."));

            JDialog ventana = esperarVentana("Listo");
            assertNotNull("Tiene que aparecer la ventana \"Listo\"", ventana);
            SwingUtilities.invokeAndWait(ventana::dispose);
        } finally {
            SwingUtilities.invokeAndWait(() -> marco[0].dispose());
        }
    }

    /** Busca, durante unos segundos, un diálogo visible con ese título. */
    private static JDialog esperarVentana(String titulo) throws Exception {
        for (int intento = 0; intento < 50; intento++) {
            for (Window ventana : Window.getWindows()) {
                if (ventana instanceof JDialog && ventana.isShowing()
                        && titulo.equals(((JDialog) ventana).getTitle())) {
                    return (JDialog) ventana;
                }
            }
            Thread.sleep(100);
        }
        return null;
    }
}
