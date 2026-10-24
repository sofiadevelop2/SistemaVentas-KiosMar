package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.util.CsvUtil;

/**
 * Reporte de stock: tabla filtrable por texto, categoría y estado de stock
 * (agotado, bajo, normal, etc.), con estadísticas al pie y exportación a CSV y TXT.
 *
 * <ul>
 *   <li>Qué muestra: una fila por producto con código, categoría, stock actual, mínimo y
 *       máximo, precio de venta, valor total (precio de venta x stock actual), fecha de
 *       vencimiento y un estado calculado.</li>
 *   <li>Estado de cada producto, en este orden de prioridad: SIN STOCK (stock cero),
 *       VENCIDO, POR VENCER (vence en menos de 7 días), STOCK BAJO (el producto controla
 *       stock y su stock actual es menor o igual al mínimo) y NORMAL. Las reglas de vencido, por vencer y stock bajo
 *       viven en {@code Producto}; esta pantalla solo las consulta.</li>
 *   <li>Filtros: texto (nombre o código de barras), categoría y cuatro casillas de estado.
 *       Todos se combinan con "y": un producto debe cumplir todos los filtros activos.
 *       Se aplican en memoria sobre la lista completa que devuelve
 *       {@code ProductoService.findAll()}, y se recalculan al tocar cualquier control.</li>
 *   <li>Estadísticas al pie: cantidad de productos que se ven, valor total del stock
 *       visible y cantidad de "alertas" (todo lo que no está en estado NORMAL).</li>
 *   <li>Exportación: CSV (con {@code CsvUtil}, para abrir en planillas) y TXT (texto con
 *       columnas alineadas). Ambas salen de lo que muestra la tabla en ese momento y dejan
 *       un registro en la auditoría (quién exportó y qué).</li>
 *   <li>No tiene su propio permiso: {@code ReportesFrame} la incluye como pestaña
 *       "Stock", y a esa pantalla se entra con el permiso {@code REPORTES_VER}.</li>
 * </ul>
 *
 * CSV (valores separados por comas o punto y coma) es el formato de texto que abren las
 * planillas de cálculo. Esta pantalla solo habla con los services; no accede a la base
 * directamente.
 */
