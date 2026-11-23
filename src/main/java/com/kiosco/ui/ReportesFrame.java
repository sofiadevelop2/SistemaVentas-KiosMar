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

/**
 * Pantalla interna de reportes con pestañas: Ventas, Rentabilidad, Caja y Fiado
 * (cuentas corrientes), más Stock y Exportación embebidos. Permite exportar o imprimir
 * el reporte activo.
 *
 * - Ventas: totales y cantidad de ventas entre dos fechas, en subpestañas por día,
 *   forma de pago, vendedor, categoría y producto (este último con un tope de
 *   "Top productos", 50 si el campo queda vacío o no es un número).
 * - Caja: un renglón por turno de caja cuya apertura cae en un rango de fecha y hora, con apertura,
 *   ventas en efectivo, ingresos, egresos, monto de cierre y diferencia del arqueo
 *   (lo contado menos lo esperado).
 * - Fiado: "fiado" es vender y cobrar después, en cuenta corriente. Muestra los
 *   clientes más morosos (los que más deben, con su vencimiento) y el "aging" de la
 *   deuda, que agrupa lo adeudado por antigüedad (sin vencimiento, no vencida y
 *   tramos de días vencidos: 1-30, 31-60, 61-90 y más de 90).
 * - Rentabilidad: margen de cada producto = precio de venta - precio de compra, según
 *   el catálogo actual (no según lo realmente vendido), y promedio por categoría.
 * - Stock y Exportación: se reutilizan ReporteStockFrame y
 *   ExportacionFrame, mostrando su contenido como pestañas.
 *
 * Permisos: se entra desde el menú con REPORTES_VER. Además, los reportes de
 * Ventas, Caja y Fiado vuelven a exigirlo dentro de ReporteService; si falta,
 * la pantalla muestra el aviso de falta de permiso. Esta pantalla solo lee: no modifica
 * datos.
 *
 * Los botones superiores Exportar (CSV) e Imprimir actúan sobre la tabla elegida por
 * getTablaActual().
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ReportesFrame: Abre la pantalla en la pestaña Ventas.
 * LÓGICA (lo que hace la pantalla):
 * - elegirPestania: Cambia a la pestaña con ese índice; ignora índices fuera de rango.
 * - conectarEventos: Conecta cada botón con su acción.
 * - generarVentas: Genera los cinco reportes de Ventas para el rango de fechas elegido.
 * - enSegundoPlano: Corre una consulta de reporte fuera de la pantalla
 *   (com.kiosco.ui.soporte.TareaEnSegundoPlano) con el manejo de errores de esta ventana: falta de
 *   permiso con su aviso, un rango inválido (IllegalArgumentException del service) con su mensaje
 *   tal cual, y cualquier otra falla (incluida la base caída) como operación no realizada.
 * - mostrarVentas (2 versiones): Reemplaza el contenido de la tabla por el reporte recibido.
 * - generarRentabilidad: Muestra el margen de todos los productos del catálogo y el promedio por
 *   categoría.
 * - promedio: Promedio de una lista de importes.
 * - textoPorcentaje: Un porcentaje con un decimal (por ejemplo 12,5%).
 * - ceroSiFalta: Cero si el importe viene vacío (null).
 * - generarCaja: Genera el reporte de caja: un renglón por turno cuya apertura cae dentro del
 *   rango de fecha y hora (Fechas.leerFechaHora: 1/10/2026 8:30).
 * - refrescarFiado: Carga las dos tablas de Fiado: los clientes más morosos (hasta el "Top"
 *   indicado, 20 si el campo está vacío o no es un número) con su saldo, vencimiento y días
 *   vencidos, y el aging de la deuda.
 * - importeConMoneda: Importe como texto: símbolo de moneda configurado + número formateado; null
 *   se toma como cero.
 * - getTablaActual: Elige la tabla sobre la que actúan Exportar e Imprimir, según la pestaña
 *   visible: en Ventas, según la subpestaña (día, forma de pago, vendedor, categoría o producto);
 *   en Caja, la tabla de caja; en Fiado, morosos o antigüedad de deuda; en Rentabilidad, por
 *   producto o por categoría.
 * - avisarPestaniaSinExportar: Avisa que las pestañas Stock y Exportación se exportan con sus
 *   propios botones.
 * - exportarTablaActual: Exporta a CSV la tabla activa tal como se ve (con sus importes ya
 *   formateados).
 * - tituloDeLaTablaActual: Nombre del reporte que se ve, para el encabezado al imprimir y para la
 *   auditoría.
 * - toCsv: Arma el texto CSV: primero los nombres de columna y luego una línea por fila visible.
 * - imprimirTablaActual: Imprime la tabla activa con el diálogo de impresión del sistema.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los controles y los modelos de tabla.
 * - ubicarComponentes: Ubica la barra superior (Exportar, Imprimir) y las pestañas.
 * - armarPanelVentas: Pestaña Ventas: filtros de fecha y Top productos, y cinco subpestañas con
 *   una tabla cada una.
 * - armarPanelCaja: Pestaña Caja: filtros de fecha y hora, y la tabla con un renglón por turno.
 * - armarPanelFiado: Pestaña Fiado: arriba el campo "Top morosos"; en el centro, dividida en dos,
 *   la tabla de clientes más morosos y la tabla de aging de la deuda.
 * - configurarVentana: Título y tamaño inicial de la ventana interna, que se puede cerrar,
 *   maximizar, minimizar y redimensionar.
 * - armarPanelRentabilidad: Pestaña Rentabilidad: botón "Calcular" y dos subpestañas (por producto
 *   y por categoría).
 * - conMensajeVacio: Envuelve una tabla en su scroll y le dibuja un mensaje encima cuando no tiene
 *   filas.
 */
