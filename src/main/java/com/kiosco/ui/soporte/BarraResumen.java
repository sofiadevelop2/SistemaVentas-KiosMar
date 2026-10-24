package com.kiosco.ui.soporte;

import javax.swing.*;
import java.awt.*;

/**
 * Barra de acciones de los listados, igual en todas, justo arriba de la tabla: primero los
 * botones que actúan sobre la fila elegida (en el orden en que se agregan) y, seguidos, los
 * datos del listado en gris ("1019 ventas · Facturado $4.659.700,00") y, si hay algo que
 * revisar, una etiqueta con fondo de color ("13 anuladas"). Así la pantalla queda con todo
 * arriba y la tabla debajo, sin un pie aparte.
 *
 * <p>Usa {@link FilaDeControles}: los botones tienen el mismo alto que los de la fila de
 * filtros y, si la pantalla es angosta, la barra baja a un segundo renglón en vez de cortarse.</p>
 */
public class BarraResumen extends JPanel {

    private final JLabel lblDatos = new JLabel(" ");
    private final Etiqueta etiquetaAlerta = new Etiqueta();
    /** Posición donde va el próximo botón: los botones quedan antes de los datos. */
    private int proximaAccion = 0;

    public BarraResumen() {
        super(new FilaDeControles());
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(2, 6, 6, 6)));

        lblDatos.setFont(Theme.FONT_BASE);
        lblDatos.setForeground(Theme.TEXT_SECONDARY);
        etiquetaAlerta.setVisible(false);

        add(Box.createHorizontalStrut(10)); // separa los datos del último botón
        add(lblDatos);
        add(etiquetaAlerta);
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

    /**
     * Agrega un botón (o una ayuda de texto) a la barra, en el orden en que se llama y antes
     * de los datos del listado.
     */
    public void agregarAccion(JComponent boton) {
        add(boton, proximaAccion++);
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
