package com.kiosco.ui.soporte;

import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComboBox;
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

    /**
     * Lo que hace cada formulario al empezar a guardar: marca los obligatorios vacíos y, si
     * falta alguno, avisa una sola vez y devuelve false para que no siga.
     */
    public static boolean completos(java.awt.Component padre, JComponent... obligatorios) {
        if (marcarObligatoriosVacios(obligatorios)) return true;
        Avisos.advertencia(padre, "Completá los campos marcados en rojo.");
        return false;
    }

    /** Texto del borde rojo de un obligatorio vacío. */
    public static final String FALTA_COMPLETAR = "Este campo es obligatorio.";

    /**
     * Al apretar Guardar: pinta en rojo TODOS los campos obligatorios que quedaron vacíos (un
     * combo sin elección cuenta como vacío), así se ven de una vez y no de a uno por cada
     * mensaje. Un campo de texto vuelve a la normalidad cuando se escribe en él y se sale; un
     * combo, cuando se elige algo.
     *
     * @return true si todos tienen algo; false si alguno quedó marcado
     */
    public static boolean marcarObligatoriosVacios(JComponent... campos) {
        boolean completos = true;
        for (JComponent campo : campos) {
            boolean vacio = campo instanceof JTextComponent
                ? ((JTextComponent) campo).getText().trim().isEmpty()
                : campo instanceof JComboBox && ((JComboBox<?>) campo).getSelectedItem() == null;
            if (vacio) {
                marcarError(campo, FALTA_COMPLETAR);
                completos = false;
                limpiarAlCompletar(campo);
            } else if (FALTA_COMPLETAR.equals(campo.getToolTipText())) {
                marcarError(campo, null);
            }
        }
        return completos;
    }

    /**
     * Saca el rojo de "obligatorio" apenas el campo tiene algo: al escribir en un texto o al
     * elegir en un combo. Se engancha una sola vez por campo. Un rojo puesto por otro motivo
     * (formato inválido) no se toca: ese lo maneja {@link #validarAlSalir}.
     */
    private static void limpiarAlCompletar(JComponent campo) {
        if (campo.getClientProperty("kiosco.limpiaAlCompletar") != null) return;
        campo.putClientProperty("kiosco.limpiaAlCompletar", Boolean.TRUE);
        Runnable limpiar = () -> {
            boolean lleno = campo instanceof JTextComponent
                ? !((JTextComponent) campo).getText().trim().isEmpty()
                : ((JComboBox<?>) campo).getSelectedItem() != null;
            if (lleno && FALTA_COMPLETAR.equals(campo.getToolTipText())) marcarError(campo, null);
        };
        if (campo instanceof JTextComponent) {
            ((JTextComponent) campo).getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e)  { limpiar.run(); }
                @Override public void removeUpdate(DocumentEvent e)  { limpiar.run(); }
                @Override public void changedUpdate(DocumentEvent e) { limpiar.run(); }
            });
        } else if (campo instanceof JComboBox) {
            ((JComboBox<?>) campo).addActionListener(e -> limpiar.run());
        }
    }

    /** @return true si el campo está marcado con error (lo usan las pruebas). */
    public static boolean tieneError(JComponent campo) {
        return "error".equals(campo.getClientProperty(PROP_BORDE));
    }
}
