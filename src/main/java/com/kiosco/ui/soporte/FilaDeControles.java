package com.kiosco.ui.soporte;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;


/**
 * Distribución de las barras de arriba de los listados (filtros y acciones): los controles van
 * de izquierda a derecha como en un {@code FlowLayout}, pero con dos diferencias.
 * <ul>
 *   <li><b>Mismo alto:</b> botones, campos, fechas y combos de un renglón toman el alto del más
 *       alto, así no quedan escalonados. Las etiquetas de texto ({@code JLabel}) conservan su
 *       alto y se centran.</li>
 *   <li><b>Baja de renglón si no entra</b> (pantalla angosta) y avisa el alto que necesita, en
 *       lugar de cortar los últimos botones como hace {@code FlowLayout}.</li>
 * </ul>
 */
public class FilaDeControles implements LayoutManager {

    private final int hgap;
    private final int vgap;

    public FilaDeControles() {
        this(6, 4);
    }

    public FilaDeControles(int hgap, int vgap) {
        this.hgap = hgap;
        this.vgap = vgap;
    }

    /** Panel transparente con esta distribución, listo para agregarle controles. */
    public static JPanel panel() {
        JPanel p = new JPanel(new FilaDeControles());
        p.setBorder(BorderFactory.createEmptyBorder(6, 6, 2, 6));
        return p;
    }

    @Override public void addLayoutComponent(String name, Component comp) { }
    @Override public void removeLayoutComponent(Component comp) { }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        int ancho = target.getWidth() > 0 ? target.getWidth() : Integer.MAX_VALUE;
        return medir(target, ancho);
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        return preferredLayoutSize(target);
    }

    @Override
    public void layoutContainer(Container target) {
        Insets in = target.getInsets();
        int y = in.top;
        for (List<Component> fila : renglones(target, target.getWidth())) {
            int alto = altoDe(fila);
            int x = in.left;
            for (Component c : fila) {
                Dimension d = c.getPreferredSize();
                int h = c instanceof JLabel ? d.height : alto;
                c.setBounds(x, y + (alto - h) / 2, d.width, h);
                x += d.width + hgap;
            }
            y += alto + vgap;
        }
        // Si el ancho real pide otra cantidad de renglones que la medida con la que se ubicó
        // el panel, se vuelve a acomodar la pantalla con el alto correcto.
        if (target.getHeight() != medir(target, target.getWidth()).height)
            SwingUtilities.invokeLater(target::revalidate);
    }

    private Dimension medir(Container target, int ancho) {
        Insets in = target.getInsets();
        int maxAncho = 0, alto = 0;
        List<List<Component>> filas = renglones(target, ancho);
        for (List<Component> fila : filas) {
            int w = 0;
            for (Component c : fila) w += c.getPreferredSize().width + hgap;
            maxAncho = Math.max(maxAncho, w - hgap);
            alto += altoDe(fila);
        }
        alto += Math.max(0, filas.size() - 1) * vgap;
        return new Dimension(maxAncho + in.left + in.right, alto + in.top + in.bottom);
    }

    /** Reparte los controles visibles en renglones que entren en el ancho dado. */
    private List<List<Component>> renglones(Container target, int ancho) {
        Insets in = target.getInsets();
        int disponible = ancho == Integer.MAX_VALUE ? ancho : ancho - in.left - in.right;
        List<List<Component>> filas = new ArrayList<>();
        List<Component> actual = new ArrayList<>();
        int usado = 0;
        for (Component c : target.getComponents()) {
            if (!c.isVisible()) continue;
            int w = c.getPreferredSize().width;
            if (!actual.isEmpty() && usado + hgap + w > disponible) {
                filas.add(actual);
                actual = new ArrayList<>();
                usado = 0;
            }
            usado += (actual.isEmpty() ? 0 : hgap) + w;
            actual.add(c);
        }
        if (!actual.isEmpty()) filas.add(actual);
        return filas;
    }

    private static int altoDe(List<Component> fila) {
        int alto = 0;
        for (Component c : fila) alto = Math.max(alto, c.getPreferredSize().height);
        return alto;
    }
}
