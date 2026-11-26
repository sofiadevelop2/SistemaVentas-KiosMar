package com.kiosco.ui.soporte;

import javax.swing.*;
import java.awt.*;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA la barra de arriba de cada listado: botones a la izquierda y datos a la derecha.
//
// La barra de arriba de cada listado: a la izquierda los botones de la fila elegida y a la
// derecha los datos del listado.
// Ejemplo: [Ver detalle] [Anular]          1019 ventas · Facturado $4.659.700,00  [13 anuladas]
// Los botones usan FilaDeControles: mismo alto que los filtros, y si no entran bajan de renglón.
//
// Quién lo usa: CuentasCorrientesFrame, HistorialVentasFrame, ListadoAbm, ReporteStockFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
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

    // Datos en la letra normal del sistema (la negrita la ponen solo los rótulos, con HTML).
    public void usarLetraChica() {
        lblDatos.setFont(Theme.FONT_BASE);
    }

    // Los datos del listado, separados con " · ".
    // Ejemplo: setDatos("43 productos", "2 bajo mínimo") → "43 productos  ·  2 bajo mínimo".
    public void setDatos(String... partes) {
        lblDatos.setText(String.join("  ·  ", partes));
    }

    // Texto de los datos tal como se ve (para tests).
    public String getDatos() {
        return lblDatos.getText();
    }

    // Muestra la etiqueta amarilla con ese texto; con null o vacío, la esconde.
    // Ejemplo: setAlerta("13 anuladas").
    public void setAlerta(String texto) {
        boolean hay = texto != null && !texto.isEmpty();
        etiquetaAlerta.setText(hay ? texto : "");
        etiquetaAlerta.setVisible(hay);
    }

    // Texto de la alerta, o null si no hay ninguna a la vista (para tests).
    public String getAlerta() {
        return etiquetaAlerta.isVisible() ? etiquetaAlerta.getText() : null;
    }

    // Agrega un botón (o una ayuda de texto) a la izquierda, en el orden en que se llama.
    public void agregarAccion(JComponent boton) {
        acciones.add(boton);
    }

    // La etiqueta de alerta: letra marrón sobre fondo amarillo suave, con las puntas redondeadas.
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
