package com.kiosco.ui.soporte;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.awt.event.KeyEvent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import org.junit.Test;

/**
 * Pruebas de {@code Accesibilidad}, las utilidades que hacen usables los formularios con teclado y
 * lector de pantalla: cada etiqueta queda asociada a su campo, el campo recibe un nombre
 * accesible (lo que el lector de pantalla lee en voz alta) y Alt+letra (mnemónico) lleva el foco.
 * Se prueba también la asignación automática de teclas sin repetir y el nombre de las tablas.
 *
 * Escenario: se arman componentes Swing sueltos en memoria; no hay ventana visible ni base de datos.
 */
public class AccesibilidadTest {

    /** La etiqueta queda ligada a su campo, con la tecla Alt indicada y un nombre accesible sin el "(*)" ni los dos puntos. */
    @Test
    public void etiqueta_asociaCampoMnemonicoYNombre() {
        JTextField campo = new JTextField();
        JLabel l = Accesibilidad.etiqueta("Nombre (*):", campo, KeyEvent.VK_N);
        assertSame(campo, l.getLabelFor());
        assertEquals(KeyEvent.VK_N, l.getDisplayedMnemonic());
        assertEquals("Nombre", campo.getAccessibleContext().getAccessibleName());
    }

    /** Lo que va entre paréntesis (formato, obligatorio) es una aclaración visual: no debe leerse como parte del nombre. */
    @Test
    public void nombre_quitaAclaracionesEntreParentesis() {
        JTextField campo = new JTextField();
        Accesibilidad.nombre(campo, "Vencimiento (dd/MM/yyyy):");
        assertEquals("Vencimiento", campo.getAccessibleContext().getAccessibleName());
    }

    /**
     * En una pantalla ya armada, cada etiqueta "Texto:" se vincula con el campo que la sigue (aunque
     * esté dentro de otro panel) y recibe una tecla Alt libre, sin repetir las que ya usan los
     * botones. Un texto que es un dato ("Registros: 0") no se toma como etiqueta.
     */
    @Test
    public void asociarEtiquetas_vinculaEtiquetaConElCampoSiguienteYAsignaTeclasSinRepetir() {
        // Panel de prueba: etiqueta + campo, etiqueta + campo envuelto en otro panel, un dato, otro campo y un botón con Alt+B.
        javax.swing.JPanel p = new javax.swing.JPanel();
        JLabel buscar = new JLabel("Buscar:");
        JTextField txtBuscar = new JTextField();
        JLabel desde = new JLabel("Desde:");
        javax.swing.JPanel envuelto = new javax.swing.JPanel();
        JTextField txtDesde = new JTextField();
        envuelto.add(txtDesde);
        JLabel total = new JLabel("Registros: 0");
        JTextField otro = new JTextField();
        javax.swing.JButton btn = new javax.swing.JButton("Buscar");
        btn.setMnemonic(KeyEvent.VK_B);
        p.add(buscar); p.add(txtBuscar); p.add(desde); p.add(envuelto); p.add(total); p.add(otro); p.add(btn);

        Accesibilidad.asociarEtiquetas(p);

        assertSame(txtBuscar, buscar.getLabelFor());
        assertEquals("Buscar", txtBuscar.getAccessibleContext().getAccessibleName());
        // la B ya la usa el botón: la etiqueta toma la siguiente letra libre
        assertEquals(KeyEvent.VK_U, buscar.getDisplayedMnemonic());
        assertSame(txtDesde, desde.getLabelFor());
        assertEquals(KeyEvent.VK_D, desde.getDisplayedMnemonic());
        // "Registros: 0" es un dato, no una etiqueta de campo
        org.junit.Assert.assertNull(total.getLabelFor());
    }

    /** Una tabla sin nombre toma el título de su ventana, para que el lector de pantalla diga de qué tabla se trata. */
    @Test
    public void asociarEtiquetas_nombraLasTablasConElTituloDeLaVentana() {
        javax.swing.JInternalFrame f = new javax.swing.JInternalFrame("Clientes");
        javax.swing.JTable t = new javax.swing.JTable(1, 1);
        f.add(new javax.swing.JScrollPane(t));
        Accesibilidad.asociarEtiquetas(f);
        assertEquals("Clientes", t.getAccessibleContext().getAccessibleName());
    }
}
