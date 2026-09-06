package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.sql.SQLException;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;

import com.kiosco.model.Categoria;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.service.UsuarioService;

public class PriceUpdateFrame extends JDialog {
    
    // --- 1. DECLARACIÓN DE VARIABLES (Esto faltaba) ---
    private final ProductoService productoService;
    private final UsuarioService usuarioService;
    private final CategoriaService categoriaService; // <--- Faltaba declarar
    private final ProveedorService proveedorService; // <--- Faltaba declarar
    private final Usuario usuarioActual;
    private boolean updated = false;
    
    // Componentes
    private JComboBox<Categoria> cmbCategoria;
    private JComboBox<Proveedor> cmbProveedor;
    private JTextField txtPorcentaje;
    private JRadioButton rbtnAumentar;
    private JRadioButton rbtnDisminuir;
    private ButtonGroup grupoPorcentaje;
    private JButton btnActualizar;
    private JButton btnCancelar;
    
    public PriceUpdateFrame(java.awt.Window parent, Usuario usuario) {
        super(parent, "Actualización Masiva de Precios", ModalityType.APPLICATION_MODAL);
        this.usuarioActual = usuario;
        
        // --- 2. INICIALIZACIÓN DE SERVICIOS ---
        this.productoService = new ProductoService();
        this.usuarioService = new UsuarioService();
        this.categoriaService = new CategoriaService();
        this.proveedorService = new ProveedorService();
        
        initComponents();
        setupLayout();
        setupEvents(); // <--- Agregamos esto para que los botones funcionen
        
        // --- 3. CARGA DE DATOS (Corregido nombre del método) ---
        loadData(); 
        
        setSize(450, 350);
        setLocationRelativeTo(parent);
    }
    