public class ReporteStockFrame extends JInternalFrame {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ReporteStockFrame.class);
    
    /** Acceso a los productos (lectura de todo el catálogo). */
    private final ProductoService productoService;
    /** Origen de las categorías para el combo de filtro. */
    private final CategoriaService categoriaService;
    /** Registra en la auditoría cada exportación. */
    private final AuditoriaService auditoriaService;
    /** Usuario con la sesión iniciada; figura como autor en la auditoría. */
    private final Usuario usuarioActual;

    private JTable table;
    /** Datos de la tabla. Es la única fuente de las estadísticas y de las exportaciones. */
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    /** Filtro de categoría; el primer ítem es "Todas" (id 0), que no filtra. */
    private JComboBox<Categoria> cmbCategoria;
    private JCheckBox chkStockBajo;
    private JCheckBox chkSinStock;
    private JCheckBox chkVencidos;
    private JCheckBox chkPorVencer;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnExportarCSV;
    private JButton btnExportarTXT;
    private JLabel lblTotalProductos;
    private JLabel lblValorTotal;
    private JLabel lblAlertas;
    
    /**
     * Arma la pantalla, carga la tabla con todos los productos y calcula las estadísticas.
     *
     * @param usuarioActual quien usa la pantalla; se registra como autor de las exportaciones
     */
    public ReporteStockFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.categoriaService = new CategoriaService();
        this.auditoriaService = new AuditoriaService();

        initComponents();
        cargarDatos();
        actualizarEstadisticas();
    }
    
    /**
     * Construye todos los componentes: filtros arriba, tabla en el centro y estadísticas
     * abajo; después conecta los eventos. Cualquier cambio en un filtro vuelve a cargar la
     * tabla, y Enter en el cuadro de búsqueda hace lo mismo.
     */
    private void initComponents() {
        setTitle("Reporte de Stock");
        setSize(1200, 800);
        setClosable(false);
        setMaximizable(false);
        setIconifiable(false);
        setResizable(false);
        setLocation(0, 0);
        
        JPanel panelPrincipal = new JPanel(new BorderLayout());
        
        // Panel superior de filtros
        JPanel panelFiltros = new JPanel(new BorderLayout());
        panelFiltros.setBorder(BorderFactory.createTitledBorder("Filtros de Búsqueda"));
        
        // Panel de filtros de búsqueda
        JPanel panelBusqueda = new JPanel(new FlowLayout());
        panelBusqueda.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(20);
        panelBusqueda.add(txtBuscar);
        
        panelBusqueda.add(new JLabel("Categoría:"));
        cmbCategoria = new JComboBox<>();
        
        // Agregar opción "Todas" para categorías. Es una categoría ficticia (no está en la
        // base) con id 0: cumpleFiltros() la reconoce por ese id y no filtra por categoría.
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
        
        // Panel de filtros de estado
        JPanel panelEstado = new JPanel(new FlowLayout());
        chkStockBajo = new JCheckBox("Stock Bajo");
        chkSinStock = new JCheckBox("Sin Stock");
        chkVencidos = new JCheckBox("Vencidos");
        chkPorVencer = new JCheckBox("Por Vencer (7 días)");
        
        panelEstado.add(chkStockBajo);
        panelEstado.add(chkSinStock);
        panelEstado.add(chkVencidos);
        panelEstado.add(chkPorVencer);
        
        // Panel de botones
        JPanel panelBotones = new JPanel(new FlowLayout());
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnExportarCSV = new JButton("Exportar CSV");
        btnExportarTXT = new JButton("Exportar TXT");
        
        panelBotones.add(btnBuscar);
        panelBotones.add(btnLimpiar);
        panelBotones.add(new JSeparator(SwingConstants.VERTICAL));
        panelBotones.add(btnExportarCSV);
        panelBotones.add(btnExportarTXT);
        
        JPanel filtrosSuperior = new JPanel(new BorderLayout());
        filtrosSuperior.add(panelBusqueda, BorderLayout.NORTH);
        filtrosSuperior.add(panelEstado, BorderLayout.CENTER);
        
        panelFiltros.add(filtrosSuperior, BorderLayout.NORTH);
        panelFiltros.add(panelBotones, BorderLayout.SOUTH);
        
        // Panel central con tabla
        JPanel panelTabla = new JPanel(new BorderLayout());
        
        // Tabla: solo lectura (ninguna celda se edita).
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
            
            /**
             * Declara el tipo real de cada columna del modelo.
             *
             * El tipo declarado debe coincidir con el valor guardado: el ordenador de
             * filas (RowSorter) lo usa para comparar, y con un tipo equivocado (por
             * ejemplo String para un Integer) lanzaría ClassCastException al ordenar.
             *
             * La columna 9 (Vencimiento) guarda un String, por lo que ordena
             * alfabéticamente; tiparla como fecha obligaría a adaptar las dos
             * exportaciones, que leen del modelo y castean.
             */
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
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.setAutoCreateRowSorter(true);
        
        // Columnas (los índices 0 a 10 se usan al leer el modelo en las estadísticas y en las
        // exportaciones, y en getColumnClass: si se reordenan hay que ajustar todo junto).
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
        
        // Render personalizado para estado: etiqueta de color según el texto del estado
        table.getColumnModel().getColumn(10).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer());

        // Las columnas de dinero se muestran con Formato.moneda, el mismo formato
        // del resto del sistema. Es sólo presentación: las exportaciones leen del
        // modelo, que guarda el BigDecimal sin formatear.
        javax.swing.table.DefaultTableCellRenderer moneda =
            new javax.swing.table.DefaultTableCellRenderer() {
                @Override
                protected void setValue(Object value) {
                    setHorizontalAlignment(RIGHT);
                    setText(value instanceof BigDecimal
                        ? com.kiosco.util.Formato.moneda((BigDecimal) value) : "");
                }
            };
        table.getColumnModel().getColumn(7).setCellRenderer(moneda);
        table.getColumnModel().getColumn(8).setCellRenderer(moneda);
        
        // Scroll para la tabla
        javax.swing.JComponent scrollPane = com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(table,
            "No hay productos para mostrar",
            "Probá cambiar o limpiar los filtros");
        scrollPane.setPreferredSize(new Dimension(1150, 500));
        
        panelTabla.add(scrollPane, BorderLayout.CENTER);
        
        // Panel inferior con estadísticas
        JPanel panelEstadisticas = new JPanel(new FlowLayout(FlowLayout.LEFT));
        panelEstadisticas.setBorder(BorderFactory.createTitledBorder("Estadísticas"));
        
        lblTotalProductos = new JLabel("Total Productos: 0");
        lblValorTotal = new JLabel("Valor Total Stock: " + com.kiosco.util.Formato.moneda(BigDecimal.ZERO));
        lblAlertas = new JLabel("Alertas: 0");
        
        lblTotalProductos.setFont(com.kiosco.ui.soporte.Theme.FONT_DESTACADO);
        lblValorTotal.setFont(com.kiosco.ui.soporte.Theme.FONT_DESTACADO);
        lblAlertas.setFont(com.kiosco.ui.soporte.Theme.FONT_DESTACADO);
        
        panelEstadisticas.add(lblTotalProductos);
        panelEstadisticas.add(lblValorTotal);
        panelEstadisticas.add(lblAlertas);
        
        // Agregar componentes al frame
        panelPrincipal.add(panelFiltros, BorderLayout.NORTH);
        panelPrincipal.add(panelTabla, BorderLayout.CENTER);
        panelPrincipal.add(panelEstadisticas, BorderLayout.SOUTH);
        
        add(panelPrincipal);
        
        // Eventos
        btnBuscar.addActionListener(this::btnBuscarActionPerformed);
        btnLimpiar.addActionListener(this::btnLimpiarActionPerformed);
        btnExportarCSV.addActionListener(this::btnExportarCSVActionPerformed);
        btnExportarTXT.addActionListener(this::btnExportarTXTActionPerformed);
        
        // Enter para buscar
        txtBuscar.addActionListener(this::btnBuscarActionPerformed);
        
        // Actualizar al cambiar filtros
        cmbCategoria.addActionListener(this::btnBuscarActionPerformed);
        chkStockBajo.addActionListener(this::btnBuscarActionPerformed);
        chkSinStock.addActionListener(this::btnBuscarActionPerformed);
        chkVencidos.addActionListener(this::btnBuscarActionPerformed);
        chkPorVencer.addActionListener(this::btnBuscarActionPerformed);
    }
    
    /**
     * Vuelve a llenar la tabla con los productos que cumplen los filtros actuales.
     *
     * <ol>
     *   <li>Vacía la tabla.</li>
     *   <li>Pide todos los productos al service y descarta los que no pasan
     *       {@link #cumpleFiltros(Producto)}.</li>
     *   <li>Por cada uno arma la fila: categoría y vencimiento como texto (vacío si no
     *       tiene), estado calculado y valor total = precio de venta x stock actual.
     *       Se usa {@code BigDecimal} para el dinero porque no pierde centavos por
     *       redondeo, a diferencia de {@code double}.</li>
     * </ol>
     * Si falla la lectura de la base se informa al usuario con un mensaje de error.
     */
    private void cargarDatos() {
        try {
            tableModel.setRowCount(0);
            
            List<Producto> productos = productoService.findAll();
            
            for (Producto producto : productos) {
                if (cumpleFiltros(producto)) {
                    String categoria = producto.getCategoria() != null ? producto.getCategoria().getNombre() : "";
                    String fechaVencimiento = producto.getFechaVencimiento() != null ? 
                        producto.getFechaVencimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "";
                    String estado = getEstadoProducto(producto);
                    
                    BigDecimal valorTotal = producto.getPrecioVenta().multiply(new BigDecimal(producto.getStockActual()));
                    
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
            com.kiosco.ui.soporte.UiErrores.carga(this, "los productos del reporte", ex);
        }
    }
    
    /**
     * Decide si un producto se muestra, según los filtros de la pantalla.
     * Los filtros se combinan con "y": basta que uno falle para ocultarlo.
     * <ul>
     *   <li>Texto: coincide si está contenido en el nombre o en el código de barras, sin
     *       distinguir mayúsculas.</li>
     *   <li>Categoría: si no es "Todas", el producto debe tener esa categoría.</li>
     *   <li>Stock bajo, vencidos y por vencer: usan las reglas de {@code Producto}.</li>
     *   <li>Sin stock: stock actual igual a cero (o menor).</li>
     * </ul>
     */
    private boolean cumpleFiltros(Producto producto) {
        // Filtro de búsqueda
        String textoBusqueda = txtBuscar.getText().trim().toLowerCase();
        if (!textoBusqueda.isEmpty()) {
            boolean matchNombre = producto.getNombre().toLowerCase().contains(textoBusqueda);
            boolean matchCodigo = producto.getCodigoBarras().toLowerCase().contains(textoBusqueda);
            if (!matchNombre && !matchCodigo) {
                return false;
            }
        }
        
        // Filtro de categoría
        Categoria categoriaFiltro = (Categoria) cmbCategoria.getSelectedItem();
        if (categoriaFiltro != null && categoriaFiltro.getId() != 0 && 
            (producto.getCategoria() == null || !producto.getCategoria().getId().equals(categoriaFiltro.getId()))) {
            return false;
        }
        
        // Filtros de estado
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
    
    /**
     * Calcula el texto de estado que se ve en la última columna. Se evalúa en orden y
     * gana el primero que se cumple, de modo que un producto agotado figura como SIN STOCK
     * aunque además esté vencido. Las alertas del pie cuentan todo lo que no sea NORMAL.
     */
    private String getEstadoProducto(Producto producto) {
        if (producto.getStockActual() == 0) {
            return "SIN STOCK";
        } else if (producto.isVencido()) {
            return "VENCIDO";
        } else if (producto.isPorVencer()) {
            return "POR VENCER";
        } else if (producto.isStockBajo()) {
            return "STOCK BAJO";
        } else {
            return "NORMAL";
        }
    }
    
    /**
     * Recalcula las tres cifras del pie a partir de las filas que hoy muestra la tabla
     * (no de toda la base): cantidad de productos, suma de la columna Valor Total y
     * cantidad de filas cuyo estado no es NORMAL. Si algo falla solo se deja
     * constancia en el log, para no molestar al usuario por un dato accesorio.
     */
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
            
            lblTotalProductos.setText("Total Productos: " + totalProductos);
            lblValorTotal.setText("Valor Total Stock: " + com.kiosco.util.Formato.moneda(valorTotal));
            lblAlertas.setText("Alertas: " + alertas);
            
        } catch (Exception ex) {
            log.warn("No se pudieron calcular las estadisticas del reporte: {}", ex.getMessage(), ex);
        }
    }
    
    /** Aplica los filtros: recarga la tabla y las estadísticas. */
    private void btnBuscarActionPerformed(ActionEvent e) {
        cargarDatos();
        actualizarEstadisticas();
    }
    
    /** Deja todos los filtros en su valor inicial y recarga la tabla con todos los productos. */
    private void btnLimpiarActionPerformed(ActionEvent e) {
        txtBuscar.setText("");
        cmbCategoria.setSelectedIndex(0);
        chkStockBajo.setSelected(false);
        chkSinStock.setSelected(false);
        chkVencidos.setSelected(false);
        chkPorVencer.setSelected(false);
        cargarDatos();
        actualizarEstadisticas();
    }
    
    private void btnExportarCSVActionPerformed(ActionEvent e) {
        exportarCSV();
    }
    
    private void btnExportarTXTActionPerformed(ActionEvent e) {
        exportarTXT();
    }
    
    /**
     * Exporta a CSV las filas que se ven en la tabla.
     *
     * <ol>
     *   <li>Pide al usuario dónde guardar el archivo (nombre sugerido con fecha y hora).</li>
     *   <li>Arma el texto con encabezado y una línea por fila del modelo.</li>
     *   <li>Lo escribe y registra la acción {@code EXPORTAR_REPORTE_STOCK_CSV} en la auditoría.</li>
     * </ol>
     * Si se cancela el selector de archivos no se hace nada. Si falla la escritura se
     * informa el error.
     */
    private void exportarCSV() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - CSV");
        fileChooser.setSelectedFile(new java.io.File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                // Se arma y escribe con CsvUtil, igual que las demás exportaciones:
                // evita fórmulas ejecutables en planillas, usa UTF-8 con BOM y escapa
                // de forma consistente las comas y comillas de los datos.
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
                CsvUtil.escribir(fileChooser.getSelectedFile().toPath(), csv.toString());

                // Auditoría
                auditoriaService.registrarAccion(
                    usuarioActual,
                    "EXPORTAR_REPORTE_STOCK_CSV",
                    "reporte_stock",
                    "Exportación de reporte de stock a CSV"
                );
                
                com.kiosco.ui.soporte.Avisos.exito(this, "Reporte exportado exitosamente");
                    
            } catch (IOException ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "exportar el reporte a CSV", ex);
            }
        }
    }
    
    /**
     * Exporta a un archivo de texto (TXT) legible: encabezado con la fecha, los filtros
     * aplicados y las estadísticas, y luego una línea por fila con columnas alineadas
     * por ancho fijo.
     *
     * Los importes salen del modelo como {@code BigDecimal} (sin formato) y se imprimen con
     * dos decimales. Registra la acción {@code EXPORTAR_REPORTE_STOCK_TXT} en la
     * auditoría, con el nombre del archivo. Si se cancela el selector no se hace nada.
     */
    private void exportarTXT() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - TXT");
        fileChooser.setSelectedFile(new java.io.File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try (java.io.Writer writer = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(fileChooser.getSelectedFile()), java.nio.charset.StandardCharsets.UTF_8)) {
                // Escribir encabezado
                writer.write("REPORTE DE STOCK\n");
                writer.write("Fecha: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")) + "\n");
                writer.write("Filtros aplicados: " + getFiltrosAplicados() + "\n");
                writer.write("\n");
                
                // Escribir estadísticas
                writer.write("ESTADISTICAS\n");
                writer.write(lblTotalProductos.getText() + "\n");
                writer.write(lblValorTotal.getText() + "\n");
                writer.write(lblAlertas.getText() + "\n");
                writer.write("\n");
                
                // Escribir encabezados de tabla
                writer.write(String.format("%-5s %-15s %-30s %-20s %-10s %-10s %-10s %-12s %-15s %-12s %-10s\n",
                    "ID", "Código", "Nombre", "Categoría", "Stock", "Mínimo", "Máximo", "Precio", "Valor Total", "Vencimiento", "Estado"));
                writer.write("-".repeat(150) + "\n");
                
                // Escribir datos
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
                    writer.write(row + "\n");
                }
                
                // Auditoría
                auditoriaService.registrarAccion(
                    usuarioActual,
                    "EXPORTAR_REPORTE_STOCK_TXT",
                    "reporte_stock",
                    "Archivo: " + fileChooser.getSelectedFile().getName()
                );
                
                com.kiosco.ui.soporte.Avisos.exito(this, "Reporte exportado exitosamente");
                    
            } catch (IOException ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "exportar el reporte a TXT", ex);
            }
        }
    }
    
    /**
     * Resume en una línea los filtros activos, para el encabezado del TXT.
     * Devuelve "Ninguno" si no hay ninguno. La categoría siempre aparece cuando hay un
     * ítem seleccionado, incluso si es "Todas".
     */
    private String getFiltrosAplicados() {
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
}
