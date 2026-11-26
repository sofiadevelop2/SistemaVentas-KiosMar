package com.kiosco.ui;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ReporteService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.BarraResumen;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.CsvUtil;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El reporte de stock: todos los productos con su estado, filtros y exportar a CSV o TXT.
// Ejemplo: tildar "Stock bajo" → "Helado palito frutilla · Helados · stock 4 · mínimo 10 · STOCK BAJO".
// Estado de cada producto (el primero que se cumple): SIN STOCK, VENCIDO, POR VENCER (menos de
// 7 días), STOCK BAJO (en el mínimo o menos) y NORMAL. Las reglas están en Producto.
// Filtros: texto (nombre o código), categoría y cuatro casillas; se combinan con "y" y se
// aplican sobre la lista completa en memoria.
// Exportar: de lo que se ve en la tabla, y queda en Logs.
// Es la pestaña "Stock" de Reportes (permiso REPORTES_VER).
//
// Mapa del archivo:
// - ReporteStockFrame: Arma la pantalla y carga todos los productos.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Buscar, Limpiar y Exportar; Enter y cualquier cambio de filtro vuelven a
//   buscar.
// - cargarDatos: Vuelve a llenar la tabla.
// - cumpleFiltros: ¿El producto se muestra?
// - mostrarEstadisticas: Guarda el texto de las cifras para el TXT.
// - actualizarEstadisticas: Recalcula las tres cifras con lo que se ve en la tabla (no con toda la
//   base): cantidad, valor total y alertas (lo que no está NORMAL).
// - buscarProductos: Aplica los filtros: recarga la tabla y las cifras.
// - limpiarFiltros: Vuelve los filtros a como arrancan y recarga con todos los productos.
// - alExportarCsv: Botón Exportar CSV: si tiene permiso, exporta.
// - alExportarTxt: Botón Exportar TXT: si tiene permiso, exporta.
// - puedeExportar: ¿Tiene REPORTES_EXPORTAR?
// - exportarCSV: Exporta a CSV (para Excel) lo que se ve en la tabla.
// - exportarTXT: Exporta a un TXT para leer: la fecha, los filtros, las cifras y una línea por
//   producto con las columnas alineadas.
// - describirFiltros: Los filtros usados, en una línea, para el TXT.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la pantalla de Stock: arriba los filtros; debajo los botones de
//   exportar y, a la derecha, los números; el resto, la tabla.
// - configurarVentana: Título, tamaño y posición fija dentro de la ventana principal.
// - armarFiltros: Arriba, en tres partes: 1) Búsqueda y categoría ("Todas" = sin filtrar).
// - armarTabla: La tabla de productos con su estado como etiqueta de color y los importes como
//   moneda.
// - rendererDeMoneda: La plata con el formato de siempre ("$1.200,00").
//
// Quién lo usa: ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteStockFrame extends JInternalFrame {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ReporteStockFrame.class);
    
    // Acceso a los productos (lectura de todo el catálogo).
    private final ProductoService productoService;
    // Origen de las categorías para el combo de filtro.
    private final CategoriaService categoriaService;
    // Exige el permiso de exportar, escribe el archivo y lo registra en la auditoría.
    private final ReporteService reporteService;
    // Usuario con la sesión iniciada; figura como autor en la auditoría.
    private final Usuario usuarioActual;

    private JTable table;
    // Datos de la tabla. Es la única fuente de las estadísticas y de las exportaciones.
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    // Filtro de categoría; el primer ítem es "Todas" (id 0), que no filtra.
    private JComboBox<Categoria> cmbCategoria;
    private JCheckBox chkStockBajo;
    private JCheckBox chkSinStock;
    private JCheckBox chkVencidos;
    private JCheckBox chkPorVencer;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnExportarCSV;
    private JButton btnExportarTXT;
    private final BarraResumen barraResumen = new BarraResumen();
    // Las tres cifras del resumen, con el texto que va en la exportación TXT.
    private String[] lineasEstadisticas = {"Total Productos: 0",
        "Valor Total Stock: " + Formato.moneda(BigDecimal.ZERO), "Alertas: 0"};
    
    // Arma la pantalla y carga todos los productos.
    public ReporteStockFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.categoriaService = new CategoriaService();
        this.reporteService = new ReporteService();

        construirPantalla();
        cargarDatos();
        actualizarEstadisticas();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Buscar, Limpiar y Exportar; Enter y cualquier cambio de filtro vuelven a buscar.
    private void conectarEventos() {
        btnBuscar.addActionListener(this::buscarProductos);
        btnLimpiar.addActionListener(this::limpiarFiltros);
        btnExportarCSV.addActionListener(this::alExportarCsv);
        btnExportarTXT.addActionListener(this::alExportarTxt);
        
        txtBuscar.addActionListener(this::buscarProductos);
        
        // Cambiar un filtro vuelve a buscar.
        cmbCategoria.addActionListener(this::buscarProductos);
        chkStockBajo.addActionListener(this::buscarProductos);
        chkSinStock.addActionListener(this::buscarProductos);
        chkVencidos.addActionListener(this::buscarProductos);
        chkPorVencer.addActionListener(this::buscarProductos);
    }
    
    // Vuelve a llenar la tabla.
    // 1) Vacía la tabla.
    // 2) Pide todos los productos y se queda con los que pasan los filtros (cumpleFiltros).
    // 3) Por cada uno, una fila con su estado y el valor total (precio de venta × stock).
    // Ejemplo: 24 × $1.500 = $36.000. Si falla la base, avisa.
    private void cargarDatos() {
        try {
            tableModel.setRowCount(0);
            
            List<Producto> productos = productoService.findAll();
            
            for (Producto producto : productos) {
                if (cumpleFiltros(producto)) {
                    String categoria = producto.getNombreCategoria();
                    String fechaVencimiento = producto.getFechaVencimiento() != null ? 
                        producto.getFechaVencimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "";
                    String estado = producto.getEstado();
                    
                    BigDecimal valorTotal = producto.getValorEnStock();
                    
                    Object[] row = {
                        producto.getId(),
                        producto.getCodigoBarras(),
                        producto.getNombre(),
                        categoria,
                        producto.getStockActual(),
                        producto.getStockMinimo(),
                        producto.getStockMaximo(),
                        producto.getPrecioVenta(),
                        valorTotal,
                        fechaVencimiento,
                        estado
                    };
                    tableModel.addRow(row);
                }
            }
            
        } catch (SQLException ex) {
            UiErrores.carga(this, "los productos del reporte", ex);
        }
    }
    
    // ¿El producto se muestra? Tiene que pasar TODOS los filtros.
    // 1) Texto: en el nombre o el código (sin mayúsculas).
    // 2) Categoría: si no es "Todas", la misma.
    // 3) Casillas: stock bajo, vencido, por vencer, sin stock (0 o menos).
    private boolean cumpleFiltros(Producto producto) {
        // 1) Texto.
        String textoBusqueda = txtBuscar.getText().trim().toLowerCase();
        if (!textoBusqueda.isEmpty()) {
            boolean matchNombre = producto.getNombre().toLowerCase().contains(textoBusqueda);
            boolean matchCodigo = producto.getCodigoBarras().toLowerCase().contains(textoBusqueda);
            if (!matchNombre && !matchCodigo) {
                return false;
            }
        }
        
        // 2) Categoría.
        Categoria categoriaFiltro = (Categoria) cmbCategoria.getSelectedItem();
        if (categoriaFiltro != null && categoriaFiltro.getId() != 0 && 
            (producto.getCategoria() == null || !producto.getCategoria().getId().equals(categoriaFiltro.getId()))) {
            return false;
        }
        
        // 3) Casillas de estado.
        if (chkStockBajo.isSelected() && !producto.isStockBajo()) {
            return false;
        }
        
        if (chkSinStock.isSelected() && producto.getStockActual() > 0) {
            return false;
        }
        
        if (chkVencidos.isSelected() && !producto.isVencido()) {
            return false;
        }
        
        if (chkPorVencer.isSelected() && !producto.isPorVencer()) {
            return false;
        }
        
        return true;
    }
    
    // Guarda el texto de las cifras para el TXT. Ejemplo: "Total Productos: 120", "Valor Total Stock: $1.250.000,00", "Alertas: 8".
    private void mostrarEstadisticas(int totalProductos, BigDecimal valorTotal, int alertas) {
        String valor = Formato.moneda(valorTotal);
        lineasEstadisticas = new String[]{"Total Productos: " + totalProductos,
            "Valor Total Stock: " + valor, "Alertas: " + alertas};
    }

    // Recalcula las tres cifras con lo que se ve en la tabla (no con toda la base): cantidad, valor
    // total y alertas (lo que no está NORMAL). Si algo falla, solo se anota en el registro.
    private void actualizarEstadisticas() {
        try {
            int totalProductos = tableModel.getRowCount();
            BigDecimal valorTotal = BigDecimal.ZERO;
            int alertas = 0;
            
            for (int i = 0; i < totalProductos; i++) {
                BigDecimal valor = (BigDecimal) tableModel.getValueAt(i, 8);
                valorTotal = valorTotal.add(valor);
                
                String estado = (String) tableModel.getValueAt(i, 10);
                if (!"NORMAL".equals(estado)) {
                    alertas++;
                }
            }
            
            mostrarEstadisticas(totalProductos, valorTotal, alertas);
            
        } catch (Exception ex) {
            log.warn("No se pudieron calcular las estadisticas del reporte: {}", ex.getMessage(), ex);
        }
    }
    
    // Aplica los filtros: recarga la tabla y las cifras.
    private void buscarProductos(ActionEvent e) {
        cargarDatos();
        actualizarEstadisticas();
    }
    
    // Vuelve los filtros a como arrancan y recarga con todos los productos.
    private void limpiarFiltros(ActionEvent e) {
        txtBuscar.setText("");
        cmbCategoria.setSelectedIndex(0);
        chkStockBajo.setSelected(false);
        chkSinStock.setSelected(false);
        chkVencidos.setSelected(false);
        chkPorVencer.setSelected(false);
        cargarDatos();
        actualizarEstadisticas();
    }
    
    // Botón Exportar CSV: si tiene permiso, exporta.
    private void alExportarCsv(ActionEvent e) {
        if (puedeExportar()) exportarCSV();
    }
    
    // Botón Exportar TXT: si tiene permiso, exporta.
    private void alExportarTxt(ActionEvent e) {
        if (puedeExportar()) exportarTXT();
    }

    // ¿Tiene REPORTES_EXPORTAR? Se pregunta antes de abrir la ventana para elegir el archivo (así no
    // lo elige en vano). ReporteService lo vuelve a pedir.
    private boolean puedeExportar() {
        try {
            reporteService.exigirExportar(usuarioActual);
            return true;
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
            return false;
        }
    }
    
    // Exporta a CSV (para Excel) lo que se ve en la tabla.
    // 1) Pregunta dónde guardar (nombre sugerido con fecha y hora). Si cancela, nada.
    // 2) Arma el texto con CsvUtil (sin fórmulas peligrosas, con tildes bien).
    // 3) ReporteService lo guarda y deja Logs.
    private void exportarCSV() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - CSV");
        fileChooser.setSelectedFile(new File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                // 2) Con CsvUtil, igual que las demás exportaciones.
                StringBuilder csv = new StringBuilder();
                csv.append(CsvUtil.fila("ID", "Código", "Nombre", "Categoría", "Stock Actual", "Stock Mínimo",
                    "Stock Máximo", "Precio Venta", "Valor Total", "Fecha Vencimiento", "Estado"));
                for (int i = 0; i < tableModel.getRowCount(); i++) {
                    Object[] fila = new Object[tableModel.getColumnCount()];
                    for (int j = 0; j < fila.length; j++) {
                        fila[j] = tableModel.getValueAt(i, j);
                    }
                    csv.append(CsvUtil.fila(fila));
                }
                reporteService.exportar(usuarioActual, AccionAuditoria.EXPORTAR_REPORTE_STOCK_CSV,
                    "Reporte de stock | " + tableModel.getRowCount() + " fila(s)",
                    fileChooser.getSelectedFile().toPath(), csv.toString());

                Avisos.exito(this, "Reporte exportado exitosamente");
                    
            } catch (IOException | RuntimeException ex) {
                UiErrores.operacion(this, "exportar el reporte a CSV", ex);
            }
        }
    }
    
    // Exporta a un TXT para leer: la fecha, los filtros, las cifras y una línea por producto con las
    // columnas alineadas. Queda en Logs. Si cancela la ventana del archivo, nada.
    private void exportarTXT() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - TXT");
        fileChooser.setSelectedFile(new File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                StringBuilder txt = new StringBuilder();
                // Encabezado
                txt.append("REPORTE DE STOCK\n");
                txt.append("Fecha: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))).append("\n");
                txt.append("Filtros aplicados: ").append(describirFiltros()).append("\n");
                txt.append("\n");
                
                // Estadísticas
                txt.append("ESTADISTICAS\n");
                for (String linea : lineasEstadisticas) txt.append(linea).append("\n");
                txt.append("\n");
                
                // Encabezados de tabla
                txt.append(String.format("%-5s %-15s %-30s %-20s %-10s %-10s %-10s %-12s %-15s %-12s %-10s\n",
                    "ID", "Código", "Nombre", "Categoría", "Stock", "Mínimo", "Máximo", "Precio", "Valor Total", "Vencimiento", "Estado"));
                txt.append("-".repeat(150)).append("\n");
                
                // Datos
                for (int i = 0; i < tableModel.getRowCount(); i++) {
                    String row = String.format("%-5d %-15s %-30s %-20s %-10d %-10d %-10d $%-11.2f $%-14.2f %-12s %-10s",
                        (Integer) tableModel.getValueAt(i, 0),
                        (String) tableModel.getValueAt(i, 1),
                        (String) tableModel.getValueAt(i, 2),
                        (String) tableModel.getValueAt(i, 3),
                        (Integer) tableModel.getValueAt(i, 4),
                        (Integer) tableModel.getValueAt(i, 5),
                        (Integer) tableModel.getValueAt(i, 6),
                        (BigDecimal) tableModel.getValueAt(i, 7),
                        (BigDecimal) tableModel.getValueAt(i, 8),
                        (String) tableModel.getValueAt(i, 9),
                        (String) tableModel.getValueAt(i, 10)
                    );
                    txt.append(row).append("\n");
                }

                // ReporteService lo guarda y deja Logs.
                reporteService.exportar(usuarioActual, AccionAuditoria.EXPORTAR_REPORTE_STOCK_TXT,
                    "Reporte de stock | " + tableModel.getRowCount() + " fila(s)",
                    fileChooser.getSelectedFile().toPath(), txt.toString());
                
                Avisos.exito(this, "Reporte exportado exitosamente");
                    
            } catch (IOException | RuntimeException ex) {
                UiErrores.operacion(this, "exportar el reporte a TXT", ex);
            }
        }
    }
    
    // Los filtros usados, en una línea, para el TXT. Ejemplo: "Categoría: Helados, Stock bajo". Sin filtros → "Ninguno".
    private String describirFiltros() {
        StringBuilder filtros = new StringBuilder();
        
        if (!txtBuscar.getText().trim().isEmpty()) {
            filtros.append("Búsqueda: ").append(txtBuscar.getText()).append("; ");
        }
        
        if (cmbCategoria.getSelectedItem() != null) {
            filtros.append("Categoría: ").append(((Categoria) cmbCategoria.getSelectedItem()).getNombre()).append("; ");
        }
        
        if (chkStockBajo.isSelected()) filtros.append("Stock Bajo; ");
        if (chkSinStock.isSelected()) filtros.append("Sin Stock; ");
        if (chkVencidos.isSelected()) filtros.append("Vencidos; ");
        if (chkPorVencer.isSelected()) filtros.append("Por Vencer; ");
        
        return filtros.length() > 0 ? filtros.toString() : "Ninguno";
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Arma la pantalla de Stock: arriba los filtros; debajo los botones de exportar y, a la derecha,
    // los números; el resto, la tabla.
    // Ejemplo: "Total Productos: 43 · Valor Total Stock: $1.250.000,00 · Alertas: 2".
    // Cualquier cambio en un filtro (o Enter en la búsqueda) vuelve a cargar la tabla.
    private void construirPantalla() {
        configurarVentana();

        JPanel panelPrincipal = new JPanel(new BorderLayout());
        // Los números, arriba a la derecha (arrancan en cero).
        mostrarEstadisticas(0, BigDecimal.ZERO, 0);
        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(armarFiltros(), BorderLayout.NORTH);
        arriba.add(barraResumen, BorderLayout.CENTER);
        panelPrincipal.add(arriba, BorderLayout.NORTH);
        panelPrincipal.add(armarTabla(), BorderLayout.CENTER);
        add(panelPrincipal);

        conectarEventos();
    }

    // Título, tamaño y posición fija dentro de la ventana principal.
    private void configurarVentana() {
        setTitle("Reporte de Stock");
        setSize(1200, 800);
        setClosable(false);
        setMaximizable(false);
        setIconifiable(false);
        setResizable(false);
        setLocation(0, 0);
    }

    // Arriba, en tres partes:
    // 1) Búsqueda y categoría ("Todas" = sin filtrar).
    // 2) Filtros de estado (por ejemplo, solo stock bajo).
    // 3) Botones: buscar y exportar.
    private JPanel armarFiltros() {
        JPanel panelFiltros = new JPanel(new BorderLayout());
        // 1) Búsqueda y categoría.
        JPanel panelBusqueda = FilaDeControles.panel();
        panelBusqueda.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(20);
        panelBusqueda.add(txtBuscar);
        
        panelBusqueda.add(new JLabel("Categoría:"));
        cmbCategoria = new JComboBox<>();
        
        // "Todas": una categoría de mentira (no está en la base) con id 0, que no filtra.
        Categoria todasCategorias = new Categoria();
        todasCategorias.setId(0);
        todasCategorias.setNombre("Todas");
        cmbCategoria.addItem(todasCategorias);
        
        try {
            List<Categoria> categorias = categoriaService.findAll();
            for (Categoria cat : categorias) {
                cmbCategoria.addItem(cat);
            }
        } catch (SQLException ex) {
            log.warn("No se pudieron cargar las categorias del filtro: {}", ex.getMessage(), ex);
        }
        panelBusqueda.add(cmbCategoria);
        
        // 2) Filtros de estado.
        JPanel panelEstado = FilaDeControles.panel();
        chkStockBajo = new JCheckBox("Stock Bajo");
        chkSinStock = new JCheckBox("Sin Stock");
        chkVencidos = new JCheckBox("Vencidos");
        chkPorVencer = new JCheckBox("Por Vencer (7 días)");
        
        panelEstado.add(chkStockBajo);
        panelEstado.add(chkSinStock);
        panelEstado.add(chkVencidos);
        panelEstado.add(chkPorVencer);
        
        // 3) Botones.
        JPanel panelBotones = FilaDeControles.panel();
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnExportarCSV = new JButton("Exportar CSV");
        btnExportarTXT = new JButton("Exportar TXT");
        
        panelBotones.add(btnBuscar);
        panelBotones.add(btnLimpiar);
        barraResumen.agregarAccion(btnExportarCSV);
        barraResumen.agregarAccion(btnExportarTXT);
        
        JPanel filtrosSuperior = new JPanel(new BorderLayout());
        filtrosSuperior.add(panelBusqueda, BorderLayout.NORTH);
        filtrosSuperior.add(panelEstado, BorderLayout.CENTER);
        
        panelFiltros.add(filtrosSuperior, BorderLayout.NORTH);
        panelFiltros.add(panelBotones, BorderLayout.CENTER);
        return panelFiltros;
    }

    // La tabla de productos con su estado como etiqueta de color y los importes como moneda.
    private JPanel armarTabla() {
        JPanel panelTabla = new JPanel(new BorderLayout());
        
        tableModel = new ModeloDeStock();
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.setAutoCreateRowSorter(true);
        
        // Columnas. Su orden (0 a 10) lo usan los números de arriba, las exportaciones y
        // getColumnClass: si se cambia, hay que cambiar todo junto.
        tableModel.addColumn("ID");
        tableModel.addColumn("Código");
        tableModel.addColumn("Nombre");
        tableModel.addColumn("Categoría");
        tableModel.addColumn("Stock Actual");
        tableModel.addColumn("Stock Mínimo");
        tableModel.addColumn("Stock Máximo");
        tableModel.addColumn("Precio Venta");
        tableModel.addColumn("Valor Total");
        tableModel.addColumn("Fecha Vencimiento");
        tableModel.addColumn("Estado");
        
        // Estado en color.
        table.getColumnModel().getColumn(10).setCellRenderer(Theme.badgeRenderer());

        DefaultTableCellRenderer moneda = rendererDeMoneda();
        table.getColumnModel().getColumn(7).setCellRenderer(moneda);
        table.getColumnModel().getColumn(8).setCellRenderer(moneda);
        
        // La tabla con su barra (y un aviso si queda vacía).
        JComponent scrollPane = Theme.tablaConEstadoVacio(table,
            "No hay productos para mostrar",
            "Probá cambiar o limpiar los filtros");
        scrollPane.setPreferredSize(new Dimension(1150, 500));
        
        panelTabla.add(scrollPane, BorderLayout.CENTER);
        return panelTabla;
    }

    // La plata con el formato de siempre ("$1.200,00"). Es solo cómo se ve: las exportaciones leen el
    // número sin formato.
    private static DefaultTableCellRenderer rendererDeMoneda() {
        return new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setHorizontalAlignment(RIGHT);
                setText(value instanceof BigDecimal
                    ? Formato.moneda((BigDecimal) value) : "");
            }
        };
    }

    // Modelo de la tabla de stock: solo lectura (ninguna celda se edita) y con el tipo real de cada columna.
    private static final class ModeloDeStock extends DefaultTableModel {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
        
        // El tipo real de cada columna, para ordenar bien (tiene que coincidir con lo que se
        // guarda: si no, ordenar da error).
        // Vencimiento (columna 9) es texto y ordena por letras: pasarla a fecha obligaría a
        // cambiar las dos exportaciones.
        @Override
        public Class<?> getColumnClass(int columnIndex) {
            switch (columnIndex) {
                case 0:                      // ID
                case 4: case 5: case 6:      // Stock actual / mínimo / máximo
                    return Integer.class;
                case 7: case 8:              // Precio Venta / Valor Total
                    return BigDecimal.class;
                default:
                    return String.class;
            }
        }
    }
}