public class ReportesFrame extends JInternalFrame {

    /** Índice de la pestaña Ventas (la primera); es la que se abre por defecto. */
    public static final int TAB_VENTAS = 0;
    /** Índice de la pestaña Caja (la segunda), para abrir la pantalla directamente en ella. */
    public static final int TAB_CAJA = 1;
    /** Índices de las pestañas Fiado y Rentabilidad dentro del panel principal. */
    private static final int TAB_FIADO = 2;
    private static final int TAB_RENTABILIDAD = 3;

    /** Consultas de los reportes de Ventas, Caja y Fiado; valida permiso y rango de fechas. */
    private final ReporteService reporteService;
    /** Símbolo de moneda configurado en el sistema (por defecto "$") que antecede a los importes. */
    private final String monedaSimbolo;
    /** Usuario con sesión; se pasa al service para controlar el permiso. */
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

    // Rentabilidad (margen catálogo: precioVenta - precioCompra)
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

    /** Formato de fecha (día/mes/año) que se tipea en los filtros y se muestra en las tablas. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Formato de fecha y hora, usado en el filtro y en las columnas de Caja. */
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Lo que se lee en una tabla de reporte todavía sin resultados. */
    private static final String SIN_DATOS =
        "No hay datos para el rango seleccionado. Generá un reporte para ver resultados.";

    /** Abre la pantalla en la pestaña Ventas. */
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

    /** Cambia a la pestaña con ese índice; ignora índices fuera de rango. */
    public void elegirPestania(int tabIndex) {
        if (tabIndex >= 0 && tabIndex < tabs.getTabCount()) {
            tabs.setSelectedIndex(tabIndex);
        }
    }

    /** Conecta cada botón con su acción. Ningún reporte se carga solo: siempre se pide con el botón. */
    private void conectarEventos() {
        btnVentasGenerar.addActionListener(e -> generarVentas());
        btnCajaGenerar.addActionListener(e -> generarCaja());
        btnFiadoRefrescar.addActionListener(e -> refrescarFiado());

        btnExportar.addActionListener(e -> exportarTablaActual());
        btnImprimir.addActionListener(e -> imprimirTablaActual());
    }

    /**
     * Genera los cinco reportes de Ventas para el rango de fechas elegido.
     *
     * - Lee y valida las fechas (Fechas.leerFecha: 1/10/2026 o 01/10/2026). Si no se pueden interpretar, avisa y
     *   corta sin consultar nada.
     * - Lee el límite de "Top productos" (50 si está vacío o no es un número).
     * - Pide cada reporte a ReporteService, que exige el permiso
     *   REPORTES_VER y valida el rango, y vuelca el resultado en su tabla.
     * Errores: falta de permiso se informa con el aviso estándar, un fallo de base de
     * datos como error de operación y un rango inválido (IllegalArgumentException del
     * service) con su mensaje tal cual.
     */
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