    private void initComponents() {
        // Combobox
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        // Campo de porcentaje
        txtPorcentaje = new JTextField(10);
        
        // Radio buttons
        rbtnAumentar = new JRadioButton("Aumentar");
        rbtnDisminuir = new JRadioButton("Disminuir");
        grupoPorcentaje = new ButtonGroup();
        grupoPorcentaje.add(rbtnAumentar);
        grupoPorcentaje.add(rbtnDisminuir);
        rbtnAumentar.setSelected(true);
        
        // Botones
        btnActualizar = new JButton("Actualizar Precios");
        btnCancelar = new JButton("Cancelar");
        
        // Configurar componentes
        btnActualizar.setEnabled(false);
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        mainPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        
        // Título
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        mainPanel.add(new JLabel("Actualización Masiva de Precios"), gbc);
        
        // Fila 1: Categoría
        gbc.gridy = 1; gbc.gridwidth = 1;
        mainPanel.add(new JLabel("Categoría:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL;
        mainPanel.add(cmbCategoria, gbc);
        
        // Fila 2: Proveedor
        gbc.gridx = 0; gbc.gridy = 2; gbc.fill = GridBagConstraints.NONE;
        mainPanel.add(new JLabel("Proveedor:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL;
        mainPanel.add(cmbProveedor, gbc);
        
        // Fila 3: Porcentaje
        gbc.gridx = 0; gbc.gridy = 3; gbc.fill = GridBagConstraints.NONE;
        mainPanel.add(new JLabel("Porcentaje:"), gbc);
        gbc.gridx = 1;
        JPanel porcentajePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        porcentajePanel.add(txtPorcentaje);
        porcentajePanel.add(new JLabel("%"));
        mainPanel.add(porcentajePanel, gbc);
        
        // Fila 4: Tipo de ajuste
        gbc.gridx = 0; gbc.gridy = 4;
        mainPanel.add(new JLabel("Tipo:"), gbc);
        gbc.gridx = 1;
        JPanel tipoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        tipoPanel.add(rbtnAumentar);
        tipoPanel.add(rbtnDisminuir);
        mainPanel.add(tipoPanel, gbc);
        
        // Panel de botones
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.add(btnActualizar);
        buttonPanel.add(btnCancelar);
        
        add(mainPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        
        // Panel de información
        JPanel infoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        infoPanel.setBorder(BorderFactory.createEtchedBorder());
        infoPanel.add(new JLabel("Seleccione categoría o proveedor para filtrar (o ambos)"));
        add(infoPanel, BorderLayout.NORTH);
    }
    
    private void setupEvents() {
        btnActualizar.addActionListener(this::handleActualizar);
        btnCancelar.addActionListener(this::handleCancelar);
        
        // Eventos para habilitar botón actualizar
        cmbCategoria.addActionListener(e -> updateButtonStates());
        cmbProveedor.addActionListener(e -> updateButtonStates());
        txtPorcentaje.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyReleased(java.awt.event.KeyEvent evt) {
                updateButtonStates();
            }
        });
        rbtnAumentar.addActionListener(e -> updateButtonStates());
        rbtnDisminuir.addActionListener(e -> updateButtonStates());
    }
    
    private void loadData() {
        // Cargar categorías y proveedores
        cmbCategoria.removeAllItems();
        cmbProveedor.removeAllItems();
        
        // Objetos "dummy" para representar "Todas/Todos"
        Categoria catTodas = new Categoria(); catTodas.setId(0); catTodas.setNombre("Todas");
        Proveedor provTodos = new Proveedor(); provTodos.setId(0); provTodos.setNombre("Todos");
        
        cmbCategoria.addItem(catTodas);
        cmbProveedor.addItem(provTodos);
        
        try {
            for (Categoria categoria : categoriaService.findAll()) {
                cmbCategoria.addItem(categoria);
            }
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "las categorias", ex);
        }
        
        try {
            for (Proveedor proveedor : proveedorService.findAll()) {
                cmbProveedor.addItem(proveedor);
            }
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los proveedores", ex);
        }
    }
    
    private void updateButtonStates() {
        // Validar que haya porcentaje escrito
        boolean hasPorcentaje = !txtPorcentaje.getText().trim().isEmpty();
        // Validar que sea un número válido
        try {
            if (hasPorcentaje) Double.parseDouble(txtPorcentaje.getText().trim());
        } catch (NumberFormatException e) {
            hasPorcentaje = false;
        }
        
        btnActualizar.setEnabled(hasPorcentaje);
    }
    
    /**
     * Pide confirmación mostrando el resultado exacto, y recién ahí escribe.
     *
     * NO revalida el permiso. Antes lo hacía, con el string suelto
     * "GESTION_PRECIOS" — que no existe: el permiso real se llama
     * PRODUCTOS_PRECIOS. Como PermissionManager devuelve false para cualquier
     * permiso desconocido, esa guarda denegaba a TODO el mundo, incluido el
     * administrador que sí lo tiene. La función nunca funcionó.
     *
     * La causa de fondo eran dos guardas para lo mismo —la de acá y la de
     * ProductoService— con criterios que podían divergir, y divergieron. Ahora
     * valida solo el Service, y esta pantalla atrapa SinPermisoException.
     */
    private void handleActualizar(ActionEvent e) {
        try {
            Categoria categoria = (Categoria) cmbCategoria.getSelectedItem();
            Proveedor proveedor = (Proveedor) cmbProveedor.getSelectedItem();
            Double porcentaje = Double.parseDouble(txtPorcentaje.getText().trim());

            if (rbtnDisminuir.isSelected()) {
                porcentaje = -porcentaje;
            }

            Integer categoriaId = (categoria != null && categoria.getId() != 0) ? categoria.getId() : null;
            Integer proveedorId = (proveedor != null && proveedor.getId() != 0) ? proveedor.getId() : null;

            // Se calcula ANTES de preguntar: la confirmación tiene que mostrar el
            // resultado, no describir la operación. Un "5%" tipeado como "500%" se
            // ve al instante en la columna de precios nuevos; en un mensaje de
            // texto que dice "¿aumentar 500%?" se lee por arriba y se acepta.
            java.util.List<ProductoService.AjustePrecio> ajustes =
                productoService.previsualizarAjustePrecios(categoriaId, proveedorId, porcentaje);

            if (ajustes.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                    "Ningún producto activo coincide con ese filtro.\nNo hay precios para actualizar.",
                    "Sin resultados", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            if (!confirmarConVistaPrevia(ajustes, porcentaje, categoria, proveedor)) return;

            int afectados = productoService.updatePrecioMasivoPorcentaje(
                categoriaId, proveedorId, porcentaje, usuarioActual);

            JOptionPane.showMessageDialog(this,
                afectados + (afectados == 1 ? " precio actualizado." : " precios actualizados."),
                "Listo", JOptionPane.INFORMATION_MESSAGE);
            updated = true;
            dispose();

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Ingrese un porcentaje válido", "Error", JOptionPane.ERROR_MESSAGE);
        } catch (IllegalArgumentException ex) {
            // Regla de negocio (porcentaje fuera de rango): es una corrección, no una falla.
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "actualizar los precios", ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "actualizar los precios", ex);
        }
    }

    /**
     * La vista previa: cuántos productos y, uno por uno, de cuánto a cuánto.
     *
     * Mismo criterio que la anulación de compra, que muestra número, proveedor y
     * factura antes de confirmar: una acción que toca muchos registros a la vez
     * tiene que dejar ver el resultado antes de escribirlo.
     */
    private boolean confirmarConVistaPrevia(java.util.List<ProductoService.AjustePrecio> ajustes,
                                            double porcentaje,
                                            Categoria categoria, Proveedor proveedor) {
        javax.swing.table.DefaultTableModel modelo = new javax.swing.table.DefaultTableModel(
                new String[]{"Producto", "Precio actual", "Precio nuevo"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (ProductoService.AjustePrecio a : ajustes) {
            modelo.addRow(new Object[]{
                a.producto.getNombre(),
                com.kiosco.util.Formato.moneda(a.precioViejo),
                com.kiosco.util.Formato.moneda(a.precioNuevo)
            });
        }

        javax.swing.JTable tabla = new javax.swing.JTable(modelo);
        tabla.setRowHeight(22);
        tabla.getColumnModel().getColumn(1).setCellRenderer(alineadoDerecha());
        tabla.getColumnModel().getColumn(2).setCellRenderer(alineadoDerecha());
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(tabla);
        scroll.setPreferredSize(new java.awt.Dimension(460, 220));

        StringBuilder encabezado = new StringBuilder();
        encabezado.append(porcentaje > 0 ? "AUMENTO" : "BAJA")
                  .append(" del ").append(Math.abs(porcentaje)).append("%   ·   ")
                  .append(ajustes.size())
                  .append(ajustes.size() == 1 ? " producto" : " productos");
        if (categoria != null && categoria.getId() != 0) encabezado.append("   ·   ").append(categoria.getNombre());
        if (proveedor != null && proveedor.getId() != 0) encabezado.append("   ·   ").append(proveedor.getNombre());

        JPanel contenido = new JPanel(new BorderLayout(0, 8));
        JLabel lblCabecera = new JLabel(encabezado.toString());
        lblCabecera.setFont(lblCabecera.getFont().deriveFont(java.awt.Font.BOLD, 13f));
        contenido.add(lblCabecera, BorderLayout.NORTH);
        contenido.add(scroll, BorderLayout.CENTER);

        boolean todos = (categoria == null || categoria.getId() == 0)
                     && (proveedor == null || proveedor.getId() == 0);
        if (todos) {
            JLabel alcance = new JLabel(com.kiosco.util.Theme.AVISO
                + " Sin filtros: alcanza a TODOS los productos activos del sistema.");
            alcance.setForeground(com.kiosco.util.Theme.BADGE_DANGER_TEXT);
            contenido.add(alcance, BorderLayout.SOUTH);
        }

        int r = JOptionPane.showConfirmDialog(this, contenido,
            "Confirmar actualización de precios",
            JOptionPane.YES_NO_OPTION, JOptionPane.PLAIN_MESSAGE);
        return r == JOptionPane.YES_OPTION;
    }

    private javax.swing.table.DefaultTableCellRenderer alineadoDerecha() {
        javax.swing.table.DefaultTableCellRenderer r = new javax.swing.table.DefaultTableCellRenderer();
        r.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        return r;
    }
    
    private void handleCancelar(ActionEvent e) {
        dispose();
    }
    
    public boolean isUpdated() {
        return updated;
    }
}