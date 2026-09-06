package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.KeyboardFocusManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.model.Usuario;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.service.ReporteService;

public class ReportesFrame extends JInternalFrame {

    public static final int TAB_VENTAS = 0;
    public static final int TAB_CAJA = 1;
    public static final int TAB_FIADO = 2;

    private final ReporteService reporteService;
    private final String monedaSimbolo;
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
    private final com.kiosco.service.ProductoService productoService = new com.kiosco.service.ProductoService();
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

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public ReportesFrame(Usuario usuarioActual) {
        this(usuarioActual, TAB_VENTAS);
    }

    public ReportesFrame(Usuario usuarioActual, int initialTab) {
        this.usuarioActual = usuarioActual; // 3. ASIGNAR EL CAMPO
        this.reporteService = new ReporteService();
        this.monedaSimbolo = new ConfiguracionService().getString("moneda_simbolo", "$");
        
        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();
        selectTab(initialTab);
    }

    public void selectTab(int tabIndex) {
        if (tabIndex >= 0 && tabIndex < tabs.getTabCount()) {
            tabs.setSelectedIndex(tabIndex);
        }
    }

    private void initializeComponents() {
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

        // "Egresos($)" y no "Retiros($)": la columna suma RETIRO + EGRESO +
        // PAGO_PROVEEDOR, o sea todo lo que sale del cajón, no solo los retiros.
        modelCaja = new DefaultTableModel(new Object[]{"Turno", "Operador", "Apertura", "Cierre", "Apertura($)", "Ventas Ef($)", "Ingresos($)", "Egresos($)", "Cierre($)", "Diferencia($)"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblCaja = new JTable(modelCaja);

        txtFiadoTop = new JTextField(5);
        btnFiadoRefrescar = new JButton("Refrescar");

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

    private void setupLayout() {
        setLayout(new BorderLayout());

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        topBar.add(btnExportar);
        topBar.add(btnImprimir);

        tabs.addTab("Ventas", buildVentasPanel());
        tabs.addTab("Caja", buildCajaPanel());
        tabs.addTab("Fiado", buildFiadoPanel());
        tabs.addTab("Rentabilidad", buildRentabilidadPanel());

        // Unificado: Stock y Exportación embebidos como pestañas (antes ventanas aparte).
        // Se reutiliza el content pane de cada frame (no se muestran como ventana).
        frameStock = new ReporteStockFrame(usuarioActual);
        tabs.addTab("Stock", (java.awt.Component) frameStock.getContentPane());

        frameExport = new ExportacionFrame();
        tabs.addTab("Exportación", (java.awt.Component) frameExport.getContentPane());

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    private JPanel buildVentasPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));
        filtros.add(new JLabel("Desde (dd/MM/yyyy):"));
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

    private JPanel buildCajaPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));
        filtros.add(new JLabel("Desde (dd/MM/yyyy HH:mm):"));
        filtros.add(txtCajaDesde);
        filtros.add(new JLabel("Hasta:"));
        filtros.add(txtCajaHasta);
        filtros.add(btnCajaGenerar);

