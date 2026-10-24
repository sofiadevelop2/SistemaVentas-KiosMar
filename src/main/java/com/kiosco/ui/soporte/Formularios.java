package com.kiosco.ui.soporte;

import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;

/**
 * Comportamiento común de los formularios de alta y edición (clientes, proveedores, categorías,
 * usuarios), para que todos se manejen igual con el teclado:
 * <ul>
 *   <li>{@link #preparar}: al abrir, el cursor queda en el primer campo y la tecla Enter
 *       aprieta "Guardar", así se carga un registro sin tocar el mouse.</li>
 *   <li>{@link #validarAlSalir}: cuando la persona termina de escribir un campo y pasa al
 *       siguiente, se revisa lo escrito. Si está mal, el campo se marca en rojo y el motivo
 *       aparece al pasar el mouse. Es una ayuda: la validación que cuenta sigue siendo la de
 *       "Guardar", que no se reemplaza.</li>
 * </ul>
 * Un campo que la persona no tocó no se marca (no se avisa "obligatorio" a quien solo está
 * pasando de largo con Tab).
 */
public final class Formularios {

    /** Clave de FlatLaf (el aspecto de la aplicación) que dibuja el borde rojo de error. */
    private static final String PROP_BORDE = "JComponent.outline";

    private Formularios() {}

    /**
     * Deja el diálogo listo para teclear: Enter aprieta {@code guardar} y el foco inicial va a
     * {@code primerCampo} cuando la ventana se abre.
     */
    public static void preparar(JDialog dialogo, JButton guardar, JComponent primerCampo) {
        dialogo.getRootPane().setDefaultButton(guardar);
        dialogo.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) {
                primerCampo.requestFocusInWindow();
            }
        });
    }

    /**
     * Revisa el campo al salir de él, pero solo si la persona escribió algo en él.
     *
     * @param validador recibe el texto sin espacios en los extremos y lanza
     *                  {@code IllegalArgumentException} con el motivo si no es válido
     *                  (por ejemplo, un método de {@code ValidationUtils})
     */
    public static void validarAlSalir(JTextComponent campo, Consumer<String> validador) {
        final boolean[] tocado = {false};
        campo.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { tocado[0] = true; }
            @Override public void removeUpdate(DocumentEvent e)  { tocado[0] = true; }
            @Override public void changedUpdate(DocumentEvent e) { tocado[0] = true; }
        });
        campo.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                if (!tocado[0]) return;
                try {
                    validador.accept(campo.getText().trim());
                    marcarError(campo, null);
                } catch (IllegalArgumentException ex) {
                    marcarError(campo, ex.getMessage());
                }
            }
        });
    }

    /**
     * Marca el campo en rojo con el motivo como ayuda emergente, o lo deja normal si
     * {@code motivo} es null.
     */
    public static void marcarError(JComponent campo, String motivo) {
        campo.putClientProperty(PROP_BORDE, motivo == null ? null : "error");
        campo.setToolTipText(motivo);
        campo.repaint();
    }

    /** @return true si el campo está marcado con error (lo usan las pruebas). */
    public static boolean tieneError(JComponent campo) {
        return "error".equals(campo.getClientProperty(PROP_BORDE));
    }
}
