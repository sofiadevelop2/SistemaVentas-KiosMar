package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import javax.swing.BorderFactory;
import javax.swing.Box; // Para espaciado
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;

public class ProductoEditFrame extends JDialog {
    
    public interface ProductoEditCallback {
        void onProductoGuardado(Producto producto);
        void onCategoriaCreada();
        void onProveedorCreado();
    }
    
    private final ProductoService productoService;
    private final CategoriaService categoriaService;
    private final ProveedorService proveedorService;
    
    private final Producto producto;
    private final Usuario usuarioActual;
    private boolean saved = false;
    private ProductoEditCallback callback;
    
    // Campos
    private JTextField txtCodigoBarras;
    private JTextField txtNombre;
    private JComboBox<Categoria> cmbCategoria;
    private JComboBox<Proveedor> cmbProveedor;
    private JTextField txtPrecioVenta;
    private JTextField txtPrecioCompra;
    private JTextField txtStockActual;
    private JTextField txtStockMinimo;
    private JTextField txtFechaVencimiento;
    private JCheckBox chkControlaVencimiento;
    private JCheckBox chkActivo;
    
    private JButton btnGuardar;
    private JButton btnLimpiar; // Lejos del guardar
    private JButton btnNuevaCategoria;
    private JButton btnNuevoProveedor;
    
    public ProductoEditFrame(Window parent, Producto producto, Usuario usuario) {
        super(parent, producto == null ? "Nuevo Producto" : "Editar Producto", ModalityType.APPLICATION_MODAL);
        this.producto = producto;
        this.usuarioActual = usuario;
        
        this.productoService = new ProductoService();
        this.categoriaService = new CategoriaService();
        this.proveedorService = new ProveedorService();
        
        initializeComponents();
        setupLayout();
        setupEvents();
        loadData();
        
        pack(); // Ajusta el tamaño al contenido
        setLocationRelativeTo(parent);
    }
    
