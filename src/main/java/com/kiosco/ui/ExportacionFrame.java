package com.kiosco.ui;

import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.VentaService;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Producto;
import com.kiosco.model.Venta;
import com.kiosco.model.Cliente;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import java.awt.*;
import java.awt.event.ActionListener;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

public class ExportacionFrame extends JInternalFrame {

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProductoService productoService;
    private final VentaService ventaService;
    private final CuentaCorrienteService cuentaCorrienteService;

    private JTabbedPane tabs;
    private JTable tblProductos, tblVentas, tblFiados;
    private DefaultTableModel modelProductos, modelVentas, modelFiados;
    private JTextField txtVentasDesde, txtVentasHasta;
    private JButton btnVentasCargar, btnFiadosCargar, btnExportar;

    public ExportacionFrame() {
        super("Exportación / Backup de Datos", true, true, true, true);
        this.productoService = new ProductoService();
        this.ventaService = new VentaService();
        this.cuentaCorrienteService = new CuentaCorrienteService();

        initializeComponents();
        setupLayout();
        setupEvents();
        
        setSize(1100, 700);
    }

    private void initializeComponents() {
        tabs = new JTabbedPane();
        btnExportar = new JButton("Exportar Tabla Actual (CSV)");

        // Configuración Tabla Productos
        modelProductos = createModel(new Object[]{"ID", "Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Activo"});
        tblProductos = new JTable(modelProductos);

        // Configuración Tabla Ventas
        txtVentasDesde = new JTextField(LocalDate.now().format(DF), 10);
        txtVentasHasta = new JTextField(LocalDate.now().format(DF), 10);
        btnVentasCargar = new JButton("Cargar Ventas");
        modelVentas = createModel(new Object[]{"ID", "Nro", "Fecha", "Cliente", "Total", "Estado", "Tipo", "Usuario"});
        tblVentas = new JTable(modelVentas);

        // Configuración Tabla Fiados (Cuentas Corrientes)
        btnFiadosCargar = new JButton("Cargar Cuentas con Deuda");
        modelFiados = createModel(new Object[]{"ID", "Cliente", "Teléfono", "Límite", "Deuda", "Vencimiento", "Estado"});
        tblFiados = new JTable(modelFiados);
    }

    private DefaultTableModel createModel(Object[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    private void setupLayout() {
        setLayout(new BorderLayout());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        top.add(btnExportar);

        tabs.addTab("Productos", buildPanel(new JButton("Cargar Todos"), tblProductos, e -> cargarProductos()));
        tabs.addTab("Ventas", buildVentasPanel());
        tabs.addTab("Fiados / Cuentas", buildPanel(btnFiadosCargar, tblFiados, null));

        add(top, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    private JPanel buildPanel(JButton btn, JTable table, ActionListener loader) {
        JPanel p = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        if (loader != null) btn.addActionListener(loader);
        bar.add(btn);
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(table), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildVentasPanel() {
        JPanel p = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(new JLabel("Desde:")); bar.add(txtVentasDesde);
        bar.add(new JLabel("Hasta:")); bar.add(txtVentasHasta);
        bar.add(btnVentasCargar);
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(tblVentas), BorderLayout.CENTER);
        return p;
    }

    private void setupEvents() {
        btnVentasCargar.addActionListener(e -> cargarVentas());
        btnFiadosCargar.addActionListener(e -> cargarFiados());
        btnExportar.addActionListener(e -> exportarTablaActual());
    }

    private void cargarProductos() {
        try {
            List<Producto> lista = productoService.findAll();
            modelProductos.setRowCount(0);
            for (Producto p : lista) {
                modelProductos.addRow(new Object[]{
                    p.getId(), p.getCodigoBarras(), p.getNombre(),
                    p.getCategoria() != null ? p.getCategoria().getNombre() : "",
                    p.getProveedor() != null ? p.getProveedor().getNombre() : "",
                    p.getPrecioVenta(), p.getStockActual(), p.isActivo() ? "SÍ" : "NO"
                });
            }
        } catch (SQLException ex) { error("cargar los productos", ex); }
    }

    private void cargarVentas() {
        try {
            LocalDate d = LocalDate.parse(txtVentasDesde.getText().trim(), DF);
            LocalDate h = LocalDate.parse(txtVentasHasta.getText().trim(), DF);
            List<Venta> lista = ventaService.findByFecha(d, h);
            modelVentas.setRowCount(0);
            for (Venta v : lista) {
                modelVentas.addRow(new Object[]{
                    v.getId(), v.getNumeroVenta(), v.getFechaVenta(), v.getClienteNombre(),
                    v.getTotalVenta(), v.getEstadoVenta(), v.getTipoVenta(),
                    v.getUsuario() != null ? v.getUsuario().getUsername() : ""
                });
            }
        } catch (DateTimeParseException ex) { 
            JOptionPane.showMessageDialog(this, "Formato de fecha incorrecto (dd/MM/yyyy)");
        } catch (SQLException ex) { error("cargar las ventas", ex); }
    }

    private void cargarFiados() {
        try {
            List<CuentaCorriente> lista = cuentaCorrienteService.findConDeuda();
            modelFiados.setRowCount(0);
            for (CuentaCorriente cc : lista) {
                Cliente cli = cc.getCliente(); // RELACIÓN CORRECTA
                modelFiados.addRow(new Object[]{
                    cc.getId(),
                    cli != null ? cli.getNombreCompleto() : "S/N",
                    cli != null ? cli.getTelefono() : "",
                    cc.getLimiteCredito(),
                    cc.getSaldoDeuda(),
                    cc.getFechaVencimiento() != null ? cc.getFechaVencimiento().format(DF) : "S/V",
                    cc.isActiva() ? "ACTIVA" : "INACTIVA"
                });
            }
        } catch (SQLException ex) { error("cargar los fiados", ex); }
    }

    private void exportarTablaActual() {
        JTable table = (tabs.getSelectedIndex() == 0) ? tblProductos : 
                       (tabs.getSelectedIndex() == 1) ? tblVentas : tblFiados;
        
        if (table.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "No hay datos para exportar en la tabla seleccionada.");
            return;
        }

        JFileChooser chooser = new JFileChooser();
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path path = chooser.getSelectedFile().toPath();
            if (!path.toString().toLowerCase().endsWith(".csv")) path = Path.of(path + ".csv");
            
            try {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < table.getColumnCount(); i++) {
                    sb.append(csvEscape(table.getColumnName(i))).append(i == table.getColumnCount()-1 ? "" : ",");
                }
                sb.append("\n");
                for (int r = 0; r < table.getRowCount(); r++) {
                    for (int c = 0; c < table.getColumnCount(); c++) {
                        Object val = table.getValueAt(r, c);
                        sb.append(csvEscape(val != null ? val.toString() : "")).append(c == table.getColumnCount()-1 ? "" : ",");
                    }
                    sb.append("\n");
                }
                Files.write(path, sb.toString().getBytes(StandardCharsets.UTF_8));
                JOptionPane.showMessageDialog(this, "Exportación exitosa en: " + path);
            } catch (Exception ex) { error("exportar el archivo", ex); }
        }
    }

    private String csvEscape(String s) {
        String t = s.replace("\"", "\"\"");
        return t.contains(",") ? "\"" + t + "\"" : t;
    }

    /**
     * Ya existía como helper local de esta pantalla; ahora delega en el punto
     * único, así el mensaje y el log salen con el mismo criterio que el resto.
     */
    private void error(String m, Exception e) {
        com.kiosco.util.UiErrores.operacion(this, m, e);
    }
}