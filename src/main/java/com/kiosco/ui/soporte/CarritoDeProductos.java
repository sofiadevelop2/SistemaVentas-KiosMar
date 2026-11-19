package com.kiosco.ui.soporte;

import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.math.BigDecimal;
import java.util.function.IntConsumer;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * El carrito de productos, igual en el Punto de Venta y en Nueva Compra: la tarjeta PRODUCTOS con
 * el buscador, "Nuevo (+)" y "Limpiar carrito", un encabezado de columnas y un renglón por producto
 * (nombre, − cantidad +, precio unitario, subtotal y X).
 *
 * Solo arma lo visual. Qué pasa al tocar cada botón lo decide cada pantalla: el Punto de Venta
 * pasa por su presenter (que controla el stock) y Nueva Compra suma o resta en su lista.
 */
public final class CarritoDeProductos {

    // Anchos fijos de las columnas de la derecha: el encabezado y los renglones usan los mismos,
    // así los títulos quedan arriba de sus datos.
    static final int ANCHO_CANTIDAD = 130;
    static final int ANCHO_PRECIO = 110;
    static final int ANCHO_SUBTOTAL = 110;
    static final int ANCHO_QUITAR = 44;

    private CarritoDeProductos() { }

    /**
     * Tarjeta PRODUCTOS: título, la fila buscador · Nuevo (+) · Limpiar carrito, el encabezado de
     * columnas y los renglones (con barra de desplazamiento).
     *
     * @param renglones panel vacío donde la pantalla agrega los renglones (queda en columna)
     */
    public static JPanel tarjeta(JTextField buscador, JButton nuevo, JButton limpiar, JPanel renglones) {
        JPanel card = ColumnaDeCobro.tarjeta();
        card.setLayout(new BorderLayout(0, 8));

        JPanel botones = new JPanel(new BorderLayout(6, 0));
        botones.setOpaque(false);
        botones.add(nuevo, BorderLayout.CENTER);
        botones.add(limpiar, BorderLayout.EAST);
        JPanel herramientas = new JPanel(new BorderLayout(8, 0));
        herramientas.setOpaque(false);
        herramientas.add(buscador, BorderLayout.CENTER);
        herramientas.add(botones, BorderLayout.EAST);

        JPanel cabecera = new JPanel(new BorderLayout(0, 8));
        cabecera.setOpaque(false);
        cabecera.add(ColumnaDeCobro.tituloDeSeccion("PRODUCTOS"), BorderLayout.NORTH);
        cabecera.add(herramientas, BorderLayout.SOUTH);
        card.add(cabecera, BorderLayout.NORTH);

        renglones.setLayout(new BoxLayout(renglones, BoxLayout.Y_AXIS));
        renglones.setBackground(Theme.ROW_BACKGROUND);
        JPanel lista = new JPanel(new BorderLayout());
        lista.add(encabezado(), BorderLayout.NORTH);
        // La lista sigue el ancho visible (sin barra horizontal): las columnas quedan siempre
        // debajo de sus títulos y un nombre largo se corta con "…" en vez de empujar la fila.
        JScrollPane scroll = new JScrollPane(new AnchoDeLaVista(renglones));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        lista.add(scroll, BorderLayout.CENTER);
        lista.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        card.add(lista, BorderLayout.CENTER);
        return card;
    }

    /** Encabezado de columnas: Producto | Cantidad | Precio u. | Subtotal (y el lugar de la X). */
    static JPanel encabezado() {
        JPanel fila = new JPanel(new BorderLayout(5, 0));
        fila.setBackground(Theme.COOL_CREAM);
        fila.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        fila.add(tituloDeColumna("Producto"), BorderLayout.CENTER);
        JPanel derecha = columnasDerecha(
            centrado(tituloDeColumna("Cantidad"), ANCHO_CANTIDAD),
            aLaDerecha(tituloDeColumna("Precio u."), ANCHO_PRECIO),
            aLaDerecha(tituloDeColumna("Subtotal"), ANCHO_SUBTOTAL),
            conAncho(new JLabel(), ANCHO_QUITAR));
        fila.add(derecha, BorderLayout.EAST);
        return fila;
    }

