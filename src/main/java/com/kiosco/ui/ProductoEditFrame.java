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

/**
 * Formulario completo para crear o editar un producto. Es un diálogo modal: mientras está abierto no
 * se puede usar el resto de la aplicación. Si recibe un producto lo edita; si recibe {@code null}
 * arranca vacío para dar de alta uno nuevo.
 * <p>Campos: código de barras, nombre, categoría, proveedor, precio de venta, precio de costo, stock
 * actual y mínimo, vencimiento (opcional) y estado activo. Los botones "+" junto a categoría y
 * proveedor permiten crear una al vuelo sin salir del formulario.</p>
 * <p>Flujo al guardar: 1) la pantalla valida lo obligatorio y que el nombre no esté repetido, 2) arma el
 * {@code Producto} con los datos del formulario, 3) lo entrega a {@code ProductoService.save}, que exige
 * el permiso {@code PRODUCTOS_GESTION}, vuelve a validar, guarda en una transacción (EntityManager de
 * JPA: o se graba todo o no se graba nada) y deja registrado el movimiento de stock y la auditoría.
 * Si algo falla se informa en un mensaje y el formulario queda abierto para corregir.</p>
 * <p>Colabora con {@code CategoriaService} y {@code ProveedorService} (listas de los combos y alta
 * rápida). Avisa a la pantalla que lo abrió mediante {@link ProductoEditCallback}. No tiene botón
 * "Cancelar": se cierra con la X de la ventana. Atajos: Alt + la letra subrayada de cada etiqueta
 * y de los botones.</p>
 */
public class ProductoEditFrame extends JDialog {
    
    /**
     * Canal de aviso hacia la pantalla que abrió el formulario, para que se refresque.
     * El que implementa decide qué hacer en cada caso (normalmente, recargar su tabla o sus combos).
     */
    public interface ProductoEditCallback {
        /** Se llama después de guardar el producto con éxito. */
        void onProductoGuardado(Producto producto);
        /** Pensado para avisar que se creó una categoría desde el botón "+". */
        void onCategoriaCreada();
        /** Pensado para avisar que se creó un proveedor desde el botón "+". */
        void onProveedorCreado();
    }
    
    private final ProductoService productoService;
    private final CategoriaService categoriaService;
    private final ProveedorService proveedorService;
    
    // Producto que se edita; null cuando el formulario se abrió para un alta.
    private final Producto producto;
    // Stock que mostraba el producto al abrir el formulario. Al guardar, el service lo compara
    // con la base para no pisar ventas o compras hechas mientras el formulario estaba abierto.
    private final Integer stockAlAbrir;
    // Usuario logueado: el service lo usa para verificar permisos y registrar la auditoría.
    private final Usuario usuarioActual;
    // Queda en true cuando el guardado terminó bien.
    private boolean saved = false;
    // Quien quiere enterarse de lo que pasó en el formulario (puede ser null).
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
    private JButton btnLimpiar; // Va a la izquierda, lejos de Guardar, para no apretarlo por error
    private JButton btnNuevaCategoria;
    private JButton btnNuevoProveedor;
    
