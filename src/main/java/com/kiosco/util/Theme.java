package com.kiosco.util;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.util.ArrayList;

/**
 * Sistema visual central de KiosMar — paleta AMELIA.
 * Traducción a Java Swing de la guía (originalmente WinForms).
 *
 * Uso: {@link #install()} una vez en main(), DESPUÉS del Look&Feel y ANTES de crear ventanas.
 * Botones: {@link #applyButtonStyle(AbstractButton, String)}. Badges: {@link #badgeRenderer()}.
 */
public final class Theme {

    private Theme() {}

    // ── Base ────────────────────────────────────────────────────────────────
    public static final Color PAGE_BACKGROUND    = new Color(0xFFFDF9);
    public static final Color CARD_BACKGROUND     = new Color(0xF6F5F2);
    public static final Color CARD_WHITE          = Color.WHITE;
    public static final Color INPUT_FILL          = new Color(0xFBFAF7);
    public static final Color BORDER_LIGHT        = new Color(0xE4E1DA);

    // ── Texto ───────────────────────────────────────────────────────────────
    public static final Color TEXT_PRIMARY        = new Color(0x26313F);
    public static final Color TEXT_SECONDARY      = new Color(0x5A6375);
    public static final Color TEXT_INACTIVE       = new Color(0xB8B9C2);

    // ── Header / botón principal ────────────────────────────────────────────
    public static final Color BTN_PRIMARY_BG      = new Color(0x1E293B);
    public static final Color BTN_PRIMARY_FORE    = Color.WHITE;
    public static final Color BTN_PRIMARY_HOVER   = new Color(0x141C28);

    // ── Menú / tabs ─────────────────────────────────────────────────────────
    public static final Color COOL_CREAM          = new Color(0xF0ECE4);
    public static final Color SELECTION_BACK      = new Color(0xE8EDF8);

    // ── Badges ──────────────────────────────────────────────────────────────
    public static final Color BADGE_ACTIVE_BG     = new Color(0xDCFCE7);
    public static final Color BADGE_ACTIVE_TEXT   = new Color(0x166534);
    public static final Color BADGE_DANGER_BG     = new Color(0xFEE2E2);
    public static final Color BADGE_DANGER_TEXT   = new Color(0x991B1B);
    public static final Color BADGE_WARNING_BG    = new Color(0xFEF9C3);
    public static final Color BADGE_WARNING_TEXT  = new Color(0x854D0E);
    public static final Color BADGE_NEUTRAL_BG    = new Color(0xF1F5F9);
    public static final Color BADGE_NEUTRAL_TEXT  = new Color(0x64748B);
    public static final Color BADGE_INFO_BG       = new Color(0xDBEAFE);
    public static final Color BADGE_INFO_TEXT     = new Color(0x1D4ED8);

    // ── Tabla ───────────────────────────────────────────────────────────────
    public static final Color TABLE_HEADER_BACK   = Color.WHITE;
    public static final Color TABLE_HEADER_FORE   = new Color(0x5A6375);
    public static final Color ROW_BACKGROUND      = Color.WHITE;
    public static final Color ROW_ALT_BACKGROUND  = new Color(0xFAF9F6);
    public static final Color GRID_LINE           = new Color(0xE4E1DA);

    /**
     * Marcador de AVISO para los textos de la interfaz.
     *
     * No es "⚠" fijo a propósito. Ese carácter (U+26A0) NO existe en Segoe UI ni
     * en Arial —verificado con {@code Font.canDisplay}— y esta clase le impone
     * Segoe UI a toda la aplicación en {@link #normalizeFonts}. Resultado: en
     * cuatro pantallas se dibujaba el cuadrito hueco de glifo faltante.
     *
     * El detalle que lo hizo difícil de ubicar: el código que pone el símbolo
     * está bien; lo que lo rompe es el tema que corre DESPUÉS y cambia la fuente
     * por una que no lo tiene. Con el "Dialog" por defecto de Swing se veía
     * perfecto.
     *
     * Se elige en tiempo de ejecución contra la fuente real, así que si mañana se
     * cambia la tipografía el símbolo se degrada solo en vez de volver al cuadrito.
     */
    public static final String AVISO = primeroQueSeVea("⚠", "▲", "!");

    /** Marcador de OK / correcto. Mismo problema que {@link #AVISO}: "✓" (U+2713)
     *  tampoco existe en Segoe UI ni en Arial. */
    public static final String OK = primeroQueSeVea("✓", "√", "+");

