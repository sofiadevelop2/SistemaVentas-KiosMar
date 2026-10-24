package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code Theme.alinearNumeros}: los números de una tabla se alinean a la derecha y el
 * texto conserva su alineación, aunque el dibujado por defecto reutilice la misma etiqueta.
 * No necesitan pantalla: dibujan las celdas sin mostrar la tabla.
 */
public class ThemeTablasTest {

    private JTable tabla() {
        DefaultTableModel modelo = new DefaultTableModel(new Object[]{"Nombre", "Cantidad", "Monto"}, 0);
        modelo.addRow(new Object[]{"Alfajor", 12, new BigDecimal("1500.00")});
        modelo.addRow(new Object[]{"Gaseosa", 3, new BigDecimal("990.50")});
        return new JTable(modelo);
    }

    private int alineacion(JTable t, int fila, int col) {
        Component c = t.getCellRenderer(fila, col)
            .getTableCellRendererComponent(t, t.getValueAt(fila, col), false, false, fila, col);
        return ((JLabel) c).getHorizontalAlignment();
    }

    /** Enteros y decimales van a la derecha. */
    @Test
    public void numeros_quedanALaDerecha() {
        JTable t = tabla();
        Theme.alinearNumeros(t);
        assertEquals(SwingConstants.RIGHT, alineacion(t, 0, 1));
        assertEquals(SwingConstants.RIGHT, alineacion(t, 0, 2));
    }

    /** El texto no hereda la alineación del número que se dibujó justo antes. */
    @Test
    public void texto_noQuedaALaDerechaTrasUnNumero() {
        JTable t = tabla();
        Theme.alinearNumeros(t);
        alineacion(t, 0, 1);                          // dibuja un número
        assertNotEquals(SwingConstants.RIGHT, alineacion(t, 1, 0)); // y después texto
    }

    /** Aplicarlo dos veces no envuelve el dibujado dos veces ni cambia el resultado. */
    @Test
    public void aplicarDosVeces_esIgual() {
        JTable t = tabla();
        Theme.alinearNumeros(t);
        Theme.alinearNumeros(t);
        assertEquals(SwingConstants.RIGHT, alineacion(t, 1, 2));
        assertNotEquals(SwingConstants.RIGHT, alineacion(t, 1, 0));
    }

    /** Los importes y porcentajes que ya vienen formateados como texto también van a la derecha. */
    @Test
    public void importesYPorcentajesEnTexto_seReconocen() {
        assertTrue(Theme.esImporteOPorcentaje("$596.100,00"));
        assertTrue(Theme.esImporteOPorcentaje("-$200,00"));
        assertTrue(Theme.esImporteOPorcentaje("$ 1.234,5"));
        assertTrue(Theme.esImporteOPorcentaje("12,5%"));
        assertFalse(Theme.esImporteOPorcentaje("Efectivo"));
        assertFalse("Un código de barras no es un importe", Theme.esImporteOPorcentaje("7790000400018"));
        assertFalse(Theme.esImporteOPorcentaje("2026-10-01"));
        assertFalse(Theme.esImporteOPorcentaje(Integer.valueOf(3)));
    }
}