        panel.add(filtros, BorderLayout.NORTH);
        panel.add(conMensajeVacio(tblCaja), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildFiadoPanel() {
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

    private void setupEvents() {
        btnVentasGenerar.addActionListener(e -> generarVentas());
        btnCajaGenerar.addActionListener(e -> generarCaja());
        btnFiadoRefrescar.addActionListener(e -> refrescarFiado());

        btnExportar.addActionListener(e -> exportarTablaActual());
        btnImprimir.addActionListener(e -> imprimirTablaActual());
    }

    private void setupWindow() {
        setTitle("Reportes");
        setSize(1150, 750);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    private void generarVentas() {
        LocalDate desde;
        LocalDate hasta;
        try {
            desde = LocalDate.parse(txtVentasDesde.getText().trim(), DF);
            hasta = LocalDate.parse(txtVentasHasta.getText().trim(), DF);
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this, "Fechas inválidas. Use dd/MM/yyyy", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        int limit;
        try {
            limit = Integer.parseInt(txtVentasProductoLimit.getText().trim());
        } catch (NumberFormatException ex) {
            limit = 50;
        }

        try {
            List<ReporteVentaItem> porDia = reporteService.ventasPorDia(desde, hasta, usuarioActual);
            renderVentas(modelVentasDia, porDia);

            List<ReporteVentaItem> porFormaPago = reporteService.ventasPorFormaPago(desde, hasta, usuarioActual);
            renderVentas(modelVentasFormaPago, porFormaPago);

            List<ReporteVentaItem> porVendedor = reporteService.ventasPorVendedor(desde, hasta, usuarioActual);
            renderVentas(modelVentasVendedor, porVendedor);

            List<ReporteVentaItem> porCategoria = reporteService.ventasPorCategoria(desde, hasta, usuarioActual);
            renderVentas(modelVentasCategoria, porCategoria);

            List<ReporteVentaItem> porProducto = reporteService.ventasPorProducto(desde, hasta, limit, usuarioActual);
            renderVentas(modelVentasProducto, porProducto);

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "generar el reporte de ventas", ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void renderVentas(DefaultTableModel model, List<ReporteVentaItem> data) {
        model.setRowCount(0);
        for (ReporteVentaItem it : data) {
            model.addRow(new Object[]{
                    it.getLabel(),
                    it.getCantidad(),
                    formatMoney(it.getTotal())
            });
        }
    }

    private JPanel buildRentabilidadPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("Margen = Precio Venta − Precio Costo (catálogo actual)"));
        JButton btnCalc = new JButton("Calcular");
        btnCalc.addActionListener(e -> generarRentabilidad());
        top.add(btnCalc);

        modelRentProducto = new DefaultTableModel(new Object[]{"Producto", "Categoría", "Costo", "Venta", "Margen $", "Margen %"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblRentProducto = new JTable(modelRentProducto);

        modelRentCategoria = new DefaultTableModel(new Object[]{"Categoría", "# Productos", "Margen % prom."}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblRentCategoria = new JTable(modelRentCategoria);

        JTabbedPane sub = new JTabbedPane();
        sub.addTab("Por producto", conMensajeVacio(tblRentProducto));
        sub.addTab("Por categoría", conMensajeVacio(tblRentCategoria));

        panel.add(top, BorderLayout.NORTH);
        panel.add(sub, BorderLayout.CENTER);
        return panel;
    }

    private void generarRentabilidad() {
        try {
            java.util.List<com.kiosco.model.Producto> productos = productoService.findAll();
            modelRentProducto.setRowCount(0);
            java.util.Map<String, double[]> porCat = new java.util.LinkedHashMap<>(); // cat -> [sumaPct, count]

            for (com.kiosco.model.Producto p : productos) {
                java.math.BigDecimal costo = p.getPrecioCompra();
                java.math.BigDecimal venta = p.getPrecioVenta();
                String cat = p.getCategoria() != null ? p.getCategoria().getNombre() : "Sin categoría";
                String margenStr = "-", pctStr = "-";
                if (costo != null && venta != null
                        && venta.compareTo(java.math.BigDecimal.ZERO) > 0
                        && costo.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    java.math.BigDecimal margen = venta.subtract(costo);
                    double pct = margen.divide(venta, 4, java.math.RoundingMode.HALF_UP).doubleValue() * 100;
                    margenStr = formatMoney(margen);
                    pctStr = String.format("%.1f%%", pct);
                    double[] acc = porCat.computeIfAbsent(cat, k -> new double[2]);
                    acc[0] += pct; acc[1]++;
                }
                modelRentProducto.addRow(new Object[]{
                    p.getNombre(), cat,
                    formatMoney(costo != null ? costo : java.math.BigDecimal.ZERO),
                    formatMoney(venta != null ? venta : java.math.BigDecimal.ZERO),
                    margenStr, pctStr
                });
            }

            modelRentCategoria.setRowCount(0);
            for (java.util.Map.Entry<String, double[]> e : porCat.entrySet()) {
                double[] v = e.getValue();
                double avg = v[1] > 0 ? v[0] / v[1] : 0;
                modelRentCategoria.addRow(new Object[]{ e.getKey(), (int) v[1], String.format("%.1f%%", avg) });
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "calcular la rentabilidad", ex);
        }
    }

    private void generarCaja() {
        LocalDateTime desde;
        LocalDateTime hasta;
        try {
            desde = LocalDateTime.parse(txtCajaDesde.getText().trim(), DTF);
            hasta = LocalDateTime.parse(txtCajaHasta.getText().trim(), DTF);
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this, "Fechas inválidas. Use dd/MM/yyyy HH:mm", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        try {
            List<ReporteCajaTurnoItem> items = reporteService.resumenCajaPorTurno(desde, hasta, usuarioActual);
            modelCaja.setRowCount(0);
            for (ReporteCajaTurnoItem it : items) {
                modelCaja.addRow(new Object[]{
                        it.getTurnoId(),
                        it.getOperador(),
                        it.getApertura() != null ? it.getApertura().format(DTF) : "",
                        it.getCierre() != null ? it.getCierre().format(DTF) : "",
                        formatMoney(it.getMontoApertura()),
                        formatMoney(it.getVentasEfectivo()),
                        formatMoney(it.getIngresos()),
                        formatMoney(it.getRetiros()),
                        formatMoney(it.getMontoCierre()),
                        formatMoney(it.getDiferencia())
                });
            }
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "generar el reporte de caja", ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refrescarFiado() {
        int top;
        try {
            top = Integer.parseInt(txtFiadoTop.getText().trim());
        } catch (NumberFormatException ex) {
            top = 20;
        }

        try {
            List<ReporteMorosoItem> morosos = reporteService.topMorosos(top, usuarioActual);
            modelFiadoMorosos.setRowCount(0);
            for (ReporteMorosoItem it : morosos) {
                modelFiadoMorosos.addRow(new Object[]{
                        it.getCuentaId(),
                        it.getCliente(),
                        formatMoney(it.getSaldoDeuda()),
                        it.getFechaVencimiento() != null ? it.getFechaVencimiento().format(DF) : "",
                        it.getDiasVencidos() != null ? it.getDiasVencidos() : ""
                });
            }

            List<ReporteVentaItem> aging = reporteService.fiadoAging(usuarioActual);
            modelFiadoAging.setRowCount(0);
            for (ReporteVentaItem it : aging) {
                modelFiadoAging.addRow(new Object[]{
                        it.getLabel(),
                        it.getCantidad(),
                        formatMoney(it.getTotal())
                });
            }

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el reporte de fiado", ex);
        }
    }


    /** Lo que se lee en una tabla de reporte todavía sin resultados. */
    private static final String SIN_DATOS =
        "No hay datos para el rango seleccionado. Generá un reporte para ver resultados.";

    /**
     * Envuelve una tabla en su scroll y le escribe un mensaje encima cuando no
     * tiene filas.
     *
     * Antes, al entrar a una pestaña —o al generar un reporte sin resultados— la
     * tabla quedaba en blanco: no se distinguía "todavía no generaste nada" de
     * "el sistema no responde". Mismo criterio que el rótulo de Cuentas
     * Corrientes ("Seleccioná una cuenta para ver su historial").
     *
     * Se pinta sobre el scroll en vez de usar un CardLayout con un JLabel porque
     * son DIEZ tablas repartidas en cuatro pestañas: un helper de una línea por
     * tabla, y ninguna que se pueda olvidar de cambiar de estado.
     */
    private JScrollPane conMensajeVacio(JTable tabla) {
        JScrollPane scroll = new JScrollPane(tabla) {
            @Override
            protected void paintChildren(java.awt.Graphics g) {
                super.paintChildren(g);
                if (tabla.getRowCount() > 0) return;

                java.awt.Rectangle r = getViewport().getBounds();
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                try {
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(com.kiosco.util.Theme.TEXT_INACTIVE);
                    g2.setFont(getFont().deriveFont(java.awt.Font.PLAIN, 13f));
                    java.awt.FontMetrics fm = g2.getFontMetrics();
                    int x = r.x + (r.width - fm.stringWidth(SIN_DATOS)) / 2;
                    int y = r.y + r.height / 2;
                    g2.drawString(SIN_DATOS, Math.max(r.x + 8, x), y);
                } finally {
                    g2.dispose();
                }
            }
        };
        return scroll;
    }
    private String formatMoney(BigDecimal value) {
        BigDecimal v = value != null ? value : BigDecimal.ZERO;
        return monedaSimbolo + com.kiosco.util.Formato.numero(v);
    }

    private JTable getTablaActual() {
        int tab = tabs.getSelectedIndex();
        if (tab == TAB_VENTAS) {
            int sub = tabsVentas.getSelectedIndex();
            if (sub == 0) return tblVentasDia;
            if (sub == 1) return tblVentasVendedor;
            if (sub == 2) return tblVentasCategoria;
            return tblVentasProducto;
        }
        if (tab == TAB_CAJA) {
            return tblCaja;
        }
        // Fiado
        // Por defecto exporta/imprime morosos si está seleccionado, si no, aging.
        // Detectamos por foco; fallback a morosos.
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

    private void exportarTablaActual() {
        JTable table = getTablaActual();
        if (table == null) {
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
            String csv = toCsv(table);
            Files.write(path, csv.getBytes(StandardCharsets.UTF_8));
            JOptionPane.showMessageDialog(this, "Exportado: " + path, "OK", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "exportar el reporte", ex);
        }
    }

    private String toCsv(JTable table) {
        StringBuilder sb = new StringBuilder();
        int cols = table.getColumnCount();
        int rows = table.getRowCount();

        for (int c = 0; c < cols; c++) {
            sb.append(csvEscape(table.getColumnName(c)));
            if (c < cols - 1) sb.append(',');
        }
        sb.append('\n');

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                Object val = table.getValueAt(r, c);
                sb.append(csvEscape(val != null ? String.valueOf(val) : ""));
                if (c < cols - 1) sb.append(',');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String csvEscape(String s) {
        if (s == null) return "";
        String t = s.replace("\r", " ").replace("\n", " ");
        boolean needsQuotes = t.contains(",") || t.contains("\"");
        t = t.replace("\"", "\"\"");
        return needsQuotes ? ("\"" + t + "\"") : t;
    }

    private void imprimirTablaActual() {
        JTable table = getTablaActual();
        if (table == null) {
            return;
        }

        String titulo = "Reportes";
        int tab = tabs.getSelectedIndex();
        switch (tab) {
            case TAB_VENTAS:
                titulo = "Reporte de Ventas - " + tabsVentas.getTitleAt(tabsVentas.getSelectedIndex());
                break;
            case TAB_CAJA:
                titulo = "Reporte de Caja";
                break;
            default:
                titulo = "Reporte de Fiado";
                break;
        }

        try {
            boolean ok = table.print(JTable.PrintMode.FIT_WIDTH, new MessageFormat(titulo), new MessageFormat("Página {0}"));
            if (!ok) {
                JOptionPane.showMessageDialog(this, "Impresión cancelada", "Info", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "imprimir el reporte", ex);
        }
    }
}
