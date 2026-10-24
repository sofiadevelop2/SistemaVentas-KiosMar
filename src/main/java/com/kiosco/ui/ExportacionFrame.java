package com.kiosco.ui;

import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.VentaService;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Producto;
import com.kiosco.model.Venta;
import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import java.awt.*;
import java.awt.event.ActionListener;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Pantalla de exportación / backup de datos. Sirve para sacar información del sistema
 * a un archivo CSV (texto con valores separados por comas) que se abre en Excel.
 * <ul>
 *   <li>Tiene tres pestañas: Productos (todos), Ventas (por rango de fechas) y
 *       Fiados / Cuentas (cuentas corrientes con deuda; "fiado" es vender y cobrar después).</li>
 *   <li>Cada pestaña tiene su botón de carga: la tabla se llena recién al apretarlo.</li>
 *   <li>El botón "Exportar Tabla Actual" guarda lo que se ve en la pestaña activa.
 *       Exporta lo que hay en pantalla, no vuelve a consultar la base.</li>
 * </ul>
 * Colabora con {@code ProductoService}, {@code VentaService} y
 * {@code CuentaCorrienteService} para leer los datos, y con {@code CsvUtil} para armar
 * el archivo. Las ventas se piden con el usuario logueado porque el service exige el
 * permiso de historial de ventas. No es una ventana del menú: se embebe como pestaña
 * "Exportación" dentro de {@code ReportesFrame}, que se abre con el permiso de reportes.
 */
public class ExportacionFrame extends JInternalFrame {

    /** Formato de fecha dd/MM/yyyy para los filtros y la tabla de fiados. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Origen de los datos de la pestaña Productos. */
    private final ProductoService productoService;
    /** Origen de los datos de la pestaña Ventas (valida el permiso de historial). */
    private final VentaService ventaService;
    /** Origen de los datos de la pestaña Fiados. */
    private final CuentaCorrienteService cuentaCorrienteService;
    /** Usuario logueado; la consulta de ventas valida sus permisos. */
    private final Usuario usuarioActual;

    /** Pestañas: Productos (0), Ventas (1) y Fiados / Cuentas (2); la pestaña activa define qué tabla se exporta. */
    private JTabbedPane tabs;
    /** Una tabla por pestaña; lo que muestran es lo que se exporta. */
    private JTable tblProductos, tblVentas, tblFiados;
    /** Datos de cada tabla (de solo lectura). */
    private DefaultTableModel modelProductos, modelVentas, modelFiados;
    /** Rango de fechas (dd/MM/yyyy) de la pestaña Ventas; por defecto, hoy. */
    private JTextField txtVentasDesde, txtVentasHasta;
    private JButton btnVentasCargar, btnFiadosCargar, btnExportar;

    /**
     * Crea la pantalla y sus services.
     *
     * @param usuarioActual usuario logueado, usado para validar permisos al consultar ventas
     */
    public ExportacionFrame(Usuario usuarioActual) {
        super("Exportación / Backup de Datos", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.ventaService = new VentaService();
        this.cuentaCorrienteService = new CuentaCorrienteService();

        // Se arma en tres pasos: componentes, distribución en pantalla y eventos.
        initializeComponents();
        setupLayout();
        setupEvents();
        
        setSize(1100, 700);
    }

    /** Crea las tablas, los campos de fecha y los botones de cada pestaña (sin ubicarlos todavía). */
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

    /** Crea un modelo de tabla de solo lectura con las columnas indicadas. */
    private DefaultTableModel createModel(Object[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    /** Ubica el botón Exportar arriba y las tres pestañas en el centro. */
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

    /** Arma una pestaña genérica: barra con el botón de carga arriba y la tabla debajo. */
    private JPanel buildPanel(JButton btn, JTable table, ActionListener loader) {
        JPanel p = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        if (loader != null) btn.addActionListener(loader);
        bar.add(btn);
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(table), BorderLayout.CENTER);
        return p;
    }

    /** Arma la pestaña de ventas, con los campos de fecha Desde/Hasta y el botón de carga. */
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

    /**
     * Conecta los botones de carga de Ventas y Fiados y el de exportar. La pestaña
     * Productos conecta su botón en {@code buildPanel}, al armarse.
     */
    private void setupEvents() {
        btnVentasCargar.addActionListener(e -> cargarVentas());
        btnFiadosCargar.addActionListener(e -> cargarFiados());
        btnExportar.addActionListener(e -> exportarTablaActual());
    }

    /**
     * Carga todos los productos (activos e inactivos) en la tabla de la primera pestaña.
     * Categoría y proveedor se muestran por nombre, o vacío si el producto no tiene.
     * La columna Activo se muestra como SÍ / NO.
     */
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

    /**
     * Carga las ventas del rango de fechas ingresado (formato dd/MM/yyyy).
     * Si una fecha no tiene ese formato, avisa y no consulta. Si el usuario no tiene
     * permiso de historial de ventas, el service lo rechaza y se muestra el aviso de
     * falta de permiso. Los errores de base de datos se informan con un mensaje de error.
     */
    private void cargarVentas() {
        try {
            LocalDate d = LocalDate.parse(txtVentasDesde.getText().trim(), DF);
            LocalDate h = LocalDate.parse(txtVentasHasta.getText().trim(), DF);
            List<Venta> lista = ventaService.findByFecha(d, h, usuarioActual);
            modelVentas.setRowCount(0);
            for (Venta v : lista) {
                modelVentas.addRow(new Object[]{
                    v.getId(), v.getNumeroVenta(), v.getFechaVenta(), v.getClienteNombre(),
                    v.getTotalVenta(), v.getEstadoVenta(), v.getTipoVenta(),
                    v.getUsuario() != null ? v.getUsuario().getUsername() : ""
                });
            }
        } catch (DateTimeParseException ex) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Formato de fecha incorrecto (dd/MM/yyyy)");
        } catch (SQLException ex) { error("cargar las ventas", ex); }
        catch (com.kiosco.constants.SinPermisoException ex) { com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex); }
    }