    private void initializeComponents() {
        txtCodigoBarras = new JTextField(20);
        txtNombre = new JTextField(30);
        txtPrecioVenta = new JTextField(15);
        txtPrecioCompra = new JTextField(15);
        txtStockActual = new JTextField(15);
        txtStockMinimo = new JTextField(15);
        txtFechaVencimiento = new JTextField(10);
        txtFechaVencimiento.setToolTipText("dd/MM/yyyy");
        
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        chkControlaVencimiento = new JCheckBox("Controla Vencimiento");
        chkActivo = new JCheckBox("Activo");
        chkActivo.setSelected(true);
        
        // Botones
        btnGuardar = new JButton("Guardar");
        // Quitamos colores extraños para que se vea normal
        
        btnLimpiar = new JButton("Limpiar Campos");
        
        btnNuevaCategoria = new JButton("+");
        btnNuevaCategoria.setMargin(new Insets(2, 4, 2, 4));
        btnNuevoProveedor = new JButton("+");
        btnNuevoProveedor.setMargin(new Insets(2, 4, 2, 4));
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel panelForm = new JPanel(new GridBagLayout());
        panelForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Filas del formulario (Respetando tu GridBag original)
        // 0: Código
        gbc.gridx = 0; gbc.gridy = 0;
        panelForm.add(new JLabel("Código Barras (*):"), gbc);
        gbc.gridx = 1;
        panelForm.add(txtCodigoBarras, gbc);
        
        // 1: Nombre
        gbc.gridx = 0; gbc.gridy = 1;
        panelForm.add(new JLabel("Nombre (*):"), gbc);
        gbc.gridx = 1;
        panelForm.add(txtNombre, gbc);
        
        // 2: Categoría
        gbc.gridx = 0; gbc.gridy = 2;
        panelForm.add(new JLabel("Categoría:"), gbc);
        gbc.gridx = 1;
        JPanel pnlCat = new JPanel(new BorderLayout(5, 0));
        pnlCat.add(cmbCategoria, BorderLayout.CENTER);
        pnlCat.add(btnNuevaCategoria, BorderLayout.EAST);
        panelForm.add(pnlCat, gbc);
        
        // 3: Proveedor
        gbc.gridx = 0; gbc.gridy = 3;
        panelForm.add(new JLabel("Proveedor:"), gbc);
        gbc.gridx = 1;
        JPanel pnlProv = new JPanel(new BorderLayout(5, 0));
        pnlProv.add(cmbProveedor, BorderLayout.CENTER);
        pnlProv.add(btnNuevoProveedor, BorderLayout.EAST);
        panelForm.add(pnlProv, gbc);
        
        // 4: Precio Venta
        gbc.gridx = 0; gbc.gridy = 4;
        panelForm.add(new JLabel("Precio Venta (*):"), gbc);
        gbc.gridx = 1;
        panelForm.add(txtPrecioVenta, gbc);

        // 5: Precio Costo
        gbc.gridx = 0; gbc.gridy = 5;
        panelForm.add(new JLabel("Precio Costo:"), gbc);
        gbc.gridx = 1;
        panelForm.add(txtPrecioCompra, gbc);

        // 6: Stocks
        gbc.gridx = 0; gbc.gridy = 6;
        panelForm.add(new JLabel("Stock Actual / Mín:"), gbc);
        gbc.gridx = 1;
        JPanel pnlStock = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlStock.add(txtStockActual);
        pnlStock.add(new JLabel(" / "));
        pnlStock.add(txtStockMinimo);
        panelForm.add(pnlStock, gbc);

        // 7: Vencimiento
        gbc.gridx = 0; gbc.gridy = 7;
        panelForm.add(new JLabel("Vencimiento (dd/MM/yyyy):"), gbc);
        gbc.gridx = 1;
        JPanel pnlVenc = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlVenc.add(txtFechaVencimiento);
        pnlVenc.add(chkControlaVencimiento);
        panelForm.add(pnlVenc, gbc);

        // 8: Activo
        gbc.gridx = 1; gbc.gridy = 8;
        panelForm.add(chkActivo, gbc);
        
        // PANEL BOTONES CORREGIDO
        JPanel panelBtn = new JPanel(new BorderLayout());
        panelBtn.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        panelBtn.add(btnLimpiar, BorderLayout.WEST);   // Limpiar a la izquierda
        panelBtn.add(btnGuardar, BorderLayout.EAST);   // Guardar a la derecha
        // NO AGREGAMOS BOTÓN CANCELAR (Se usa la X de la ventana)

        add(panelForm, BorderLayout.CENTER);
        add(panelBtn, BorderLayout.SOUTH);
    }
    
    private void setupEvents() {
        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());
        btnNuevaCategoria.addActionListener(this::handleNuevaCategoria);
        btnNuevoProveedor.addActionListener(this::handleNuevoProveedor);
        