    /**
     * El primer texto cuyos caracteres la fuente base pueda dibujar de verdad.
     * El último de la lista tiene que ser ASCII puro: es la red de seguridad.
     */
    private static String primeroQueSeVea(String... candidatos) {
        Font f = new Font("Segoe UI", Font.PLAIN, 12);
        for (String c : candidatos) {
            boolean todos = true;
            for (char ch : c.toCharArray()) {
                if (!f.canDisplay(ch)) { todos = false; break; }
            }
            if (todos) return c;
        }
        return candidatos[candidatos.length - 1];
    }

    public static final Font FONT_BASE   = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_HEADER = new Font("Segoe UI", Font.BOLD, 12);

    // ── Instalación global (UIManager) ──────────────────────────────────────
    public static void install() {
        // Fuente Segoe UI en todos los componentes
        for (Object key : new ArrayList<>(UIManager.getDefaults().keySet())) {
            if (key != null && key.toString().endsWith(".font")) UIManager.put(key, FONT_BASE);
        }
        UIManager.put("defaultFont", FONT_BASE);

        UIManager.put("Panel.background",            PAGE_BACKGROUND);
        UIManager.put("OptionPane.background",       PAGE_BACKGROUND);

        // Textos de los JOptionPane, en español. Los pone Swing según el Locale
        // del sistema, no cada llamada: por eso aparecían diálogos con "Input",
        // "OK" y "Cancel" en medio de una aplicación en castellano, sin que el
        // código que los abría dijera nada en inglés. Se fija acá, en un solo
        // lugar, y vale también para los diálogos que se escriban después.
        UIManager.put("OptionPane.okButtonText",     "Aceptar");
        UIManager.put("OptionPane.cancelButtonText", "Cancelar");
        UIManager.put("OptionPane.yesButtonText",    "Sí");
        UIManager.put("OptionPane.noButtonText",     "No");
        UIManager.put("OptionPane.inputDialogTitle", "Ingresar dato");
        UIManager.put("OptionPane.titleText",        "Aviso");
        UIManager.put("OptionPane.messageDialogTitle", "Aviso");
        UIManager.put("TextField.background",        INPUT_FILL);
        UIManager.put("TextField.foreground",        TEXT_PRIMARY);
        UIManager.put("TextField.caretForeground",   TEXT_PRIMARY);
        UIManager.put("PasswordField.background",     INPUT_FILL);
        UIManager.put("ComboBox.background",         INPUT_FILL);
        UIManager.put("ComboBox.foreground",         TEXT_PRIMARY);
        UIManager.put("TextArea.background",         INPUT_FILL);
        UIManager.put("TextArea.foreground",         TEXT_PRIMARY);
        UIManager.put("Label.foreground",            TEXT_PRIMARY);
        UIManager.put("CheckBox.background",         PAGE_BACKGROUND);
        UIManager.put("CheckBox.foreground",         TEXT_PRIMARY);
        UIManager.put("RadioButton.background",      PAGE_BACKGROUND);
        UIManager.put("RadioButton.foreground",      TEXT_PRIMARY);
        UIManager.put("TitledBorder.titleColor",     TEXT_PRIMARY);

        UIManager.put("Table.background",            ROW_BACKGROUND);
        UIManager.put("Table.foreground",            TEXT_PRIMARY);
        UIManager.put("Table.gridColor",             GRID_LINE);
        UIManager.put("Table.selectionBackground",   SELECTION_BACK);
        UIManager.put("Table.selectionForeground",   TEXT_PRIMARY);
        UIManager.put("TableHeader.background",       TABLE_HEADER_BACK);
        UIManager.put("TableHeader.foreground",       TABLE_HEADER_FORE);
        UIManager.put("TableHeader.font",             FONT_HEADER);
        UIManager.put("ScrollPane.background",        PAGE_BACKGROUND);
        UIManager.put("Viewport.background",          ROW_BACKGROUND);

        UIManager.put("MenuBar.background",          COOL_CREAM);
        UIManager.put("MenuBar.foreground",          TEXT_PRIMARY);
        UIManager.put("Menu.background",             COOL_CREAM);
        UIManager.put("Menu.foreground",             TEXT_PRIMARY);
        UIManager.put("Menu.selectionBackground",    SELECTION_BACK);
        UIManager.put("Menu.selectionForeground",    TEXT_PRIMARY);
        UIManager.put("MenuItem.background",         CARD_WHITE);
        UIManager.put("MenuItem.foreground",         TEXT_PRIMARY);
        UIManager.put("MenuItem.selectionBackground", SELECTION_BACK);
        UIManager.put("MenuItem.selectionForeground", TEXT_PRIMARY);

        // Barra de título de los JInternalFrame (el titlebar nativo del JFrame no se puede recolorear)
        UIManager.put("InternalFrame.activeTitleBackground",   BTN_PRIMARY_BG);
        UIManager.put("InternalFrame.activeTitleForeground",   Color.WHITE);
        UIManager.put("InternalFrame.inactiveTitleBackground", CARD_BACKGROUND);
        UIManager.put("InternalFrame.inactiveTitleForeground", TEXT_SECONDARY);

        // Auto-styling de botones: cada ventana/diálogo (Window) al abrirse estila sus botones.
        // (Los JInternalFrame no son Window; esos se estilan en MainWindow.abrirInternalFrame.)
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == java.awt.event.WindowEvent.WINDOW_OPENED
                    && event.getSource() instanceof Container) {
                styleButtonsByText((Container) event.getSource());
                normalizeFonts((Container) event.getSource());
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    /** Unifica la familia tipográfica a Segoe UI en todo el árbol (preserva tamaño y estilo). */
    public static void normalizeFonts(Container root) {
        if (root == null) return;
        for (Component c : root.getComponents()) {
            Font f = c.getFont();
            if (f != null && !"Segoe UI".equalsIgnoreCase(f.getFamily())) {
                c.setFont(new Font("Segoe UI", f.getStyle(), f.getSize()));
            }
            if (c instanceof Container) normalizeFonts((Container) c);
        }
    }

    // ── Botones (Swing no hereda color del UIManager → estilo explícito) ─────
    public static void applyButtonStyle(AbstractButton btn, String variant) {
        if (variant == null || "secondary".equals(variant)) return; // dejar nativo (no cambia tamaño ni estilo)
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        switch (variant) {
            case "primary":     btn.setBackground(BTN_PRIMARY_BG);   btn.setForeground(BTN_PRIMARY_FORE);   break;
            case "positive":    btn.setBackground(BADGE_ACTIVE_BG);  btn.setForeground(BADGE_ACTIVE_TEXT);  break;
            case "warning":     btn.setBackground(BADGE_WARNING_BG); btn.setForeground(BADGE_WARNING_TEXT); break;
            case "destructive":
                btn.setBackground(BADGE_DANGER_BG);
                btn.setForeground(BADGE_DANGER_TEXT);
                // Lo irreversible además va enmarcado. El color solo no alcanza para
                // separarlo de "warning" —los dos son fondos pastel— y son botones
                // que suelen estar en la misma barra: el borde le da un peso que se
                // nota antes de leer el texto.
                btn.setBorderPainted(true);
                btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BADGE_DANGER_TEXT, 1, true),
                    BorderFactory.createEmptyBorder(4, 12, 4, 12)));
                break;
            default: break;
        }
    }

    // Atajos por nombre de variante
    public static void primary(AbstractButton b)     { applyButtonStyle(b, "primary"); }
    public static void positive(AbstractButton b)    { applyButtonStyle(b, "positive"); }
    public static void destructive(AbstractButton b) { applyButtonStyle(b, "destructive"); }
    public static void warning(AbstractButton b)     { applyButtonStyle(b, "warning"); }
    public static void secondary(AbstractButton b)   { applyButtonStyle(b, "secondary"); }

    /** Estila los JButton de ACCIÓN (primary/positive/destructive); los comunes quedan nativos. */
    public static void styleButtonsByText(Container root) {
        if (root == null) return;
        for (Component c : root.getComponents()) {
            if (c instanceof JButton) {
                applyButtonStyle((JButton) c, variantForText(((JButton) c).getText()));
            } else if (c instanceof Container) {
                styleButtonsByText((Container) c);
            }
        }
    }

    /**
     * Variante de botón según su texto (solo acciones; el resto queda secondary=nativo).
     *
     * "Cerrar Caja" y "Registrar Retiro" NO comparten variante, aunque los dos
     * saquen plata de la conversación. Estaban los dos en "destructive" y por eso
     * salían del mismo rosa, uno al lado del otro en la misma barra:
     *
     *  - Registrar Retiro anota un movimiento. Si se equivocó, se registra el
     *    ingreso inverso y listo. Es un aviso → warning.
     *  - Cerrar Caja TERMINA EL TURNO y dispara el arqueo. No hay "descerrar":
     *    hay que abrir uno nuevo, y la diferencia queda escrita. Es destructive.
     *
     * Que dos botones de peso tan distinto se vean iguales es lo que hace que se
     * aprieten por confusión, y el que se aprieta de más es el caro.
     */
    public static String variantForText(String text) {
        String t = text == null ? "" : text.trim().toLowerCase();
        if (t.isEmpty()) return "secondary";
        // Irreversibles: terminan algo o borran algo.
        // (Los "Anular ..." quedan afuera a propósito por ahora: son igual de
        //  irreversibles, pero meterlos acá repinta Historial de Compras y de
        //  Ventas, que no se tocaron ni se probaron en este cambio.)
        if (has(t, "cerrar caja", "cerrar turno", "eliminar", "borrar")) return "destructive";
        // Sacan plata del cajón, pero son un movimiento más: se corrigen con otro.
        if (has(t, "registrar egreso", "registrar retiro")) return "warning";
        if (has(t, "abrir caja")) return "positive";
        if (has(t, "cobrar", "guardar", "registrar", "confirmar", "aceptar", "finalizar")) return "primary";
        return "secondary"; // cancelar, cerrar, limpiar, buscar, ver, actualizar, nuevo, alertas, ... → nativo
    }

    private static boolean has(String t, String... claves) {
        for (String k : claves) if (t.contains(k)) return true;
        return false;
    }

    // ── Badges de estado para celdas de tabla ───────────────────────────────
    public static TableCellRenderer badgeRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                    boolean foc, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, value, sel, foc, row, col);
                setFont(FONT_HEADER); // negrita
                if (value instanceof Boolean) setText(((Boolean) value) ? "Activo" : "Inactivo");
                Color[] cols = coloresPara(value);
                if (!sel) c.setForeground(cols[1]); // solo texto en color, sin fondo
                return c;
            }
        };
    }

    /** Devuelve {bg, fg} para un valor de estado (paleta AMELIA). */
    public static Color[] coloresPara(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value) ? new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT}
                                     : new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        }
        String s = value == null ? "" : value.toString().trim().toUpperCase();
        if (m(s, "ACTIVO", "ACTIVA", "AL DÍA", "AL DIA", "ABIERTO", "ABIERTA", "PAGADA", "PAGADO", "NORMAL"))
            return new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT};
        if (m(s, "INACTIVO", "INACTIVA", "CERRADO", "CERRADA", "PENDIENTE", "ANULADA", "ANULADO", "BLOQUEADA", "SIN STOCK"))
            return new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        if (m(s, "VENCIDO", "VENCIDA", "RECIBIDA", "POR VENCER", "STOCK BAJO", "BAJO"))
            return new Color[]{BADGE_WARNING_BG, BADGE_WARNING_TEXT};
        if (m(s, "CUENTA_CORRIENTE", "CONFIRMADO", "CONFIRMADA"))
            return new Color[]{BADGE_INFO_BG, BADGE_INFO_TEXT};
        return new Color[]{BADGE_NEUTRAL_BG, BADGE_NEUTRAL_TEXT};
    }

    private static boolean m(String s, String... claves) {
        for (String k : claves) if (s.equals(k) || s.contains(k)) return true;
        return false;
    }

    // ── Selector de fecha (JSpinner, sin dependencias) ──────────────────────
    /** JSpinner de fecha con formato dd/MM/yyyy (flechas para ajustar; sin escribir todo). */
    public static JSpinner dateSpinner(java.time.LocalDate inicial) {
        JSpinner sp = new JSpinner(new SpinnerDateModel());
        sp.setEditor(new JSpinner.DateEditor(sp, "dd/MM/yyyy"));
        if (inicial != null) {
            sp.setValue(java.util.Date.from(inicial.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        }
        return sp;
    }

    /** Lee la fecha de un JSpinner creado con {@link #dateSpinner}. */
    public static java.time.LocalDate spinnerDate(JSpinner sp) {
        java.util.Date d = (java.util.Date) sp.getValue();
        return d.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }
}
