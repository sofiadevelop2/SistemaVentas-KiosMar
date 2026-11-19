package com.kiosco.ui.soporte;

import java.awt.Component;
import java.awt.Container;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;


/**
 * Utilidades de accesibilidad para que los formularios Swing sean usables con teclado y
 * lector de pantalla: la etiqueta queda asociada a su campo (setLabelFor), el
 * campo recibe un nombre accesible y Alt+letra (mnemónico) lleva el foco.
 *
 * - Nombre accesible: el texto que un lector de pantalla (programa que lee en voz alta lo
 *   que hay en la ventana) dice al llegar a un campo. Sin él, un campo de texto es "mudo".
 * - Mnemónico: la letra subrayada de una etiqueta; con Alt+letra el foco salta al campo
 *   asociado, útil para cargar datos sin usar el mouse.
 * - Hay dos formas de uso: armar cada etiqueta con etiqueta, o llamar una sola vez a
 *   asociarEtiquetas(Container) cuando la pantalla ya está armada.
 *
 * Es una clase de utilidades: no guarda estado ni se instancia. La usan los diálogos y ventanas
 * del sistema (caja, cuentas corrientes, punto de venta, productos, etc.). Sólo corre en el hilo de
 * la interfaz (EDT, "Event Dispatch Thread", el único hilo desde el que Swing permite tocar componentes).
 */
public final class Accesibilidad {

    private Accesibilidad() {}

