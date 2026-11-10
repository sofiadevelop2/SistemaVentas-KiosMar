package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** El molde común de los ABM: botones de fila, Eliminar/Reactivar y doble clic para editar. */
public class ListadoAbmTest {

    /** Registro de prueba: nombre y si está activo. */
    static final class Item {
        final int id; final String nombre; final boolean activo;
        Item(int id, String nombre, boolean activo) { this.id = id; this.nombre = nombre; this.activo = activo; }
    }

    /** Pantalla mínima sobre el molde, con datos en memoria. */
    static final class PantallaDePrueba extends ListadoAbm<Item> {
        final List<Item> datos = new ArrayList<>();
        Item editado;
        PantallaDePrueba() {
            super("Prueba", null);
            datos.add(new Item(1, "Activo", true));
            datos.add(new Item(2, "Dado de baja", false));
            construir();
        }
        @Override protected String textoNuevo() { return "Nuevo Item"; }
        @Override protected String entidadConArticulo() { return "el item"; }
        @Override protected String entidadPlural() { return "items"; }
        @Override protected String[] columnas() { return new String[]{"Nombre", "Estado"}; }
        @Override protected int columnaEstado() { return 1; }
        @Override protected List<Item> buscar(String texto, boolean inactivos) { return datos; }
        @Override protected Integer id(Item i) { return i.id; }
        @Override protected String nombre(Item i) { return i.nombre; }
        @Override protected boolean estaActivo(Item i) { return i.activo; }
        @Override protected Object[] fila(Item i) { return new Object[]{i.nombre, i.activo}; }
        @Override protected void nuevo() { }
        @Override protected void editar(Item i) { editado = i; }
        @Override protected void desactivar(Item i) { }
        @Override protected void reactivar(Item i) { }
        @Override protected void eliminar(Item i) { }
    }

    private static JButton boton(Container c, String... textos) {
        for (Component k : c.getComponents()) {
            if (k instanceof JButton) for (String t : textos) if (t.equals(((JButton) k).getText())) return (JButton) k;
            if (k instanceof Container) { JButton b = boton((Container) k, textos); if (b != null) return b; }
        }
        return null;
    }

    @Test
    public void botonDeFila_grisHastaElegir_yReactivarConFilaInactiva() throws Exception {
        PantallaDePrueba p = new PantallaDePrueba();
        SwingUtilities.invokeAndWait(p::recargar);
        JButton baja = boton(p.getContentPane(), "Eliminar", "Reactivar");
        assertNotNull(baja);
        assertFalse("Sin fila elegida, gris", baja.isEnabled());

        // Lo último cargado va arriba: fila 0 = id 2 (inactivo), fila 1 = id 1 (activo).
        p.tabla.setRowSelectionInterval(1, 1);
        assertTrue(baja.isEnabled());
        assertEquals("Eliminar", baja.getText());

        p.tabla.setRowSelectionInterval(0, 0);
        assertEquals("Con una fila inactiva, el botón reactiva", "Reactivar", baja.getText());

        p.tabla.clearSelection();
        assertFalse(baja.isEnabled());
    }

    @Test
    public void dobleClic_editaLaFilaElegida() throws Exception {
        PantallaDePrueba p = new PantallaDePrueba();
        SwingUtilities.invokeAndWait(p::recargar);
        p.tabla.setRowSelectionInterval(1, 1);
        MouseEvent dobleClic = new MouseEvent(p.tabla, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
            0, 5, 5, 2, false, MouseEvent.BUTTON1);
        for (java.awt.event.MouseListener l : p.tabla.getMouseListeners()) l.mouseClicked(dobleClic);
        assertNotNull(p.editado);
        assertEquals("Activo", p.editado.nombre);
    }

    /** Lo último cargado queda arriba, y después de crearlo queda elegido sin buscarlo. */
    @Test
    public void loUltimoCargadoArriba_yQuedaElegidoAlCrearlo() throws Exception {
        PantallaDePrueba p = new PantallaDePrueba();
        SwingUtilities.invokeAndWait(p::recargar);
        assertEquals("Dado de baja", p.tabla.getValueAt(0, 1));

        p.datos.add(new Item(3, "Recién creado", true)); // lo que guardaría "Nuevo"
        JButton nuevo = boton(p.getContentPane(), "Nuevo Item");
        SwingUtilities.invokeAndWait(nuevo::doClick);
        assertEquals("Recién creado", p.tabla.getValueAt(0, 1));
        assertEquals("La fila nueva queda elegida", 0, p.tabla.getSelectedRow());
    }

    @Test
    public void botonNuevo_usaElTextoDeLaPantalla() {
        PantallaDePrueba p = new PantallaDePrueba();
        assertNotNull(boton(p.getContentPane(), "Nuevo Item"));
    }
}
