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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Lo que tienen igual los formularios de alta y edición (clientes, proveedores, categorías, usuarios).
// - preparar: al abrir, el cursor va al primer campo y Enter aprieta "Guardar".
// - validarAlSalir: al pasar al campo siguiente se revisa lo escrito; si está mal, el campo se
//   pone rojo y el motivo aparece al pasar el mouse. Ejemplo: DNI "12.345" → rojo, "solo números".
// Es una ayuda: la revisión que vale es la de "Guardar". Un campo que no se tocó no se marca.
//
// Quién lo usa: CategoriaDialog, ClienteDialog, NuevaCompraFrame, ProductoEditFrame, ProductoRapidoDialog y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - @Override: "esta versión reemplaza a la de la clase madre".
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class Formularios {

    // Clave de FlatLaf (el aspecto de la aplicación) que dibuja el borde rojo de error.
    private static final String PROP_BORDE = "JComponent.outline";

    private Formularios() {}

    // Deja el formulario listo para escribir: al abrir, el cursor va al primer campo, y Enter aprieta "Guardar".
    // Ejemplo: Nuevo Cliente se abre con el cursor en "Nombre".
    public static void preparar(JDialog dialogo, JButton guardar, JComponent primerCampo) {
        dialogo.getRootPane().setDefaultButton(guardar);
        dialogo.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) {
                primerCampo.requestFocusInWindow();
            }
        });
    }

    // Revisa el campo al salir de él, solo si se escribió algo.
    // Ejemplo: en DNI se escribe "12.345" y se pasa al siguiente → el campo se pone rojo y, con el mouse
    // encima, dice el motivo.
    // 1) Anotar si se escribió algo.
    // 2) Al salir: si está bien, sacar el rojo; si no, ponerlo con el motivo.
    // validador = recibe el texto (sin espacios a los costados) y da error con el motivo si está mal.
    public static void validarAlSalir(JTextComponent campo, Consumer<String> validador) {
        // 1) ¿Se escribió algo?
        final boolean[] tocado = {false};
        campo.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { tocado[0] = true; }
            @Override public void removeUpdate(DocumentEvent e)  { tocado[0] = true; }
            @Override public void changedUpdate(DocumentEvent e) { tocado[0] = true; }
        });
        // 2) Al salir, revisar.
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

    // Pone el campo en rojo, con el motivo al pasar el mouse; con motivo null, lo deja normal.
    // Ejemplo: marcarError(txtEmail, "El formato del Email es incorrecto.").
    public static void marcarError(JComponent campo, String motivo) {
        campo.putClientProperty(PROP_BORDE, motivo == null ? null : "error");
        campo.setToolTipText(motivo);
        campo.repaint();
    }

    // Lo primero que hace "Guardar": marca los obligatorios vacíos y, si falta alguno, avisa una vez
    // ("Completá los campos marcados en rojo.") y devuelve false para que no siga.
    public static boolean completos(java.awt.Component padre, JComponent... obligatorios) {
        if (marcarObligatoriosVacios(obligatorios)) return true;
        Avisos.advertencia(padre, "Completá los campos marcados en rojo.");
        return false;
    }

    // Texto del borde rojo de un obligatorio vacío.
    public static final String FALTA_COMPLETAR = "Este campo es obligatorio.";

    // Al apretar Guardar: pinta en rojo TODOS los obligatorios vacíos juntos (un combo sin elegir
    // cuenta como vacío), así se ven de una vez y no de a uno.
    // Ejemplo: faltan Nombre y Teléfono → los dos en rojo.
    // Se sacan solos: un texto al escribir, un combo al elegir.
    // Devuelve true si todos tienen algo.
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

    // Saca el rojo de "obligatorio" apenas el campo tiene algo (al escribir o al elegir). Se engancha
    // una sola vez por campo. Un rojo por otro motivo (por ejemplo, email mal escrito) no lo toca:
    // ese lo maneja validarAlSalir.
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

    // true si el campo está marcado con error (lo usan las pruebas).
    public static boolean tieneError(JComponent campo) {
        return "error".equals(campo.getClientProperty(PROP_BORDE));
    }
}
