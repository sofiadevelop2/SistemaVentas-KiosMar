package com.kiosco.ui;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Producto;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.model.Usuario;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ReporteService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.TareaEnSegundoPlano;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.CsvUtil;
import com.kiosco.util.Fechas;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Reportes: pestañas con los números del negocio, y botones para exportar o imprimir.
// Ejemplo: pestaña Ventas, del 1/11 al 23/11 → "Generar" → por día, forma de pago, vendedor,
// categoría y producto.
// - Ventas: lo vendido entre dos fechas, en 5 subpestañas (en "Top productos", 50 si no se dice).
// - Caja: un renglón por turno, con lo que tenía que haber, lo contado y la diferencia.
// - Fiado: los que más deben y cuánto hace que deben (sin vencer, 1-30, 31-60, 61-90, 90+ días).
// - Rentabilidad: margen de cada producto (precio de venta − costo, con los precios de hoy) y el
//   promedio por categoría.
// - Stock y Exportación: las pantallas ReporteStockFrame y ExportacionFrame, como pestañas.
// Nada se carga solo: cada reporte se pide con su botón. Solo lee. Se entra con REPORTES_VER
// (ReporteService lo vuelve a pedir).
//
// Mapa del archivo:
// - ReportesFrame: Abre Reportes en la pestaña Ventas.
// LÓGICA (lo que hace la pantalla):
// - elegirPestania: Cambia a esa pestaña (si el número no existe, no hace nada).
// - conectarEventos: Conecta cada botón con su reporte.
// - generarVentas: Botón "Generar" de Ventas: los 5 reportes entre las dos fechas.
// - enSegundoPlano: Corre la consulta de un reporte en otro hilo (TareaEnSegundoPlano), así la
//   ventana no se traba.
// - mostrarVentas: Pone un reporte en su tabla: nombre, cantidad y total con "$".
// - generarRentabilidad: Botón "Calcular" de Rentabilidad: el margen de cada producto y el
//   promedio por categoría.
// - promedio: El promedio de una lista.
// - textoPorcentaje: Un porcentaje con un decimal.
// - ceroSiFalta: null → 0.
// - generarCaja: Botón "Generar" de Caja: un renglón por turno abierto entre las dos fechas y
//   horas (1/10/2026 8:30).
// - refrescarFiado: Botón de Fiado: los que más deben (hasta el "Top"; 20 si no se dice), con su
//   vencimiento y días de atraso, y cuánto hace que deben.
// - importeConMoneda: El importe con el símbolo de Configuración.
// - getTablaActual: La tabla sobre la que actúan Exportar e Imprimir: la de la pestaña (y
//   subpestaña) que se ve.
// - avisarPestaniaSinExportar: Avisa que Stock y Exportación se exportan con sus propios botones.
// - exportarTablaActual: Botón "Exportar": guarda en CSV la tabla que se ve, tal como se ve.
// - tituloDeLaTablaActual: El nombre del reporte que se ve, para el título al imprimir y para
//   Logs.
// - toCsv: Arma el texto CSV: los títulos y una línea por fila que se ve.
// - imprimirTablaActual: Botón "Imprimir": imprime la tabla que se ve, ajustada al ancho de la
//   hoja, con el título arriba y el número de página abajo.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los controles y las tablas de cada pestaña: vacías hasta apretar
//   "Generar", "Buscar" o "Calcular", y nadie escribe en ellas.
// - ubicarComponentes: Arriba la barra (Exportar, Imprimir) y abajo las pestañas: Ventas, Caja,
//   Fiado, Rentabilidad, Stock y Exportación.
// - armarPanelVentas: Pestaña Ventas: filtros de fecha y Top productos, y cinco subpestañas con
//   una tabla cada una.
// - armarPanelCaja: Pestaña Caja: filtros de fecha y hora, y la tabla con un renglón por turno.
// - armarPanelFiado: Pestaña Fiado: arriba "Top morosos" (cuántos mostrar) y Buscar; abajo, en dos
//   partes: 1) Los clientes que más deben.
// - configurarVentana: Título y tamaño inicial de la ventana interna, que se puede cerrar,
//   maximizar, minimizar y redimensionar.
// - armarPanelRentabilidad: Pestaña Rentabilidad: botón "Calcular" y dos subpestañas (por producto
//   y por categoría).
// - conMensajeVacio: Pone la tabla con su barra y, si no tiene filas, escribe un mensaje en el
//   medio.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - JTabbedPane: pestañas.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - segundo plano: buscar en la base sin que la pantalla se congele.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ReportesFrame extends JInternalFrame {

    // Número de la pestaña Ventas (la primera, la que se abre).
    public static final int TAB_VENTAS = 0;
    // Número de la pestaña Caja (para abrir Reportes directo ahí).
    public static final int TAB_CAJA = 1;
    // Números de las pestañas Fiado y Rentabilidad.
    private static final int TAB_FIADO = 2;
    private static final int TAB_RENTABILIDAD = 3;

    // Consultas de los reportes de Ventas, Caja y Fiado; valida permiso y rango de fechas.
    private final ReporteService reporteService;
    // Símbolo de moneda configurado en el sistema (por defecto "$") que antecede a los importes.
    private final String monedaSimbolo;
    // Usuario con sesión; se pasa al service para controlar el permiso.
    private final Usuario usuarioActual;

    private JTabbedPane tabs;
    private ReporteStockFrame frameStock;     // embebido como pestaña "Stock"
    private ExportacionFrame frameExport;     // embebido como pestaña "Exportación"

    private JButton btnExportar;
    private JButton btnImprimir;

    // Ventas
    private JTextField txtVentasDesde;
    private JTextField txtVentasHasta;
    private JButton btnVentasGenerar;

    private JTabbedPane tabsVentas;
    private JTable tblVentasDia;
    private DefaultTableModel modelVentasDia;

    private JTable tblVentasVendedor;
    private DefaultTableModel modelVentasVendedor;

    private JTable tblVentasCategoria;
    private DefaultTableModel modelVentasCategoria;

    private JTable tblVentasProducto;
    private DefaultTableModel modelVentasProducto;
    private JTextField txtVentasProductoLimit;

    private JTable tblVentasFormaPago;
    private DefaultTableModel modelVentasFormaPago;

    // Rentabilidad (margen = precio de venta − costo)
    private final ProductoService productoService = new ProductoService();
    private JTable tblRentProducto;
    private DefaultTableModel modelRentProducto;
    private JTable tblRentCategoria;
    private DefaultTableModel modelRentCategoria;

    // Caja
    private JTextField txtCajaDesde;
    private JTextField txtCajaHasta;
    private JButton btnCajaGenerar;
    private JTable tblCaja;
    private DefaultTableModel modelCaja;

    // Fiado
    private JTextField txtFiadoTop;
    private JButton btnFiadoRefrescar;
    private JTable tblFiadoMorosos;
    private DefaultTableModel modelFiadoMorosos;
    private JTable tblFiadoAging;
    private DefaultTableModel modelFiadoAging;

    // Formato de fecha (día/mes/año) que se tipea en los filtros y se muestra en las tablas.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // Formato de fecha y hora, usado en el filtro y en las columnas de Caja.
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Lo que se lee en una tabla de reporte todavía sin resultados.
    private static final String SIN_DATOS =
        "No hay datos para el rango seleccionado. Generá un reporte para ver resultados.";

    // Abre Reportes en la pestaña Ventas.
    public ReportesFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.reporteService = new ReporteService();
        this.monedaSimbolo = new ConfiguracionService().getString("moneda_simbolo", "$");
        
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        elegirPestania(TAB_VENTAS);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Cambia a esa pestaña (si el número no existe, no hace nada). Ejemplo: elegirPestania(TAB_CAJA).
    public void elegirPestania(int tabIndex) {
        if (tabIndex >= 0 && tabIndex < tabs.getTabCount()) {
            tabs.setSelectedIndex(tabIndex);
        }
    }

    // Conecta cada botón con su reporte. Ninguno se carga solo.
    private void conectarEventos() {
        btnVentasGenerar.addActionListener(e -> generarVentas());
        btnCajaGenerar.addActionListener(e -> generarCaja());
        btnFiadoRefrescar.addActionListener(e -> refrescarFiado());

        btnExportar.addActionListener(e -> exportarTablaActual());
        btnImprimir.addActionListener(e -> imprimirTablaActual());
    }

    // Botón "Generar" de Ventas: los 5 reportes entre las dos fechas.
    // 1) Lee las fechas (1/10/2026 o 01/10/2026); si están mal, avisa y no busca.
    // 2) Lee el "Top productos" (50 si está vacío o no es número).
    // 3) En otro hilo, pide los 5 reportes a ReporteService (permiso y fechas) y los muestra juntos.
    // Sin permiso, fechas al revés o falla de base → el aviso que corresponde.
    private void generarVentas() {
        LocalDate desde;
        LocalDate hasta;
        try {
            desde = Fechas.leerFecha(txtVentasDesde.getText());
            hasta = Fechas.leerFecha(txtVentasHasta.getText());
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
            return;
        }
        if (desde.isAfter(hasta)) {
            Avisos.advertencia(this, "\"Desde\" es posterior a \"Hasta\": revisá las fechas.");
            return;
        }

        int leido;
        try {
            leido = Integer.parseInt(txtVentasProductoLimit.getText().trim());
        } catch (NumberFormatException ex) {
            leido = 50;
        }
        final int limit = leido;

        // 3) Los 5 reportes, en otro hilo; se muestran juntos al terminar.
        enSegundoPlano("generar el reporte de ventas", () -> {
            List<List<ReporteVentaItem>> resultados = new ArrayList<>();
            resultados.add(reporteService.ventasPorDia(desde, hasta, usuarioActual));
            resultados.add(reporteService.ventasPorFormaPago(desde, hasta, usuarioActual));
            resultados.add(reporteService.ventasPorVendedor(desde, hasta, usuarioActual));
            resultados.add(reporteService.ventasPorCategoria(desde, hasta, usuarioActual));
            resultados.add(reporteService.ventasPorProducto(desde, hasta, limit, usuarioActual));
            return resultados;
        }, resultados -> {
            mostrarVentas(modelVentasDia, resultados.get(0));
            mostrarVentas(modelVentasFormaPago, resultados.get(1), FormaPago::etiqueta);
            mostrarVentas(modelVentasVendedor, resultados.get(2));
            mostrarVentas(modelVentasCategoria, resultados.get(3));
            mostrarVentas(modelVentasProducto, resultados.get(4));
        });
    }

    // Corre la consulta de un reporte en otro hilo (TareaEnSegundoPlano), así la ventana no se traba.
    // Errores: sin permiso → su aviso; fechas al revés → el mensaje tal cual; otra falla → "No se pudo ...".
    private <T> void enSegundoPlano(String accion, Callable<T> consulta,
                                    Consumer<T> mostrar) {
        TareaEnSegundoPlano.ejecutar(this, consulta, mostrar, ex -> {
            if (ex instanceof SinPermisoException)
                UiErrores.sinPermiso(this, (SinPermisoException) ex);
            else if (ex instanceof IllegalArgumentException)
                Avisos.error(this, ex.getMessage());
            else
                UiErrores.operacion(this, accion, ex);
        });
    }

    // Pone un reporte en su tabla: nombre, cantidad y total con "$". Ejemplo: "2026-11-02 · 41 · $52.300,00".
    private void mostrarVentas(DefaultTableModel model, List<ReporteVentaItem> data) {
        mostrarVentas(model, data, Function.identity());
    }

    // Igual, pero con el nombre legible. Ejemplo: "CUENTA_CORRIENTE" → "Fiado".
    private void mostrarVentas(DefaultTableModel model, List<ReporteVentaItem> data,
                              Function<String, String> nombre) {
        model.setRowCount(0);
        for (ReporteVentaItem item : data) {
            model.addRow(new Object[]{
                    nombre.apply(item.getLabel()),
                    item.getCantidad(),
                    importeConMoneda(item.getTotal())
            });
        }
    }

    // Botón "Calcular" de Rentabilidad: el margen de cada producto y el promedio por categoría.
    // Ejemplo: Helado palito frutilla: venta $1.500, costo $1.000 → margen $500 (33,3%).
    // Si no se puede calcular (sin costo), "-" y no entra en el promedio. Cada producto pesa igual.
    // Usa los precios de hoy, no las ventas pasadas.
    private void generarRentabilidad() {
        try {
            List<Producto> productos = productoService.findAll();
            // Los porcentajes de cada categoría, en el orden en que aparecen.
            Map<String, List<BigDecimal>> porcentajesPorCategoria = new LinkedHashMap<>();

            modelRentProducto.setRowCount(0);
            for (Producto producto : productos) {
                BigDecimal margen = producto.getMargen();
                BigDecimal porcentaje = producto.getMargenPorcentaje();
                String categoria = producto.getNombreCategoria();
                if (porcentaje != null) {
                    porcentajesPorCategoria.computeIfAbsent(categoria, clave -> new ArrayList<>()).add(porcentaje);
                }
                modelRentProducto.addRow(new Object[]{
                    producto.getNombre(), categoria,
                    importeConMoneda(ceroSiFalta(producto.getPrecioCompra())),
                    importeConMoneda(ceroSiFalta(producto.getPrecioVenta())),
                    margen != null ? importeConMoneda(margen) : "-",
                    porcentaje != null ? textoPorcentaje(porcentaje.doubleValue()) : "-"
                });
            }

            modelRentCategoria.setRowCount(0);
            for (Map.Entry<String, List<BigDecimal>> categoria : porcentajesPorCategoria.entrySet()) {
                List<BigDecimal> porcentajes = categoria.getValue();
                modelRentCategoria.addRow(new Object[]{
                    categoria.getKey(), porcentajes.size(), textoPorcentaje(promedio(porcentajes))
                });
            }
        } catch (Exception ex) {
            UiErrores.operacion(this, "calcular la rentabilidad", ex);
        }
    }

    // El promedio de una lista. Ejemplo: [30, 40] → 35.
    private static double promedio(List<BigDecimal> valores) {
        double suma = 0;
        for (BigDecimal valor : valores) {
            suma += valor.doubleValue();
        }
        return suma / valores.size();
    }

    // Un porcentaje con un decimal. Ejemplo: 12.5 → "12,5%".
    private static String textoPorcentaje(double porcentaje) {
        return String.format("%.1f%%", porcentaje);
    }

    // null → 0.
    private static BigDecimal ceroSiFalta(BigDecimal valor) {
        return valor != null ? valor : BigDecimal.ZERO;
    }

    // Botón "Generar" de Caja: un renglón por turno abierto entre las dos fechas y horas
    // (1/10/2026 8:30). Apertura, ventas en efectivo, ingresos, egresos (todo lo que salió),
    // lo contado y la diferencia. Un turno sin cerrar queda con el cierre vacío.
    private void generarCaja() {
        LocalDateTime desde;
        LocalDateTime hasta;
        try {
            desde = Fechas.leerFechaHora(txtCajaDesde.getText());
            hasta = Fechas.leerFechaHora(txtCajaHasta.getText());
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
            return;
        }
        if (desde.isAfter(hasta)) {
            Avisos.advertencia(this, "\"Desde\" es posterior a \"Hasta\": revisá las fechas.");
            return;
        }

        enSegundoPlano("generar el reporte de caja",
            () -> reporteService.resumenCajaPorTurno(desde, hasta, usuarioActual),
            items -> {
            modelCaja.setRowCount(0);
            for (ReporteCajaTurnoItem item : items) {
                modelCaja.addRow(new Object[]{
                        item.getTurnoId(),
                        item.getOperador(),
                        item.getApertura() != null ? item.getApertura().format(DTF) : "",
                        item.getCierre() != null ? item.getCierre().format(DTF) : "",
                        importeConMoneda(item.getMontoApertura()),
                        importeConMoneda(item.getVentasEfectivo()),
                        importeConMoneda(item.getIngresos()),
                        importeConMoneda(item.getRetiros()),
                        importeConMoneda(item.getMontoCierre()),
                        importeConMoneda(item.getDiferencia())
                });
            }
            });
    }

    // Botón de Fiado: los que más deben (hasta el "Top"; 20 si no se dice), con su vencimiento y
    // días de atraso, y cuánto hace que deben. Sin vencimiento, esas columnas quedan vacías.
    private void refrescarFiado() {
        int leido;
        try {
            leido = Integer.parseInt(txtFiadoTop.getText().trim());
        } catch (NumberFormatException ex) {
            leido = 20;
        }
        final int top = leido;

        enSegundoPlano("cargar el reporte de fiado", () -> {
            Object[] fila = { reporteService.topMorosos(top, usuarioActual), reporteService.fiadoAging(usuarioActual) };
            return fila;
        }, resultados -> {
            @SuppressWarnings("unchecked") List<ReporteMorosoItem> morosos = (List<ReporteMorosoItem>) resultados[0];
            @SuppressWarnings("unchecked") List<ReporteVentaItem> aging = (List<ReporteVentaItem>) resultados[1];
            modelFiadoMorosos.setRowCount(0);
            for (ReporteMorosoItem item : morosos) {
                modelFiadoMorosos.addRow(new Object[]{
                        item.getCuentaId(),
                        item.getCliente(),
                        importeConMoneda(item.getSaldoDeuda()),
                        item.getFechaVencimiento() != null ? item.getFechaVencimiento().format(DF) : "",
                        item.getDiasVencidos() != null ? item.getDiasVencidos() : ""
                });
            }

            modelFiadoAging.setRowCount(0);
            for (ReporteVentaItem itemAntiguedad : aging) {
                modelFiadoAging.addRow(new Object[]{
                        itemAntiguedad.getLabel(),
                        itemAntiguedad.getCantidad(),
                        importeConMoneda(itemAntiguedad.getTotal())
                });
            }
        });
    }

    // El importe con el símbolo de Configuración. Ejemplo: 1500 → "$1.500,00"; null → "$0,00".
    private String importeConMoneda(BigDecimal value) {
        BigDecimal importe = value != null ? value : BigDecimal.ZERO;
        return monedaSimbolo + Formato.numero(importe);
    }

    // La tabla sobre la que actúan Exportar e Imprimir: la de la pestaña (y subpestaña) que se ve.
    // En Stock y Exportación devuelve null (tienen sus propios botones).
    private JTable getTablaActual() {
        int tab = tabs.getSelectedIndex();
        if (tab == TAB_VENTAS) {
            int sub = tabsVentas.getSelectedIndex();
            if (sub == 0) return tblVentasDia;
            if (sub == 1) return tblVentasFormaPago;
            if (sub == 2) return tblVentasVendedor;
            if (sub == 3) return tblVentasCategoria;
            return tblVentasProducto;
        }
        if (tab == TAB_CAJA) {
            return tblCaja;
        }
        if (tab == TAB_RENTABILIDAD) {
            Component foco = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (foco != null && SwingUtilities.isDescendingFrom(foco, tblRentCategoria)) {
                return tblRentCategoria;
            }
            return tblRentProducto;
        }
        if (tab != TAB_FIADO) {
            return null;   // Stock y Exportación: tienen sus propios botones
        }
        // Fiado tiene dos tablas: se usa la que tiene el cursor; si no se sabe, la de los que más deben.
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focusOwner != null) {
            if (SwingUtilities.isDescendingFrom(focusOwner, tblFiadoAging)) {
                return tblFiadoAging;
            }
            if (SwingUtilities.isDescendingFrom(focusOwner, tblFiadoMorosos)) {
                return tblFiadoMorosos;
            }
        }
        return tblFiadoMorosos;
    }

    // Avisa que Stock y Exportación se exportan con sus propios botones.
    private void avisarPestaniaSinExportar() {
        Avisos.info(this, "Esta pestaña tiene sus propios botones de exportación.");
    }

    // Botón "Exportar": guarda en CSV la tabla que se ve, tal como se ve.
    // 1) Permiso REPORTES_EXPORTAR (antes de elegir el archivo; el service lo vuelve a pedir).
    // 2) Dónde guardar (agrega .csv si falta). Si cancela, nada.
    // 3) ReporteService lo guarda con CsvUtil y deja Logs.
    private void exportarTablaActual() {
        // 1) Permiso para exportar (aparte del de ver reportes).
        try {
            reporteService.exigirExportar(usuarioActual);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
            return;
        }
        JTable table = getTablaActual();
        if (table == null) {
            avisarPestaniaSinExportar();
            return;
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Exportar a CSV");
        int res = chooser.showSaveDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) {
            return;
        }

        Path path = chooser.getSelectedFile().toPath();
        if (!path.toString().toLowerCase().endsWith(".csv")) {
            path = Path.of(path.toString() + ".csv");
        }

        try {
            reporteService.exportar(usuarioActual, AccionAuditoria.EXPORTAR_REPORTE_CSV,
                tituloDeLaTablaActual() + " | " + table.getRowCount() + " fila(s)", path, toCsv(table));
            Avisos.info(this, "Exportado: " + path);
        } catch (Exception ex) {
            UiErrores.operacion(this, "exportar el reporte", ex);
        }
    }

    // El nombre del reporte que se ve, para el título al imprimir y para Logs. Ejemplo: "Reporte de Ventas - Por día".
    private String tituloDeLaTablaActual() {
        switch (tabs.getSelectedIndex()) {
            case TAB_VENTAS:
                return "Reporte de Ventas - " + tabsVentas.getTitleAt(tabsVentas.getSelectedIndex());
            case TAB_CAJA:
                return "Reporte de Caja";
            case TAB_RENTABILIDAD:
                return "Reporte de Rentabilidad";
            default:
                return "Reporte de Fiado";
        }
    }

    // Arma el texto CSV: los títulos y una línea por fila que se ve. Cada valor pasa por
    // CsvUtil.celda (comillas, separadores y nada de fórmulas peligrosas).
    private String toCsv(JTable table) {
        StringBuilder sb = new StringBuilder();
        int cols = table.getColumnCount();
        int rows = table.getRowCount();

        for (int columna = 0; columna < cols; columna++) {
            sb.append(CsvUtil.celda(table.getColumnName(columna)));
            if (columna < cols - 1) sb.append(CsvUtil.SEPARADOR);
        }
        sb.append('\n');

        for (int fila = 0; fila < rows; fila++) {
            for (int columna = 0; columna < cols; columna++) {
                Object val = table.getValueAt(fila, columna);
                sb.append(CsvUtil.celda(val));
                if (columna < cols - 1) sb.append(CsvUtil.SEPARADOR);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    // Botón "Imprimir": imprime la tabla que se ve, ajustada al ancho de la hoja, con el título arriba
    // y el número de página abajo. Queda en Logs. Avisa si se cancela.
    private void imprimirTablaActual() {
        JTable table = getTablaActual();
        if (table == null) {
            avisarPestaniaSinExportar();
            return;
        }

        String titulo = tituloDeLaTablaActual();
        try {
            boolean ok = table.print(JTable.PrintMode.FIT_WIDTH, new MessageFormat(titulo), new MessageFormat("Página {0}"));
            if (ok) {
                reporteService.registrarImpresion(usuarioActual, titulo + " | " + table.getRowCount() + " fila(s)");
            } else {
                Avisos.info(this, "Impresión cancelada");
            }
        } catch (Exception ex) {
            UiErrores.operacion(this, "imprimir el reporte", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Crea los controles y las tablas de cada pestaña: vacías hasta apretar "Generar", "Buscar" o
    // "Calcular", y nadie escribe en ellas.
    // Las fechas arrancan en algo útil: en Ventas, hoy; en Caja, hoy de 00:00 a 23:59.
    private void construirPantalla() {
        tabs = new JTabbedPane();

        btnExportar = new JButton("Exportar (CSV)");
        btnImprimir = new JButton("Imprimir");

        txtVentasDesde = new JTextField(10);
        txtVentasHasta = new JTextField(10);
        txtVentasDesde.setText(LocalDate.now().format(DF));
        txtVentasHasta.setText(LocalDate.now().format(DF));
        btnVentasGenerar = new JButton("Generar");

        tabsVentas = new JTabbedPane();

        modelVentasDia = new DefaultTableModel(new Object[]{"Día", "Cantidad", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblVentasDia = new JTable(modelVentasDia);

        modelVentasVendedor = new DefaultTableModel(new Object[]{"Vendedor", "Cantidad", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblVentasVendedor = new JTable(modelVentasVendedor);

        modelVentasCategoria = new DefaultTableModel(new Object[]{"Categoría", "Cantidad", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblVentasCategoria = new JTable(modelVentasCategoria);

        modelVentasProducto = new DefaultTableModel(new Object[]{"Producto", "Cantidad", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblVentasProducto = new JTable(modelVentasProducto);
        txtVentasProductoLimit = new JTextField(5);

        modelVentasFormaPago = new DefaultTableModel(new Object[]{"Forma de pago", "Cantidad", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblVentasFormaPago = new JTable(modelVentasFormaPago);

        txtCajaDesde = new JTextField(16);
        txtCajaHasta = new JTextField(16);
        LocalDateTime now = LocalDateTime.now();
        txtCajaDesde.setText(now.withHour(0).withMinute(0).format(DTF));
        txtCajaHasta.setText(now.withHour(23).withMinute(59).format(DTF));
        btnCajaGenerar = new JButton("Generar");

        // "Egresos($)": todo lo que sale del cajón (retiros, gastos, pagos a proveedor y devoluciones).
        modelCaja = new DefaultTableModel(new Object[]{"Turno", "Operador", "Apertura", "Cierre", "Apertura($)", "Ventas Ef($)", "Ingresos($)", "Egresos($)", "Cierre($)", "Diferencia($)"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblCaja = new JTable(modelCaja);

        txtFiadoTop = new JTextField(5);
        btnFiadoRefrescar = new JButton("Buscar"); // mismo nombre que en las demás pantallas

        modelFiadoMorosos = new DefaultTableModel(new Object[]{"Cuenta", "Cliente", "Saldo", "Vencimiento", "Días venc."}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblFiadoMorosos = new JTable(modelFiadoMorosos);

        modelFiadoAging = new DefaultTableModel(new Object[]{"Rango", "Clientes", "Total"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblFiadoAging = new JTable(modelFiadoAging);
    }

    // Arriba la barra (Exportar, Imprimir) y abajo las pestañas: Ventas, Caja, Fiado, Rentabilidad,
    // Stock y Exportación. Stock y Exportación son pantallas propias que se meten acá como pestañas.
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        topBar.add(btnExportar);
        topBar.add(btnImprimir);

        tabs.addTab("Ventas", armarPanelVentas());
        tabs.addTab("Caja", armarPanelCaja());
        tabs.addTab("Fiado", armarPanelFiado());
        tabs.addTab("Rentabilidad", armarPanelRentabilidad());

        // Stock y Exportación: se usa el contenido de cada pantalla, sin abrirlas como ventanas aparte.
        frameStock = new ReporteStockFrame(usuarioActual);
        tabs.addTab("Stock", (Component) frameStock.getContentPane());

        frameExport = new ExportacionFrame(usuarioActual);
        tabs.addTab("Exportación", (Component) frameExport.getContentPane());

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    // Pestaña Ventas: filtros de fecha y Top productos, y cinco subpestañas con una tabla cada una.
    private JPanel armarPanelVentas() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));
        filtros.add(new JLabel("Desde (ej. 1/10/2026):"));
        filtros.add(txtVentasDesde);
        filtros.add(new JLabel("Hasta:"));
        filtros.add(txtVentasHasta);
        filtros.add(new JLabel("Top productos:"));
        filtros.add(txtVentasProductoLimit);
        filtros.add(btnVentasGenerar);

        tabsVentas.addTab("Por día", conMensajeVacio(tblVentasDia));
        tabsVentas.addTab("Por forma de pago", conMensajeVacio(tblVentasFormaPago));
        tabsVentas.addTab("Por vendedor", conMensajeVacio(tblVentasVendedor));
        tabsVentas.addTab("Por categoría", conMensajeVacio(tblVentasCategoria));
        tabsVentas.addTab("Por producto", conMensajeVacio(tblVentasProducto));

        panel.add(filtros, BorderLayout.NORTH);
        panel.add(tabsVentas, BorderLayout.CENTER);
        return panel;
    }

    // Pestaña Caja: filtros de fecha y hora, y la tabla con un renglón por turno.
    private JPanel armarPanelCaja() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));
        filtros.add(new JLabel("Desde (ej. 1/10/2026 8:30):"));
        filtros.add(txtCajaDesde);
        filtros.add(new JLabel("Hasta:"));
        filtros.add(txtCajaHasta);
        filtros.add(btnCajaGenerar);

        panel.add(filtros, BorderLayout.NORTH);
        panel.add(conMensajeVacio(tblCaja), BorderLayout.CENTER);
        return panel;
    }

    // Pestaña Fiado: arriba "Top morosos" (cuántos mostrar) y Buscar; abajo, en dos partes:
    // 1) Los clientes que más deben. Ejemplo: Top 10 → los 10 que más deben.
    // 2) "Aging de deuda": la deuda agrupada por antigüedad (Rango, cuántos clientes y cuánto suman).
    private JPanel armarPanelFiado() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.LEFT));
        acciones.setBorder(BorderFactory.createTitledBorder("Acciones"));
        acciones.add(new JLabel("Top morosos:"));
        acciones.add(txtFiadoTop);
        acciones.add(btnFiadoRefrescar);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        split.setResizeWeight(0.6);

        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(BorderFactory.createTitledBorder("Clientes más morosos"));
        top.add(conMensajeVacio(tblFiadoMorosos), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createTitledBorder("Aging de deuda"));
        bottom.add(conMensajeVacio(tblFiadoAging), BorderLayout.CENTER);

        split.setTopComponent(top);
        split.setBottomComponent(bottom);

        panel.add(acciones, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);
        return panel;
    }

    // Título y tamaño inicial de la ventana interna, que se puede cerrar, maximizar, minimizar y redimensionar.
    private void configurarVentana() {
        setTitle("Reportes");
        setSize(1150, 750);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    // Pestaña Rentabilidad: botón "Calcular" y dos subpestañas (por producto y por categoría).
    private JPanel armarPanelRentabilidad() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("Margen = Precio Venta − Precio Costo (catálogo actual)"));
        JButton btnCalc = new JButton("Calcular");
        btnCalc.addActionListener(e -> generarRentabilidad());
        top.add(btnCalc);

        modelRentProducto = new DefaultTableModel(new Object[]{"Producto", "Categoría", "Costo", "Venta", "Margen $", "Margen %"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tblRentProducto = new JTable(modelRentProducto);

        modelRentCategoria = new DefaultTableModel(new Object[]{"Categoría", "# Productos", "Margen % prom."}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tblRentCategoria = new JTable(modelRentCategoria);

        JTabbedPane sub = new JTabbedPane();
        sub.addTab("Por producto", conMensajeVacio(tblRentProducto));
        sub.addTab("Por categoría", conMensajeVacio(tblRentCategoria));

        panel.add(top, BorderLayout.NORTH);
        panel.add(sub, BorderLayout.CENTER);
        return panel;
    }

    // Pone la tabla con su barra y, si no tiene filas, escribe un mensaje en el medio.
    // Ejemplo: antes de "Generar" se ve un aviso en vez de una tabla en blanco, así no parece que el
    // sistema no respondió. Sirve igual para las diez tablas de las cuatro pestañas.
    private JScrollPane conMensajeVacio(JTable tabla) {
        // Se dibuja la tabla normal y, si está vacía, el texto encima, centrado.
        JScrollPane scroll = new JScrollPane(tabla) {
            @Override
            protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                if (tabla.getRowCount() > 0) return;

                Rectangle area = getViewport().getBounds();
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(Theme.TEXT_INACTIVE);
                    g2.setFont(getFont().deriveFont(Font.PLAIN, 13f));
                    FontMetrics medidas = g2.getFontMetrics();
                    int x = area.x + (area.width - medidas.stringWidth(SIN_DATOS)) / 2;
                    int y = area.y + area.height / 2;
                    g2.drawString(SIN_DATOS, Math.max(area.x + 8, x), y);
                } finally {
                    g2.dispose();
                }
            }
        };
        return scroll;
    }
}
