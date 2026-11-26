package com.kiosco.ui.soporte;

import com.kiosco.constants.TipoMovimientoCaja;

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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Los colores, letras y estilos de botones y etiquetas de toda la interfaz.
// Ejemplo: Theme.applyButtonStyle(botonGuardar, "primary") → el color principal, igual que todos los "Guardar".
// Las pantallas no definen colores propios: los piden acá. Así un cambio de color se hace en un
// solo lugar y todo se ve parejo. Carga la paleta en el UIManager (la tabla de estilos de Swing).
// Orden en main(): installLookAndFeel(), después install(), y recién entonces abrir ventanas.
// Los colores de texto cuidan el contraste con el fondo, para que se lean bien.
//
// Quién lo usa: AperturaCajaDialog, BarraResumen, BloqueoInactividad, CambiarPasswordDialog, CarritoDeProductos y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class Theme {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Theme.class);

    private Theme() {}

    // ── Base: fondos de página, tarjetas, campos de entrada y bordes ────────
    public static final Color PAGE_BACKGROUND    = new Color(0xFFFDF9);
    public static final Color CARD_BACKGROUND     = new Color(0xF6F5F2);
    public static final Color CARD_WHITE          = Color.WHITE;
    public static final Color INPUT_FILL          = new Color(0xFBFAF7);
    public static final Color BORDER_LIGHT        = new Color(0xE4E1DA);
    // Borde de campos de entrada: >= 3:1 contra los fondos (WCAG 1.4.11). BORDER_LIGHT queda sólo para separadores decorativos.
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
    public static final Color BTN_POSITIVO_BG     = new Color(0xDCFCE7);   // Registrar Ingreso, Reactivar
    public static final Color BTN_POSITIVO_TEXT   = new Color(0x166534);
    // Lavanda: botones que modifican datos que ya existen (Editar datos del cliente, Reset Pass,
    // Configurar Límite/Estado, Actualización Masiva).
    public static final Color BTN_LILA_BG         = new Color(0xEDE9FE);
    public static final Color BTN_LILA_TEXT       = new Color(0x5B21B6);
    // Texto sobre un fondo oscuro (botón principal, aviso flotante, fila bloqueada).
    public static final Color TEXTO_SOBRE_OSCURO  = Color.WHITE;

    // ── Tabla: encabezado, filas y líneas de grilla ─────────────────────────
    public static final Color TABLE_HEADER_BACK   = Color.WHITE;
    public static final Color TABLE_HEADER_FORE   = new Color(0x5A6375);
    public static final Color ROW_BACKGROUND      = Color.WHITE;
    public static final Color GRID_LINE           = new Color(0xE4E1DA);

    // ── Colores con significado (textos y fondos de fila) ───────────────────
    // Las pantallas piden el color por su sentido ("peligro", "ok") y no por su valor, así la
    // paleta se cambia en un solo lugar. Los textos cumplen contraste AA sobre blanco.
    // Texto de algo correcto o a favor (vuelto, cobro, entrada de stock, saldo al día).
    public static final Color TEXT_OK      = BADGE_ACTIVE_TEXT;
    // Texto de algo malo o en contra (deuda, saldo negativo, anulación).
    public static final Color TEXT_DANGER  = BADGE_DANGER_TEXT;
    // Texto informativo o de acción neutra (cuotas, saldo positivo de referencia).
    public static final Color TEXT_INFO    = BADGE_INFO_TEXT;

    // Fondo de fila de un registro dado de baja (cliente, producto, proveedor o usuario inactivo).
    public static final Color FILA_INACTIVA    = new Color(0xFFF0F0);
    // Fondo de fila de un producto vencido.
    public static final Color FILA_VENCIDA     = new Color(0xFFB4B4);
    // Fondo de fila de un producto por vencer (menos de 7 días).
    public static final Color FILA_POR_VENCER  = new Color(0xFFFFC8);
    // Fondo de fila de un producto con stock bajo.
    public static final Color FILA_STOCK_BAJO  = new Color(0xFFDCB4);

    // El símbolo de aviso para los textos. Ejemplo: "⚠ Stock bajo".
    // No es siempre "⚠": esa letra no existe en Segoe UI ni en Arial y saldría un cuadradito vacío.
    // Se elige al arrancar el que la letra del sistema sí puede dibujar: "⚠", si no "▲", y si no "!".
    public static final String AVISO = primeroQueSeVea("⚠", "▲", "!");

    // El símbolo de "bien". Se elige igual que AVISO ("✓" tampoco está en Segoe UI): "✓", "√" o "+".
    public static final String OK = primeroQueSeVea("✓", "√", "+");

    // El primero de la lista que la letra del sistema puede dibujar entero.
    // Ejemplo: primeroQueSeVea("⚠", "▲", "!") con una letra que no tiene "⚠" pero sí "▲" → "▲".
    // El último tiene que ser una letra común (siempre se ve): si ninguno se puede, devuelve ese.
    private static String primeroQueSeVea(String... candidatos) {
        Font fuente = new Font("Segoe UI", Font.PLAIN, 12);
        for (String candidato : candidatos) {
            boolean todos = true;
            for (char letra : candidato.toCharArray()) {
                if (!fuente.canDisplay(letra)) { todos = false; break; }
            }
            if (todos) return candidato;
        }
        return candidatos[candidatos.length - 1];
    }

    // Fuente de todo el sistema (Segoe UI 12) y su variante en negrita para encabezados.
    public static final Font FONT_BASE   = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_HEADER = new Font("Segoe UI", Font.BOLD, 12);

    // Tamaños con nombre: las pantallas eligen por el papel del texto y no por los puntos.
    // Línea de resumen sobre una tabla ("Total: 12 registros").
    public static final Font FONT_RESUMEN         = new Font("Segoe UI", Font.BOLD, 13);
    // Dato que tiene que destacar un poco (estado de pago, botón de guardar).
    public static final Font FONT_DESTACADO       = new Font("Segoe UI", Font.BOLD, 14);
    // Título de diálogo o total de una compra.
    public static final Font FONT_TITULO          = new Font("Segoe UI", Font.BOLD, 16);
    // Texto que se escribe en un campo importante (importe, búsqueda).
    public static final Font FONT_ENTRADA         = new Font("Segoe UI", Font.PLAIN, 14);
    // Aclaraciones y textos de ayuda en cursiva.
    public static final Font FONT_AYUDA           = new Font("Segoe UI", Font.ITALIC, 11);
    // Texto chico (botones secundarios dentro de un aviso).
    public static final Font FONT_CHICA           = new Font("Segoe UI", Font.PLAIN, 11);
    // Ancho fijo: tickets y códigos.
    public static final Font FONT_MONO            = new Font("Monospaced", Font.PLAIN, 12);
    // Ancho fijo grande: contraseñas o códigos que se leen de un vistazo.
    public static final Font FONT_MONO_GRANDE     = new Font("Monospaced", Font.BOLD, 18);

    // ── Look & Feel base (aspecto general de los componentes) ────────────────
    // Pone el aspecto FlatLaf (plano y moderno) en vez del de Windows. Se llama primero, antes de install().
    // 1) Esquinas redondeadas iguales en botones, campos y casillas; barras de desplazamiento finas.
    // 2) El color del foco y de lo elegido: el azul oscuro del sistema, en vez del azul de fábrica.
    // 3) Bordes de los campos, del mismo gris en cualquier Windows.
    // 4) Instalarlo. Si no se puede, se anota en el registro y el programa sigue con el aspecto común
    //    (es solo estético).
    public static void installLookAndFeel() {
        // 1) Esquinas redondeadas y barras finas.
        UIManager.put("Button.arc", 10);
        UIManager.put("Component.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("CheckBox.arc", 4);
        UIManager.put("ProgressBar.arc", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.showButtons", false);

        // 2) Color de foco y de selección.
        UIManager.put("Component.accentColor", BTN_PRIMARY_BG);
        UIManager.put("Component.focusColor", BTN_PRIMARY_BG);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);

        // 3) Bordes.
        UIManager.put("Component.borderColor", BORDER_INPUT);
        UIManager.put("Component.disabledBorderColor", BORDER_LIGHT);
        UIManager.put("TabbedPane.selectedBackground", CARD_WHITE);
        UIManager.put("TabbedPane.underlineColor", BTN_PRIMARY_BG);

        // 4) Instalarlo.
        try {
            UIManager.setLookAndFeel(new FlatLightLaf());
        } catch (UnsupportedLookAndFeelException ex) {
            // Si no se puede, se sigue con el aspecto común: no se frena el programa por algo estético.
            log.warn("No se pudo instalar FlatLaf, se continúa con el L&F por defecto", ex);
        }
    }

    // ── Instalación global (UIManager) ──────────────────────────────────────
    // Carga los colores y las letras del sistema en todas las pantallas. Se llama una vez, después de
    // installLookAndFeel() y antes de abrir ventanas.
    // 1) Letra Segoe UI en todo.
    // 2) Botones y títulos de los diálogos en español: "Aceptar" y "Cancelar", no "OK" y "Cancel".
    // 3) Colores de fondo y texto de paneles, campos, combos, tablas, menús y ventanas internas.
    // 4) Cada ventana que se abre pinta sola sus botones (según su texto) y unifica la letra: las
    //    pantallas no tienen que hacerlo una por una.
    public static void install() {
        // 1) Segoe UI en todo.
        for (Object key : new ArrayList<>(UIManager.getDefaults().keySet())) {
            if (key != null && key.toString().endsWith(".font")) UIManager.put(key, FONT_BASE);
        }
        UIManager.put("defaultFont", FONT_BASE);

        UIManager.put("Panel.background",            PAGE_BACKGROUND);
        UIManager.put("OptionPane.background",       PAGE_BACKGROUND);

        // 2) Diálogos en español (si no, Swing los toma del idioma de Windows: "OK", "Cancel").
        UIManager.put("OptionPane.okButtonText",     "Aceptar");
        UIManager.put("OptionPane.cancelButtonText", "Cancelar");
        UIManager.put("OptionPane.yesButtonText",    "Sí");
        UIManager.put("OptionPane.noButtonText",     "No");
        UIManager.put("OptionPane.inputDialogTitle", "Ingresar dato");
        UIManager.put("OptionPane.titleText",        "Aviso");
        UIManager.put("OptionPane.messageDialogTitle", "Aviso");
        // 3) Colores de campos, tablas, menús y ventanas internas.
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

        // 4) Cada ventana que se abre pinta sus botones y unifica la letra. (Las ventanas
        // internas del menú no pasan por acá: las pinta MainWindow.abrirInternalFrame.)
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == WindowEvent.WINDOW_OPENED
                    && event.getSource() instanceof Container) {
                styleButtonsByText((Container) event.getSource());
                normalizeFonts((Container) event.getSource());
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    // Pasa a Segoe UI la letra de todo lo que hay en la ventana, sin cambiar tamaño ni negrita.
    // Sirve para componentes que se crearon con otra letra.
    public static void normalizeFonts(Container root) {
        if (root == null) return;
        for (Component componente : root.getComponents()) {
            Font fuente = componente.getFont();
            if (fuente != null && !"Segoe UI".equalsIgnoreCase(fuente.getFamily())) {
                componente.setFont(new Font("Segoe UI", fuente.getStyle(), fuente.getSize()));
            }
            if (componente instanceof JTable) alinearNumeros((JTable) componente);
            if (componente instanceof Container) normalizeFonts((Container) componente);
        }
    }

    // Importe con símbolo de moneda o porcentaje, ya formateado como texto.
    private static final Pattern IMPORTE_O_PORCENTAJE =
        Pattern.compile("^-?\\$\\s?-?[0-9][0-9.,]*$|^-?[0-9][0-9.,]*\\s?%$");

    static boolean esImporteOPorcentaje(Object valor) {
        return valor instanceof String && IMPORTE_O_PORCENTAJE.matcher(((String) valor).trim()).matches();
    }

    // Marca en la tabla que ya se le aplicó alinearNumeros, para no envolverla dos veces.
    private static final String TABLA_ALINEADA = "kiosmar.numerosAlineados";

    // Pone a la derecha los números de la tabla, como en una planilla, para comparar cifras de un vistazo.
    // Ejemplo: "$1.234,50", "-$200,00", "12,5%" o 15 → a la derecha; "Coca 500" queda a la izquierda.
    // Las columnas con su propio dibujo (como Estado) no cambian. Se aplica una sola vez por tabla.
    public static void alinearNumeros(JTable tabla) {
        if (tabla == null || Boolean.TRUE.equals(tabla.getClientProperty(TABLA_ALINEADA))) return;
        tabla.putClientProperty(TABLA_ALINEADA, Boolean.TRUE);
        final TableCellRenderer base = tabla.getDefaultRenderer(Object.class);
        final int original = base instanceof JLabel
            ? ((JLabel) base).getHorizontalAlignment() : SwingConstants.LEFT;
        final boolean[] forzado = {false}; // la última celda se dejó a la derecha
        tabla.setDefaultRenderer(Object.class, (tablaActual, valor, sel, foco, fila, col) -> {
            Component comp = base.getTableCellRendererComponent(tablaActual, valor, sel, foco, fila, col);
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
    // Pinta un botón con uno de los estilos del sistema.
    // Ejemplo: applyButtonStyle(btnEliminar, "destructive") → rojo claro con borde rojo.
    // - primary: azul oscuro, letra blanca. Lo principal (Guardar, Confirmar, COBRAR, Abrir Caja).
    // - positive: verde claro. Lo que suma (Registrar Ingreso, Reactivar).
    // - warning: amarillo. Saca plata, pero se puede compensar (Registrar Retiro).
    // - info: celeste. Consultar o sacar datos (Ver Detalle, Exportar).
    // - lila: lavanda. Cambia datos que ya existen (Reset Pass, Actualización Masiva).
    // - destructive: rojo claro con borde. Lo que no se deshace (Eliminar, Anular, Cerrar Caja).
    // - secondary o null: queda como está.
    // Se pinta a mano porque Swing no toma solo los colores para los botones.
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
                // Además con borde rojo: así se distingue del amarillo antes de leer el texto.
                btn.setBorderPainted(true);
                String rojo = String.format("#%06X", BTN_PELIGRO_TEXT.getRGB() & 0xFFFFFF);
                btn.putClientProperty("FlatLaf.style",
                    "borderColor: " + rojo + "; focusedBorderColor: " + rojo + "; borderWidth: 1");
                break;
            default: break;
        }
    }

    // Atajos: cada uno aplica la variante que indica su nombre (ver applyButtonStyle).
    public static void primary(AbstractButton boton)     { applyButtonStyle(boton, "primary"); }
    public static void positive(AbstractButton boton)    { applyButtonStyle(boton, "positive"); }
    public static void destructive(AbstractButton boton) { applyButtonStyle(boton, "destructive"); }
    public static void warning(AbstractButton boton)     { applyButtonStyle(boton, "warning"); }

    // Pinta cada botón de la ventana según su texto (ver variantForText). Los comunes quedan como están.
    // Ejemplo: "Guardar" → azul oscuro; "Eliminar" → rojo; "Cancelar" → sin cambios.
    public static void styleButtonsByText(Container root) {
        if (root == null) return;
        for (Component componente : root.getComponents()) {
            if (componente instanceof JButton) {
                applyButtonStyle((JButton) componente, variantForText(((JButton) componente).getText()));
            } else if (componente instanceof Container) {
                styleButtonsByText((Container) componente);
            }
        }
    }

    // El estilo de un botón según su texto (sin importar mayúsculas; alcanza con que lo contenga).
    // Ejemplo: "Cerrar Caja" → destructive; "Registrar Retiro" → warning; "Ver Detalle" → info.
    // El orden importa: lo más específico va primero.
    // "Cerrar Caja" y "Registrar Retiro" se ven distintos a propósito: el retiro se corrige con otro
    // movimiento; el cierre termina el turno y no se deshace. Así no se aprieta uno por el otro.
    public static String variantForText(String text) {
        String texto = text == null ? "" : text.trim().toLowerCase();
        if (texto.isEmpty()) return "secondary";
        // Irreversibles: terminan algo, borran algo o lo anulan (rojo en todas las pantallas).
        if (has(texto, "cerrar caja", "cerrar turno", "eliminar", "borrar", "anular")) return "destructive";
        // "Registrar Pago de Deuda" cae en el "registrar" genérico (oscuro), igual que "Registrar Pago".
        // "Ver Ticket" es la acción principal del Historial de Ventas: oscuro aunque empiece con "Ver".
        if (has(texto, "ver ticket")) return "primary";
        // Lavanda: modifican datos que ya existen (no cobran ni registran plata).
        if (has(texto, "editar datos", "reset pass", "configurar", "actualización masiva", "actualizacion masiva"))
            return "lila";
        // Sacan plata del cajón, pero son un movimiento más: se corrigen con otro.
        if (has(texto, "registrar egreso", "registrar retiro")) return "warning";
        // Entra plata: verde (va antes que el "registrar" de abajo, que es azul oscuro).
        if (has(texto, "registrar ingreso")) return "positive";
        if (has(texto, "abrir caja")) return "primary"; // oscuro, letras blancas
        if (has(texto, "cobrar", "guardar", "registrar", "confirmar", "aceptar", "finalizar")) return "primary";
        // Dar de alta: "Nuevo Producto", "Nueva Categoría" (igual que Guardar/Registrar).
        if (texto.startsWith("nuevo") || texto.startsWith("nueva")) return "primary";
        // Consultar o sacar datos: "Ver Detalle", "Ver Comprobante", "Exportar CSV", "Imprimir".
        // "Ver " al principio y con espacio, para que "Volver" no caiga acá.
        if (texto.startsWith("ver ") || has(texto, "exportar", "imprimir")) return "info";
        return "secondary"; // cancelar, cerrar, limpiar, buscar, alertas, ... → estilo nativo
    }

    // true si el texto contiene alguna de las claves.
    private static boolean has(String texto, String... claves) {
        for (String clave : claves) if (texto.contains(clave)) return true;
        return false;
    }

    // ── Badges de estado para celdas de tabla ───────────────────────────────
    // Un estado como se muestra: primera letra mayúscula y el resto minúscula.
    // Ejemplo: "AL DÍA" → "Al día"; "STOCK BAJO" → "Stock bajo". Solo cambia los que vienen todos en
    // mayúscula (los códigos guardados): "Pago parcial" queda igual.
    public static String textoDeEstado(String estado) {
        if (estado == null || estado.isEmpty()) return "";
        if (!estado.equals(estado.toUpperCase())) return estado;
        String minuscula = estado.toLowerCase();
        return Character.toUpperCase(minuscula.charAt(0)) + minuscula.substring(1);
    }

    // El dibujo de las celdas de Estado: el texto con el color de su significado (ver coloresPara),
    // sin fondo. Un true/false se muestra "Activo"/"Inactivo".
    // Ejemplo: "Vigente" en verde, "Vencida" en amarillo oscuro, "Anulada" en rojo.
    // En una fila elegida deja el color de la selección, para que se siga leyendo.
    public static TableCellRenderer badgeRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel,
                    boolean foc, int row, int col) {
                Component componente = super.getTableCellRendererComponent(tabla, value, sel, foc, row, col);
                if (value instanceof Boolean) setText(((Boolean) value) ? "Activo" : "Inactivo");
                else if (value instanceof String) setText(textoDeEstado((String) value)); // "AL DÍA" -> "Al día"
                Color[] cols = coloresPara(value);
                if (!sel) componente.setForeground(cols[1]); // sólo texto en color, sin fondo
                return componente;
            }
        };
    }

    // Un estado en letras de color, sin fondo, para las ventanas de detalle.
    // Ejemplo: badge("Pago parcial") → en ámbar.
    public static JLabel badge(String estado) {
        Color[] colores = coloresPara(estado);
        JLabel etiqueta = new JLabel(textoDeEstado(estado));
        etiqueta.setForeground(colores[1]);
        return etiqueta;
    }

    // El color de un movimiento de caja: verde lo que entra (venta en efectivo, ingreso), rojo lo que
    // sale (egreso, retiro, pago a proveedor) y azul la apertura y el cierre.
    // Ejemplo: colorDeMovimientoCaja("EGRESO") → rojo.
    public static Color colorDeMovimientoCaja(String tipo) {
        if (tipo == null) return TEXT_PRIMARY;
        if (TipoMovimientoCaja.entra(tipo)) return TEXT_OK;       // entra plata: verde
        if (TipoMovimientoCaja.sale(tipo)) return TEXT_DANGER;    // sale plata: rojo
        if (TipoMovimientoCaja.APERTURA.equals(tipo) || TipoMovimientoCaja.CIERRE.equals(tipo))
            return TEXT_INFO;                                     // extremos del turno: azul
        return TEXT_PRIMARY;
    }

    // Fondo y letra de un estado, por su significado. Devuelve {fondo, letra}.
    // Ejemplo: "ANULADA" → rojo; "VIGENTE" → verde; "POR VENCER" → amarillo; "CONFIRMADO" → azul.
    // 1) true → verde; false → rojo.
    // 2) Un texto se busca en este orden: rojo (inactivo, cerrado, pendiente, anulado, bloqueado, sin
    //    stock, sin pagos), verde (activo, vigente, al día, abierto, pagado, normal, recibida),
    //    amarillo (vencido, por vencer, stock bajo, pago parcial), azul (cuenta corriente, confirmado).
    // 3) Cualquier otro: gris.
    public static Color[] coloresPara(Object value) {
        // 1) true / false.
        if (value instanceof Boolean) {
            return ((Boolean) value) ? new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT}
                                     : new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        }
        String texto = value == null ? "" : value.toString().trim().toUpperCase();
        // 2) Rojo primero: "INACTIVO" contiene "ACTIVO" y, si fuera al revés, saldría verde.
        if (m(texto, "INACTIVO", "INACTIVA", "CERRADO", "CERRADA", "PENDIENTE", "ANULADA", "ANULADO", "BLOQUEADA", "SIN STOCK", "SIN PAGOS"))
            return new Color[]{BADGE_DANGER_BG, BADGE_DANGER_TEXT};
        // Verde. "RECIBIDA" es una compra que terminó bien, no una alerta.
        if (m(texto, "ACTIVO", "ACTIVA", "VIGENTE", "AL DÍA", "AL DIA", "ABIERTO", "ABIERTA", "PAGADA", "PAGADO", "NORMAL", "RECIBIDA"))
            return new Color[]{BADGE_ACTIVE_BG, BADGE_ACTIVE_TEXT};
        if (m(texto, "VENCIDO", "VENCIDA", "POR VENCER", "STOCK BAJO", "BAJO", "PAGO PARCIAL"))
            return new Color[]{BADGE_WARNING_BG, BADGE_WARNING_TEXT};
        if (m(texto, "CUENTA_CORRIENTE", "CONFIRMADO", "CONFIRMADA"))
            return new Color[]{BADGE_INFO_BG, BADGE_INFO_TEXT};
        // 3) Gris.
        return new Color[]{BADGE_NEUTRAL_BG, BADGE_NEUTRAL_TEXT};
    }

    // true si el texto es igual a alguna clave o la contiene.
    private static boolean m(String texto, String... claves) {
        for (String clave : claves) if (texto.equals(clave) || texto.contains(clave)) return true;
        return false;
    }

    // ── Selector de fecha (JSpinner, sin dependencias) ──────────────────────
    // Un campo de fecha dd/MM/yyyy con flechas para subir y bajar.
    // Ejemplo: dateSpinner(LocalDate.of(2026, 11, 1)) → "01/11/2026". Con null, la fecha de hoy.
    public static JSpinner dateSpinner(LocalDate inicial) {
        JSpinner selector = new JSpinner(new SpinnerDateModel());
        selector.setEditor(new JSpinner.DateEditor(selector, "dd/MM/yyyy"));
        if (inicial != null) {
            selector.setValue(Date.from(inicial.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        return selector;
    }

    // La fecha elegida en un campo de dateSpinner, sin la hora. Ejemplo: "23/11/2026" → 2026-11-23.
    public static LocalDate spinnerDate(JSpinner selector) {
        Date fecha = (Date) selector.getValue();
        return fecha.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    // ── Estado vacío para listas ─────────────────────────────────────────────
    // La tabla con un mensaje en el medio que aparece SOLO cuando no tiene filas. Se usa en lugar de
    // new JScrollPane(tabla).
    // Ejemplo: "No hay proveedores para mostrar" / "Probá limpiar el filtro, o creá uno nuevo con
    // \"Nuevo Proveedor\"". Una tabla vacía sin explicación no dice si no hay datos o si el filtro no
    // encontró nada.
    // 1) La tabla con su barra.
    // 2) El mensaje: título y aclaración, un poco arriba del centro.
    // 3) Uno encima del otro (el mensaje flota sobre la tabla, que sigue mostrando los títulos de columnas).
    // 4) El mensaje se prende o apaga solo cada vez que cambian las filas.
    public static JPanel tablaConEstadoVacio(JTable tabla, String titulo, String subtitulo) {
        // 1) La tabla.
        JScrollPane scroll = new JScrollPane(tabla);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_LIGHT));
        scroll.setAlignmentX(0.5f);
        scroll.setAlignmentY(0.5f);

        // 2) El mensaje.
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

        // 3) Uno encima del otro.
        JPanel contenedor = new JPanel();
        contenedor.setOpaque(false);
        contenedor.setLayout(new OverlayLayout(contenedor));
        contenedor.add(mensaje);
        contenedor.add(scroll);

        // 4) Visible solo sin filas; se revisa cada vez que cambian (en el hilo de la pantalla).
        Runnable actualizar = () -> mensaje.setVisible(tabla.getModel().getRowCount() == 0);
        actualizar.run();
        tabla.getModel().addTableModelListener(e -> SwingUtilities.invokeLater(actualizar));

        return contenedor;
    }
}
