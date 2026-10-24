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
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.ui.soporte.Theme;
import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;
import com.kiosco.service.UsuarioService;

/**
 * Pantalla de gestión del catálogo de productos. Es una ventana interna ({@code JInternalFrame}) que
 * se abre dentro de la ventana principal, en el grupo "Catálogo", y solo aparece para usuarios con el
 * permiso {@code PRODUCTOS_GESTION}.
 * <p>Qué ve el usuario:</p>
 * <ul>
 *   <li>Arriba, un buscador por nombre o código de barras, un filtro por categoría y una casilla para
 *       incluir productos inactivos (dados de baja).</li>
 *   <li>Una tabla ordenable con código, nombre, categoría, proveedor, precio, stock, mínimo,
 *       vencimiento y estado. Las filas se pintan según el caso: inactivo en gris, vencido en rojo,
 *       por vencer (7 días) en amarillo y stock bajo en naranja.</li>
 *   <li>Abajo, un resumen con la cantidad de productos mostrados, sin stock y bajo el mínimo.</li>
 * </ul>
 * <p>Acciones: "Nuevo Producto", doble clic en una fila para editar, "Eliminar" (que ofrece desactivar o
 * borrar), dos filtros rápidos de alerta (stock bajo y por vencer) y "Actualización Masiva" de precios.</p>
 * <p>Esta clase solo arma la pantalla. Las reglas (permisos, validaciones, transacciones, auditoría)
 * viven en {@code ProductoService}: si el usuario no tiene permiso, el service lanza
 * {@code SinPermisoException} y la pantalla lo muestra con {@code UiErrores}. La edición se hace en
 * {@code ProductoEditFrame}, y la tabla se vuelve a cargar cuando esa ventana avisa que se guardó.</p>
 */
