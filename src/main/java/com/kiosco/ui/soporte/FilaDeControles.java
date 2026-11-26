package com.kiosco.ui.soporte;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ACOMODA los controles de las barras de arriba de los listados (filtros y botones) de
// izquierda a derecha, con dos mejoras:
// - Todos del mismo alto (botones, campos, fechas, listas), así no quedan escalonados.
// - Si no entran (pantalla angosta), bajan de renglón en vez de cortarse.
//
// Quién lo usa: BarraResumen, CuentasCorrientesFrame, CuentasPagarFrame, HistorialCajaFrame, HistorialComprasFrame y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// ═══════════════════════════════════════════════════════════════════════════════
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

    // Panel transparente con esta distribución, listo para agregarle controles.
    public static JPanel panel() {
        JPanel panel = new JPanel(new FilaDeControles());
        panel.setBorder(BorderFactory.createEmptyBorder(6, 6, 2, 6));
        return panel;
    }

    @Override public void addLayoutComponent(String name, Component comp) { }
    @Override public void removeLayoutComponent(Component comp) { }

    // Cuánto lugar necesita, con el ancho que tiene ahora (al principio, como si todo entrara en un renglón).
    @Override
    public Dimension preferredLayoutSize(Container target) {
        int ancho = target.getWidth() > 0 ? target.getWidth() : Integer.MAX_VALUE;
        return medir(target, ancho);
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        return preferredLayoutSize(target);
    }

    // Ubica los controles.
    // 1) Los reparte en renglones que entren en el ancho.
    // 2) En cada renglón, todos del mismo alto (el del más alto) y centrados; los textos ("Buscar:")
    //    quedan con su alto.
    // 3) Si al final hacen falta más o menos renglones que los medidos, se vuelve a acomodar la pantalla.
    @Override
    public void layoutContainer(Container target) {
        // 1) y 2) Renglones, mismo alto.
        Insets margenes = target.getInsets();
        int y = margenes.top;
        for (List<Component> fila : renglones(target, target.getWidth())) {
            int alto = altoDe(fila);
            int x = margenes.left;
            for (Component componente : fila) {
                Dimension tamano = componente.getPreferredSize();
                int h = componente instanceof JLabel ? tamano.height : alto;
                componente.setBounds(x, y + (alto - h) / 2, tamano.width, h);
                x += tamano.width + hgap;
            }
            y += alto + vgap;
        }
        // 3) Si cambió la cantidad de renglones, volver a acomodar.
        if (target.getHeight() != medir(target, target.getWidth()).height)
            SwingUtilities.invokeLater(target::revalidate);
    }

    // Cuánto ocupa con ese ancho: el renglón más largo de ancho, y los renglones uno arriba del otro de alto.
    // Ejemplo: si entra todo en un renglón, el alto es el del control más alto (más los márgenes).
    private Dimension medir(Container target, int ancho) {
        Insets margenes = target.getInsets();
        int maxAncho = 0, alto = 0;
        List<List<Component>> filas = renglones(target, ancho);
        for (List<Component> fila : filas) {
            int w = 0;
            for (Component componente : fila) w += componente.getPreferredSize().width + hgap;
            maxAncho = Math.max(maxAncho, w - hgap);
            alto += altoDe(fila);
        }
        alto += Math.max(0, filas.size() - 1) * vgap;
        return new Dimension(maxAncho + margenes.left + margenes.right, alto + margenes.top + margenes.bottom);
    }

    // Reparte los controles visibles en renglones: cuando el siguiente no entra, empieza otro.
    // Ejemplo: en una ventana angosta, [Buscar] [campo] [Limpiar] arriba y [Stock bajo] [Por vencer] abajo.
    private List<List<Component>> renglones(Container target, int ancho) {
        Insets margenes = target.getInsets();
        int disponible = ancho == Integer.MAX_VALUE ? ancho : ancho - margenes.left - margenes.right;
        List<List<Component>> filas = new ArrayList<>();
        List<Component> actual = new ArrayList<>();
        int usado = 0;
        for (Component componente : target.getComponents()) {
            if (!componente.isVisible()) continue;
            int w = componente.getPreferredSize().width;
            if (!actual.isEmpty() && usado + hgap + w > disponible) {
                filas.add(actual);
                actual = new ArrayList<>();
                usado = 0;
            }
            usado += (actual.isEmpty() ? 0 : hgap) + w;
            actual.add(componente);
        }
        if (!actual.isEmpty()) filas.add(actual);
        return filas;
    }

    // El alto del renglón: el del control más alto.
    private static int altoDe(List<Component> fila) {
        int alto = 0;
        for (Component componente : fila) alto = Math.max(alto, componente.getPreferredSize().height);
        return alto;
    }
}
