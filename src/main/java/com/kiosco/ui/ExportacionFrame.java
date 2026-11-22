package com.kiosco.ui;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ReporteService;
import com.kiosco.service.VentaService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.CsvUtil;
import com.kiosco.util.Fechas;
import com.kiosco.util.Formato;

import java.awt.*;
import java.awt.event.ActionListener;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Pantalla de exportación / backup de datos. Sirve para sacar información del sistema
 * a un archivo CSV (texto con valores separados por comas) que se abre en Excel.
 * - Tiene tres pestañas: Productos (todos), Ventas (por rango de fechas) y
 *   Fiados / Cuentas (cuentas corrientes con deuda; "fiado" es vender y cobrar después).
 * - Cada pestaña tiene su botón de carga: la tabla se llena recién al apretarlo.
 * - El botón "Exportar Tabla Actual" guarda lo que se ve en la pestaña activa.
 *   Exporta lo que hay en pantalla, no vuelve a consultar la base.
 * Colabora con ProductoService, VentaService y
 * CuentaCorrienteService para leer los datos, y con CsvUtil para armar
 * el archivo. Las ventas se piden con el usuario logueado porque el service exige el
 * permiso de historial de ventas. No es una ventana del menú: se embebe como pestaña
 * "Exportación" dentro de ReportesFrame, que se abre con el permiso de reportes.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ExportacionFrame: Crea la pantalla y sus services.
 * LÓGICA (lo que hace la pantalla):
 * - moneda: Muestra un BigDecimal como plata ("$1.400,00"), a la derecha.
 * - conectarEventos: Conecta los botones de carga de Ventas y Fiados y el de exportar.
 * - cargarProductos: Carga todos los productos (activos e inactivos) en la tabla de la primera
 *   pestaña.
 * - cargarVentas: Carga las ventas del rango de fechas ingresado (formato dd/MM/yyyy).
 * - cargarFiados: Carga las cuentas corrientes con deuda pendiente.
 * - exportarTablaActual: Exporta a CSV la tabla de la pestaña activa, con lo que se ve en
 *   pantalla.
 * - error: Informa un error de operación delegando en UiErrores, para que mensaje y registro (log)
 *   sean iguales en todo el sistema.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea las tablas, los campos de fecha y los botones de cada pestaña (sin
 *   ubicarlos todavía).
 * - crearModelo: Crea un modelo de tabla de solo lectura con las columnas indicadas.
 * - ubicarComponentes: Ubica el botón Exportar arriba y las tres pestañas en el centro.
 * - armarPanel: Arma una pestaña genérica: barra con el botón de carga arriba y la tabla debajo.
 * - armarPanelVentas: Arma la pestaña de ventas, con los campos de fecha Desde/Hasta y el botón de
 *   carga.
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
    /** Exige el permiso de exportar, escribe el archivo y lo registra en la auditoría. */
    private final ReporteService reporteService = new ReporteService();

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
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        
        setSize(1100, 700);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Muestra un BigDecimal como plata ("$1.400,00"), a la derecha. */
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : (valor == null ? "" : valor.toString()));
            }
        };
    }

    /**
     * Conecta los botones de carga de Ventas y Fiados y el de exportar. La pestaña
     * Productos conecta su botón en armarPanel, al armarse.
     */
    private void conectarEventos() {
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
            for (Producto producto : lista) {
                modelProductos.addRow(new Object[]{
                    producto.getId(), producto.getCodigoBarras(), producto.getNombre(),
                    producto.getNombreCategoria(), producto.getNombreProveedor(),
                    producto.getPrecioVenta(), producto.getStockActual(), producto.isActivo() ? "SÍ" : "NO"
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
            // Fechas.leerFecha: no corrige días que no existen (31/02) y acepta "1/3/2027" (R2-13).
            LocalDate desde = Fechas.leerFecha(txtVentasDesde.getText());
            LocalDate h = Fechas.leerFecha(txtVentasHasta.getText());
            List<Venta> lista = ventaService.findByFecha(desde, h, usuarioActual);
            modelVentas.setRowCount(0);
            for (Venta venta : lista) {
                modelVentas.addRow(new Object[]{
                    venta.getId(), venta.getNumeroVenta(), venta.getFechaVenta(), venta.getClienteNombre(),
                    venta.getTotalVenta(), venta.getEstadoVenta(), venta.getTipoVenta(),
                    venta.getUsuario().getUsername()
                });
            }
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());   // fecha inválida o rango al revés
        } catch (SQLException ex) { error("cargar las ventas", ex); }
        catch (SinPermisoException ex) { UiErrores.sinPermiso(this, ex); }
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
            for (CuentaCorriente cuenta : lista) {
                Cliente cli = cuenta.getCliente();
                modelFiados.addRow(new Object[]{
                    cuenta.getId(),
                    cli != null ? cli.getNombreCompleto() : "S/N",
                    cli != null ? cli.getTelefono() : "",
                    cuenta.getLimiteCredito(),
                    cuenta.getSaldoDeuda(),
                    cuenta.getFechaVencimiento() != null ? cuenta.getFechaVencimiento().format(DF) : "S/V",
                    cuenta.isActiva() ? "ACTIVA" : "INACTIVA"
                });
            }
        } catch (SQLException ex) { error("cargar los fiados", ex); }
    }

    /**
     * Exporta a CSV la tabla de la pestaña activa, con lo que se ve en pantalla.
     * Pasos: 1) elegir la tabla según la pestaña, 2) avisar si está vacía (primero hay
     * que cargarla), 3) pedir el destino, agregando .csv si falta, 4) armar el
     * texto con una fila de títulos y una línea por registro, 5) escribir el archivo.
     * El escapado de cada celda (comillas, comas y protección contra fórmulas de Excel)
     * lo resuelve CsvUtil, para que todas las exportaciones del sistema sean iguales.
     */
    private void exportarTablaActual() {
        // Exportar saca datos del sistema: exige REPORTES_EXPORTAR. Se pregunta antes del
        // selector de archivo; ReporteService.exportar lo vuelve a exigir.
        try {
            reporteService.exigirExportar(usuarioActual);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
            return;
        }
        // 1) La pestaña activa define qué tabla se exporta.
        JTable table = (tabs.getSelectedIndex() == 0) ? tblProductos : 
                       (tabs.getSelectedIndex() == 1) ? tblVentas : tblFiados;
        
        if (table.getRowCount() == 0) {
            Avisos.advertencia(this, "No hay datos para exportar en la tabla seleccionada.");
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
                    sb.append(CsvUtil.celda(table.getColumnName(i))).append(i == table.getColumnCount()-1 ? "" : String.valueOf(CsvUtil.SEPARADOR));
                }
                sb.append("\n");
                for (int fila = 0; fila < table.getRowCount(); fila++) {
                    for (int columna = 0; columna < table.getColumnCount(); columna++) {
                        Object val = table.getValueAt(fila, columna);
                        sb.append(CsvUtil.celda(val)).append(columna == table.getColumnCount()-1 ? "" : String.valueOf(CsvUtil.SEPARADOR));
                    }
                    sb.append("\n");
                }
                // 5) ReporteService lo escribe (UTF-8 con BOM, para que Excel respete las
                //    tildes) y deja constancia en la auditoría.
                reporteService.exportar(usuarioActual, AccionAuditoria.EXPORTAR_REPORTE_CSV,
                    "Exportación - " + tabs.getTitleAt(tabs.getSelectedIndex()) + " | " + table.getRowCount() + " fila(s)",
                    path, sb.toString());
                Avisos.info(this, "Exportación exitosa en: " + path);
            } catch (Exception ex) { error("exportar el archivo", ex); }
        }
    }

    /** Informa un error de operación delegando en UiErrores, para que mensaje y registro (log) sean iguales en todo el sistema. */
    private void error(String mensaje, Exception e) {
        UiErrores.operacion(this, mensaje, e);
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Crea las tablas, los campos de fecha y los botones de cada pestaña (sin ubicarlos todavía). */
    private void construirPantalla() {
        tabs = new JTabbedPane();
        btnExportar = new JButton("Exportar Tabla Actual (CSV)");

        // Configuración Tabla Productos
        modelProductos = crearModelo(new Object[]{"ID", "Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Activo"});
        tblProductos = new JTable(modelProductos);

        // Configuración Tabla Ventas
        txtVentasDesde = new JTextField(LocalDate.now().format(DF), 10);
        txtVentasHasta = new JTextField(LocalDate.now().format(DF), 10);
        btnVentasCargar = new JButton("Cargar Ventas");
        modelVentas = crearModelo(new Object[]{"ID", "Nro", "Fecha", "Cliente", "Total", "Estado", "Tipo", "Usuario"});
        tblVentas = new JTable(modelVentas);

        // Configuración Tabla Fiados (Cuentas Corrientes)
        btnFiadosCargar = new JButton("Cargar Cuentas con Deuda");
        modelFiados = crearModelo(new Object[]{"ID", "Cliente", "Teléfono", "Límite", "Deuda", "Vencimiento", "Estado"});
        tblFiados = new JTable(modelFiados);

        // La plata se ve como "$1.400,00"; el modelo guarda el número, así el CSV no cambia.
        tblProductos.getColumn("Precio").setCellRenderer(moneda());
        tblVentas.getColumn("Total").setCellRenderer(moneda());
        tblFiados.getColumn("Límite").setCellRenderer(moneda());
        tblFiados.getColumn("Deuda").setCellRenderer(moneda());
    }

    /** Crea un modelo de tabla de solo lectura con las columnas indicadas. */
    private DefaultTableModel crearModelo(Object[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    /** Ubica el botón Exportar arriba y las tres pestañas en el centro. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        top.add(btnExportar);

        tabs.addTab("Productos", armarPanel(new JButton("Cargar Todos"), tblProductos, e -> cargarProductos()));
        tabs.addTab("Ventas", armarPanelVentas());
        tabs.addTab("Fiados / Cuentas", armarPanel(btnFiadosCargar, tblFiados, null));

        add(top, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    /** Arma una pestaña genérica: barra con el botón de carga arriba y la tabla debajo. */
    private JPanel armarPanel(JButton btn, JTable table, ActionListener loader) {
        JPanel panel = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        if (loader != null) btn.addActionListener(loader);
        bar.add(btn);
        panel.add(bar, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

    /** Arma la pestaña de ventas, con los campos de fecha Desde/Hasta y el botón de carga. */
    private JPanel armarPanelVentas() {
        JPanel panel = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(new JLabel("Desde:")); bar.add(txtVentasDesde);
        bar.add(new JLabel("Hasta:")); bar.add(txtVentasHasta);
        bar.add(btnVentasCargar);
        panel.add(bar, BorderLayout.NORTH);
        panel.add(new JScrollPane(tblVentas), BorderLayout.CENTER);
        return panel;
    }
}