public class ProductManagementFrame extends JInternalFrame {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ProductManagementFrame.class);

    // Índices de las columnas de la tabla. Deben coincidir con el modelo tipado: con la tabla
    // ordenable, un número mal puesto declara mal el tipo de una columna entera y el sorter
    // falla al primer clic.
    private static final int COL_ID            = 0;
    private static final int COL_PRECIO_VENTA  = 5;
    private static final int COL_STOCK         = 6;
    private static final int COL_STOCK_MIN     = 7;
    private static final int COL_VENCIMIENTO   = 8;
    private static final int COL_ESTADO        = 9;
    
    // Service de productos: toda lectura y escritura del catálogo pasa por acá.
    private final ProductoService productoService;
    private final UsuarioService usuarioService;
    // Usuario logueado: se pasa al service para validar el permiso y registrar la auditoría.
    private final Usuario usuarioActual;

    private JTable tblProductos;
    // Línea inferior con el conteo de productos, sin stock, bajo mínimo e inactivos.
    private JLabel lblResumen;
    // Modelo de datos de la tabla: guarda valores tipados (no texto); el formato lo ponen los renderers.
    private DefaultTableModel tableModel;
    private JTextField txtBusqueda;
    // Filtro de categoría; el primer ítem es "Todas" (id 0).
    private JComboBox<Categoria> cmbCategoria;

    // Botones Principales
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JCheckBox chkMostrarInactivos;
    
    // Botones CRUD
    private JButton btnNuevo;
    private JButton btnEditar;
    private JButton btnEliminar;
    
    // Botones de herramientas y alertas
    private JButton btnStockBajo;         // Filtro rápido
    private JButton btnPorVencer;         // Filtro rápido
    private JButton btnActualizacionMasiva; // Actualización masiva de precios
    
    // Estado de filtros activos: los dos botones de alerta funcionan como interruptor y son
    // excluyentes (activar uno apaga el otro).
    private boolean filtroStockBajoActivo = false;
    private boolean filtroPorVencerActivo = false;

    // Aviso en rojo sobre la tabla: "N producto(s) para reponer"; oculto si no hay ninguno.
    private JLabel lblAlertaStock;

    /**
     * Crea la pantalla y la deja lista para usar.
     *
     * Arma los componentes, el diseño y los eventos, y recién después, mediante
     * {@code invokeLater}, carga los datos desde la base. Así la ventana se dibuja primero y la
     * consulta no demora su apertura. Los parámetros de la ventana habilitan redimensionar, cerrar,
     * maximizar y minimizar.
     *
     * @param usuarioActual usuario logueado; se usa para validar permisos y auditar cada cambio
     */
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
    
    /**
     * Muestra u oculta el aviso rojo "N producto(s) para reponer" que está sobre la tabla.
     *
     * El número sale de {@code ProductoService.resumenStock()}, que mira todos los productos activos
     * (no solo los que hay en pantalla). Si la consulta falla solo se deja un aviso en el log: una
     * alerta informativa no debe trabar la pantalla.
     */
    private void verificarStockBajo() {
        try {
            // Se usa el resumen del Service y no obtenerBajoStockMinimo().size(), que incluye a los
            // de stock cero: así la alerta y el contador de abajo comparten una sola definición
            // de "stock bajo".
            ProductoService.ResumenStock r = productoService.resumenStock();

            if (r.totalAReponer() == 0) {
                lblAlertaStock.setVisible(false);
                return;
            }

            lblAlertaStock.setText(com.kiosco.ui.soporte.Theme.AVISO + " " + r.totalAReponer() +
                " producto(s) para reponer");
            lblAlertaStock.setVisible(true);

        } catch (SQLException e) {
            // No bloquea la UI si falla la alerta
            log.warn("No se pudo calcular la alerta de stock bajo: {}", e.getMessage(), e);
        }
    }
    
    /** Crea los componentes visuales (tabla, campos de búsqueda y botones), sin acomodarlos todavía. */
    private void initializeComponents() {
        // Modelo de tabla: ninguna celda se edita en la grilla; se edita en ProductoEditFrame.
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            /**
             * El tipo declarado tiene que ser el tipo REAL de lo que se guarda (p. ej. BigDecimal en
             * las columnas de plata). El sorter de la tabla elige el comparador por getColumnClass;
             * si se declarara String, usaría un Collator que hace (String) sobre el valor y lanzaría
             * ClassCastException al hacer clic en el encabezado.
             */
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                switch (columnIndex) {
                    case COL_ID:            return Integer.class;
                    case COL_PRECIO_VENTA:  return java.math.BigDecimal.class;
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
        
        // --- BOTONES DE ALERTA ---
        // Se pintan con los colores de badge de Theme (BADGE_WARNING_* / BADGE_DANGER_*) y sin el
        // tratamiento de "acción" (sin relleno opaco ni borde): son filtros informativos, no
        // acciones graves como "Eliminar" o "Cerrar Caja", y deben leerse como una etiqueta de estado.
        btnStockBajo = new JButton("Alertas Stock Bajo");
        btnStockBajo.setBackground(Theme.BADGE_WARNING_BG);
        btnStockBajo.setForeground(Theme.BADGE_WARNING_TEXT);
        btnStockBajo.setOpaque(true);
        btnStockBajo.setBorderPainted(false);

        btnPorVencer = new JButton("Alertas Por Vencer");
        btnPorVencer.setBackground(Theme.BADGE_DANGER_BG);
        btnPorVencer.setForeground(Theme.BADGE_DANGER_TEXT);
        btnPorVencer.setOpaque(true);
        btnPorVencer.setBorderPainted(false);

        btnActualizacionMasiva = new JButton("Actualización Masiva");
        
        setupTable();
    }
    
    /**
     * Define las columnas de la tabla, sus anchos y cómo se dibuja cada una.
     *
     * Hay cuatro formas de pintar: el estado como etiqueta de color, el stock con alerta propia, el
     * precio y la fecha con formato, y el resto de las celdas con un color de fila que depende de si el
     * producto está inactivo, vencido, por vencer o con stock bajo.
     */
    private void setupTable() {
        String[] cols = {"ID", "Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Mín", "Vencimiento", "Estado"};
        for (String c : cols) tableModel.addColumn(c);
        tblProductos.setModel(tableModel);
        // Se oculta la columna ID (sigue accesible en el modelo)
        javax.swing.table.TableColumn colIdProd = tblProductos.getColumnModel().getColumn(0);
        colIdProd.setMinWidth(0); colIdProd.setMaxWidth(0); colIdProd.setPreferredWidth(0); colIdProd.setWidth(0);

        // Anchos
        int[] widths = {40, 100, 200, 100, 100, 70, 50, 40, 80, 80};
        for(int i=0; i<widths.length; i++) tblProductos.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        // La columna Estado (Boolean) se dibuja como etiqueta de color según el tema del sistema
        tblProductos.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer());

        // Alerta de stock en su propia celda. Es numérica (stock contra mínimo), no un estado de
        // texto, así que no sale de badgeRenderer(): usa la misma paleta pero decide con los dos
        // valores de la fila.
        tblProductos.getColumnModel().getColumn(COL_STOCK).setCellRenderer(new StockRenderer());

        // Color de fila (no se aplica a la fila seleccionada ni a la columna Estado):
        // inactivo = rosado con letra gris; activo = rojo si venció, amarillo si vence en menos de
        // 7 días, naranja si el stock está en o bajo el mínimo, blanco si no hay nada que avisar.
        // El vencimiento tiene prioridad sobre el stock bajo.
        tblProductos.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasFocus, row, col);

                if (!isSel && col != COL_ESTADO) {
                    try {
                        int modelRow = tblProductos.convertRowIndexToModel(row);
                        Boolean activo = (Boolean) tableModel.getValueAt(modelRow, COL_ESTADO);

                        if (!activo) {
                            c.setBackground(com.kiosco.ui.soporte.Theme.FILA_INACTIVA);
                            c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                        } else {
                            // Alertas (Solo activos)
                            Integer stockActual = (Integer) tableModel.getValueAt(modelRow, COL_STOCK);
                            Integer stockMinimo = (Integer) tableModel.getValueAt(modelRow, COL_STOCK_MIN);
                            // venc ya es LocalDate: no se vuelve a parsear texto, así que un
                            // cambio de formato de fecha no deja la fila sin colorear.
                            LocalDate venc = (LocalDate) tableModel.getValueAt(modelRow, COL_VENCIMIENTO);

                            Color fondo = Color.WHITE;

                            if (venc != null) {
                                if (venc.isBefore(LocalDate.now())) fondo = com.kiosco.ui.soporte.Theme.FILA_VENCIDA;
                                else if (venc.isBefore(LocalDate.now().plusDays(7))) fondo = com.kiosco.ui.soporte.Theme.FILA_POR_VENCER;
                            }

                            if (fondo.equals(Color.WHITE) && stockActual <= stockMinimo) {
                                fondo = com.kiosco.ui.soporte.Theme.FILA_STOCK_BAJO;
                            }
                            
                            c.setBackground(fondo);
                            c.setForeground(Color.BLACK);
                        }
                    } catch (Exception e) { c.setBackground(Color.WHITE); }
                }
                return c;
            }
        });
        
        // Formato al dibujar: los precios se muestran como "$150,00" y no con el toString
        // del BigDecimal ("150.00"), igual que en el resto del sistema.
        tblProductos.getColumnModel().getColumn(COL_PRECIO_VENTA).setCellRenderer(new MonedaRenderer());
        tblProductos.getColumnModel().getColumn(COL_VENCIMIENTO).setCellRenderer(new FechaRenderer());

        configurarOrdenamiento();
    }
    
    /**
     * Acomoda los componentes: arriba la búsqueda, los botones y el aviso de reposición; al centro la
     * tabla (con un mensaje cuando no hay filas); abajo el resumen de cantidades.
     *
     * El botón "Editar" existe pero no se agrega al diseño: la edición se abre con doble clic en la fila,
     * como indica la leyenda junto a los botones.
     */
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
        pBtns.add(btnEditar);
        pBtns.add(btnEliminar);

        JLabel lblHintEditar = new JLabel("  (doble clic en una fila para editar)");
        lblHintEditar.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
        pBtns.add(lblHintEditar);

        pBtns.add(new JLabel(" | ")); // Separador

        pBtns.add(btnStockBajo);            // Alerta rápida
        pBtns.add(btnPorVencer);            // Alerta rápida
        pBtns.add(btnActualizacionMasiva);  // Actualización masiva de precios
        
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
        add(Theme.tablaConEstadoVacio(tblProductos,
            "No hay productos para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"Nuevo Producto\""), BorderLayout.CENTER);

        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(lblResumen, BorderLayout.SOUTH);
    }
    
    /**
     * Conecta cada control con su acción. Buscar se dispara con el botón, con Enter en el campo de texto
     * y al tildar o destildar "Mostrar Inactivos". "Limpiar" vuelve a los valores iniciales y recarga.
     * Doble clic en una fila abre la edición del producto.
     */
    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(e -> {
            txtBusqueda.setText("");
            if(cmbCategoria.getItemCount()>0) cmbCategoria.setSelectedIndex(0);
            chkMostrarInactivos.setSelected(false);
            loadProductos();
        });
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEditar.addActionListener(this::handleEditar);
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
    
    /** Carga el combo de categorías (si está vacío) y ejecuta la búsqueda inicial. */
    private void loadProductos() {
        try {
            loadCategorias();
            handleBuscar(null);
        } catch (Exception e) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los productos", e);
        }
    }
    
    /**
     * Recarga la tabla aplicando los tres filtros de la barra de búsqueda.
     *
     * <ul>
     *   <li>1) Categoría: si hay una elegida (id distinto de 0, que es "Todas") la consulta ya viene
     *       acotada desde la base; si no, se traen todos los productos.</li>
     *   <li>2) Texto: se filtra en memoria, sin distinguir mayúsculas, por nombre o código de barras.</li>
     *   <li>3) Inactivos: salvo que esté tildada la casilla, se descartan los productos dados de baja.</li>
     * </ul>
     * También sirve como "volver a la vista normal" cuando se apaga un filtro de alerta. El parámetro
     * del evento no se usa, por eso otros métodos lo invocan con {@code null}.
     */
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
            com.kiosco.ui.soporte.UiErrores.carga(this, "los productos buscados", ex);
        }
    }
    
    /**
     * Orden por columna, con comparadores que toleran nulos.
     *
     * El vencimiento es null cuando el producto no controla fecha. El comparador natural de Swing
     * llama a compareTo sobre el valor y falla con NullPointerException al hacer clic en esos
     * encabezados. Los nulos van al final en orden descendente, que es la vista de "lo que vence
     * primero" o "los precios más altos".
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

        sorter.setComparator(COL_PRECIO_VENTA, numeroConNulos);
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

    /**
     * Stock con la alerta a la vista: rojo sin stock, amarillo bajo el mínimo.
     *
     * La fila entera ya se pinta por vencimiento en el renderer de la tabla; acá la celda de Stock
     * manda sobre ese fondo, porque "queda poco" y "se vence" son dos avisos distintos y el de
     * reposición no debe perderse.
     */
    private class StockRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, sel, foc, r, c);
            setHorizontalAlignment(SwingConstants.CENTER);
            if (sel) return comp;
            // DefaultTableCellRenderer reusa el MISMO componente para pintar todas las filas de la
            // columna, una tras otra. Sin este reset, la primera fila con alerta dejaría su color
            // puesto en todas las siguientes que no tienen alerta.
            comp.setBackground(Color.WHITE);
            comp.setForeground(Color.BLACK);
            try {
                int modelRow = tblProductos.convertRowIndexToModel(r);
                Integer stock  = (Integer) tableModel.getValueAt(modelRow, COL_STOCK);
                Integer minimo = (Integer) tableModel.getValueAt(modelRow, COL_STOCK_MIN);
                boolean activo = Boolean.TRUE.equals(tableModel.getValueAt(modelRow, COL_ESTADO));
                if (activo && stock != null) {
                    if (stock <= 0) {
                        comp.setBackground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_BG);
                        comp.setForeground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT);
                    } else if (minimo != null && stock <= minimo) {
                        comp.setBackground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_BG);
                        comp.setForeground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_TEXT);
                    }
                }
            } catch (Exception ignorado) {
                // Fila a medio armar: se deja el fondo por defecto, sin alerta.
            }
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
     * Vuelca una lista de productos en la tabla y actualiza el resumen inferior.
     *
     * Primero vacía el modelo y agrega una fila por producto (categoría y proveedor aparecen como
     * texto vacío si el producto no los tiene). Después calcula el resumen: "Sin stock" y "Bajo mínimo"
     * los cuenta {@code ProductoService.resumirStock} sobre la misma lista mostrada, y los inactivos se
     * cuentan acá. "Sin datos" aparece solo si hay productos a los que les falta el stock o el mínimo.
     */
    private void updateTableData(List<Producto> lista) {
        tableModel.setRowCount(0);
        for(Producto p : lista) {
            // El modelo guarda VALORES; el formato lo ponen los renderers. La fecha va como
            // LocalDate y no como texto "dd/MM/yyyy" para poder ordenarla y para que el renderer de
            // filas no tenga que volver a parsear lo que él mismo formateó.
            tableModel.addRow(new Object[]{
                p.getId(), p.getCodigoBarras(), p.getNombre(),
                p.getCategoria()!=null?p.getCategoria().getNombre():"",
                p.getProveedor()!=null?p.getProveedor().getNombre():"",
                p.getPrecioVenta(),
                p.getStockActual(), p.getStockMinimo(),
                p.getFechaVencimiento(),
                p.isActivo()
            });
        }

        // Desglose por lo que se viene a mirar en esta pantalla: qué falta reponer.
        // La cuenta la hace el Service sobre ESTA lista (la filtrada), no sobre una consulta nueva:
        // el contador tiene que reflejar lo que se está viendo.
        ProductoService.ResumenStock r = productoService.resumirStock(lista);
        int inactivos = 0;
        for (Producto p : lista) if (!p.isActivo()) inactivos++;

        lblResumen.setText(" Productos: " + lista.size()
            + "   |   Sin stock: " + r.sinStock
            + "   ·   Bajo mínimo: " + r.bajoMinimo
            + (r.sinDatos > 0 ? "   ·   Sin datos: " + r.sinDatos : "")
            + (inactivos > 0 ? "   ·   Inactivos: " + inactivos : ""));
    }
    
    /**
     * Da de baja el producto seleccionado, según lo que elija el usuario en el diálogo.
     *
     * <ul>
     *   <li>Desactivar: el producto queda inactivo y deja de ofrecerse, pero conserva su historial de
     *       ventas y compras. Se puede revertir. Se guarda con {@code ProductoService.save}.</li>
     *   <li>Eliminar definitivamente: borra el registro con {@code ProductoService.delete}, que solo lo
     *       permite si el producto nunca se vendió ni se compró.</li>
     *   <li>Cancelar: no hace nada.</li>
     * </ul>
     * Errores: sin permiso se informa con el aviso de permisos; la regla "tiene historial" llega como
     * {@code IllegalStateException} y se muestra tal cual, porque es una regla del negocio y no una
     * falla del sistema. Cualquier otro error se informa como falla de la operación.
     */
    private void handleEliminar(ActionEvent e) {
        int row = tblProductos.getSelectedRow();
        if (row < 0) return;
        
        int modelRow = tblProductos.convertRowIndexToModel(row);
        Integer id = (Integer) tableModel.getValueAt(modelRow, 0);
        String nombre = (String) tableModel.getValueAt(modelRow, 2);

        com.kiosco.ui.soporte.DialogoBaja.Opcion opcion = com.kiosco.ui.soporte.DialogoBaja.preguntar(
            this, "el producto", nombre,
            "Solo se puede eliminar si nunca se vendió ni se compró.");

        try {
            if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.DESACTIVAR) {
                Producto p = productoService.findById(id);
                p.setActivo(false);
                productoService.save(p, usuarioActual);
                handleBuscar(null);
            } else if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.ELIMINAR) {
                productoService.delete(id, usuarioActual);
                handleBuscar(null);
            }
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException ex) {
            // Regla de negocio (tiene ventas o compras), no falla del sistema:
            // se muestra tal cual, sin el prefijo "No se pudo..." de UiErrores.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "eliminar el producto", ex);
        }
    }

    // --- Handlers de los filtros de alerta ---

    /**
     * Interruptor del filtro "Alertas Stock Bajo".
     *
     * Si ya estaba activo, lo apaga, devuelve el botón a su color de reposo y recarga la búsqueda normal.
     * Si no, pide al service los productos en o bajo el stock mínimo ({@code obtenerBajoStockMinimo}) y,
     * si hay alguno, los muestra reemplazando el contenido de la tabla y pinta el botón más oscuro para
     * indicar que el filtro está puesto. Si no hay ninguno, solo avisa. Al activarse apaga el filtro de
     * "Por Vencer": no pueden estar los dos a la vez.
     */
    private void handleAlertasStock(ActionEvent e) {
        try {
            if (filtroStockBajoActivo) {
                filtroStockBajoActivo = false;
                btnStockBajo.setBackground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_BG); // vuelve al color de reposo, no a null
                btnStockBajo.setForeground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_TEXT);
                handleBuscar(null);
                return;
            }
            java.util.List<com.kiosco.model.Producto> lista = productoService.obtenerBajoStockMinimo();
            if (lista.isEmpty()) {
                com.kiosco.ui.soporte.Avisos.info(this, "No hay productos con stock bajo.");
                return;
            }
            filtroStockBajoActivo = true;
            // "Filtro activo" usa el mismo color de warning pero más oscuro (el del texto del badge).
            btnStockBajo.setBackground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_TEXT);
            btnStockBajo.setForeground(Color.WHITE);
            updateTableData(lista);
            if (filtroPorVencerActivo) {
                filtroPorVencerActivo = false;
                btnPorVencer.setBackground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_BG);
                btnPorVencer.setForeground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT);
            }
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los productos con stock bajo", ex);
        }
    }

    /**
     * Interruptor del filtro "Alertas Por Vencer", con la misma mecánica que el de stock bajo.
     *
     * Al activarlo trae de {@code ProductoService.findPorVencer} los productos próximos a vencer y los
     * muestra en la tabla; al volver a pulsar vuelve a la búsqueda normal. Apaga el filtro de stock bajo
     * si estaba puesto.
     */
    private void handleAlertasVencimiento(ActionEvent e) {
        try {
            if (filtroPorVencerActivo) {
                filtroPorVencerActivo = false;
                btnPorVencer.setBackground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_BG);
                btnPorVencer.setForeground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT);
                handleBuscar(null);
                return;
            }
            java.util.List<com.kiosco.model.Producto> lista = productoService.findPorVencer();
            if (lista.isEmpty()) {
                com.kiosco.ui.soporte.Avisos.info(this, "No hay productos próximos a vencer.");
                return;
            }
            filtroPorVencerActivo = true;
            // "Filtro activo" usa el color de peligro del badge (el del texto).
            btnPorVencer.setBackground(com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT);
            btnPorVencer.setForeground(Color.WHITE);
            updateTableData(lista);
            if (filtroStockBajoActivo) {
                filtroStockBajoActivo = false;
                btnStockBajo.setBackground(com.kiosco.ui.soporte.Theme.BADGE_WARNING_BG);
            }
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los productos por vencer", ex);
        }
    }

    /**
     * Abre la ventana de actualización masiva de precios (modal) y, si se aplicó algún cambio, recarga
     * la tabla. El permiso específico de precios ({@code PRODUCTOS_PRECIOS}) lo exige el service al
     * guardar, no esta pantalla.
     */
    private void handleActualizacionMasiva(ActionEvent e) {
        PriceUpdateFrame f = new PriceUpdateFrame(SwingUtilities.getWindowAncestor(this), usuarioActual);
        f.setVisible(true);
        if(f.isUpdated()) handleBuscar(null);
    }
    
    /**
     * Abre el formulario de alta (sin producto previo). El callback recarga la tabla al guardar y, si
     * en el formulario se creó una categoría, recarga también el combo de categorías para que aparezca.
     */
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        ProductoEditFrame f = new ProductoEditFrame(parent, null, usuarioActual);
        f.setCallback(new ProductoEditFrame.ProductoEditCallback(){
            public void onProductoGuardado(Producto p){handleBuscar(null);}
            public void onCategoriaCreada(){try{cmbCategoria.removeAllItems();loadCategorias();}catch(Exception ex){com.kiosco.ui.soporte.UiErrores.carga(ProductManagementFrame.this, "las categorias", ex);}}
            public void onProveedorCreado(){}
        });
        f.setVisible(true);
    }
    
    /**
     * Abre el formulario de edición del producto de la fila seleccionada (doble clic).
     *
     * Vuelve a leer el producto desde la base por su id, que está en la columna oculta, para editar los
     * datos actuales y no los de la tabla. Al guardar, el callback recarga la tabla.
     */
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
            com.kiosco.ui.soporte.UiErrores.carga(this, "el editor de producto", ex);
        }
    }
    
    /**
     * Llena el combo de categorías con "Todas" (id 0, categoría ficticia que significa "sin filtro")
     * seguida de las categorías reales. Si el combo ya tiene ítems no hace nada; para recargarlo hay que
     * vaciarlo antes.
     */
    private void loadCategorias() throws java.sql.SQLException {
        if(cmbCategoria.getItemCount()>0) return;
        cmbCategoria.removeAllItems();
        Categoria t = new Categoria(); t.setId(0); t.setNombre("Todas");
        cmbCategoria.addItem(t);
        for(Categoria c : productoService.findAllCategorias()) cmbCategoria.addItem(c);
    }
    
    /** Habilita "Editar" y "Eliminar" solo si hay una fila seleccionada. */
    private void updateButtonStates() {
        boolean sel = tblProductos.getSelectedRow() >= 0;
        btnEditar.setEnabled(sel);
        btnEliminar.setEnabled(sel);
    }
}