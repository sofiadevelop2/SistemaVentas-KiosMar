package com.kiosco.ui.soporte;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Punto único para los avisos al usuario que no son errores del sistema.
 * <p>
 * Las pantallas llaman acá en lugar de armar cada una su {@code JOptionPane}, así todos los
 * avisos se ven igual y el criterio queda en un solo lugar:
 * <ul>
 *   <li>{@link #exito}: confirma que algo salió bien ("Cliente guardado"). Es un cartel
 *       discreto que aparece abajo, se va solo a los pocos segundos y <b>no frena el
 *       trabajo</b>: no hay que apretar "Aceptar" después de cada guardado.</li>
 *   <li>{@link #info}: información que la persona tiene que leer con calma (una ruta de
 *       archivo, una diferencia de caja). Es un diálogo que espera a que se cierre.</li>
 *   <li>{@link #advertencia}: el usuario tiene que corregir algo (dato faltante o inválido,
 *       regla del negocio). Diálogo con ícono de advertencia.</li>
 *   <li>{@link #error}: algo salió mal. Para fallas de la operación conviene
 *       {@link UiErrores}, que además deja el detalle en el log.</li>
 * </ul>
 * El cartel de éxito se muestra sobre la ventana principal (la raíz de la cadena de ventanas),
 * no sobre el diálogo que lo pidió, para que siga visible aunque ese diálogo se cierre justo
 * después de avisar. Si no hay pantalla (pruebas sin entorno gráfico) no hace nada.
 */
public final class Avisos {

    /** Cuánto dura a la vista el cartel de éxito, en milisegundos. */
    private static final int DURACION_MS = 2800;

    private Avisos() {}

    /**
     * Confirma sin interrumpir que una acción salió bien. Se cierra solo; un clic también lo cierra.
     *
     * @param padre   componente desde el que se pide (puede ser null)
     * @param mensaje texto corto, una línea
     */
    public static void exito(Component padre, String mensaje) {
        if (GraphicsEnvironment.isHeadless()) return;
        Runnable mostrar = () -> mostrarCartel(padre, mensaje);
        if (SwingUtilities.isEventDispatchThread()) mostrar.run();
        else SwingUtilities.invokeLater(mostrar);
    }

    /** Información que hay que leer: diálogo que espera a que se cierre. */
    public static void info(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Información", JOptionPane.INFORMATION_MESSAGE);
    }

    /** El usuario tiene que corregir o decidir algo; el motivo va en el mensaje. */
    public static void advertencia(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Atención", JOptionPane.WARNING_MESSAGE);
    }

    /** Algo salió mal. Para fallas de una operación usar {@link UiErrores#operacion}. */
    public static void error(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Error", JOptionPane.ERROR_MESSAGE);
    }

    /** Arma el cartel y lo ubica abajo y al centro de la ventana raíz. */
    private static void mostrarCartel(Component padre, String mensaje) {
        Window raiz = padre != null ? SwingUtilities.getWindowAncestor(padre) : null;
        while (raiz != null && raiz.getOwner() != null) raiz = raiz.getOwner();
        if (raiz == null || !raiz.isShowing()) return;

        JWindow cartel = new JWindow(raiz);
        cartel.setFocusableWindowState(false); // no le roba el foco al formulario
        JLabel texto = new JLabel(Theme.OK + "  " + mensaje);
        texto.setForeground(Color.WHITE);
        texto.setFont(Theme.FONT_HEADER);
        JPanel caja = new JPanel(new java.awt.BorderLayout());
        caja.setBackground(Theme.BTN_PRIMARY_BG);
        caja.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        caja.add(texto, java.awt.BorderLayout.CENTER);
        cartel.setContentPane(caja);
        cartel.pack();
        Dimension d = cartel.getSize();
        cartel.setLocation(raiz.getX() + (raiz.getWidth() - d.width) / 2,
                           raiz.getY() + raiz.getHeight() - d.height - 48);

        Timer cierre = new Timer(DURACION_MS, e -> cartel.dispose());
        cierre.setRepeats(false);
        caja.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { cierre.stop(); cartel.dispose(); }
        });
        cartel.setVisible(true);
        cierre.start();
    }
}