        // Los 5 reportes se consultan en segundo plano y se muestran juntos al terminar.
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

    /**
     * Corre una consulta de reporte fuera de la pantalla (com.kiosco.ui.soporte.TareaEnSegundoPlano)
     * con el manejo de errores de esta ventana: falta de permiso con su aviso, un rango inválido
     * (IllegalArgumentException del service) con su mensaje tal cual, y cualquier otra falla
     * (incluida la base caída) como operación no realizada.
     */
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

    /**
     * Reemplaza el contenido de la tabla por el reporte recibido. Cada renglón tiene la
     * etiqueta (día, vendedor, etc.), la cantidad de ventas y el total formateado con
     * el símbolo de moneda.
     */
    private void mostrarVentas(DefaultTableModel model, List<ReporteVentaItem> data) {
        mostrarVentas(model, data, Function.identity());
    }

    /**
     * Igual, pero mostrando cada etiqueta con un nombre legible: en "Por forma de pago" la base
     * trae el código (CUENTA_CORRIENTE) y se muestra "Fiado".
     */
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

    /**
     * Muestra el margen de todos los productos del catálogo y el promedio por categoría.
     * El margen lo calcula cada producto (Producto.getMargen y
     * getMargenPorcentaje); si no se puede calcular se muestra "-" y el producto no
     * entra en el promedio. El promedio es simple: cada producto pesa igual. Es un cálculo
     * sobre los precios vigentes; no mira ventas pasadas.
     */
    private void generarRentabilidad() {
        try {
            List<Producto> productos = productoService.findAll();
            // Porcentajes de margen agrupados por categoría, en el orden en que aparecen.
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

    /** Promedio de una lista de importes. */
    private static double promedio(List<BigDecimal> valores) {
        double suma = 0;
        for (BigDecimal valor : valores) {
            suma += valor.doubleValue();
        }
        return suma / valores.size();
    }

    /** Un porcentaje con un decimal (por ejemplo 12,5%). */
    private static String textoPorcentaje(double porcentaje) {
        return String.format("%.1f%%", porcentaje);
    }

    /** Cero si el importe viene vacío (null). */
    private static BigDecimal ceroSiFalta(BigDecimal valor) {
        return valor != null ? valor : BigDecimal.ZERO;
    }

    /**
     * Genera el reporte de caja: un renglón por turno cuya apertura cae dentro del rango
     * de fecha y hora (Fechas.leerFechaHora: 1/10/2026 8:30). Muestra apertura, ventas en efectivo,
     * ingresos, egresos, monto de cierre y la diferencia del arqueo. Si el turno no tiene
     * fecha de cierre, esa celda queda vacía. La columna "Egresos($)" suma todo lo que
     * sale del cajón (retiros, egresos y pagos a proveedores). Maneja los errores igual que generarVentas(): permiso,
     * base de datos y rango inválido.
     */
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

    /**
     * Carga las dos tablas de Fiado: los clientes más morosos (hasta el "Top" indicado, 20
     * si el campo está vacío o no es un número) con su saldo, vencimiento y días vencidos,
     * y el aging de la deuda. Si una cuenta no tiene vencimiento, esas columnas quedan
     * vacías. Requiere REPORTES_VER.
     */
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

    /** Importe como texto: símbolo de moneda configurado + número formateado; null se toma como cero. */
    private String importeConMoneda(BigDecimal value) {
        BigDecimal importe = value != null ? value : BigDecimal.ZERO;
        return monedaSimbolo + Formato.numero(importe);
    }

    /**
     * Elige la tabla sobre la que actúan Exportar e Imprimir, según la pestaña visible:
     * en Ventas, según la subpestaña (día, forma de pago, vendedor, categoría o producto);
     * en Caja, la tabla de caja; en Fiado, morosos o antigüedad de deuda; en Rentabilidad,
     * por producto o por categoría. Devuelve null en Stock y Exportación, que
     * traen sus propios botones de exportación.
     */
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
        // Fiado
        // Se exporta/imprime la tabla de morosos si está seleccionada; si no, la de
        // antigüedad de deuda (aging). Se detecta por foco y, ante duda, se usa morosos.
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

    /** Avisa que las pestañas Stock y Exportación se exportan con sus propios botones. */
    private void avisarPestaniaSinExportar() {
        Avisos.info(this, "Esta pestaña tiene sus propios botones de exportación.");
    }

    /**
     * Exporta a CSV la tabla activa tal como se ve (con sus importes ya formateados).
     * Pide el destino, agrega la extensión .csv si falta y escribe el archivo
     * con CsvUtil. Si se cancela el selector no hace nada; si falla la escritura
     * informa el error.
     */
    private void exportarTablaActual() {
        // Exportar saca datos del sistema: exige REPORTES_EXPORTAR, aparte de poder ver reportes.
        // Se pregunta antes del selector de archivo; ReporteService.exportar lo vuelve a exigir.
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

    /** Nombre del reporte que se ve, para el encabezado al imprimir y para la auditoría. */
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

    /**
     * Arma el texto CSV: primero los nombres de columna y luego una línea por fila visible.
     * Cada valor pasa por CsvUtil.celda, que escapa separadores y comillas y evita
     * que un texto que empiece como fórmula se ejecute al abrirlo en una planilla.
     */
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

    /**
     * Imprime la tabla activa con el diálogo de impresión del sistema. Ajusta las columnas
     * al ancho de la hoja, pone el título del reporte como encabezado y el número de
     * página como pie. Avisa si el usuario cancela la impresión.
     */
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

    /**
     * Crea los controles y los modelos de tabla. Las fechas arrancan con valores
     * útiles: en Ventas, el día de hoy; en Caja, desde las 00:00 hasta las 23:59 de hoy.
     * Todos los modelos son de solo lectura y se llenan recién al apretar "Generar".
     */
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

        // La columna se llama "Egresos($)" porque es todo lo que sale del cajón (retiros, gastos,
        // pagos a proveedor y devoluciones), no solo los retiros.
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

    /**
     * Ubica la barra superior (Exportar, Imprimir) y las pestañas. Stock y Exportación se
     * crean aquí y se incorporan a las pestañas.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        topBar.add(btnExportar);
        topBar.add(btnImprimir);

        tabs.addTab("Ventas", armarPanelVentas());
        tabs.addTab("Caja", armarPanelCaja());
        tabs.addTab("Fiado", armarPanelFiado());
        tabs.addTab("Rentabilidad", armarPanelRentabilidad());

        // Stock y Exportación se embeben como pestañas: se reutiliza el content pane
        // de cada frame, sin mostrarlos como ventanas propias.
        frameStock = new ReporteStockFrame(usuarioActual);
        tabs.addTab("Stock", (Component) frameStock.getContentPane());

        frameExport = new ExportacionFrame(usuarioActual);
        tabs.addTab("Exportación", (Component) frameExport.getContentPane());

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    /** Pestaña Ventas: filtros de fecha y Top productos, y cinco subpestañas con una tabla cada una. */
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

    /** Pestaña Caja: filtros de fecha y hora, y la tabla con un renglón por turno. */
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

    /**
     * Pestaña Fiado: arriba el campo "Top morosos"; en el centro, dividida en dos,
     * la tabla de clientes más morosos y la tabla de aging de la deuda.
     */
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

    /** Título y tamaño inicial de la ventana interna, que se puede cerrar, maximizar, minimizar y redimensionar. */
    private void configurarVentana() {
        setTitle("Reportes");
        setSize(1150, 750);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    /** Pestaña Rentabilidad: botón "Calcular" y dos subpestañas (por producto y por categoría). */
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

    /**
     * Envuelve una tabla en su scroll y le dibuja un mensaje encima cuando no
     * tiene filas.
     *
     * Así se distingue "todavía no se generó nada" de "el sistema no responde".
     * El mensaje se pinta sobre el scroll en vez de alternar con un CardLayout,
     * porque hay diez tablas en cuatro pestañas y este helper evita tener que
     * cambiar el estado de cada una a mano.
     */
    private JScrollPane conMensajeVacio(JTable tabla) {
        // Se redefine paintChildren: primero se dibuja el scroll normal y, si la tabla no
        // tiene filas, se dibuja encima el texto centrado en el área visible.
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
