package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.io.FileWriter;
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

public class ReporteStockFrame extends JInternalFrame {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ReporteStockFrame.class);
    
    private final ProductoService productoService;
    private final CategoriaService categoriaService;
    private final AuditoriaService auditoriaService;
    private final Usuario usuarioActual;

    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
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
    
    public ReporteStockFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.categoriaService = new CategoriaService();
        this.auditoriaService = new AuditoriaService();

        initComponents();
        cargarDatos();
        actualizarEstadisticas();
    }
    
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
        
        // Agregar opción "Todas" para categorías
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
        
        // Tabla
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
            
            /**
             * El tipo declarado tiene que ser el que REALMENTE se guarda.
             *
             * Decía BigDecimal para las columnas 6..9, pero solo 7 y 8 lo son:
             * la 6 (Stock Máximo) guarda Integer y la 9 (Vencimiento) un String.
             * Y las 0, 4 y 5 decían String guardando Integer. Con
             * setAutoCreateRowSorter(true) puesto, eso no es un orden raro:
             * comprobado ejecutándolo, hacer clic en ID, Stock Actual o Stock
             * Mínimo lanzaba ClassCastException (para String.class el sorter usa
             * un Collator que castea el valor a String).
             *
             * La 9 queda como String —que es lo que guarda— y por lo tanto ordena
             * alfabéticamente. Tiparla como fecha exige tocar las dos
             * exportaciones, que leen del modelo y castean; se deja anotado.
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
        
        // Columnas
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
        
        // Render personalizado para estado
        table.getColumnModel().getColumn(10).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());

        // Las columnas de plata se veían con el toString del BigDecimal
        // ("362300.00"): sin separador de miles y con punto decimal. Formato.moneda
        // es el mismo que usa el resto del sistema. No afecta a las exportaciones:
        // esas leen del modelo, que sigue guardando el BigDecimal.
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
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(1150, 500));
        
        panelTabla.add(scrollPane, BorderLayout.CENTER);
        
        // Panel inferior con estadísticas
        JPanel panelEstadisticas = new JPanel(new FlowLayout(FlowLayout.LEFT));
        panelEstadisticas.setBorder(BorderFactory.createTitledBorder("Estadísticas"));
        
        lblTotalProductos = new JLabel("Total Productos: 0");
        lblValorTotal = new JLabel("Valor Total Stock: " + com.kiosco.util.Formato.moneda(BigDecimal.ZERO));
        lblAlertas = new JLabel("Alertas: 0");
        
        lblTotalProductos.setFont(new Font("Arial", Font.BOLD, 14));
        lblValorTotal.setFont(new Font("Arial", Font.BOLD, 14));
        lblAlertas.setFont(new Font("Arial", Font.BOLD, 14));
        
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
            com.kiosco.util.UiErrores.carga(this, "los productos del reporte", ex);
        }
    }
    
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
    
    private void btnBuscarActionPerformed(ActionEvent e) {
        cargarDatos();
        actualizarEstadisticas();
    }
    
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
    
    private void exportarCSV() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - CSV");
        fileChooser.setSelectedFile(new java.io.File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try (FileWriter writer = new FileWriter(fileChooser.getSelectedFile())) {
                // Escribir encabezados
                writer.write("ID,Código,Nombre,Categoría,Stock Actual,Stock Mínimo,Stock Máximo,Precio Venta,Valor Total,Fecha Vencimiento,Estado\n");
                
                // Escribir datos
                for (int i = 0; i < tableModel.getRowCount(); i++) {
                    for (int j = 0; j < tableModel.getColumnCount(); j++) {
                        Object value = tableModel.getValueAt(i, j);
                        writer.write(value != null ? value.toString().replace(",", ";") : "");
                        if (j < tableModel.getColumnCount() - 1) {
                            writer.write(",");
                        }
                    }
                    writer.write("\n");
                }
                
                // Auditoría
                auditoriaService.registrarAccion(
                    usuarioActual,
                    "EXPORTAR_REPORTE_STOCK_CSV",
                    "reporte_stock",
                    "Exportación de reporte de stock a CSV"
                );
                
                JOptionPane.showMessageDialog(this, "Reporte exportado exitosamente", 
                    "Éxito", JOptionPane.INFORMATION_MESSAGE);
                    
            } catch (IOException ex) {
                com.kiosco.util.UiErrores.operacion(this, "exportar el reporte a CSV", ex);
            }
        }
    }
    
    private void exportarTXT() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Exportar Reporte de Stock - TXT");
        fileChooser.setSelectedFile(new java.io.File("reporte_stock_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try (FileWriter writer = new FileWriter(fileChooser.getSelectedFile())) {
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
                
                JOptionPane.showMessageDialog(this, "Reporte exportado exitosamente", 
                    "Éxito", JOptionPane.INFORMATION_MESSAGE);
                    
            } catch (IOException ex) {
                com.kiosco.util.UiErrores.operacion(this, "exportar el reporte a TXT", ex);
            }
        }
    }
    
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
    
    // Renderer personalizado para mostrar colores según estado
    private class EstadoCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, 
                boolean isSelected, boolean hasFocus, int row, int column) {
            
            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);
            
            if (!isSelected && value instanceof String) {
                String estado = (String) value;
                Color color;
                
                switch (estado) {
                    case "SIN STOCK":
                        color = new Color(255, 200, 200); // Rojo claro
                        break;
                    case "VENCIDO":
                        color = new Color(255, 150, 150); // Rojo más fuerte
                        break;
                    case "POR VENCER":
                        color = new Color(255, 255, 200); // Amarillo claro
                        break;
                    case "STOCK BAJO":
                        color = new Color(255, 230, 150); // Naranja claro
                        break;
                    default:
                        color = new Color(200, 255, 200); // Verde claro
                }
                
                component.setBackground(color);
                setHorizontalAlignment(SwingConstants.CENTER);
            } else if (isSelected) {
                component.setBackground(table.getSelectionBackground());
                setForeground(table.getSelectionForeground());
            }
            
            return component;
        }
    }
}
