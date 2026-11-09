package com.kiosco.ui.soporte;

import org.junit.Assume;
import org.junit.Test;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.sql.SQLException;

import static org.junit.Assert.*;

/**
 * Una regla de negocio rechazada (dato inválido u operación que no se puede hacer ahora) se
 * muestra como aviso "Atención"; una falla real de la operación, como "Error". Se omite si el
 * entorno no tiene pantalla.
 */
public class UiErroresTest {

    @Test
    public void operacion_reglaDeNegocio_avisaComoAtencion() throws Exception {
        assertEquals("Atención", tituloDelDialogo(new IllegalStateException("Ya existe una caja abierta.")));
        assertEquals("Atención", tituloDelDialogo(new IllegalArgumentException("El monto debe ser mayor a cero.")));
    }

    @Test
    public void operacion_fallaDeBase_avisaComoError() throws Exception {
        assertEquals("Error", tituloDelDialogo(new SQLException("se cortó la conexión")));
    }

    /** Llama a UiErrores.operacion con la excepción y devuelve el título del diálogo que abre. */
    private static String tituloDelDialogo(Exception e) throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        JFrame[] marco = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            marco[0] = new JFrame("prueba");
            marco[0].setSize(400, 300);
            marco[0].setVisible(true);
        });
        try {
            // El diálogo es modal: se abre aparte para no trabar el test.
            SwingUtilities.invokeLater(() -> UiErrores.operacion(marco[0].getContentPane(), "probar", e));
            JDialog ventana = esperarDialogoDe(marco[0]);
            assertNotNull("Tiene que aparecer un diálogo", ventana);
            String titulo = ventana.getTitle();
            SwingUtilities.invokeAndWait(ventana::dispose);
            return titulo;
        } finally {
            SwingUtilities.invokeAndWait(() -> marco[0].dispose());
        }
    }

    /**
     * Busca, durante unos segundos, un diálogo visible que pertenezca a esa ventana (y no uno
     * que haya quedado abierto de otro test).
     */
    private static JDialog esperarDialogoDe(JFrame duenio) throws Exception {
        for (int intento = 0; intento < 50; intento++) {
            for (Window ventana : Window.getWindows()) {
                if (ventana instanceof JDialog && ventana.isShowing() && ventana.getOwner() == duenio) {
                    return (JDialog) ventana;
                }
            }
            Thread.sleep(100);
        }
        return null;
    }
}
