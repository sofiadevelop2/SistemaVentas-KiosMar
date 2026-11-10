package com.kiosco.ui.soporte;

import org.junit.Test;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JPanel;

import static org.junit.Assert.*;

/** El carrito compartido por el Punto de Venta y Nueva Compra. */
public class CarritoDeProductosTest {

    /** Las columnas de la derecha del encabezado y de un renglón miden lo mismo: quedan alineadas. */
    @Test
    public void encabezadoYRenglon_tienenLasMismasColumnas() {
        JPanel renglon = CarritoDeProductos.renglon("Alfajor", 2, new BigDecimal("350.00"),
            new BigDecimal("700.00"), () -> { }, () -> { }, n -> { }, () -> { });
        JPanel encabezado = CarritoDeProductos.encabezado();
        assertEquals(anchos(columnas(encabezado)), anchos(columnas(renglon)));
    }

    /** Cada botón del renglón hace lo que la pantalla le pasó. */
    @Test
    public void botonesDelRenglon_llamanALoQuePasaLaPantalla() {
        List<String> hechos = new ArrayList<>();
        JPanel renglon = CarritoDeProductos.renglon("Alfajor", 2, new BigDecimal("350.00"),
            new BigDecimal("700.00"), () -> hechos.add("menos"), () -> hechos.add("mas"),
            n -> hechos.add("cantidad " + n), () -> hechos.add("quitar"));
        boton(renglon, "−").doClick();
        boton(renglon, "+").doClick();
        boton(renglon, "X").doClick();
        assertEquals(List.of("menos", "mas", "quitar"), hechos);
    }

    private static Container columnas(JPanel fila) {
        return (Container) ((BorderLayout) fila.getLayout()).getLayoutComponent(BorderLayout.EAST);
    }

    private static List<Integer> anchos(Container columnas) {
        List<Integer> anchos = new ArrayList<>();
        for (Component c : columnas.getComponents()) anchos.add(c.getPreferredSize().width);
        return anchos;
    }

    private static JButton boton(Container c, String texto) {
        JButton b = buscar(c, texto);
        if (b == null) throw new AssertionError("No está el botón " + texto);
        return b;
    }

    private static JButton buscar(Container c, String texto) {
        for (Component k : c.getComponents()) {
            if (k instanceof JButton && texto.equals(((JButton) k).getText())) return (JButton) k;
            if (k instanceof Container) { JButton b = buscar((Container) k, texto); if (b != null) return b; }
        }
        return null;
    }
}
