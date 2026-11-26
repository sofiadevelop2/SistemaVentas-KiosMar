package com.kiosco.ui.soporte;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JTextField;
import javax.swing.JToggleButton;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA la columna de cobro: total, formas de pago, abonado y el botón principal.
//
// Las piezas de la columna de cobro (total, formas de pago, abonado, saldo y el botón principal),
// iguales en Ventas y en Nueva Compra.
// Ejemplo de fila de pago: "Efectivo [ 1.000,00 ] X".
//
// Quién lo usa: CarritoDeProductos, NuevaCompraFrame, PointOfSaleFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// ═══════════════════════════════════════════════════════════════════════════════
public final class ColumnaDeCobro {

    private ColumnaDeCobro() { }

    // Tarjeta blanca con borde suave, donde se apilan las filas (con BoxLayout vertical).
    public static JPanel tarjeta() {
        JPanel panel = new JPanel();
        panel.setBackground(Theme.CARD_WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        return panel;
    }

    // Columna de cobro completa: arriba lo que se va completando (importes, descuento, formas de
    // pago) y abajo, siempre fijo al pie, lo abonado, el vuelto o saldo y el botón principal.
    // Así el botón queda en el mismo lugar en Venta y en Compra, por más formas que se agreguen.
    public static JPanel columna(JPanel arriba, JPanel pie) {
        arriba.setOpaque(false);
        pie.setOpaque(false);
        JPanel pegadoArriba = new JPanel(new BorderLayout());
        pegadoArriba.setOpaque(false);
        pegadoArriba.add(arriba, BorderLayout.NORTH);
        JPanel col = tarjeta();
        col.setLayout(new BorderLayout(0, 12));
        col.add(pegadoArriba, BorderLayout.CENTER);
        col.add(pie, BorderLayout.SOUTH);
        return col;
    }

    // Panel transparente que apila sus filas de arriba hacia abajo (para armar una columna).
    public static JPanel pila() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    // Botón principal de la columna (COBRAR, Registrar compra): oscuro, a todo el ancho y de 48 px de alto.
    public static JButton botonPrincipal(String texto) {
        JButton boton = new JButton(texto);
        Theme.primary(boton);
        boton.setFont(Theme.FONT_DESTACADO);
        boton.setPreferredSize(new Dimension(0, 48));
        boton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        boton.setEnabled(false); // se habilita cuando hay algo que cobrar o registrar
        return boton;
    }

    // Botón de una forma de pago (Efectivo, Transferencia / QR, Fiado, A cuenta), igual en Venta y
    // Compra. Con poco margen interno, para que entren tres en la fila sin cortar el texto.
    public static JToggleButton botonDeFormaDePago(String texto) {
        JToggleButton boton = new JToggleButton(texto);
        boton.setMargin(new Insets(2, 4, 2, 4));
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return boton;
    }

    // Título chico en gris ("FORMA DE PAGO", "ABONADO:").
    public static JLabel tituloDeSeccion(String texto) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(new Font("Segoe UI", Font.BOLD, 11));
        etiqueta.setForeground(Theme.TEXT_SECONDARY);
        return etiqueta;
    }

    // Importe en negrita, del tamaño y color pedidos. Ejemplo: el total, grande y oscuro; el saldo, en rojo.
    public static JLabel etiquetaDeValor(String texto, int size, Color color) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(new Font("Segoe UI", Font.BOLD, size));
        etiqueta.setForeground(color);
        return etiqueta;
    }

    // Fila con el título a la izquierda y el valor a la derecha.
    // Ejemplo: "TOTAL:                $3.000,00".
    public static JComponent filaEtiquetaValor(JComponent cap, JComponent val) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        panel.add(cap, BorderLayout.WEST);
        panel.add(val, BorderLayout.EAST);
        return panel;
    }

    // Deja un componente pegado a la izquierda, con su alto natural.
    public static JComponent alinearIzquierda(JComponent componente) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, componente.getPreferredSize().height + 4));
        panel.add(componente, BorderLayout.WEST);
        return panel;
    }

    // Línea fina horizontal.
    public static JComponent separador() {
        JSeparator separador = new JSeparator();
        separador.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        separador.setForeground(Theme.BORDER_LIGHT);
        return separador;
    }

    // Agrega una fila a la tarjeta, alineada a la izquierda como las demás.
    public static void agregarFila(JPanel box, JComponent componente) {
        componente.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(componente);
    }

    // Fila de una forma de pago: su nombre, el campo del monto (a la derecha) y el botón para quitarla.
    // El botón usa la letra "X": el símbolo ✕ no está en todas las fuentes y se ve como un cuadrado.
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
