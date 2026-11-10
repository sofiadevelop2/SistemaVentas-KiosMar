package com.kiosco.ui.soporte;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JTextField;

/**
 * Piezas de la columna de cobro (total, formas de pago, abonado, saldo y botón principal).
 *
 * <p>La usan el Punto de Venta y Nueva Compra, así las dos pantallas se ven igual sin copiar
 * código: una tarjeta blanca, títulos chicos en mayúscula, importes en negrita a la derecha y
 * una fila "Forma [monto] X" por cada forma de pago elegida.</p>
 */
public final class ColumnaDeCobro {

    private ColumnaDeCobro() { }

    /** Tarjeta blanca con borde suave, donde se apilan las filas (con {@code BoxLayout} vertical). */
    public static JPanel tarjeta() {
        JPanel p = new JPanel();
        p.setBackground(Theme.CARD_WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        return p;
    }

    /** Título chico en gris ("FORMA DE PAGO", "ABONADO:"). */
    public static JLabel tituloDeSeccion(String t) {
        JLabel l = new JLabel(t);
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setForeground(Theme.TEXT_SECONDARY);
        return l;
    }

    /** Importe en negrita, del tamaño y color pedidos. */
    public static JLabel etiquetaDeValor(String t, int size, Color c) {
        JLabel l = new JLabel(t);
        l.setFont(new Font("Segoe UI", Font.BOLD, size));
        l.setForeground(c);
        return l;
    }

    /** Fila con el título a la izquierda y el valor a la derecha. */
    public static JComponent filaEtiquetaValor(JComponent cap, JComponent val) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        p.add(cap, BorderLayout.WEST);
        p.add(val, BorderLayout.EAST);
        return p;
    }

    /** Deja un componente pegado a la izquierda, con su alto natural. */
    public static JComponent alinearIzquierda(JComponent c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height + 4));
        p.add(c, BorderLayout.WEST);
        return p;
    }

    /** Línea fina horizontal. */
    public static JComponent separador() {
        JSeparator s = new JSeparator();
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        s.setForeground(Theme.BORDER_LIGHT);
        return s;
    }

    /** Agrega una fila a la tarjeta, alineada a la izquierda como las demás. */
    public static void agregarFila(JPanel box, JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(c);
    }

    /**
     * Fila de una forma de pago: su nombre, el campo del monto (a la derecha) y el botón para quitarla.
     * El botón usa la letra "X": el símbolo ✕ no está en todas las fuentes y se ve como un cuadrado.
     */
    public static JPanel filaDeFormaDePago(String nombre, JTextField monto, JButton quitar) {
        monto.setHorizontalAlignment(JTextField.RIGHT);
        quitar.setMargin(new Insets(0, 6, 0, 6));
        Accesibilidad.nombreExplicito(monto, "Monto " + nombre);
        Accesibilidad.nombreExplicito(quitar, "Quitar forma de pago " + nombre);
        JLabel lbl = new JLabel(nombre);
        lbl.setLabelFor(monto);
        lbl.setPreferredSize(new Dimension(95, 22));
        JPanel fila = new JPanel(new BorderLayout(6, 0));
        fila.setOpaque(false);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);
        fila.add(lbl, BorderLayout.WEST);
        fila.add(monto, BorderLayout.CENTER);
        fila.add(quitar, BorderLayout.EAST);
        return fila;
    }
}
