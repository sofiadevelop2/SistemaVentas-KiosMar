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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// EXPORTA datos a un archivo CSV para abrir en Excel.
//
// Ejemplo: pestaña Ventas, del 1/11 al 23/11 → "Cargar" → "Exportar Tabla Actual" → ventas.csv.
// Tres pestañas: Productos (todos), Ventas (entre dos fechas) y Fiados / Cuentas (las cuentas con
// deuda). Cada una se llena recién al apretar su botón. Se exporta lo que se ve en la pestaña.
// Es la pestaña "Exportación" de Reportes. Exportar pide REPORTES_EXPORTAR y queda en Logs.
//
// Mapa del archivo:
// - ExportacionFrame: Arma la pantalla (partes, lugar y botones).
// LÓGICA (lo que hace la pantalla):
// - moneda: Muestra un número como plata, a la derecha.
// - conectarEventos: Conecta los botones de cargar Ventas y Fiados, y el de exportar (el de
//   Productos se conecta al armar su pestaña).
// - cargarProductos: Carga todos los productos (activos e inactivos).
// - cargarVentas: Carga las ventas entre las dos fechas (dd/MM/yyyy).
// - cargarFiados: Carga las cuentas que deben algo.
// - exportarTablaActual: Botón "Exportar Tabla Actual": guarda en CSV lo que se ve en la pestaña
//   elegida.
// - error: Muestra un error con UiErrores (así el aviso y el registro son iguales en todo el
//   sistema).
// DISEÑO (cómo se ve):
// - construirPantalla: Crea las tablas, las fechas y los botones de cada pestaña (se acomodan
//   después).
// - crearModelo: Crea un modelo de tabla de solo lectura con las columnas indicadas.
// - ubicarComponentes: Arriba "Exportar Tabla Actual (CSV)" y en el centro las tres pestañas:
//   "Productos", "Ventas" y "Fiados / Cuentas".
// - armarPanel: Una pestaña: arriba el botón que carga (por ejemplo "Cargar Todos") y debajo la
//   tabla.
// - armarPanelVentas: La pestaña Ventas: Desde [23/11/2026] Hasta [23/11/2026] [Cargar Ventas].
//
// Quién lo usa: ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - JTabbedPane: pestañas.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - @Override: "esta versión reemplaza a la de la clase madre".
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ExportacionFrame extends JInternalFrame {

    // Formato de fecha dd/MM/yyyy para los filtros y la tabla de fiados.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Origen de los datos de la pestaña Productos.
    private final ProductoService productoService;
    // Origen de los datos de la pestaña Ventas (valida el permiso de historial).
    private final VentaService ventaService;
    // Origen de los datos de la pestaña Fiados.
    private final CuentaCorrienteService cuentaCorrienteService;
    // Usuario logueado; la consulta de ventas valida sus permisos.
    private final Usuario usuarioActual;
    // Exige el permiso de exportar, escribe el archivo y lo registra en la auditoría.
    private final ReporteService reporteService = new ReporteService();

    // Pestañas: Productos (0), Ventas (1) y Fiados / Cuentas (2); la pestaña activa define qué tabla se exporta.
    private JTabbedPane tabs;
    // Una tabla por pestaña; lo que muestran es lo que se exporta.
    private JTable tblProductos, tblVentas, tblFiados;
    // Datos de cada tabla (de solo lectura).
    private DefaultTableModel modelProductos, modelVentas, modelFiados;
    // Rango de fechas (dd/MM/yyyy) de la pestaña Ventas; por defecto, hoy.
    private JTextField txtVentasDesde, txtVentasHasta;
    private JButton btnVentasCargar, btnFiadosCargar, btnExportar;

    // Arma la pantalla (partes, lugar y botones).
    public ExportacionFrame(Usuario usuarioActual) {
        super("Exportación / Backup de Datos", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.ventaService = new VentaService();
        this.cuentaCorrienteService = new CuentaCorrienteService();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        
        setSize(1100, 700);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Muestra un número como plata, a la derecha. Ejemplo: 1400 → "$1.400,00".
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : (valor == null ? "" : valor.toString()));
            }
        };
    }

    // Conecta los botones de cargar Ventas y Fiados, y el de exportar (el de Productos se conecta al armar su pestaña).
    private void conectarEventos() {
        btnVentasCargar.addActionListener(e -> cargarVentas());
        btnFiadosCargar.addActionListener(e -> cargarFiados());
        btnExportar.addActionListener(e -> exportarTablaActual());
    }

    // Carga todos los productos (activos e inactivos). Categoría y proveedor por nombre; Activo como SÍ / NO.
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

    // Carga las ventas entre las dos fechas (dd/MM/yyyy). Si una fecha está mal escrita, avisa y no
    // busca. Sin permiso de historial, el service no deja y se avisa.
    private void cargarVentas() {
        try {
            // Fechas.leerFecha rechaza un día que no existe (31/02) y acepta "1/3/2027".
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

    // Carga las cuentas que deben algo. Sin cliente → "S/N"; sin vencimiento → "S/V".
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

    // Botón "Exportar Tabla Actual": guarda en CSV lo que se ve en la pestaña elegida.
    // 1) La tabla de la pestaña activa.
    // 2) Si está vacía, avisa (primero hay que cargarla).
    // 3) Pregunta dónde guardar (agrega .csv si falta).
    // 4) Arma el texto: los títulos y una línea por fila, tal como se ven.
    // 5) ReporteService lo guarda (con tildes bien para Excel) y deja Logs.
    // Antes de todo pregunta el permiso REPORTES_EXPORTAR (así no elige el archivo en vano).
    private void exportarTablaActual() {
        // Permiso REPORTES_EXPORTAR (antes de elegir el archivo; el service lo vuelve a pedir).
        try {
            reporteService.exigirExportar(usuarioActual);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
            return;
        }
        // 1) La tabla de la pestaña activa.
        JTable table = (tabs.getSelectedIndex() == 0) ? tblProductos : 
                       (tabs.getSelectedIndex() == 1) ? tblVentas : tblFiados;
        
        if (table.getRowCount() == 0) {
            Avisos.advertencia(this, "No hay datos para exportar en la tabla seleccionada.");
            return;
        }

        // 3) Dónde guardar.
        JFileChooser chooser = new JFileChooser();
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path path = chooser.getSelectedFile().toPath();
            if (!path.toString().toLowerCase().endsWith(".csv")) path = Path.of(path + ".csv");
            
            try {
                // 4) Títulos y una línea por fila, tal como se ven.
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
                // 5) Guardar (con las tildes bien para Excel) y Logs.
                reporteService.exportar(usuarioActual, AccionAuditoria.EXPORTAR_REPORTE_CSV,
                    "Exportación - " + tabs.getTitleAt(tabs.getSelectedIndex()) + " | " + table.getRowCount() + " fila(s)",
                    path, sb.toString());
                Avisos.info(this, "Exportación exitosa en: " + path);
            } catch (Exception ex) { error("exportar el archivo", ex); }
        }
    }

    // Muestra un error con UiErrores (así el aviso y el registro son iguales en todo el sistema).
    private void error(String mensaje, Exception e) {
        UiErrores.operacion(this, mensaje, e);
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Crea las tablas, las fechas y los botones de cada pestaña (se acomodan después).
    // 1) Productos: Código, Nombre, Categoría, Proveedor, Precio, Stock y Activo.
    // 2) Ventas: fechas Desde y Hasta (arrancan en hoy).
    // 3) Fiados: "Cargar Cuentas con Deuda".
    // La plata se ve "$1.400,00", pero se guarda el número: así el CSV sale igual.
    private void construirPantalla() {
        tabs = new JTabbedPane();
        btnExportar = new JButton("Exportar Tabla Actual (CSV)");

        // 1) Productos.
        modelProductos = crearModelo(new Object[]{"ID", "Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Activo"});
        tblProductos = new JTable(modelProductos);

        // 2) Ventas.
        txtVentasDesde = new JTextField(LocalDate.now().format(DF), 10);
        txtVentasHasta = new JTextField(LocalDate.now().format(DF), 10);
        btnVentasCargar = new JButton("Cargar Ventas");
        modelVentas = crearModelo(new Object[]{"ID", "Nro", "Fecha", "Cliente", "Total", "Estado", "Tipo", "Usuario"});
        tblVentas = new JTable(modelVentas);

        // 3) Fiados.
        btnFiadosCargar = new JButton("Cargar Cuentas con Deuda");
        modelFiados = crearModelo(new Object[]{"ID", "Cliente", "Teléfono", "Límite", "Deuda", "Vencimiento", "Estado"});
        tblFiados = new JTable(modelFiados);

        // La plata se ve como "$1.400,00"; el modelo guarda el número, así el CSV no cambia.
        tblProductos.getColumn("Precio").setCellRenderer(moneda());
        tblVentas.getColumn("Total").setCellRenderer(moneda());
        tblFiados.getColumn("Límite").setCellRenderer(moneda());
        tblFiados.getColumn("Deuda").setCellRenderer(moneda());
    }

    // Crea un modelo de tabla de solo lectura con las columnas indicadas.
    private DefaultTableModel crearModelo(Object[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    // Arriba "Exportar Tabla Actual (CSV)" y en el centro las tres pestañas: "Productos", "Ventas" y
    // "Fiados / Cuentas".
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

    // Una pestaña: arriba el botón que carga (por ejemplo "Cargar Todos") y debajo la tabla.
    private JPanel armarPanel(JButton btn, JTable table, ActionListener loader) {
        JPanel panel = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        if (loader != null) btn.addActionListener(loader);
        bar.add(btn);
        panel.add(bar, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

    // La pestaña Ventas: Desde [23/11/2026] Hasta [23/11/2026] [Cargar Ventas].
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