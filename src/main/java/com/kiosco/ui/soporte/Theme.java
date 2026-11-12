package com.kiosco.ui.soporte;

import java.awt.*;
import java.awt.event.WindowEvent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.regex.Pattern;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

import com.formdev.flatlaf.FlatLightLaf;


/**
 * Sistema visual central de KiosMar: paleta de colores, fuentes, estilos de botones y
 * de badges (etiquetas de estado coloreadas) para toda la interfaz Swing, más algunos
 * componentes de apoyo (selector de fecha, estado vacío de tablas).
 * <p>
 * Swing es la biblioteca de Java para armar ventanas; el UIManager es su tabla central de
 * "claves de estilo" (por ejemplo {@code Table.background}) que consultan todos los
 * componentes al dibujarse. Esta clase carga esa tabla con la paleta del sistema, de modo
 * que las pantallas no definen colores propios: los piden acá. Así un cambio de color se
 * hace en un solo lugar y toda la aplicación se ve como un único producto.
 * <p>
 * Orden de uso en {@code main()}: primero {@link #installLookAndFeel()} (aspecto visual),
 * después {@link #install()}, y recién entonces crear ventanas.
 * Botones: {@link #applyButtonStyle(AbstractButton, String)}. Badges: {@link #badgeRenderer()}.
 * <p>
 * Los textos de color cuidan el contraste (relación de luminosidad entre texto y fondo) para
 * que se lean bien: ver las notas de {@link #BORDER_INPUT} y {@link #TEXT_INACTIVE}.
 */
