package com.kiosco.ui.soporte;

import javax.swing.*;
import java.awt.*;

/**
 * Barra de acciones de los listados, igual en todas, justo arriba de la tabla: a la izquierda
 * los botones que actúan sobre la fila elegida (en el orden en que se agregan) y en la esquina
 * derecha los datos del listado ("1019 ventas · Facturado $4.659.700,00") con la misma letra
 * que el conteo de Auditoría / Logs y, si hay algo que revisar, una etiqueta con fondo de color
 * ("13 anuladas"). Así la pantalla queda con todo arriba y la tabla debajo, sin un pie aparte.
 *
 * <p>Los botones usan {@link FilaDeControles}: tienen el mismo alto que los de la fila de
 * filtros y, si la pantalla es angosta, bajan a otro renglón sin pisar los datos.</p>
 */
public class BarraResumen extends JPanel {

    private final JLabel lblDatos = new JLabel(" ");
    private final Etiqueta etiquetaAlerta = new Etiqueta();
    private final JPanel acciones = new JPanel(new FilaDeControles(6, 4));

    public BarraResumen() {
        super(new BorderLayout(12, 0));
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(2, 6, 6, 10)));

        lblDatos.setFont(Theme.FONT_DESTACADO);
        lblDatos.setForeground(Theme.TEXT_PRIMARY);
        etiquetaAlerta.setVisible(false);

        JPanel datos = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        datos.setOpaque(false);
        datos.add(etiquetaAlerta);
        datos.add(lblDatos);
        // Centrado en alto respecto de los botones.
        JPanel datosArriba = new JPanel(new GridBagLayout());
        datosArriba.setOpaque(false);
        datosArriba.add(datos);

        acciones.setOpaque(false);
        add(acciones, BorderLayout.CENTER);
        add(datosArriba, BorderLayout.EAST);
    }

    /** Datos en letra más chica (la del resto del sistema, en negrita), para que entren junto a los filtros. */
    public void usarLetraChica() {
        lblDatos.setFont(Theme.FONT_HEADER);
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

    /** Agrega un botón (o una ayuda de texto) a la izquierda, en el orden en que se llama. */
    public void agregarAccion(JComponent boton) {
        acciones.add(boton);
    }

    /** Etiqueta con fondo amarillo suave y bordes redondeados (estilo "chip"). */
    private static final class Etiqueta extends JLabel {
        Etiqueta() {
            setFont(Theme.FONT_DESTACADO);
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