    /**
     * Un renglón: nombre, − cantidad +, precio unitario, subtotal y X.
     *
     * @param menos al tocar "−" (la pantalla decide si con una unidad quita el renglón)
     * @param mas al tocar "+"
     * @param escribirCantidad al escribir una cantidad y pulsar Enter (un texto que no es número se ignora)
     * @param quitar al tocar la X
     */
    public static JPanel renglon(String nombre, int cantidad, BigDecimal precioUnitario, BigDecimal subtotal,
                                 Runnable menos, Runnable mas, IntConsumer escribirCantidad, Runnable quitar) {
        JButton btnMenos = new JButton("−");
        JTextField txtCant = new JTextField(String.valueOf(cantidad), 3);
        txtCant.setHorizontalAlignment(SwingConstants.CENTER);
        JButton btnMas = new JButton("+");
        JButton btnX = new JButton("X");
        Accesibilidad.nombreExplicito(btnMenos, "Restar una unidad de " + nombre);
        Accesibilidad.nombreExplicito(btnMas, "Sumar una unidad de " + nombre);
        Accesibilidad.nombreExplicito(txtCant, "Cantidad de " + nombre);
        Accesibilidad.nombreExplicito(btnX, "Quitar " + nombre);
        btnMenos.addActionListener(e -> menos.run());
        btnMas.addActionListener(e -> mas.run());
        btnX.addActionListener(e -> quitar.run());
        txtCant.addActionListener(e -> {
            String escrito = txtCant.getText().trim();
            // Se vuelve a mostrar la cantidad actual: si la pantalla acepta la nueva, redibuja el renglón.
            txtCant.setText(String.valueOf(cantidad));
            try {
                escribirCantidad.accept(Integer.parseInt(escrito));
            } catch (NumberFormatException ex) { /* no es un número: queda la cantidad actual */ }
        });

        JPanel pCant = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        pCant.setOpaque(false);
        pCant.add(btnMenos); pCant.add(txtCant); pCant.add(btnMas);
        JLabel lblPrecio = new JLabel(Formato.moneda(precioUnitario));
        lblPrecio.setForeground(Theme.TEXT_SECONDARY);
        JLabel lblSub = new JLabel(Formato.moneda(subtotal));

        JPanel fila = new JPanel(new BorderLayout(5, 0));
        fila.setOpaque(false);
        fila.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        fila.add(new JLabel(nombre), BorderLayout.CENTER);
        fila.add(columnasDerecha(conAncho(pCant, ANCHO_CANTIDAD), aLaDerecha(lblPrecio, ANCHO_PRECIO),
            aLaDerecha(lblSub, ANCHO_SUBTOTAL), conAncho(btnX, ANCHO_QUITAR)), BorderLayout.EAST);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, fila.getPreferredSize().height));
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);
        return fila;
    }

    /**
     * Después de redibujar: vuelve la lista arriba de todo, donde está el último producto agregado.
     * Sin esto, la barra quedaba donde estaba y el primer renglón se veía tapado a medias.
     */
    public static void mostrarDesdeArriba(JPanel renglones) {
        renglones.revalidate();
        renglones.repaint();
        JViewport vista = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, renglones);
        if (vista != null) vista.setViewPosition(new Point(0, 0));
    }

    /** Envuelve los renglones para que tomen el ancho de lo visible y queden pegados arriba. */
    private static final class AnchoDeLaVista extends JPanel implements Scrollable {
        AnchoDeLaVista(JPanel renglones) {
            super(new BorderLayout());
            setBackground(Theme.ROW_BACKGROUND);
            add(renglones, BorderLayout.NORTH);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle area, int orientacion, int direccion) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle area, int orientacion, int direccion) { return area.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            // Con pocos renglones ocupa todo el alto (fondo blanco); con muchos, aparece la barra vertical.
            return getParent() instanceof JViewport && getParent().getHeight() > getPreferredSize().height;
        }
    }

    /** Título de columna en negrita, igual que los encabezados de las tablas. */
    private static JLabel tituloDeColumna(String texto) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(Theme.FONT_HEADER);
        etiqueta.setForeground(Theme.TABLE_HEADER_FORE);
        return etiqueta;
    }

    private static JPanel columnasDerecha(JComponent... columnas) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        panel.setOpaque(false);
        for (JComponent componente : columnas) panel.add(componente);
        return panel;
    }

    private static JComponent conAncho(JComponent componente, int ancho) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(componente, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(ancho, componente.getPreferredSize().height));
        return panel;
    }

    private static JComponent centrado(JLabel etiqueta, int ancho) {
        etiqueta.setHorizontalAlignment(SwingConstants.CENTER);
        return conAncho(etiqueta, ancho);
    }

    private static JComponent aLaDerecha(JLabel etiqueta, int ancho) {
        etiqueta.setHorizontalAlignment(SwingConstants.RIGHT);
        return conAncho(etiqueta, ancho);
    }
}