    /**
     * Arma el formulario y lo centra respecto de la ventana madre.
     *
     * @param parent   ventana sobre la que se centra y de la que depende el diálogo modal
     * @param producto producto a editar, o {@code null} para crear uno nuevo (cambia el título y
     *                 los valores iniciales de los campos)
     * @param usuario  usuario logueado, usado para permisos y auditoría al guardar
     */
    public ProductoEditFrame(Window parent, Producto producto, Usuario usuario) {
        super(parent, producto == null ? "Nuevo Producto" : "Editar Producto", ModalityType.APPLICATION_MODAL);
        this.producto = producto;
        this.stockAlAbrir = (producto != null) ? producto.getStockActual() : null;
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
    
    /** Crea los campos y botones, con sus atajos de teclado (mnemónicos) y nombres para lectores de pantalla. */
    private void initializeComponents() {
        txtCodigoBarras = new JTextField(20);
        txtNombre = new JTextField(30);
        txtPrecioVenta = new JTextField(15);
        txtPrecioCompra = new JTextField(15);
        txtStockActual = new JTextField(15);
        txtStockMinimo = new JTextField(15);
        txtFechaVencimiento = new JTextField(10);
        txtFechaVencimiento.setToolTipText("dd/MM/yyyy");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(txtStockMinimo, "Stock mínimo");
        
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        chkControlaVencimiento = new JCheckBox("Controla Vencimiento");
        chkControlaVencimiento.setMnemonic(java.awt.event.KeyEvent.VK_R);
        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(java.awt.event.KeyEvent.VK_T);
        chkActivo.setSelected(true);   // un producto nuevo nace activo
        
        // Botones
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(java.awt.event.KeyEvent.VK_G);
        
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(java.awt.event.KeyEvent.VK_L);
        
        btnNuevaCategoria = new JButton("+");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnNuevaCategoria, "Nueva categoría");
        btnNuevaCategoria.setMargin(new Insets(2, 4, 2, 4));
        btnNuevoProveedor = new JButton("+");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnNuevoProveedor, "Nuevo proveedor");
        btnNuevoProveedor.setMargin(new Insets(2, 4, 2, 4));
    }
    
    /** Distribuye los campos en una grilla de dos columnas (etiqueta y campo) y los botones abajo. */
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel panelForm = new JPanel(new GridBagLayout());
        panelForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Filas del formulario (GridBagLayout)
        // 0: Código
        gbc.gridx = 0; gbc.gridy = 0;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Código Barras (*):", txtCodigoBarras, java.awt.event.KeyEvent.VK_C), gbc);
        gbc.gridx = 1;
        panelForm.add(txtCodigoBarras, gbc);
        
        // 1: Nombre
        gbc.gridx = 0; gbc.gridy = 1;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Nombre (*):", txtNombre, java.awt.event.KeyEvent.VK_N), gbc);
        gbc.gridx = 1;
        panelForm.add(txtNombre, gbc);
        
        // 2: Categoría
        gbc.gridx = 0; gbc.gridy = 2;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Categoría:", cmbCategoria, java.awt.event.KeyEvent.VK_A), gbc);
        gbc.gridx = 1;
        JPanel pnlCat = new JPanel(new BorderLayout(5, 0));
        pnlCat.add(cmbCategoria, BorderLayout.CENTER);
        pnlCat.add(btnNuevaCategoria, BorderLayout.EAST);
        panelForm.add(pnlCat, gbc);
        
        // 3: Proveedor
        gbc.gridx = 0; gbc.gridy = 3;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Proveedor:", cmbProveedor, java.awt.event.KeyEvent.VK_P), gbc);
        gbc.gridx = 1;
        JPanel pnlProv = new JPanel(new BorderLayout(5, 0));
        pnlProv.add(cmbProveedor, BorderLayout.CENTER);
        pnlProv.add(btnNuevoProveedor, BorderLayout.EAST);
        panelForm.add(pnlProv, gbc);
        
        // 4: Precio Venta
        gbc.gridx = 0; gbc.gridy = 4;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Precio Venta (*):", txtPrecioVenta, java.awt.event.KeyEvent.VK_V), gbc);
        gbc.gridx = 1;
        panelForm.add(txtPrecioVenta, gbc);

        // 5: Precio Costo
        gbc.gridx = 0; gbc.gridy = 5;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Precio Costo:", txtPrecioCompra, java.awt.event.KeyEvent.VK_O), gbc);
        gbc.gridx = 1;
        panelForm.add(txtPrecioCompra, gbc);

        // 6: Stocks
        gbc.gridx = 0; gbc.gridy = 6;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Stock Actual / Mín:", txtStockActual, java.awt.event.KeyEvent.VK_S), gbc);
        gbc.gridx = 1;
        JPanel pnlStock = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlStock.add(txtStockActual);
        pnlStock.add(new JLabel(" / "));
        pnlStock.add(txtStockMinimo);
        panelForm.add(pnlStock, gbc);

        // 7: Vencimiento
        gbc.gridx = 0; gbc.gridy = 7;
        panelForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Vencimiento (dd/MM/yyyy):", txtFechaVencimiento, java.awt.event.KeyEvent.VK_E), gbc);
        gbc.gridx = 1;
        JPanel pnlVenc = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlVenc.add(txtFechaVencimiento);
        pnlVenc.add(chkControlaVencimiento);
        panelForm.add(pnlVenc, gbc);

        // 8: Activo
        gbc.gridx = 1; gbc.gridy = 8;
        panelForm.add(chkActivo, gbc);
        
        // Panel de botones
        JPanel panelBtn = new JPanel(new BorderLayout());
        panelBtn.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        panelBtn.add(btnLimpiar, BorderLayout.WEST);   // Limpiar a la izquierda
        panelBtn.add(btnGuardar, BorderLayout.EAST);   // Guardar a la derecha
        // Sin botón Cancelar: se cierra con la X de la ventana

        add(panelForm, BorderLayout.CENTER);
        add(panelBtn, BorderLayout.SOUTH);
    }
    
    /**
     * Conecta los botones y la casilla "Controla Vencimiento": solo tildada se habilita el campo de
     * fecha. El campo arranca deshabilitado y {@code loadData} lo habilita si el producto ya controlaba
     * vencimiento.
     */
    private void setupEvents() {
        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());
        btnNuevaCategoria.addActionListener(this::handleNuevaCategoria);
        btnNuevoProveedor.addActionListener(this::handleNuevoProveedor);
        
        chkControlaVencimiento.addActionListener(e -> txtFechaVencimiento.setEnabled(chkControlaVencimiento.isSelected()));
        txtFechaVencimiento.setEnabled(false); // Inicialmente deshabilitado
    }
    
    /**
     * Carga los combos y, si se está editando, vuelca los datos del producto en los campos.
     *
     * Si el producto no tiene precio de costo se muestra "0.00". Para un alta se proponen valores
     * iniciales: stock 0, mínimo 5 y precios en 0.00.
     */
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
    
    /**
     * Valida, arma y guarda el producto.
     *
     * <ul>
     *   <li>1) Obligatorios en pantalla: nombre, precio de venta y código de barras.</li>
     *   <li>2) Nombre repetido: consulta al service excluyendo al propio producto cuando se edita (si no,
     *       siempre chocaría consigo mismo).</li>
     *   <li>3) Armado y guardado con {@code createProductoFromForm} y {@code ProductoService.save}.</li>
     *   <li>4) Si salió bien: avisa al callback, muestra confirmación y cierra el diálogo.</li>
     * </ul>
     * Errores: los datos inválidos ({@code IllegalArgumentException}) se muestran como advertencia de
     * validación; la falta de permiso con el aviso de permisos; cualquier otra falla (por ejemplo, la
     * base de datos) como error de la operación. En todos los casos el formulario queda abierto.
     */
    private void handleGuardar(ActionEvent e) {
        try {
            // ── Obligatorios ────────────────────────────────────────────────
            //
            // Solo tres, por dos motivos distintos:
            //
            // NOMBRE y PRECIO VENTA son los que exige ProductoService y los únicos NOT NULL de la
            // tabla: el producto no existe sin ellos.
            //
            // CÓDIGO DE BARRAS es obligatorio por una REGLA DEL NEGOCIO, no por una restricción
            // técnica (ni el Service ni la columna lo piden): el POS vende con lector, y un
            // producto sin código obliga al cajero a buscarlo a mano en cada venta. No debe
            // quitarse "para emparejar con el Service".
            //
            // Categoría, Proveedor, Precio Costo y Stock actual/mínimo son opcionales: son NULL-ables
            // en la base y el Service no los exige. Así esta pantalla no es más estricta que el alta
            // rápida (ProductoRapidoDialog): un producto creado desde el POS sin proveedor
            // ("(ninguno)") se puede volver a guardar aquí sin inventarle uno.
            // createProductoFromForm() tolera los vacíos (código → null, costo → ZERO).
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
            productoService.save(prodToSave, stockAlAbrir, usuarioActual);
            
            saved = true;
            if (callback != null) callback.onProductoGuardado(prodToSave);
            
            com.kiosco.ui.soporte.Avisos.exito(this, "Producto guardado correctamente.");
            dispose();
            
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el producto", ex);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el producto", ex);
        }
    }
    
    /**
     * Convierte el texto de un campo de stock a entero. Vacío vale 0; si tiene texto debe ser un entero,
     * y si no, {@code Integer.parseInt} lanza {@code NumberFormatException}, que quien llama traduce a
     * un mensaje para el usuario.
     */
    private int enteroOCero(String texto) {
        String t = texto == null ? "" : texto.trim();
        return t.isEmpty() ? 0 : Integer.parseInt(t);
    }

    /**
     * Construye el {@code Producto} a guardar con lo escrito en el formulario.
     *
     * Si se está editando, modifica el mismo objeto recibido (conserva su id, de modo que el guardado
     * actualiza en vez de insertar); si no, crea uno nuevo. Reglas:
     * <ul>
     *   <li>Los precios aceptan coma o punto decimal y se guardan como {@code BigDecimal}, el tipo
     *       exacto para dinero (con {@code double} aparecerían errores de redondeo). El costo vacío vale
     *       cero.</li>
     *   <li>El stock debe ser entero y no negativo; el mínimo vacío vale 0.</li>
     *   <li>La fecha de vencimiento solo se toma si está tildado "Controla Vencimiento" y tiene
     *       texto, en formato dd/MM/yyyy; en otro caso queda en {@code null}.</li>
     *   <li>El producto siempre se marca como que controla stock.</li>
     * </ul>
     *
     * @throws IllegalArgumentException si algún precio, el stock o la fecha no son válidos, con el
     *                                  mensaje que se le muestra al usuario
     */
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
        
        // Un stock vacío entra como 0, igual que en el alta rápida.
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
        p.setControlaStock(true); // desde este formulario el producto siempre lleva control de stock
        
        return p;
    }
    
    /** Deja el formulario con los mismos valores iniciales de un alta (incluido Activo tildado). */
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
        // "Limpiar" también restablece Activo al valor con el que arranca el formulario (tildado):
        // si no, tras editar un producto inactivo el próximo alta nacería inactiva sin pedirlo.
        chkActivo.setSelected(true);
    }
    
    // Auxiliares
    /**
     * Vuelve a leer categorías y proveedores desde la base y recarga los dos combos. El primer ítem de
     * cada combo es {@code null} (sin categoría / sin proveedor), porque ambos datos son opcionales.
     * Se llama al abrir y después de crear una categoría o proveedor con los botones "+".
     */
    public void refrescarCombos() {
        try {
            cmbCategoria.removeAllItems(); cmbCategoria.addItem(null);
            for(Categoria c : categoriaService.findAll()) cmbCategoria.addItem(c);
            
            cmbProveedor.removeAllItems(); cmbProveedor.addItem(null);
            for(Proveedor p : proveedorService.findAll()) cmbProveedor.addItem(p);
        } catch (Exception e) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "las categorias y proveedores", e);
        }
    }
    
    /** Selecciona en el combo la categoría o proveedor con ese id; si el id es null o no está, no cambia nada. */
    private void seleccionarItemPorId(JComboBox<?> combo, Integer id) {
        if (id == null) return;
        for (int i=0; i<combo.getItemCount(); i++) {
            Object item = combo.getItemAt(i);
            if (item instanceof Categoria && ((Categoria)item).getId().equals(id)) { combo.setSelectedIndex(i); return; }
            if (item instanceof Proveedor && ((Proveedor)item).getId().equals(id)) { combo.setSelectedIndex(i); return; }
        }
    }
    
    /** Registra quién será avisado cuando se guarde el producto. */
    public void setCallback(ProductoEditCallback callback) { this.callback = callback; }
    
    // Botones "+"
    /**
     * Abre el diálogo de categoría, la guarda con {@code CategoriaService.save} y recarga los combos
     * para que aparezca. Ese guardado exige el permiso {@code CATEGORIAS_GESTION} (distinto del de
     * productos) y deja auditoría; si el usuario no lo tiene, se informa el error. Al guardar avisa al callback
     * ({@code onCategoriaCreada}) para que la pantalla de productos actualice su filtro de categorías.
     */
    private void handleNuevaCategoria(ActionEvent e) {
        CategoriaDialog dialog = new CategoriaDialog(this, "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                refrescarCombos();
                if (callback != null) callback.onCategoriaCreada();
            } catch (Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar la categoria", ex);
            }
        }
    }
    /**
     * Igual que la categoría, pero con el diálogo de proveedor y {@code ProveedorService.save}, que exige
     * el permiso {@code PROVEEDORES_GESTION}. Al guardar avisa al callback ({@code onProveedorCreado}).
     */
    private void handleNuevoProveedor(ActionEvent e) {
        ProveedorDialog dialog = new ProveedorDialog(this, "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                refrescarCombos();
                if (callback != null) callback.onProveedorCreado();
            } catch (Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el proveedor", ex);
            }
        }
    }
}