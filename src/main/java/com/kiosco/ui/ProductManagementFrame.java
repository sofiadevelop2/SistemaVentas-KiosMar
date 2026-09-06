package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;
import com.kiosco.service.UsuarioService;

public class ProductManagementFrame extends JInternalFrame {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ProductManagementFrame.class);

    // Los índices estaban sueltos por todo el archivo. Con el modelo tipado y la
    // tabla ordenable, un número mal puesto no es un detalle: declara mal el tipo
    // de una columna entera y el sorter revienta al primer clic.
    private static final int COL_ID            = 0;
    private static final int COL_PRECIO_VENTA  = 5;
    private static final int COL_PRECIO_COSTO  = 6;
    private static final int COL_MARGEN        = 7;
    private static final int COL_STOCK         = 8;
    private static final int COL_STOCK_MIN     = 9;
    private static final int COL_VENCIMIENTO   = 10;
    private static final int COL_ESTADO        = 11;
    
    private final ProductoService productoService;
    private final UsuarioService usuarioService;
    private final Usuario usuarioActual;
    
    private JTable tblProductos;
    private JLabel lblResumen;
    private DefaultTableModel tableModel;
    private JTextField txtBusqueda;
    private JComboBox<Categoria> cmbCategoria;
    
    // Botones Principales
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JCheckBox chkMostrarInactivos;
    
    // Botones CRUD
    private JButton btnNuevo;
    private JButton btnEditar;
    private JButton btnEliminar;
    
    // Botones de Herramientas y Alertas (RESTAURADOS)
    private JButton btnStockBajo;         // Filtro rápido (Restaurado)
    private JButton btnPorVencer;         // Filtro rápido (Restaurado)
    private JButton btnActualizacionMasiva; // (Restaurado/Mantenido)
    
    // Estado de filtros activos
    private boolean filtroStockBajoActivo = false;
    private boolean filtroPorVencerActivo = false;
    
    // Observer y alertas
    private JLabel lblAlertaStock;
    
    public ProductManagementFrame(Usuario usuarioActual) {
       super("Gestión de Productos", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.usuarioService = new UsuarioService();
        
        initializeComponents();
        setupLayout();
        setupEvents();
        
        SwingUtilities.invokeLater(() -> {
            loadProductos();
            verificarStockBajo();
        });
    }
    
    // Verificar productos con stock bajo y mostrar alerta
    private void verificarStockBajo() {
        try {
            // Antes hacía obtenerBajoStockMinimo().size(), que INCLUYE a los de stock
            // cero. O sea que esta pantalla contaba el stock de dos maneras: la alerta
            // los sumaba a todos y el contador de abajo los separaba en dos casilleros.
            // Coincidían de casualidad —ninguna de las dos estaba mal— pero eran dos
            // definiciones distintas de "stock bajo" a diez líneas de distancia.
            ProductoService.ResumenStock r = productoService.resumenStock();

            if (r.totalAReponer() == 0) {
                lblAlertaStock.setVisible(false);
                return;
            }

            lblAlertaStock.setText(com.kiosco.util.Theme.AVISO + " " + r.totalAReponer() +
                " producto(s) para reponer");
            lblAlertaStock.setVisible(true);

        } catch (SQLException e) {
            // No bloquea la UI si falla la alerta
            log.warn("No se pudo calcular la alerta de stock bajo: {}", e.getMessage(), e);
        }
    }
    
    private void initializeComponents() {
        // Modelo de tabla
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            /**
             * El tipo declarado tiene que ser el tipo REAL de lo que se guarda.
             *
             * Antes decía String para Precio Venta, Precio Costo y Margen, pero el
             * modelo guarda BigDecimal en esas columnas. Con la tabla ordenable,
             * eso no es un orden alfabético raro: es un CRASH. El sorter elige el
             * comparador por getColumnClass, y para String usa un Collator que
             * hace (String) sobre el valor. Comprobado ejecutandolo:
             *
             *   java.lang.ClassCastException: class java.math.BigDecimal
             *   cannot be cast to class java.lang.String
             *
             * O sea que un clic en el encabezado de Precio tiraba excepción.
             */
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                switch (columnIndex) {
                    case COL_ID:            return Integer.class;
                    case COL_PRECIO_VENTA:
                    case COL_PRECIO_COSTO:
                    case COL_MARGEN:        return java.math.BigDecimal.class;
                    case COL_STOCK:
                    case COL_STOCK_MIN:     return Integer.class;
                    case COL_VENCIMIENTO:   return LocalDate.class;
                    case COL_ESTADO:        return Boolean.class;
                    default:                return String.class;
                }
            }
        };
        
        tblProductos = new JTable(tableModel);
        
        // Campos de búsqueda
        txtBusqueda = new JTextField(20);
        cmbCategoria = new JComboBox<>();
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        
        // Botones CRUD
        btnNuevo = new JButton("Nuevo Producto");
        btnEditar = new JButton("Editar");
        btnEliminar = new JButton("Eliminar");
        
        // --- BOTONES RESTAURADOS ---
        btnStockBajo = new JButton("Alertas Stock Bajo");
        btnStockBajo.setBackground(new Color(255, 220, 180)); // Naranja suave
        
        btnPorVencer = new JButton("Alertas Por Vencer");
        btnPorVencer.setBackground(new Color(255, 180, 180)); // Rojo suave
        
        btnActualizacionMasiva = new JButton("Actualización Masiva");
        
        setupTable();
    }
    
    private void setupTable() {
        String[] cols = {"ID", "Código", "Nombre", "Categoría", "Proveedor", "Precio", "Costo", "Margen", "Stock", "Mín", "Vencimiento", "Estado"};
        for (String c : cols) tableModel.addColumn(c);
        tblProductos.setModel(tableModel);
        // FIX 3: ocultar columna ID (sigue accesible en el modelo)
        javax.swing.table.TableColumn colIdProd = tblProductos.getColumnModel().getColumn(0);
        colIdProd.setMinWidth(0); colIdProd.setMaxWidth(0); colIdProd.setPreferredWidth(0); colIdProd.setWidth(0);

        // Anchos
        int[] widths = {40, 100, 200, 100, 100, 70, 70, 60, 50, 40, 80, 80};
        for(int i=0; i<widths.length; i++) tblProductos.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        // Renderer ESTADO (Verde/Rojo)
        tblProductos.getColumnModel().getColumn(11).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int row, int col) {
                super.getTableCellRendererComponent(table, value, isSel, hasFocus, row, col);
                setHorizontalAlignment(SwingConstants.CENTER);
                if (value instanceof Boolean) {
                    boolean activo = (Boolean) value;
                    setText(activo ? "ACTIVO" : "INACTIVO");
                    if (!isSel) setBackground(activo ? new Color(200, 255, 200) : new Color(255, 200, 200));
                }
                return this;
            }
        });
        // Tema AMELIA: badge en la columna Estado
        tblProductos.getColumnModel().getColumn(11).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());

        // Renderer FILAS (Alertas visuales si está activo)
        tblProductos.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasFocus, row, col);

                if (!isSel && col != 11) {
                    try {
                        int modelRow = tblProductos.convertRowIndexToModel(row);
                        Boolean activo = (Boolean) tableModel.getValueAt(modelRow, 11);

                        if (!activo) {
                            c.setBackground(new Color(255, 240, 240)); // Inactivo tenue
                            c.setForeground(Color.GRAY);
                        } else {
                            // Alertas (Solo activos)
                            Integer stockActual = (Integer) tableModel.getValueAt(modelRow, COL_STOCK);
                            Integer stockMinimo = (Integer) tableModel.getValueAt(modelRow, COL_STOCK_MIN);
                            // Ya es LocalDate: antes esta línea leía el texto
                            // "dd/MM/yyyy" y lo volvía a parsear. Si el formato
                            // cambiaba, el parseo tiraba y el catch de abajo dejaba
                            // la fila en blanco — sin vencimiento a la vista y sin
                            // ningún aviso de que el coloreado había fallado.
                            LocalDate venc = (LocalDate) tableModel.getValueAt(modelRow, COL_VENCIMIENTO);

                            Color fondo = Color.WHITE;

                            if (venc != null) {
                                if (venc.isBefore(LocalDate.now())) fondo = new Color(255, 180, 180); // Vencido
                                else if (venc.isBefore(LocalDate.now().plusDays(7))) fondo = new Color(255, 255, 200); // Por Vencer
                            }

                            if (fondo.equals(Color.WHITE) && stockActual <= stockMinimo) {
                                fondo = new Color(255, 220, 180); // Stock Bajo
                            }
                            
                            c.setBackground(fondo);
                            c.setForeground(Color.BLACK);
                        }
                    } catch (Exception e) { c.setBackground(Color.WHITE); }
                }
                return c;
            }
        });
        
        // Formato al dibujar. Los precios se veían como "150.00" (el toString del
        // BigDecimal) en vez de "$150,00": esta pantalla quedaba fuera de la
        // unificación del formato de plata porque no tenía renderer propio.
        tblProductos.getColumnModel().getColumn(COL_PRECIO_VENTA).setCellRenderer(new MonedaRenderer());
        tblProductos.getColumnModel().getColumn(COL_PRECIO_COSTO).setCellRenderer(new MonedaRenderer());
        tblProductos.getColumnModel().getColumn(COL_MARGEN).setCellRenderer(new PorcentajeRenderer());
        tblProductos.getColumnModel().getColumn(COL_VENCIMIENTO).setCellRenderer(new FechaRenderer());

        configurarOrdenamiento();
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        // Panel Búsqueda
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createTitledBorder("Búsqueda"));
        pSearch.add(new JLabel("Buscar:"));
        pSearch.add(txtBusqueda);
        pSearch.add(new JLabel("Categoría:"));
        pSearch.add(cmbCategoria);
        pSearch.add(btnBuscar);
        pSearch.add(btnLimpiar);
        pSearch.add(chkMostrarInactivos);
        
        // Panel Botones
        JPanel pBtns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pBtns.add(btnNuevo);
        pBtns.add(btnEliminar);

        JLabel lblHintEditar = new JLabel("  (doble clic en una fila para editar)");
        lblHintEditar.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        pBtns.add(lblHintEditar);

        pBtns.add(new JLabel(" | ")); // Separador

        pBtns.add(btnStockBajo);            // Alerta rápida (Restaurado)
        pBtns.add(btnPorVencer);            // Alerta rápida (Restaurado)
        pBtns.add(btnActualizacionMasiva);  // (Restaurado)
        
        // Panel Alerta Stock Bajo
        lblAlertaStock = new JLabel(" ");
        lblAlertaStock.setForeground(Color.RED);
        lblAlertaStock.setVisible(false);
        JPanel pAlerta = new JPanel(new FlowLayout(FlowLayout.CENTER));
        pAlerta.add(lblAlertaStock);
        
        JPanel top = new JPanel(new BorderLayout());
        top.add(pSearch, BorderLayout.NORTH);
        top.add(pBtns, BorderLayout.CENTER);
        top.add(pAlerta, BorderLayout.SOUTH);
        
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(tblProductos), BorderLayout.CENTER);

        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(lblResumen, BorderLayout.SOUTH);
    }
    
    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(e -> {
            txtBusqueda.setText("");
            if(cmbCategoria.getItemCount()>0) cmbCategoria.setSelectedIndex(0);
            chkMostrarInactivos.setSelected(false);
            loadProductos();
        });
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEliminar.addActionListener(this::handleEliminar);
        
        btnStockBajo.addActionListener(this::handleAlertasStock);
        btnPorVencer.addActionListener(this::handleAlertasVencimiento);
        btnActualizacionMasiva.addActionListener(this::handleActualizacionMasiva);
        
        chkMostrarInactivos.addActionListener(e -> handleBuscar(null));
        txtBusqueda.addActionListener(this::handleBuscar);
        
        tblProductos.getSelectionModel().addListSelectionListener(e -> updateButtonStates());
        tblProductos.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if(e.getClickCount()==2) handleEditar(null);
            }
        });
    }
    
    private void loadProductos() {
        try {
            loadCategorias();
            handleBuscar(null);
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "los productos", e);
        }
    }
    
    private void handleBuscar(ActionEvent e) {
        try {
            String texto = txtBusqueda.getText().trim().toLowerCase();
            Categoria cat = (Categoria) cmbCategoria.getSelectedItem();
            List<Producto> lista;

            if (cat != null && cat.getId() != 0) {
                lista = productoService.findByCategoria(cat.getId());
            } else {
                lista = productoService.findAll();
            }
            
            if (!texto.isEmpty()) {
                lista = lista.stream().filter(p -> 
                    p.getNombre().toLowerCase().contains(texto) || 
                    (p.getCodigoBarras() != null && p.getCodigoBarras().toLowerCase().contains(texto))
                ).collect(Collectors.toList());
            }
            
            if (!chkMostrarInactivos.isSelected()) {
                lista = lista.stream().filter(Producto::isActivo).collect(Collectors.toList());
            }
            
            updateTableData(lista);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los productos buscados", ex);
        }
    }
    
    /** Margen % sobre el precio de venta: (venta - costo) / venta * 100. "-" si no hay costo. */
    /**
     * Orden por columna, con comparadores que toleran nulos.
     *
     * El margen es null cuando no se puede calcular (sin costo) y el vencimiento
     * cuando el producto no controla fecha. El comparador natural de Swing llama
     * a compareTo sobre el valor y revienta con NullPointerException al primer
     * clic en esos encabezados — es el mismo caso que ya hubo que cubrir en el
     * Historial de Caja. Los nulos van al final en orden descendente, que es la
     * vista de "mostrame los márgenes más altos" o "lo que vence primero".
     */
    private void configurarOrdenamiento() {
        javax.swing.table.TableRowSorter<javax.swing.table.DefaultTableModel> sorter =
            new javax.swing.table.TableRowSorter<>(tableModel);

        java.util.Comparator<java.math.BigDecimal> numeroConNulos = (a, b) -> {
            if (a == null && b == null) return 0;
            if (a == null) return -1;
            if (b == null) return 1;
            return a.compareTo(b);
        };
        java.util.Comparator<LocalDate> fechaConNulos = (a, b) -> {
            if (a == null && b == null) return 0;
            if (a == null) return -1;
            if (b == null) return 1;
            return a.compareTo(b);
        };

        for (int c : new int[]{COL_PRECIO_VENTA, COL_PRECIO_COSTO, COL_MARGEN}) {
            sorter.setComparator(c, numeroConNulos);
        }
        sorter.setComparator(COL_VENCIMIENTO, fechaConNulos);
        tblProductos.setRowSorter(sorter);
    }

    /** Plata con el formato del sistema. */
    private class MonedaRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setHorizontalAlignment(SwingConstants.RIGHT);
            if (v instanceof java.math.BigDecimal) {
                setText(com.kiosco.util.Formato.moneda((java.math.BigDecimal) v));
            } else if (v == null) {
                setText("-");
            }
            return comp;
        }
    }

    /** El margen con su "%", o "-" si no se puede calcular. */
    private class PorcentajeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setHorizontalAlignment(SwingConstants.RIGHT);
            setText(v == null ? "-" : v + "%");
            return comp;
        }
    }

    /** Vencimiento en dd/MM/yyyy, o "-" si el producto no controla fecha. */
    private class FechaRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setText(v instanceof LocalDate ? ((LocalDate) v).format(fmt) : "-");
            return comp;
        }
    }

    /**
     * El margen como NÚMERO, o null si no se puede calcular.
     *
     * Devolvía el texto ya armado ("33,3%" o "-"). Con eso, ordenar por margen
     * comparaba cadenas: "9,5%" quedaba después de "10,0%". El "%" lo agrega el
     * renderer al dibujar.
     */
    private java.math.BigDecimal calcularMargen(Producto p) {
        java.math.BigDecimal costo = p.getPrecioCompra();
        java.math.BigDecimal venta = p.getPrecioVenta();
        if (costo == null || venta == null
            || venta.compareTo(java.math.BigDecimal.ZERO) == 0
            || costo.compareTo(java.math.BigDecimal.ZERO) == 0) return null;
        return venta.subtract(costo)
            .divide(venta, 4, java.math.RoundingMode.HALF_UP)
            .multiply(java.math.BigDecimal.valueOf(100))
            .setScale(1, java.math.RoundingMode.HALF_UP);
    }
    private void updateTableData(List<Producto> lista) {
        tableModel.setRowCount(0);
        for(Producto p : lista) {
            // El modelo guarda VALORES; el formato lo ponen los renderers. La
            // fecha va como LocalDate y no como texto "dd/MM/yyyy" por lo mismo
            // que los precios: para poder ordenarla, y para que el renderer de
            // filas no tenga que volver a parsear lo que él mismo formateó.
            tableModel.addRow(new Object[]{
                p.getId(), p.getCodigoBarras(), p.getNombre(),
                p.getCategoria()!=null?p.getCategoria().getNombre():"",
                p.getProveedor()!=null?p.getProveedor().getNombre():"",
                p.getPrecioVenta(), p.getPrecioCompra(), calcularMargen(p),
                p.getStockActual(), p.getStockMinimo(),
                p.getFechaVencimiento(),
                p.isActivo()
            });
        }

        // Desglose por lo que uno viene a mirar en esta pantalla: qué falta
        // reponer. El total de la lista solo no dice nada.
        //
        // La cuenta la hace el Service sobre ESTA lista (la filtrada), no una
        // consulta nueva: el contador tiene que reflejar lo que se está viendo.
        ProductoService.ResumenStock r = productoService.resumirStock(lista);
        int inactivos = 0;
        for (Producto p : lista) if (!p.isActivo()) inactivos++;

        lblResumen.setText(" Productos: " + lista.size()
            + "   |   Sin stock: " + r.sinStock
            + "   ·   Bajo mínimo: " + r.bajoMinimo
            + (r.sinDatos > 0 ? "   ·   Sin datos: " + r.sinDatos : "")
            + (inactivos > 0 ? "   ·   Inactivos: " + inactivos : ""));
    }
    
    private void handleEliminar(ActionEvent e) {
        int row = tblProductos.getSelectedRow();
        if (row < 0) return;
        
        int modelRow = tblProductos.convertRowIndexToModel(row);
        Integer id = (Integer) tableModel.getValueAt(modelRow, 0);
        String nombre = (String) tableModel.getValueAt(modelRow, 2);

        com.kiosco.util.DialogoBaja.Opcion opcion = com.kiosco.util.DialogoBaja.preguntar(
            this, "el producto", nombre,
            "Solo se puede eliminar si nunca se vendió ni se compró.");

        try {
            if (opcion == com.kiosco.util.DialogoBaja.Opcion.DESACTIVAR) {
                Producto p = productoService.findById(id);
                p.setActivo(false);
                productoService.save(p, usuarioActual);
                handleBuscar(null);
            } else if (opcion == com.kiosco.util.DialogoBaja.Opcion.ELIMINAR) {
                productoService.delete(id, usuarioActual);
                handleBuscar(null);
            }
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException ex) {
            // Regla de negocio (tiene ventas o compras), no falla del sistema:
            // se muestra tal cual, sin el prefijo "No se pudo..." de UiErrores.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede eliminar", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "eliminar el producto", ex);
        }
    }

    // --- HANDLERS RESTAURADOS ---
    
    private void handleAlertasStock(ActionEvent e) {
        try {
            if (filtroStockBajoActivo) {
                filtroStockBajoActivo = false;
                btnStockBajo.setBackground(null); // vuelve al look nativo
                handleBuscar(null);
                return;
            }
            java.util.List<com.kiosco.model.Producto> lista = productoService.obtenerBajoStockMinimo();
            if (lista.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No hay productos con stock bajo.", "Stock", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            filtroStockBajoActivo = true;
            btnStockBajo.setBackground(new Color(255, 140, 0)); // indica filtro activo
            updateTableData(lista);
            if (filtroPorVencerActivo) { filtroPorVencerActivo = false; btnPorVencer.setBackground(null); }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los productos con stock bajo", ex);
        }
    }

    private void handleAlertasVencimiento(ActionEvent e) {
        try {
            if (filtroPorVencerActivo) {
                filtroPorVencerActivo = false;
                btnPorVencer.setBackground(null);
                handleBuscar(null);
                return;
            }
            java.util.List<com.kiosco.model.Producto> lista = productoService.findPorVencer();
            if (lista.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No hay productos próximos a vencer.", "Vencimiento", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            filtroPorVencerActivo = true;
            btnPorVencer.setBackground(new Color(220, 20, 60));
            updateTableData(lista);
            if (filtroStockBajoActivo) { filtroStockBajoActivo = false; btnStockBajo.setBackground(null); }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los productos por vencer", ex);
        }
    }

    private void handleActualizacionMasiva(ActionEvent e) {
        PriceUpdateFrame f = new PriceUpdateFrame(SwingUtilities.getWindowAncestor(this), usuarioActual);
        f.setVisible(true);
        if(f.isUpdated()) handleBuscar(null);
    }
    
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        ProductoEditFrame f = new ProductoEditFrame(parent, null, usuarioActual);
        f.setCallback(new ProductoEditFrame.ProductoEditCallback(){
            public void onProductoGuardado(Producto p){handleBuscar(null);}
            public void onCategoriaCreada(){try{cmbCategoria.removeAllItems();loadCategorias();}catch(Exception ex){com.kiosco.util.UiErrores.carga(ProductManagementFrame.this, "las categorias", ex);}}
            public void onProveedorCreado(){}
        });
        f.setVisible(true);
    }
    
    private void handleEditar(ActionEvent e) {
        int r = tblProductos.getSelectedRow();
        if(r<0) return;
        Integer id = (Integer)tableModel.getValueAt(tblProductos.convertRowIndexToModel(r),0);
        try {
            Producto p = productoService.findById(id);
            ProductoEditFrame f = new ProductoEditFrame(SwingUtilities.getWindowAncestor(this), p, usuarioActual);
            f.setCallback(new ProductoEditFrame.ProductoEditCallback(){
                 public void onProductoGuardado(Producto pr){handleBuscar(null);}
                 public void onCategoriaCreada(){}
                 public void onProveedorCreado(){}
            });
            f.setVisible(true);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "el editor de producto", ex);
        }
    }
    
    private void loadCategorias() throws java.sql.SQLException {
        if(cmbCategoria.getItemCount()>0) return;
        cmbCategoria.removeAllItems();
        Categoria t = new Categoria(); t.setId(0); t.setNombre("Todas");
        cmbCategoria.addItem(t);
        for(Categoria c : productoService.findAllCategorias()) cmbCategoria.addItem(c);
    }
    
    private void updateButtonStates() {
        boolean sel = tblProductos.getSelectedRow() >= 0;
        btnEditar.setEnabled(sel);
        btnEliminar.setEnabled(sel);
    }
}