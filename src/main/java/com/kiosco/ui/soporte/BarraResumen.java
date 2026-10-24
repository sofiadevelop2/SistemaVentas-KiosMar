package com.kiosco.ui.soporte;

import javax.swing.*;
import java.awt.*;

/**
 * Pie de las pantallas de listado, igual en todas: a la izquierda los datos del listado en gris
 * ("1019 ventas · Facturado $4.659.700,00") y, si hay algo que revisar, una etiqueta con fondo
 * de color ("13 anuladas"); a la derecha los botones que actúan sobre la fila elegida.
 *
 * <p>Reemplaza los rótulos que cada pantalla armaba a su manera (separadores "|" y "·"
 * mezclados, renglones en rojo y negrita, avisos sueltos sobre la tabla).</p>
 */
public class BarraResumen extends JPanel {

    private final JLabel lblDatos = new JLabel(" ");
    private final Etiqueta etiquetaAlerta = new Etiqueta();
    private final JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

    public BarraResumen() {
        super(new BorderLayout());
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(6, 10, 6, 6)));

        lblDatos.setFont(Theme.FONT_BASE);
        lblDatos.setForeground(Theme.TEXT_SECONDARY);
        etiquetaAlerta.setVisible(false);

        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        izquierda.setOpaque(false);
        izquierda.add(lblDatos);
        izquierda.add(Box.createHorizontalStrut(12));
        izquierda.add(etiquetaAlerta);

        acciones.setOpaque(false);
        add(izquierda, BorderLayout.WEST);
        add(acciones, BorderLayout.EAST);
    }

    /** Datos del listado, unidos con " · " (ej. "43 productos", "2 bajo mínimo"). */
    public void setDatos(String... partes) {
        lblDatos.setText(String.join("  ·  ", partes));
    }

    /** Texto de los datos tal como se ve (para tests). */
    public String getDatos() {
        return lblDatos.getText();
    }

    /** Muestra la etiqueta de alerta con ese texto; con null o vacío la oculta. */
    public void setAlerta(String texto) {
        boolean hay = texto != null && !texto.isEmpty();
        etiquetaAlerta.setText(hay ? texto : "");
        etiquetaAlerta.setVisible(hay);
    }

    /** Texto de la alerta, o null si no hay ninguna a la vista (para tests). */
    public String getAlerta() {
        return etiquetaAlerta.isVisible() ? etiquetaAlerta.getText() : null;
    }

    /** Agrega un botón a la derecha, en el orden en que se llama. */
    public void agregarAccion(JComponent boton) {
        acciones.add(boton);
    }

    /** Etiqueta con fondo amarillo suave y bordes redondeados (estilo "chip"). */
    private static final class Etiqueta extends JLabel {
        Etiqueta() {
            setFont(Theme.FONT_BASE.deriveFont(Font.BOLD));
            setForeground(Theme.BADGE_WARNING_TEXT);
            setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.BADGE_WARNING_BG);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