public final class Theme {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Theme.class);

    private Theme() {}

    // ── Base: fondos de página, tarjetas, campos de entrada y bordes ────────
    public static final Color PAGE_BACKGROUND    = new Color(0xFFFDF9);
    public static final Color CARD_BACKGROUND     = new Color(0xF6F5F2);
    public static final Color CARD_WHITE          = Color.WHITE;
    public static final Color INPUT_FILL          = new Color(0xFBFAF7);
    public static final Color BORDER_LIGHT        = new Color(0xE4E1DA);
    /** Borde de campos de entrada: >= 3:1 contra los fondos (WCAG 1.4.11). BORDER_LIGHT queda sólo para separadores decorativos. */
    public static final Color BORDER_INPUT        = new Color(0x8F8B80);

    // ── Texto: tres niveles de jerarquía (principal, secundario, inactivo) ──
    public static final Color TEXT_PRIMARY        = new Color(0x26313F);
    public static final Color TEXT_SECONDARY      = new Color(0x5A6375);
    public static final Color TEXT_INACTIVE       = new Color(0x626A79); // >= 4.5:1 sobre todos los fondos (contraste legible)

    // ── Botón principal (azul oscuro con texto blanco; también color de foco) ─
    public static final Color BTN_PRIMARY_BG      = new Color(0x1E293B);
    public static final Color BTN_PRIMARY_FORE    = Color.WHITE;

    // ── Menú / tabs ─────────────────────────────────────────────────────────
    public static final Color COOL_CREAM          = new Color(0xF0ECE4);
    public static final Color SELECTION_BACK      = new Color(0xE8EDF8);

    // ── Badges: pares fondo/texto por significado (verde = bien, rojo = problema,
    //    amarillo = atención, gris = neutro, azul = informativo) ─────────────────
    public static final Color BADGE_ACTIVE_BG     = new Color(0xDCFCE7);
    public static final Color BADGE_ACTIVE_TEXT   = new Color(0x166534);
    public static final Color BADGE_DANGER_BG     = new Color(0xFEE2E2);
    public static final Color BADGE_DANGER_TEXT   = new Color(0x991B1B);
    public static final Color BADGE_WARNING_BG    = new Color(0xFEF9C3);
    public static final Color BADGE_WARNING_TEXT  = new Color(0x854D0E);
    public static final Color BADGE_NEUTRAL_BG    = new Color(0xF1F5F9);
    public static final Color BADGE_NEUTRAL_TEXT  = new Color(0x56627A); // 5,6:1 sobre BADGE_NEUTRAL_BG
    public static final Color BADGE_INFO_BG       = new Color(0xDBEAFE);
    public static final Color BADGE_INFO_TEXT     = new Color(0x1D4ED8);
    // ── Botones: un par de colores por variante (ver applyButtonStyle) ──
    // Son propios de los botones aunque hoy repitan los tonos de las etiquetas: cambiar,
    // por ejemplo, el rojo de todos los "Eliminar" es tocar BTN_PELIGRO_* y nada más
    // (las etiquetas "VENCIDA", los importes en rojo, etc. no cambian).
    public static final Color BTN_PELIGRO_BG      = new Color(0xFEE2E2);   // Eliminar, Anular
    public static final Color BTN_PELIGRO_TEXT    = new Color(0x991B1B);
    public static final Color BTN_INFO_BG         = new Color(0xDBEAFE);   // Ver..., Exportar, Configurar
    public static final Color BTN_INFO_TEXT       = new Color(0x1D4ED8);
    public static final Color BTN_AVISO_BG        = new Color(0xFEF9C3);   // Registrar Retiro/Egreso
    public static final Color BTN_AVISO_TEXT      = new Color(0x854D0E);
    public static final Color BTN_POSITIVO_BG     = new Color(0xDCFCE7);   // Abrir Caja, Registrar Ingreso
    public static final Color BTN_POSITIVO_TEXT   = new Color(0x166534);
    // Lila: botones de acciones delicadas que no borran nada (Reset Pass, Registrar Pago de Deuda).
    public static final Color BTN_LILA_BG         = new Color(0xEDE9FE);
    public static final Color BTN_LILA_TEXT       = new Color(0x5B21B6);
    /** Texto sobre un fondo oscuro (botón principal, aviso flotante, fila bloqueada). */
    public static final Color TEXTO_SOBRE_OSCURO  = Color.WHITE;

    // ── Tabla: encabezado, filas y líneas de grilla ─────────────────────────
    public static final Color TABLE_HEADER_BACK   = Color.WHITE;
    public static final Color TABLE_HEADER_FORE   = new Color(0x5A6375);
    public static final Color ROW_BACKGROUND      = Color.WHITE;
    public static final Color GRID_LINE           = new Color(0xE4E1DA);

    // ── Colores con significado (textos y fondos de fila) ───────────────────
    // Las pantallas piden el color por su sentido ("peligro", "ok") y no por su valor, así la
    // paleta se cambia en un solo lugar. Los textos cumplen contraste AA sobre blanco.
    /** Texto de algo correcto o a favor (vuelto, cobro, entrada de stock, saldo al día). */
    public static final Color TEXT_OK      = BADGE_ACTIVE_TEXT;
    /** Texto de algo malo o en contra (deuda, saldo negativo, anulación). */
    public static final Color TEXT_DANGER  = BADGE_DANGER_TEXT;
    /** Texto informativo o de acción neutra (cuotas, saldo positivo de referencia). */
    public static final Color TEXT_INFO    = BADGE_INFO_TEXT;

    /** Fondo de fila de un registro dado de baja (cliente, producto, proveedor o usuario inactivo). */
    public static final Color FILA_INACTIVA    = new Color(0xFFF0F0);
    /** Fondo de fila con deuda o saldo pendiente. */
    public static final Color FILA_PELIGRO     = new Color(0xFFE4E4);
    /** Fondo de fila de un producto vencido. */
    public static final Color FILA_VENCIDA     = new Color(0xFFB4B4);
    /** Fondo de fila de un producto por vencer (menos de 7 días). */
    public static final Color FILA_POR_VENCER  = new Color(0xFFFFC8);
    /** Fondo de fila de un producto con stock bajo. */
    public static final Color FILA_STOCK_BAJO  = new Color(0xFFDCB4);

    /**
     * Marcador de AVISO para los textos de la interfaz.
     *
     * No es "⚠" fijo a propósito: ese carácter (U+26A0) no existe en Segoe UI ni en Arial
     * (se comprueba con {@code Font.canDisplay}) y esta clase impone Segoe UI a toda la
     * aplicación en {@link #normalizeFonts}, por lo que se dibujaría el cuadrito hueco de
     * glifo faltante.
     *
     * Se elige en tiempo de ejecución contra la fuente real, así que si cambia la
     * tipografía el símbolo se degrada solo en vez de mostrar el cuadrito. Orden de
     * preferencia: "⚠", "▲" y, como último recurso, "!".
     */
    public static final String AVISO = primeroQueSeVea("⚠", "▲", "!");

    /** Marcador de OK / correcto. Se elige igual que {@link #AVISO}, porque "✓" (U+2713)
     *  tampoco existe en Segoe UI ni en Arial. */
    public static final String OK = primeroQueSeVea("✓", "√", "+");

    /**
     * El primer texto cuyos caracteres la fuente base pueda dibujar de verdad.
     * El último de la lista tiene que ser ASCII puro: es la red de seguridad.
     * Se pregunta con {@code Font.canDisplay} carácter por carácter; si ninguno de los
     * candidatos se puede dibujar, devuelve el último.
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

    // Fuente de todo el sistema (Segoe UI 12) y su variante en negrita para encabezados.
    public static final Font FONT_BASE   = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_HEADER = new Font("Segoe UI", Font.BOLD, 12);

    // Tamaños con nombre: las pantallas eligen por el papel del texto y no por los puntos.
    /** Línea de resumen sobre una tabla ("Total: 12 registros"). */
    public static final Font FONT_RESUMEN         = new Font("Segoe UI", Font.BOLD, 13);
    /** Dato que tiene que destacar un poco (estado de pago, botón de guardar). */
    public static final Font FONT_DESTACADO       = new Font("Segoe UI", Font.BOLD, 14);
    /** Título de diálogo o total de una compra. */
    public static final Font FONT_TITULO          = new Font("Segoe UI", Font.BOLD, 16);
    /** Título grande de una ventana o de un botón principal (Cobrar). */
    public static final Font FONT_TITULO_GRANDE   = new Font("Segoe UI", Font.BOLD, 18);
    /** El total a cobrar: tiene que ser lo más grande de la pantalla de venta. */
    public static final Font FONT_TOTAL           = new Font("Segoe UI", Font.BOLD, 22);
    /** Texto que se escribe en un campo importante (importe, búsqueda). */
    public static final Font FONT_ENTRADA         = new Font("Segoe UI", Font.PLAIN, 14);
    /** Campo de búsqueda del punto de venta, pensado para leerse a distancia. */
    public static final Font FONT_ENTRADA_GRANDE  = new Font("Segoe UI", Font.PLAIN, 16);
    /** Aclaraciones y textos de ayuda en cursiva. */
    public static final Font FONT_AYUDA           = new Font("Segoe UI", Font.ITALIC, 11);
    /** Texto chico (botones secundarios dentro de un aviso). */
    public static final Font FONT_CHICA           = new Font("Segoe UI", Font.PLAIN, 11);
    /** Ancho fijo: tickets y códigos. */
    public static final Font FONT_MONO            = new Font("Monospaced", Font.PLAIN, 12);
    /** Ancho fijo grande: contraseñas o códigos que se leen de un vistazo. */
    public static final Font FONT_MONO_GRANDE     = new Font("Monospaced", Font.BOLD, 18);

    // ── Look & Feel base (aspecto general de los componentes) ────────────────
    /**
     * Instala FlatLaf como Look&amp;Feel (aspecto visual) en lugar del nativo de Windows.
     *
     * FlatLaf es plano por diseño (sin el relieve 3D de los controles nativos), así que la
     * misma paleta se ve moderna sin tocar cada pantalla.
     *
     * Debe llamarse primero, y recién después {@link #install()}, que sigue siendo la única
     * fuente de verdad de los colores: los expresa tanto en las claves estándar de Swing
     * como en las propias de FlatLaf (arcos, accentColor).
     * <p>
     * Qué configura: radios de esquina redondeada, barras de desplazamiento finas y sin
     * flechas, colores de foco y de borde, y la pestaña seleccionada. Si FlatLaf no se
     * puede instalar, sólo se registra un aviso y la aplicación sigue con el aspecto que
     * Swing ya tenía.
     */
    public static void installLookAndFeel() {
        // Arcos: mismo radio en botones, campos y checkboxes para que se vea como un
        // solo sistema.
        UIManager.put("Button.arc", 10);
        UIManager.put("Component.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("CheckBox.arc", 4);
        UIManager.put("ProgressBar.arc", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.showButtons", false);

        // Foco/selección: FlatLaf tiñe checkboxes, radios, barras de progreso y el anillo
        // de foco con este color único, en lugar de su azul de fábrica.
        UIManager.put("Component.accentColor", BTN_PRIMARY_BG);
        UIManager.put("Component.focusColor", BTN_PRIMARY_BG);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);

        // Bordes finos y consistentes con BORDER_LIGHT (cada Look&Feel nativo trae su propio
        // gris de borde, distinto según el sistema operativo).
        UIManager.put("Component.borderColor", BORDER_INPUT);
        UIManager.put("Component.disabledBorderColor", BORDER_LIGHT);
        UIManager.put("TabbedPane.selectedBackground", CARD_WHITE);
        UIManager.put("TabbedPane.underlineColor", BTN_PRIMARY_BG);

        try {
            UIManager.setLookAndFeel(new FlatLightLaf());
        } catch (UnsupportedLookAndFeelException ex) {
            // Si no se puede instalar FlatLaf se sigue con el Look&Feel que Swing ya tenía
            // activo, para no frenar la aplicación por un tema puramente estético.
            log.warn("No se pudo instalar FlatLaf, se continúa con el L&F por defecto", ex);
        }
    }

    // ── Instalación global (UIManager) ──────────────────────────────────────
    /**
     * Carga en el UIManager la paleta y las fuentes del sistema y deja activado el estilo
     * automático de botones.
     * <ol>
     *   <li>Reemplaza todas las fuentes registradas por Segoe UI.</li>
     *   <li>Fija colores de fondo y texto de paneles, campos, combos, tablas, menús y barras
     *       de título de ventanas internas.</li>
     *   <li>Traduce al español los botones y títulos de los diálogos {@code JOptionPane}.</li>
     *   <li>Registra un oyente global: cada vez que se abre una ventana o diálogo, se
     *       estilan sus botones de acción y se unifica su tipografía. Así las pantallas no
     *       tienen que llamar a Theme una por una.</li>
     * </ol>
     * Debe llamarse una vez, después de {@link #installLookAndFeel()} y antes de crear ventanas.
     */
    public static void install() {
        // Fuente Segoe UI en todos los componentes
        for (Object key : new ArrayList<>(UIManager.getDefaults().keySet())) {
            if (key != null && key.toString().endsWith(".font")) UIManager.put(key, FONT_BASE);
        }
        UIManager.put("defaultFont", FONT_BASE);

        UIManager.put("Panel.background",            PAGE_BACKGROUND);
        UIManager.put("OptionPane.background",       PAGE_BACKGROUND);

        // Textos de los JOptionPane en español. Swing los toma del Locale (configuración
        // regional) del sistema y no de cada llamada; se fijan acá, en un solo lugar, para
        // que no aparezcan botones en inglés ("OK", "Cancel") y valgan para todo diálogo.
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
        // La fila elegida se ve celeste aunque la tabla no tenga el foco (sin esto, FlatLaf la pinta gris).
        UIManager.put("Table.selectionInactiveBackground", SELECTION_BACK);
        UIManager.put("Table.selectionInactiveForeground", TEXT_PRIMARY);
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
            if (event.getID() == WindowEvent.WINDOW_OPENED
                    && event.getSource() instanceof Container) {
                styleButtonsByText((Container) event.getSource());
                normalizeFonts((Container) event.getSource());
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    /**
     * Unifica la familia tipográfica a Segoe UI en todo el árbol (preserva tamaño y estilo).
     * Recorre recursivamente los componentes hijos de {@code root}; sirve para componentes
     * creados con otra fuente por defecto, que el UIManager no alcanza.
     */
    public static void normalizeFonts(Container root) {
        if (root == null) return;
        for (Component c : root.getComponents()) {
            Font f = c.getFont();
            if (f != null && !"Segoe UI".equalsIgnoreCase(f.getFamily())) {
                c.setFont(new Font("Segoe UI", f.getStyle(), f.getSize()));
            }
            if (c instanceof JTable) alinearNumeros((JTable) c);
            if (c instanceof Container) normalizeFonts((Container) c);
        }
    }

    /** Importe con símbolo de moneda o porcentaje, ya formateado como texto. */
    private static final Pattern IMPORTE_O_PORCENTAJE =
        Pattern.compile("^-?\\$\\s?-?[0-9][0-9.,]*$|^-?[0-9][0-9.,]*\\s?%$");

    static boolean esImporteOPorcentaje(Object valor) {
        return valor instanceof String && IMPORTE_O_PORCENTAJE.matcher(((String) valor).trim()).matches();
    }

    /** Marca en la tabla que ya se le aplicó {@link #alinearNumeros}, para no envolverla dos veces. */
    private static final String TABLA_ALINEADA = "kiosmar.numerosAlineados";

    /**
     * Hace que los números de una tabla se vean alineados a la derecha, como en cualquier planilla,
     * para que las cifras de una columna se comparen de un vistazo. Solo afecta a las celdas que
     * usan el dibujado por defecto y cuyo valor es un número o un importe ya formateado como
     * texto ("$1.234,50", "-$200,00") o un porcentaje ("12,5%"); las columnas con su propio
     * dibujado (estados) no cambian, y el resto del texto queda como estaba. Antes los importes
     * en texto quedaban a la izquierda, pegados a la columna Cantidad.
     * Se aplica una sola vez por tabla.
     */
    public static void alinearNumeros(JTable tabla) {
        if (tabla == null || Boolean.TRUE.equals(tabla.getClientProperty(TABLA_ALINEADA))) return;
        tabla.putClientProperty(TABLA_ALINEADA, Boolean.TRUE);
        final TableCellRenderer base = tabla.getDefaultRenderer(Object.class);
        final int original = base instanceof JLabel
            ? ((JLabel) base).getHorizontalAlignment() : SwingConstants.LEFT;
        final boolean[] forzado = {false}; // la última celda se dejó a la derecha
        tabla.setDefaultRenderer(Object.class, (t, valor, sel, foco, fila, col) -> {
            Component comp = base.getTableCellRendererComponent(t, valor, sel, foco, fila, col);
            if (comp instanceof JLabel) {
                JLabel etiqueta = (JLabel) comp;
                if (valor instanceof Number || esImporteOPorcentaje(valor)) {
                    etiqueta.setHorizontalAlignment(SwingConstants.RIGHT);
                    forzado[0] = true;
                } else if (forzado[0]) {
                    // El dibujado por defecto reutiliza la misma etiqueta: se devuelve a su alineación.
                    etiqueta.setHorizontalAlignment(original);
                    forzado[0] = false;
                }
            }
            return comp;
        });
    }

    // ── Botones (Swing no hereda el color del UIManager, por eso el estilo es explícito) ─────
    /**
     * Aplica a un botón una de las variantes visuales del sistema.
     * <ul>
     *   <li>{@code primary}: azul oscuro con texto blanco; acciones principales (Guardar,
     *       Confirmar, Cobrar).</li>
     *   <li>{@code positive}: verde claro; acciones que suman (Abrir Caja, Registrar Ingreso).</li>
     *   <li>{@code warning}: amarillo; acciones que sacan dinero pero se pueden compensar.</li>
     *   <li>{@code destructive}: rojo claro con borde; acciones irreversibles.</li>
     *   <li>{@code secondary} o null: no se toca nada y queda el estilo nativo.</li>
     * </ul>
     * Una variante desconocida sólo deja el botón opaco, sin borde ni marco de foco y con
     * cursor de mano.
     * <p>
     * Se pinta el color de forma explícita porque Swing no lo toma solo de las claves del
     * UIManager para los botones.
     *
     * @param btn     botón a estilar
     * @param variant nombre de la variante (ver lista)
     */
    public static void applyButtonStyle(AbstractButton btn, String variant) {
        if (variant == null || "secondary".equals(variant)) return; // se deja el estilo nativo (no cambia tamaño ni aspecto)
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        switch (variant) {
            case "primary":     btn.setBackground(BTN_PRIMARY_BG);   btn.setForeground(BTN_PRIMARY_FORE);   break;
            case "positive":    btn.setBackground(BTN_POSITIVO_BG);  btn.setForeground(BTN_POSITIVO_TEXT);  break;
            case "warning":     btn.setBackground(BTN_AVISO_BG);     btn.setForeground(BTN_AVISO_TEXT);     break;
            case "info":        btn.setBackground(BTN_INFO_BG);      btn.setForeground(BTN_INFO_TEXT);      break;
            case "lila":        btn.setBackground(BTN_LILA_BG);      btn.setForeground(BTN_LILA_TEXT);      break;
            case "destructive":
                btn.setBackground(BTN_PELIGRO_BG);
                btn.setForeground(BTN_PELIGRO_TEXT);
                // Lo irreversible además va enmarcado: el color solo no alcanza para
                // distinguirlo de "warning" (ambos son fondos pastel y suelen estar en la
                // misma barra); el borde le da un peso visible antes de leer el texto.
                // El marco lo dibuja FlatLaf (no un borde propio de Swing), así conserva las
                // mismas esquinas redondeadas y el mismo alto que el resto de los botones.
                btn.setBorderPainted(true);
                String rojo = String.format("#%06X", BTN_PELIGRO_TEXT.getRGB() & 0xFFFFFF);
                btn.putClientProperty("FlatLaf.style",
                    "borderColor: " + rojo + "; focusedBorderColor: " + rojo + "; borderWidth: 1");
                break;
            default: break;
        }
    }

    // Atajos: cada uno aplica la variante que indica su nombre (ver applyButtonStyle).
    public static void primary(AbstractButton b)     { applyButtonStyle(b, "primary"); }
    public static void positive(AbstractButton b)    { applyButtonStyle(b, "positive"); }
    public static void destructive(AbstractButton b) { applyButtonStyle(b, "destructive"); }
    public static void warning(AbstractButton b)     { applyButtonStyle(b, "warning"); }

    /**
     * Estila los JButton de ACCIÓN (primary/positive/destructive); los comunes quedan nativos.
     * Recorre el árbol de componentes de {@code root} y elige la variante de cada botón según su
     * texto con {@link #variantForText(String)}. Sólo alcanza a {@code JButton}.
     */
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
     * Variante de botón según su texto (sólo acciones; el resto queda en "secondary", el estilo nativo).
     *
     * "Cerrar Caja" y "Registrar Retiro" no comparten variante, porque su peso es distinto:
     *
     *  - Registrar Retiro anota un movimiento; si hubo un error se corrige registrando el
     *    ingreso inverso. Es un aviso: "warning".
     *  - Cerrar Caja termina el turno y dispara el arqueo; no se puede deshacer (hay que
     *    abrir un turno nuevo y la diferencia queda registrada). Es "destructive".
     *
     * Verse distintos evita apretar por confusión el botón más costoso.
     * <p>
     * La comparación ignora mayúsculas y busca el fragmento dentro del texto ("contiene"), por
     * lo que cualquier texto que incluya "cobrar" cae en {@code primary}. El orden de las reglas importa:
     * las más específicas van primero.
     *
     * @param text texto visible del botón (puede ser null)
     * @return {@code destructive}, {@code lila}, {@code warning}, {@code positive}, {@code primary},
     *         {@code info} o {@code secondary}
     */
    public static String variantForText(String text) {
        String t = text == null ? "" : text.trim().toLowerCase();
        if (t.isEmpty()) return "secondary";
        // Irreversibles: terminan algo, borran algo o lo anulan (rojo en todas las pantallas).
        if (has(t, "cerrar caja", "cerrar turno", "eliminar", "borrar", "anular")) return "destructive";
        // Lila: acciones delicadas que no borran nada (cambiar la contraseña de otro usuario,
        // cobrar una deuda de fiado). Va antes del "registrar" genérico.
        if (has(t, "reset", "pago de deuda")) return "lila";
        // Oscuro aunque empiecen con "Ver"/sean ediciones: son las acciones principales de su pantalla.
        if (has(t, "ver ticket", "editar")) return "primary";
        // Azul suave: acciones de consulta o de ajuste que no cobran ni registran plata.
        if (has(t, "actualización masiva", "actualizacion masiva", "configurar")) return "info";
        // Sacan plata del cajón, pero son un movimiento más: se corrigen con otro.
        if (has(t, "registrar egreso", "registrar retiro")) return "warning";
        // "Registrar Ingreso" necesita regla propia: sin ella caería en el "registrar"
        // genérico (primary, el color de "Guardar"/"Confirmar"). Un ingreso de plata a la
        // caja es una buena noticia, igual que "Abrir Caja", que también es positive.
        if (has(t, "registrar ingreso")) return "positive";
        if (has(t, "abrir caja")) return "primary"; // oscuro, letras blancas
        if (has(t, "cobrar", "guardar", "registrar", "confirmar", "aceptar", "finalizar")) return "primary";
        // Dar de alta: "Nuevo Producto", "Nueva Categoría" (igual que Guardar/Registrar).
        if (t.startsWith("nuevo") || t.startsWith("nueva")) return "primary";
        // Consultar o sacar datos: "Ver Detalle", "Ver Comprobante", "Exportar CSV", "Imprimir".
        // "Ver " al principio y con espacio, para que "Volver" no caiga acá.
        if (t.startsWith("ver ") || has(t, "exportar", "imprimir")) return "info";
        return "secondary"; // cancelar, cerrar, limpiar, buscar, alertas, ... → estilo nativo
    }

    /** true si el texto contiene alguna de las claves. */
    private static boolean has(String t, String... claves) {
        for (String k : claves) if (t.contains(k)) return true;
        return false;
    }

    // ── Badges de estado para celdas de tabla ───────────────────────────────
    /**
     * Texto de un estado como se muestra: con mayúscula inicial y el resto en minúscula
     * ("AL DÍA" → "Al día", "STOCK BAJO" → "Stock bajo"). Solo cambia los textos que vienen
     * todos en mayúsculas (los códigos guardados); "Pago parcial" o "Vigente" quedan igual.
     */
    public static String textoDeEstado(String estado) {
        if (estado == null || estado.isEmpty()) return "";
        if (!estado.equals(estado.toUpperCase())) return estado;
        String minuscula = estado.toLowerCase();
        return Character.toUpperCase(minuscula.charAt(0)) + minuscula.substring(1);
    }

    /**
     * Renderizador (objeto que dibuja una celda) para columnas de estado de una JTable.
     * Escribe el texto (sin negrita) con el color que corresponde al valor según
     * {@link #coloresPara(Object)}. Un {@code Boolean} se muestra como "Activo" o "Inactivo".
     * Colorea sólo el texto, sin fondo; en una fila seleccionada deja el color de selección
     * de la tabla para que se siga leyendo.
     */
    public static TableCellRenderer badgeRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                    boolean foc, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, value, sel, foc, row, col);
                if (value instanceof Boolean) setText(((Boolean) value) ? "Activo" : "Inactivo");
                else if (value instanceof String) setText(textoDeEstado((String) value)); // "AL DÍA" -> "Al día"
                Color[] cols = coloresPara(value);
                if (!sel) c.setForeground(cols[1]); // sólo texto en color, sin fondo
                return c;
            }
        };
    }

    /**
     * Estado en letras de color, sin fondo, con el color de {@link #coloresPara} (por ejemplo
     * "Vigente" en verde, "Pago parcial" en ámbar). La usan los detalles.
     */
    public static JLabel badge(String estado) {
        Color[] c = coloresPara(estado);
        JLabel l = new JLabel(textoDeEstado(estado));
        l.setForeground(c[1]);
        return l;
    }

    /**
     * Devuelve {bg, fg} (fondo y texto) para un valor de estado (paleta AMELIA).
     * <p>
     * Un {@code Boolean} da verde si es true y rojo si es false. Un texto se pasa a
     * mayúsculas y se busca por coincidencia en este orden: rojo (inactivo, cerrado,
     * pendiente, anulado, bloqueado, sin stock, sin pagos), verde (activo, vigente, al día, abierto,
     * pagado, normal, recibida), amarillo (vencido, por vencer, stock bajo, pago parcial), azul (cuenta
     * corriente, confirmado). Cualquier otro valor queda gris neutro.
     *
     * @return arreglo de dos colores: posición 0 fondo, posición 1 texto
     */
    /**
     * Color del texto para un tipo de movimiento de caja, para pintar la columna Tipo: la venta en
     * efectivo en un verde propio y el ingreso en el verde base, ámbar lo que sale (egreso, retiro, pago a proveedor) y
     * celeste la apertura y el cierre, que son los extremos del turno. Compara por el código
     * guardado ("VENTA_EFECTIVO", "EGRESO", ...).
     */
    public static Color colorDeMovimientoCaja(String tipo) {
        if (tipo == null) return TEXT_PRIMARY;
        switch (tipo) {
            case "VENTA_EFECTIVO":
                return new Color(0x059669); // un verde distinto, para diferenciar la venta del ingreso
            case "INGRESO":
                return TEXT_OK;
            case "EGRESO":
            case "RETIRO":
            case "PAGO_PROVEEDOR":
                return BADGE_WARNING_TEXT;
            case "APERTURA":
            case "CIERRE":
                return TEXT_INFO;
            default:
                return TEXT_PRIMARY;
        }
    }

    public static Color[] coloresPara(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value) ? new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT}
                                     : new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        }
        String s = value == null ? "" : value.toString().trim().toUpperCase();
        // "INACTIVO"/"INACTIVA" van ANTES que "ACTIVO"/"ACTIVA": m() compara con
        // contains() e "INACTIVO" contiene el texto "ACTIVO"; en otro orden, un estado
        // inactivo se pintaría de verde como si estuviera activo.
        if (m(s, "INACTIVO", "INACTIVA", "CERRADO", "CERRADA", "PENDIENTE", "ANULADA", "ANULADO", "BLOQUEADA", "SIN STOCK", "SIN PAGOS"))
            return new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        // "RECIBIDA" (estado logístico de una compra: PENDIENTE/RECIBIDA/CANCELADA) es el
        // estado bueno y terminado de una compra, no una alerta: va con ACTIVO/PAGADA y no
        // con "STOCK BAJO"/"POR VENCER". Casi todas las compras del historial terminan en
        // RECIBIDA, y pintarlas con el color de aviso lo dejaría sin significado.
        if (m(s, "ACTIVO", "ACTIVA", "VIGENTE", "AL DÍA", "AL DIA", "ABIERTO", "ABIERTA", "PAGADA", "PAGADO", "NORMAL", "RECIBIDA"))
            return new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT};
        if (m(s, "VENCIDO", "VENCIDA", "POR VENCER", "STOCK BAJO", "BAJO", "PAGO PARCIAL"))
            return new Color[]{BADGE_WARNING_BG, BADGE_WARNING_TEXT};
        if (m(s, "CUENTA_CORRIENTE", "CONFIRMADO", "CONFIRMADA"))
            return new Color[]{BADGE_INFO_BG, BADGE_INFO_TEXT};
        return new Color[]{BADGE_NEUTRAL_BG, BADGE_NEUTRAL_TEXT};
    }

    /** true si el texto es igual a alguna clave o la contiene. */
    private static boolean m(String s, String... claves) {
        for (String k : claves) if (s.equals(k) || s.contains(k)) return true;
        return false;
    }

    // ── Selector de fecha (JSpinner, sin dependencias) ──────────────────────
    /**
     * JSpinner (campo con flechas) de fecha con formato dd/MM/yyyy (flechas para ajustar; sin escribir todo).
     *
     * @param inicial fecha que muestra al abrirse; si es null queda la fecha y hora actuales
     */
    public static JSpinner dateSpinner(LocalDate inicial) {
        JSpinner sp = new JSpinner(new SpinnerDateModel());
        sp.setEditor(new JSpinner.DateEditor(sp, "dd/MM/yyyy"));
        if (inicial != null) {
            sp.setValue(Date.from(inicial.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        return sp;
    }

    /**
     * Lee la fecha de un JSpinner creado con {@link #dateSpinner}.
     * Convierte el {@code Date} del spinner a {@code LocalDate} con la zona horaria del equipo,
     * descartando la hora.
     */
    public static LocalDate spinnerDate(JSpinner sp) {
        Date d = (Date) sp.getValue();
        return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    // ── Estado vacío para listas ─────────────────────────────────────────────
    /**
     * Envuelve una tabla en un JScrollPane con un mensaje centrado que aparece SÓLO
     * cuando la tabla no tiene filas; se usa en lugar de {@code new JScrollPane(tabla)}.
     *
     * Una tabla vacía sin explicación no dice si no hay datos todavía, si el filtro no
     * encontró nada o si algo falló; el mensaje despeja la duda sin rediseñar cada pantalla.
     *
     * Se actualiza solo cuando el modelo cambia (alta o baja de filas, nuevo resultado de
     * búsqueda) mediante un TableModelListener, sin llamarlo de nuevo tras cada recarga.
     *
     * @param tabla     la JTable a envolver.
     * @param titulo    primera línea del mensaje (ej. "No hay proveedores todavía").
     * @param subtitulo segunda línea, más chica (ej. "Creá el primero con \"Nuevo Proveedor\"").
     * @return panel contenedor que se agrega a la pantalla en lugar del JScrollPane
     */
    public static JPanel tablaConEstadoVacio(JTable tabla, String titulo, String subtitulo) {
        JScrollPane scroll = new JScrollPane(tabla);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_LIGHT));
        scroll.setAlignmentX(0.5f);
        scroll.setAlignmentY(0.5f);

        JLabel lblTitulo = new JLabel(titulo, SwingConstants.CENTER);
        lblTitulo.setFont(FONT_HEADER.deriveFont(14f));
        lblTitulo.setForeground(TEXT_SECONDARY);
        lblTitulo.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitulo = new JLabel(subtitulo, SwingConstants.CENTER);
        lblSubtitulo.setFont(FONT_BASE);
        lblSubtitulo.setForeground(TEXT_INACTIVE);
        lblSubtitulo.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel mensaje = new JPanel();
        mensaje.setOpaque(false);
        mensaje.setLayout(new BoxLayout(mensaje, BoxLayout.Y_AXIS));
        mensaje.setAlignmentX(0.5f);
        mensaje.setAlignmentY(0.35f); // apenas arriba del centro geométrico: bajo el header de columnas de la tabla, no tapado por él
        mensaje.add(lblTitulo);
        mensaje.add(Box.createVerticalStrut(4));
        mensaje.add(lblSubtitulo);

        // OverlayLayout superpone los hijos en vez de apilarlos: el mensaje flota sobre el
        // JScrollPane (que sigue ahí, vacío, con sus encabezados de columna).
        JPanel contenedor = new JPanel();
        contenedor.setOpaque(false);
        contenedor.setLayout(new OverlayLayout(contenedor));
        contenedor.add(mensaje);
        contenedor.add(scroll);

        // El mensaje se muestra sólo con el modelo sin filas; el oyente reacciona a cualquier
        // cambio del modelo (alta o baja de filas). invokeLater ejecuta el cambio de visibilidad
        // en el hilo de la interfaz (EDT, Event Dispatch Thread), el único donde se tocan
        // componentes de Swing.
        Runnable actualizar = () -> mensaje.setVisible(tabla.getModel().getRowCount() == 0);
        actualizar.run();
        tabla.getModel().addTableModelListener(e -> SwingUtilities.invokeLater(actualizar));

        return contenedor;
    }
}