    /**
     * Carga las cuentas corrientes con deuda pendiente. Si la cuenta no tiene cliente
     * asociado se muestra "S/N" (sin nombre); si no tiene fecha de vencimiento, "S/V"
     * (sin vencimiento).
     */
    private void cargarFiados() {
        try {
            List<CuentaCorriente> lista = cuentaCorrienteService.findConDeuda();
            modelFiados.setRowCount(0);
            for (CuentaCorriente cc : lista) {
                Cliente cli = cc.getCliente();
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

    /**
     * Exporta a CSV la tabla de la pestaña activa, con lo que se ve en pantalla.
     * Pasos: 1) elegir la tabla según la pestaña, 2) avisar si está vacía (primero hay
     * que cargarla), 3) pedir el destino, agregando {@code .csv} si falta, 4) armar el
     * texto con una fila de títulos y una línea por registro, 5) escribir el archivo.
     * El escapado de cada celda (comillas, comas y protección contra fórmulas de Excel)
     * lo resuelve {@code CsvUtil}, para que todas las exportaciones del sistema sean iguales.
     */
    private void exportarTablaActual() {
        // Exportar saca datos del sistema: exige REPORTES_EXPORTAR.
        if (!new com.kiosco.service.UsuarioService().hasPermission(usuarioActual,
                com.kiosco.constants.Permisos.REPORTES_EXPORTAR)) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, new com.kiosco.constants.SinPermisoException(
                com.kiosco.constants.Permisos.REPORTES_EXPORTAR, "No tiene permiso para exportar reportes."));
            return;
        }
        // 1) La pestaña activa define qué tabla se exporta.
        JTable table = (tabs.getSelectedIndex() == 0) ? tblProductos : 
                       (tabs.getSelectedIndex() == 1) ? tblVentas : tblFiados;
        
        if (table.getRowCount() == 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "No hay datos para exportar en la tabla seleccionada.");
            return;
        }

        // 3) Selector de archivo para elegir dónde guardar.
        JFileChooser chooser = new JFileChooser();
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path path = chooser.getSelectedFile().toPath();
            if (!path.toString().toLowerCase().endsWith(".csv")) path = Path.of(path + ".csv");
            
            try {
                // 4) Primera línea: nombres de las columnas; luego, una línea por fila.
                // Se usa getValueAt de la vista, así sale lo que el usuario ve en pantalla.
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < table.getColumnCount(); i++) {
                    sb.append(com.kiosco.util.CsvUtil.celda(table.getColumnName(i))).append(i == table.getColumnCount()-1 ? "" : String.valueOf(com.kiosco.util.CsvUtil.SEPARADOR));
                }
                sb.append("\n");
                for (int r = 0; r < table.getRowCount(); r++) {
                    for (int c = 0; c < table.getColumnCount(); c++) {
                        Object val = table.getValueAt(r, c);
                        sb.append(com.kiosco.util.CsvUtil.celda(val)).append(c == table.getColumnCount()-1 ? "" : String.valueOf(com.kiosco.util.CsvUtil.SEPARADOR));
                    }
                    sb.append("\n");
                }
                // 5) Se escribe en UTF-8 con BOM para que Excel respete las tildes.
                com.kiosco.util.CsvUtil.escribir(path, sb.toString());
                com.kiosco.ui.soporte.Avisos.info(this, "Exportación exitosa en: " + path);
            } catch (Exception ex) { error("exportar el archivo", ex); }
        }
    }

    /** Informa un error de operación delegando en UiErrores, para que mensaje y registro (log) sean iguales en todo el sistema. */
    private void error(String m, Exception e) {
        com.kiosco.ui.soporte.UiErrores.operacion(this, m, e);
    }
}