    /**
     * Crea la etiqueta de un campo ya asociada a él y con mnemónico Alt+tecla
     * (KeyEvent.VK_*). De paso le pone al campo su nombre accesible, tomado del texto de
     * la etiqueta sin los signos de formato (ver nombre).
     *
     * @param texto texto visible de la etiqueta, p. ej. "Nombre (*):"
     * @param campo componente que recibirá el foco al usar el atajo
     */
    public static JLabel etiqueta(String texto, JComponent campo, int tecla) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setLabelFor(campo);
        etiqueta.setDisplayedMnemonic(tecla);
        nombre(campo, texto);
        return etiqueta;
    }

    /**
     * Asigna al campo un nombre accesible a partir del texto de la etiqueta, sin "(*)", ":" ni
     * aclaraciones entre paréntesis, para que el lector de pantalla diga "Nombre" y no "Nombre (*):".
     */
    public static void nombre(JComponent campo, String textoEtiqueta) {
        campo.getAccessibleContext().setAccessibleName(limpiar(textoEtiqueta));
    }

    /** Nombre accesible explícito (p. ej. botones que sólo muestran un símbolo como "+"). */
    public static void nombreExplicito(JComponent componente, String nombre) {
        componente.getAccessibleContext().setAccessibleName(nombre);
    }

    /** Quita del texto lo que no debe leerse: cualquier texto entre paréntesis (incluido "(*)") y los dos puntos. */
    static String limpiar(String texto) {
        return texto.replaceAll("\\([^)]*\\)", "").replace(":", "").trim();
    }

    /**
     * Recorre una pantalla ya armada y, para cada etiqueta "Texto:" que todavía no está
     * asociada, la vincula con el primer campo de entrada (texto, combo, spinner) que la
     * sigue en su mismo contenedor: setLabelFor, nombre accesible y Alt+letra
     * (la primera letra que no usen ya otros botones o etiquetas). También nombra las
     * tablas sin nombre con el título de la ventana. No toca lo que ya está asociado, así
     * que se puede llamar sobre pantallas hechas a mano.
     */
    public static void asociarEtiquetas(Container raiz) {
        Set<Integer> usados = new HashSet<>();
        recolectarMnemonicos(raiz, usados);
        asociar(raiz, usados);
        nombrarTablas(raiz);
    }

    /**
     * Recorre todo el árbol de componentes y junta las teclas que ya son mnemónico de algún botón
     * o etiqueta, para no asignar después la misma letra a dos controles distintos.
     */
    private static void recolectarMnemonicos(Component componente, Set<Integer> usados) {
        if (componente instanceof AbstractButton && ((AbstractButton) componente).getMnemonic() != 0)
            usados.add(((AbstractButton) componente).getMnemonic());
        if (componente instanceof JLabel && ((JLabel) componente).getDisplayedMnemonic() != 0)
            usados.add(((JLabel) componente).getDisplayedMnemonic());
        if (componente instanceof Container)
            for (Component hijo : ((Container) componente).getComponents()) recolectarMnemonicos(hijo, usados);
    }

    /**
     * Recorre el contenedor y sus hijos. La regla de emparejamiento es de vecindad: la etiqueta se
     * une con el campo que está en el componente inmediatamente siguiente (o dentro de él, si es un
     * panel), que es como se arman los formularios del sistema (etiqueta, campo, etiqueta, campo).
     */
    private static void asociar(Container cont, Set<Integer> usados) {
        Component[] hijos = cont.getComponents();
        for (int i = 0; i < hijos.length; i++) {
            if (hijos[i] instanceof JLabel) {
                JLabel etiqueta = (JLabel) hijos[i];
                if (etiqueta.getLabelFor() == null && esEtiquetaDeCampo(etiqueta.getText()) && i + 1 < hijos.length) {
                    JComponent campo = primerCampo(hijos[i + 1]);
                    if (campo != null) {
                        // Antes de asociar: setLabelFor hace que el campo "herede" el texto de la
                        // etiqueta (con los dos puntos), y eso no cuenta como nombre propio.
                        String propio = campo.getAccessibleContext().getAccessibleName();
                        etiqueta.setLabelFor(campo);
                        if (propio == null || propio.isEmpty()) nombre(campo, etiqueta.getText());
                        if (etiqueta.getDisplayedMnemonic() == 0) {
                            int tecla = teclaLibre(etiqueta.getText(), usados);
                            if (tecla != 0) etiqueta.setDisplayedMnemonic(tecla);
                        }
                    }
                }
            }
            if (hijos[i] instanceof Container) asociar((Container) hijos[i], usados);
        }
    }

    /**
     * Decide si un texto es la etiqueta de un campo. Sí: "Buscar:" (corto y termina en un único
     * ":"). No: "Registros: 0" o "Cliente: Juan" (muestran un dato, no piden uno), un texto sin
     * ":" final, uno de más de 45 caracteres o uno en HTML.
     */
    static boolean esEtiquetaDeCampo(String texto) {
        if (texto == null) return false;
        String recortado = texto.trim();
        return recortado.length() > 1 && recortado.length() <= 45 && recortado.endsWith(":") && recortado.indexOf(':') == recortado.length() - 1
            && !recortado.startsWith("<html>");
    }

    /**
     * Busca, en el componente dado o dentro de él, el primer campo donde el usuario puede cargar
     * datos: texto editable, combo o spinner. Un texto de sólo lectura no cuenta; devuelve
     * null si no hay ninguno.
     */
    private static JComponent primerCampo(Component raiz) {
        if (raiz instanceof JSpinner || raiz instanceof JComboBox) return (JComponent) raiz;
        if (raiz instanceof JTextComponent) return ((JTextComponent) raiz).isEditable() ? (JComponent) raiz : null;
        if (raiz instanceof Container) {
            for (Component hijo : ((Container) raiz).getComponents()) {
                JComponent componente = primerCampo(hijo);
                if (componente != null) return componente;
            }
        }
        return null;
    }

    /**
     * Elige para la etiqueta la primera letra del texto que ningún otro control use todavía, sin
     * distinguir mayúsculas ni tildes (la "Ó" de "Descripción" cuenta como "O"). La marca como usada.
     *
     * @return la tecla (KeyEvent.VK_*) o 0 si ya se usaron todas las letras del texto
     */
    static int teclaLibre(String texto, Set<Integer> usados) {
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase();
        for (char letra : sinTildes.toCharArray()) {
            if (letra >= 'A' && letra <= 'Z' && usados.add((int) letra)) return letra; // VK_A..VK_Z == 'A'..'Z'
        }
        return 0;
    }

    /**
     * Da nombre accesible a las tablas que no tienen uno propio, usando el título de la ventana
     * (y el de la pestaña si hay varias tablas). Si el nombre se repite, agrega un número.
     * Un nombre igual al name interno del componente se considera "sin nombre propio".
     */
    private static void nombrarTablas(Container raiz) {
        String titulo = raiz instanceof JInternalFrame ? ((JInternalFrame) raiz).getTitle()
                      : raiz instanceof JDialog ? ((JDialog) raiz).getTitle() : "Tabla";
        List<JTable> tablas = new ArrayList<>();
        buscarTablas(raiz, tablas);
        Map<String, Integer> repetidas = new HashMap<>();
        for (JTable tabla : tablas) {
            String actual = tabla.getAccessibleContext().getAccessibleName();
            if (actual != null && !actual.isEmpty() && !actual.equals(tabla.getName())) continue;
            String base = tablas.size() == 1 ? titulo : titulo + " – " + tituloDePestania(tabla);
            int vecesRepetida = repetidas.merge(base, 1, Integer::sum);
            nombreExplicito(tabla, vecesRepetida == 1 ? base : base + " " + vecesRepetida);
        }
    }

    /** Título de la pestaña que contiene al componente, o "tabla" si no está en una. */
    private static String tituloDePestania(Component componente) {
        for (Component hijo = componente, padre = componente.getParent(); padre != null; hijo = padre, padre = padre.getParent()) {
            if (padre instanceof JTabbedPane) {
                int i = ((JTabbedPane) padre).indexOfComponent(hijo);
                if (i >= 0) return ((JTabbedPane) padre).getTitleAt(i);
            }
        }
        return "tabla";
    }

    /** Junta en out, en orden de aparición, todas las tablas que hay dentro del componente. */
    private static void buscarTablas(Component componente, List<JTable> out) {
        if (componente instanceof JTable) out.add((JTable) componente);
        if (componente instanceof Container)
            for (Component hijo : ((Container) componente).getComponents()) buscarTablas(hijo, out);
    }
}