        chkControlaVencimiento.addActionListener(e -> txtFechaVencimiento.setEnabled(chkControlaVencimiento.isSelected()));
        txtFechaVencimiento.setEnabled(false); // Inicialmente deshabilitado
    }
    
    private void loadData() {
        refrescarCombos();
        
        if (producto != null) {
            txtCodigoBarras.setText(producto.getCodigoBarras());
            txtNombre.setText(producto.getNombre());
            seleccionarItemPorId(cmbCategoria, producto.getCategoria() != null ? producto.getCategoria().getId() : null);
            seleccionarItemPorId(cmbProveedor, producto.getProveedor() != null ? producto.getProveedor().getId() : null);
            txtPrecioVenta.setText(producto.getPrecioVenta().toString());
            txtPrecioCompra.setText(producto.getPrecioCompra() != null ? producto.getPrecioCompra().toString() : "0.00");
            txtStockActual.setText(producto.getStockActual().toString());
            txtStockMinimo.setText(producto.getStockMinimo().toString());
            chkActivo.setSelected(producto.isActivo());
            
            chkControlaVencimiento.setSelected(producto.getControlaVencimiento() != null && producto.getControlaVencimiento());
            txtFechaVencimiento.setEnabled(chkControlaVencimiento.isSelected());
            if (producto.getFechaVencimiento() != null) {
                txtFechaVencimiento.setText(producto.getFechaVencimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            }
        } else {
            // Valores por defecto
            txtStockActual.setText("0");
            txtStockMinimo.setText("5");
            txtPrecioVenta.setText("0.00");
            txtPrecioCompra.setText("0.00");
        }
    }
    
    private void handleGuardar(ActionEvent e) {
        try {
            // ── Obligatorios ────────────────────────────────────────────────
            //
            // Solo tres, y por dos motivos distintos:
            //
            // NOMBRE y PRECIO VENTA son los que exige ProductoService y los únicos
            // NOT NULL de la tabla. Son obligatorios porque el producto no existe
            // sin ellos.
            //
            // CÓDIGO DE BARRAS es obligatorio por una REGLA DEL NEGOCIO, no por
            // una restricción técnica: ni el Service ni la columna lo piden. Pero
            // el POS vende con lector, y un producto sin código es un producto que
            // el cajero tiene que buscar a mano en cada venta. Está acá a
            // propósito — NO es un resto de la validación vieja, no lo saques
            // "para emparejar con el Service".
            //
            // Lo que se quitó (2026-08-27): Categoría, Proveedor, Precio Costo y
            // Stock actual/mínimo. Los cuatro son NULL-ables en la base, ninguno lo
            // exige el Service, y esta pantalla era más estricta que el alta rápida
            // (ProductoRapidoDialog), que fue diseñada a propósito para pedir el
            // mínimo. La contradicción era alcanzable: un producto creado desde el
            // POS sin proveedor —la primera opción de ese combo es "(ninguno)"— no
            // se podía volver a guardar acá ni para corregirle el precio, sin
            // inventarle un proveedor. Además createProductoFromForm() ya estaba
            // escrito para tolerar vacíos (código → null, costo → ZERO).
            if (txtNombre.getText().trim().isEmpty()) {
                throw new IllegalArgumentException("El nombre es obligatorio.");
            }
            if (txtPrecioVenta.getText().trim().isEmpty()) {
                throw new IllegalArgumentException("El precio de venta es obligatorio.");
            }
            if (txtCodigoBarras.getText().trim().isEmpty()) {
                throw new IllegalArgumentException(
                    "El código de barras es obligatorio: sin él, el producto no se puede "
                  + "vender con el lector y hay que buscarlo a mano en cada venta.");
            }

            // Validar Nombre Repetido
            String nombre = txtNombre.getText().trim();
            Integer idExcluir = (producto != null) ? producto.getId() : null;
            if (productoService.existeNombre(nombre, idExcluir)) {
                throw new IllegalArgumentException("Ya existe un producto con el nombre: " + nombre);
            }
            
            Producto prodToSave = createProductoFromForm();
            productoService.save(prodToSave, usuarioActual);
            
            saved = true;
            if (callback != null) callback.onProductoGuardado(prodToSave);
            
            JOptionPane.showMessageDialog(this, "Producto guardado correctamente.");
            dispose();
            
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el producto", ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el producto", ex);
        }
    }
    
    /** Un campo de stock vacío vale 0; con texto, tiene que ser un entero de verdad. */
    private int enteroOCero(String texto) {
        String t = texto == null ? "" : texto.trim();
        return t.isEmpty() ? 0 : Integer.parseInt(t);
    }

    private Producto createProductoFromForm() {
        Producto p = (producto != null) ? producto : new Producto();
        
        p.setCodigoBarras(txtCodigoBarras.getText().trim().isEmpty() ? null : txtCodigoBarras.getText().trim());
        p.setNombre(txtNombre.getText().trim());
        p.setCategoria((Categoria) cmbCategoria.getSelectedItem());
        p.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
        
        // Parseos seguros
        try {
            String precioStr = txtPrecioVenta.getText().trim().replace(",", ".");
            p.setPrecioVenta(new BigDecimal(precioStr));
        } catch (Exception e) { throw new IllegalArgumentException("Precio inválido"); }

        try {
            String costoStr = txtPrecioCompra.getText().trim().replace(",", ".");
            p.setPrecioCompra(costoStr.isEmpty() ? BigDecimal.ZERO : new BigDecimal(costoStr));
        } catch (Exception e) { throw new IllegalArgumentException("Precio de costo inválido"); }
        
        // Vacío entra como 0, igual que en el alta rápida. Antes reventaba el
        // parseInt, pero eso no se notaba porque la validación de arriba exigía los
        // dos campos; al dejar de exigirlos, el vacío tiene que tener un valor.
        int stockActual, stockMinimo;
        try {
            stockActual = enteroOCero(txtStockActual.getText());
            stockMinimo = enteroOCero(txtStockMinimo.getText());
        } catch (Exception e) { throw new IllegalArgumentException("Stock debe ser entero"); }

        if (stockActual < 0)
            throw new IllegalArgumentException("El stock actual no puede ser negativo.");

        p.setStockActual(stockActual);
        p.setStockMinimo(stockMinimo);
        
        // Fecha
        p.setControlaVencimiento(chkControlaVencimiento.isSelected());
        if (chkControlaVencimiento.isSelected() && !txtFechaVencimiento.getText().trim().isEmpty()) {
            try {
                p.setFechaVencimiento(LocalDate.parse(txtFechaVencimiento.getText().trim(), DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Fecha inválida (use dd/MM/yyyy)");
            }
        } else {
            p.setFechaVencimiento(null);
        }
        
        p.setActivo(chkActivo.isSelected());
        p.setControlaStock(true); // Siempre controla stock por defecto en este form
        
        return p;
    }
    
    private void limpiarCampos() {
        txtCodigoBarras.setText("");
        txtNombre.setText("");
        txtPrecioVenta.setText("0.00");
        txtPrecioCompra.setText("0.00");
        txtStockActual.setText("0");
        txtStockMinimo.setText("5");
        txtFechaVencimiento.setText("");
        if (cmbCategoria.getItemCount() > 0) cmbCategoria.setSelectedIndex(0);
        if (cmbProveedor.getItemCount() > 0) cmbProveedor.setSelectedIndex(0);
        chkControlaVencimiento.setSelected(false);
        txtFechaVencimiento.setEnabled(false);
        // Faltaba: era el único campo que "Limpiar" no restablecía. Si se venía de
        // editar un producto inactivo, quedaba destildado sobre un formulario por lo
        // demás vacío, y el próximo alta nacía inactiva sin que nadie lo pidiera.
        // Vuelve al mismo valor con el que arranca el formulario.
        chkActivo.setSelected(true);
    }
    
    // Auxiliares
    public void refrescarCombos() {
        try {
            cmbCategoria.removeAllItems(); cmbCategoria.addItem(null);
            for(Categoria c : categoriaService.findAll()) cmbCategoria.addItem(c);
            
            cmbProveedor.removeAllItems(); cmbProveedor.addItem(null);
            for(Proveedor p : proveedorService.findAll()) cmbProveedor.addItem(p);
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "las categorias y proveedores", e);
        }
    }
    
    private void seleccionarItemPorId(JComboBox<?> combo, Integer id) {
        if (id == null) return;
        for (int i=0; i<combo.getItemCount(); i++) {
            Object item = combo.getItemAt(i);
            if (item instanceof Categoria && ((Categoria)item).getId().equals(id)) { combo.setSelectedIndex(i); return; }
            if (item instanceof Proveedor && ((Proveedor)item).getId().equals(id)) { combo.setSelectedIndex(i); return; }
        }
    }
    
    public void setCallback(ProductoEditCallback callback) { this.callback = callback; }
    
    // Botones "+"
    private void handleNuevaCategoria(ActionEvent e) {
        CategoriaDialog dialog = new CategoriaDialog(this, "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                refrescarCombos();
            } catch (Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "guardar la categoria", ex);
            }
        }
    }
    private void handleNuevoProveedor(ActionEvent e) {
        ProveedorDialog dialog = new ProveedorDialog(this, "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                refrescarCombos();
            } catch (Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "guardar el proveedor", ex);
            }
        }
    }
}