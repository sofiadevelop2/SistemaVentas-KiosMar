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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// HACE que los formularios se puedan usar con el teclado y con un lector de pantalla.
// Ejemplo: etiqueta "Nombre:" con la N subrayada → Alt+N lleva el cursor al campo Nombre.
// - Nombre accesible: lo que un lector de pantalla (programa que lee en voz alta) dice al llegar
//   a un campo. Sin él, el campo es "mudo".
// - Mnemónico: la letra subrayada; Alt+letra salta al campo.
// Dos formas de usarla: armar cada etiqueta con etiqueta(...), o llamar una vez a
// asociarEtiquetas(panel) con la pantalla ya armada. Corre solo en el hilo de la pantalla (EDT).
//
// Quién lo usa: AperturaCajaDialog, CarritoDeProductos, CategoriaDialog, CierreCajaDialog, ColumnaDeCobro y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JComboBox: una lista desplegable para elegir una opción.
// - JTable: una tabla con filas y columnas.
// - JTabbedPane: pestañas.
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public final class Accesibilidad {

    private Accesibilidad() {}

    // Crea la etiqueta de un campo, ya unida a él y con su atajo Alt+letra; de paso le pone al campo
    // su nombre accesible.
    // Ejemplo: etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N) → Alt+N va a txtNombre, y el lector
    // de pantalla dice "Nombre".
    public static JLabel etiqueta(String texto, JComponent campo, int tecla) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setLabelFor(campo);
        etiqueta.setDisplayedMnemonic(tecla);
        nombre(campo, texto);
        return etiqueta;
    }

    // Le pone al campo el nombre que dice el lector de pantalla, sacado de la etiqueta sin "(*)", ":"
    // ni lo que esté entre paréntesis.
    // Ejemplo: "Precio (sin IVA):" → "Precio".
    public static void nombre(JComponent campo, String textoEtiqueta) {
        campo.getAccessibleContext().setAccessibleName(limpiar(textoEtiqueta));
    }

    // El nombre accesible escrito a mano, para botones que solo muestran un símbolo.
    // Ejemplo: el "+" del carrito → "Sumar una unidad de Coca 500".
    public static void nombreExplicito(JComponent componente, String nombre) {
        componente.getAccessibleContext().setAccessibleName(nombre);
    }

    // Saca lo que no tiene que leerse: lo que está entre paréntesis (incluido "(*)") y los dos puntos.
    // Ejemplo: "Nombre (*):" → "Nombre".
    static String limpiar(String texto) {
        return texto.replaceAll("\\([^)]*\\)", "").replace(":", "").trim();
    }

    // Repasa una pantalla ya armada y une cada etiqueta "Texto:" suelta con el campo que le sigue.
    // Ejemplo: "Teléfono:" seguido de un campo → Alt+T lleva a ese campo y el lector dice "Teléfono".
    // 1) Juntar las letras que ya usan otros atajos (para no repetirlas).
    // 2) Unir cada etiqueta con su campo: nombre accesible y Alt+ la primera letra libre.
    // 3) Ponerles nombre a las tablas que no tienen (el título de la ventana).
    // Lo que ya estaba unido no se toca, así que sirve también para pantallas hechas a mano.
    public static void asociarEtiquetas(Container raiz) {
        // 1) Letras ya usadas.
        Set<Integer> usados = new HashSet<>();
        recolectarMnemonicos(raiz, usados);
        // 2) Unir etiquetas y campos.
        asociar(raiz, usados);
        // 3) Nombres de las tablas.
        nombrarTablas(raiz);
    }

    // Junta las letras que ya son atajo de algún botón o etiqueta, en toda la pantalla, para no darle
    // la misma letra a dos cosas. Ejemplo: si "Guardar" ya usa Alt+G, ninguna etiqueta la recibe.
    private static void recolectarMnemonicos(Component componente, Set<Integer> usados) {
        if (componente instanceof AbstractButton && ((AbstractButton) componente).getMnemonic() != 0)
            usados.add(((AbstractButton) componente).getMnemonic());
        if (componente instanceof JLabel && ((JLabel) componente).getDisplayedMnemonic() != 0)
            usados.add(((JLabel) componente).getDisplayedMnemonic());
        if (componente instanceof Container)
            for (Component hijo : ((Container) componente).getComponents()) recolectarMnemonicos(hijo, usados);
    }

    // Recorre la pantalla y une cada etiqueta con el campo que está justo después (o adentro del panel
    // que sigue): así se arman los formularios del sistema (etiqueta, campo, etiqueta, campo).
    private static void asociar(Container cont, Set<Integer> usados) {
        Component[] hijos = cont.getComponents();
        for (int i = 0; i < hijos.length; i++) {
            if (hijos[i] instanceof JLabel) {
                JLabel etiqueta = (JLabel) hijos[i];
                if (etiqueta.getLabelFor() == null && esEtiquetaDeCampo(etiqueta.getText()) && i + 1 < hijos.length) {
                    JComponent campo = primerCampo(hijos[i + 1]);
                    if (campo != null) {
                        // El nombre se mira antes de unir: al unir, el campo toma el texto de la
                        // etiqueta con los dos puntos, y ese no cuenta como nombre propio.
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

    // ¿Es la etiqueta de un campo? Sí: "Buscar:" (corta y termina en un solo ":").
    // No: "Registros: 0" o "Cliente: Juan" (muestran un dato, no lo piden), un texto sin ":" al final,
    // uno de más de 45 letras o uno en HTML.
    static boolean esEtiquetaDeCampo(String texto) {
        if (texto == null) return false;
        String recortado = texto.trim();
        return recortado.length() > 1 && recortado.length() <= 45 && recortado.endsWith(":") && recortado.indexOf(':') == recortado.length() - 1
            && !recortado.startsWith("<html>");
    }

    // El primer campo donde se puede escribir o elegir (texto editable, combo o spinner), en el
    // componente o adentro de él. Un texto de solo lectura no cuenta. Si no hay, null.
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

    // La primera letra del texto que nadie usa como atajo, sin importar mayúsculas ni tildes, y la
    // marca como usada.
    // Ejemplo: "Descripción:" con la D ya usada → la E. Si se usaron todas las letras, 0 (sin atajo).
    static int teclaLibre(String texto, Set<Integer> usados) {
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase();
        for (char letra : sinTildes.toCharArray()) {
            if (letra >= 'A' && letra <= 'Z' && usados.add((int) letra)) return letra; // VK_A..VK_Z == 'A'..'Z'
        }
        return 0;
    }

    // Les pone nombre a las tablas que no tienen, con el título de la ventana (y el de la pestaña, si
    // hay varias). Si se repite, le agrega un número.
    // Ejemplo: la tabla de Historial de Ventas → "Historial de Ventas"; con pestañas, se agrega la
    // pestaña ("Ventana – Pestaña").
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

    // El título de la pestaña donde está el componente, o "tabla" si no está en ninguna.
    private static String tituloDePestania(Component componente) {
        for (Component hijo = componente, padre = componente.getParent(); padre != null; hijo = padre, padre = padre.getParent()) {
            if (padre instanceof JTabbedPane) {
                int i = ((JTabbedPane) padre).indexOfComponent(hijo);
                if (i >= 0) return ((JTabbedPane) padre).getTitleAt(i);
            }
        }
        return "tabla";
    }

    // Junta todas las tablas que hay adentro del componente, en el orden en que aparecen.
    private static void buscarTablas(Component componente, List<JTable> out) {
        if (componente instanceof JTable) out.add((JTable) componente);
        if (componente instanceof Container)
            for (Component hijo : ((Container) componente).getComponents()) buscarTablas(hijo, out);
    }
}
