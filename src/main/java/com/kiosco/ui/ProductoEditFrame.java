package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Fechas;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Formulario completo para crear o editar un producto. Es un diálogo modal: mientras está abierto no
 * se puede usar el resto de la aplicación. Si recibe un producto lo edita; si recibe null
 * arranca vacío para dar de alta uno nuevo.
 *
 * Campos: código de barras, nombre, categoría, proveedor, precio de venta, precio de costo, stock
 * actual y mínimo, vencimiento (opcional) y estado activo. Los botones "+" junto a categoría y
 * proveedor permiten crear una al vuelo sin salir del formulario.
 *
 * Flujo al guardar: 1) la pantalla valida lo obligatorio y que el nombre no esté repetido, 2) arma el
 * Producto con los datos del formulario, 3) lo entrega a ProductoService.save, que exige
 * el permiso PRODUCTOS_GESTION, vuelve a validar, guarda en una transacción (EntityManager de
 * JPA: o se graba todo o no se graba nada) y deja registrado el movimiento de stock y la auditoría.
 * Si algo falla se informa en un mensaje y el formulario queda abierto para corregir.
 *
 * Colabora con CategoriaService y ProveedorService (listas de los combos y alta
 * rápida). Avisa a la pantalla que lo abrió mediante ProductoEditCallback. No tiene botón
 * "Cancelar": se cierra con la X de la ventana. Atajos: Alt + la letra subrayada de cada etiqueta
 * y de los botones.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ProductoEditFrame: Arma el formulario y lo centra respecto de la ventana madre.
 * LÓGICA (lo que hace la pantalla):
 * - agregarFila: Agrega en la fila indicada la etiqueta (columna 0) y su campo (columna 1).
 * - conectarEventos: Conecta los botones y la casilla "Controla Vencimiento": solo tildada se
 *   habilita el campo de fecha.
 * - cargarDatos: Carga los combos y, si se está editando, vuelca los datos del producto en los
 *   campos.
 * - confirmaVentaAPerdida: Si el precio de venta es menor que el de costo, pregunta antes de
 *   guardar.
 * - preciosMayoresACero: Marca en rojo el precio de venta o de costo que valga 0 o menos (el
 *   service exige los dos mayores a cero) y avisa.
 * - guardarProducto: Botón Guardar: marca en rojo lo que falta, arma el producto y lo guarda con
 *   ProductoService.
 * - enteroOCero: Convierte el texto de un campo de stock a entero.
 * - armarProductoDelFormulario: Construye el Producto a guardar con lo escrito en el formulario.
 * - limpiarCampos: Deja el formulario con los mismos valores iniciales de un alta (incluido Activo
 *   tildado).
 * - refrescarCombos: Vuelve a leer categorías y proveedores desde la base y recarga los dos
 *   combos.
 * - seleccionarOAgregar: Deja seleccionada la categoría o proveedor que ya tiene el producto.
 * - setCallback: Registra quién será avisado cuando se guarde el producto.
 * - crearCategoria: Abre el diálogo de categoría, la guarda con CategoriaService.save y recarga
 *   los combos para que aparezca.
 * - crearProveedor: Igual que la categoría, pero con el diálogo de proveedor y
 *   ProveedorService.save, que exige el permiso PROVEEDORES_GESTION.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los campos y botones, con sus atajos de teclado (mnemónicos) y nombres
 *   para lectores de pantalla.
 * - ubicarComponentes: Distribuye los campos en una grilla de dos columnas (etiqueta y campo) y
 *   los botones abajo.
 * - conBotonAlLado: Combo que ocupa el ancho, con el botón "+" para dar de alta uno nuevo a su
 *   derecha.
 */
public class ProductoEditFrame extends JDialog {
    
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
     * @param parent ventana sobre la que se centra y de la que depende el diálogo modal
     * @param producto producto a editar, o null para crear uno nuevo (cambia el título y
     * los valores iniciales de los campos)
     * @param usuario usuario logueado, usado para permisos y auditoría al guardar
     */
    public ProductoEditFrame(Window parent, Producto producto, Usuario usuario) {
        super(parent, producto == null ? "Nuevo Producto" : "Editar Producto", ModalityType.APPLICATION_MODAL);
        this.producto = producto;
        this.stockAlAbrir = (producto != null) ? producto.getStockActual() : null;
        this.usuarioActual = usuario;
        
        this.productoService = new ProductoService();
        this.categoriaService = new CategoriaService();
        this.proveedorService = new ProveedorService();
        
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        cargarDatos();
        
        pack(); // Ajusta el tamaño al contenido
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Agrega en la fila indicada la etiqueta (columna 0) y su campo (columna 1). */
    private static void agregarFila(JPanel form, GridBagConstraints ubicacion, int fila, JComponent etiqueta, JComponent campo) {
        ubicacion.gridx = 0; ubicacion.gridy = fila;
        form.add(etiqueta, ubicacion);
        ubicacion.gridx = 1;
        form.add(campo, ubicacion);
    }
    
    /**
     * Conecta los botones y la casilla "Controla Vencimiento": solo tildada se habilita el campo de
     * fecha. El campo arranca deshabilitado y cargarDatos lo habilita si el producto ya controlaba
     * vencimiento.
     */
    private void conectarEventos() {
        btnGuardar.addActionListener(this::guardarProducto);
        btnLimpiar.addActionListener(e -> limpiarCampos());
        btnNuevaCategoria.addActionListener(this::crearCategoria);
        btnNuevoProveedor.addActionListener(this::crearProveedor);
        
        chkControlaVencimiento.addActionListener(e -> txtFechaVencimiento.setEnabled(chkControlaVencimiento.isSelected()));
        txtFechaVencimiento.setEnabled(false); // Inicialmente deshabilitado
    }
    
    /**
     * Carga los combos y, si se está editando, vuelca los datos del producto en los campos.
     *
     * Si el producto no tiene precio de costo se muestra "0.00". Para un alta se proponen valores
     * iniciales: stock 0, mínimo 5 y precios en 0.00.
     */
    private void cargarDatos() {
        refrescarCombos();
        
        if (producto != null) {
            txtCodigoBarras.setText(producto.getCodigoBarras());
            txtNombre.setText(producto.getNombre());
            seleccionarOAgregar(cmbCategoria, producto.getCategoria());
            seleccionarOAgregar(cmbProveedor, producto.getProveedor());
            txtPrecioVenta.setText(producto.getPrecioVenta().toString());
            txtPrecioCompra.setText(producto.getPrecioCompra() != null ? producto.getPrecioCompra().toString() : "");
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
            // Precios vacíos y no "0.00": así, si no se completan, se marcan en rojo al guardar.
            txtPrecioVenta.setText("");
            txtPrecioCompra.setText("");
        }
    }
    
    /**
     * Valida, arma y guarda el producto.
     *
     * - 1) Obligatorios en pantalla: nombre, precio de venta y código de barras.
     * - 2) Nombre repetido: consulta al service excluyendo al propio producto cuando se edita (si no,
     *   siempre chocaría consigo mismo).
     * - 3) Armado y guardado con armarProductoDelFormulario y ProductoService.save.
     * - 4) Si salió bien: avisa al callback, muestra confirmación y cierra el diálogo.
     * Errores: los datos inválidos (IllegalArgumentException) se muestran como advertencia de
     * validación; la falta de permiso con el aviso de permisos; cualquier otra falla (por ejemplo, la
     * base de datos) como error de la operación. En todos los casos el formulario queda abierto.
     */
    /**
     * Si el precio de venta es menor que el de costo, pregunta antes de guardar. No se prohíbe
     * (puede ser una liquidación a propósito), pero casi siempre es un error de tipeo y vender
     * así es perder plata en cada unidad. Es un aviso de la pantalla, no una regla del service.
     *
     * @return true si se puede seguir guardando
     */
    private boolean confirmaVentaAPerdida(Producto producto) {
        if (producto.getPrecioCompra() == null || producto.getPrecioVenta() == null
                || producto.getPrecioVenta().compareTo(producto.getPrecioCompra()) >= 0) {
            return true;
        }
        int respuesta = JOptionPane.showConfirmDialog(this,
            "El precio de venta (" + Formato.moneda(producto.getPrecioVenta()) + ") es menor que el de costo ("
                + Formato.moneda(producto.getPrecioCompra()) + "):\nse pierde plata en cada unidad que se venda.\n\n"
                + "¿Guardar igual?",
            "Precio de venta menor que el costo", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        return respuesta == JOptionPane.YES_OPTION;
    }

    /**
     * Marca en rojo el precio de venta o de costo que valga 0 o menos (el service exige los dos
     * mayores a cero) y avisa. Un texto que no es número lo deja pasar: ese error lo informa
     * el armado del producto con su propio mensaje.
     *
     * @return true si los dos son mayores a cero
     */
    private boolean preciosMayoresACero() {
        boolean ok = true;
        for (JTextField campo : new JTextField[] {txtPrecioVenta, txtPrecioCompra}) {
            try {
                if (Formato.parsearImporte(campo.getText()).signum() <= 0) {
                    Formularios.marcarError(campo, "Debe ser mayor a cero.");
                    ok = false;
                } else if ("Debe ser mayor a cero.".equals(campo.getToolTipText())) {
                    Formularios.marcarError(campo, null);   // ya se corrigió
                }
            } catch (NumberFormatException noEsNumero) {
                // lo informa armarProductoDelFormulario()
            }
        }
        if (!ok) Avisos.advertencia(this, "Los precios de venta y de costo deben ser mayores a cero.");
        return ok;
    }

    /** Botón Guardar: marca en rojo lo que falta, arma el producto y lo guarda con ProductoService. */
    private void guardarProducto(ActionEvent e) {
        // Todos los obligatorios vacíos en rojo de una vez (el detalle de cada regla lo da el service).
        if (!Formularios.completos(this, txtCodigoBarras, txtNombre, cmbCategoria, txtPrecioVenta, txtPrecioCompra)) return;
        // Un precio en 0 tampoco sirve: se marca en rojo igual que uno vacío.
        if (!preciosMayoresACero()) return;
        try {
            // ── Obligatorios ────────────────────────────────────────────────
            //
            // NOMBRE, PRECIO DE VENTA, CATEGORÍA y PRECIO DE COSTO los exige ProductoService (este
            // último mayor a cero), así que valen también para el alta rápida.
            //
            // CÓDIGO DE BARRAS es obligatorio por una REGLA DEL NEGOCIO de esta pantalla: el POS
            // vende con lector, y un producto sin código obliga al cajero a buscarlo a mano en
            // cada venta. No debe quitarse "para emparejar con el Service".
            //
            // Proveedor y Stock actual/mínimo son opcionales: a veces se compra en el súper, y el
            // stock arranca en 0. armarProductoDelFormulario() tolera los vacíos (código → null,
            // costo → ZERO, que el service rechaza con su mensaje).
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
            
            Producto prodToSave = armarProductoDelFormulario();
            if (!confirmaVentaAPerdida(prodToSave)) return;
            productoService.save(prodToSave, stockAlAbrir, usuarioActual);
            
            saved = true;
            if (callback != null) callback.alGuardarProducto(prodToSave);
            
            Avisos.exito(this, "Producto guardado correctamente.");
            dispose();
            
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.operacion(this, "guardar el producto", ex);
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el producto", ex);
        }
    }
    
    /**
     * Convierte el texto de un campo de stock a entero. Vacío vale 0; si tiene texto debe ser un entero,
     * y si no, Integer.parseInt lanza NumberFormatException, que quien llama traduce a
     * un mensaje para el usuario.
     */
    private int enteroOCero(String texto) {
        String recortado = texto == null ? "" : texto.trim();
        return recortado.isEmpty() ? 0 : Integer.parseInt(recortado);
    }

    /**
     * Construye el Producto a guardar con lo escrito en el formulario.
     *
     * Si se está editando, modifica el mismo objeto recibido (conserva su id, de modo que el guardado
     * actualiza en vez de insertar); si no, crea uno nuevo. Reglas:
     * - Los precios aceptan coma o punto decimal y se guardan como BigDecimal, el tipo
     *   exacto para dinero (con double aparecerían errores de redondeo). El costo vacío vale
     *   cero.
     * - El stock debe ser entero y no negativo; el mínimo vacío vale 0.
     * - La fecha de vencimiento solo se toma si está tildado "Controla Vencimiento" y tiene
     *   texto, en formato dd/MM/yyyy; en otro caso queda en null.
     * - El producto siempre se marca como que controla stock.
     *
     * @throws IllegalArgumentException si algún precio, el stock o la fecha no son válidos, con el
     * mensaje que se le muestra al usuario
     */
    private Producto armarProductoDelFormulario() {
        Producto aGuardar = (producto != null) ? producto : new Producto();
        
        aGuardar.setCodigoBarras(txtCodigoBarras.getText().trim().isEmpty() ? null : txtCodigoBarras.getText().trim());
        aGuardar.setNombre(txtNombre.getText().trim());
        aGuardar.setCategoria((Categoria) cmbCategoria.getSelectedItem());
        aGuardar.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
        
        // Parseos seguros
        try {
            aGuardar.setPrecioVenta(Formato.parsearImporte(txtPrecioVenta.getText()));
        } catch (Exception e) { throw new IllegalArgumentException("Precio inválido"); }

        try {
            String costo = txtPrecioCompra.getText().trim();
            aGuardar.setPrecioCompra(costo.isEmpty() ? BigDecimal.ZERO : Formato.parsearImporte(costo));
        } catch (Exception e) { throw new IllegalArgumentException("Precio de costo inválido"); }
        
        // Un stock vacío entra como 0, igual que en el alta rápida.
        int stockActual, stockMinimo;
        try {
            stockActual = enteroOCero(txtStockActual.getText());
            stockMinimo = enteroOCero(txtStockMinimo.getText());
        } catch (Exception e) { throw new IllegalArgumentException("Stock debe ser entero"); }

        if (stockActual < 0)
            throw new IllegalArgumentException("El stock actual no puede ser negativo.");

        aGuardar.setStockActual(stockActual);
        aGuardar.setStockMinimo(stockMinimo);
        
        // Fecha
        aGuardar.setControlaVencimiento(chkControlaVencimiento.isSelected());
        if (chkControlaVencimiento.isSelected() && !txtFechaVencimiento.getText().trim().isEmpty()) {
            // Fechas.leerFecha rechaza un día que no existe (31/02) en vez de corregirlo sin avisar,
            // y acepta "1/3/2027" igual que el resto del sistema (diagnóstico R2-13).
            aGuardar.setFechaVencimiento(Fechas.leerFecha(txtFechaVencimiento.getText()));
        } else {
            aGuardar.setFechaVencimiento(null);
        }
        
        aGuardar.setActivo(chkActivo.isSelected());
        aGuardar.setControlaStock(true); // desde este formulario el producto siempre lleva control de stock
        
        return aGuardar;
    }
    
    /** Deja el formulario con los mismos valores iniciales de un alta (incluido Activo tildado). */
    private void limpiarCampos() {
        txtCodigoBarras.setText("");
        txtNombre.setText("");
        txtPrecioVenta.setText("");
        txtPrecioCompra.setText("");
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
     * cada combo es null (sin categoría / sin proveedor), porque ambos datos son opcionales.
     * Se llama al abrir y después de crear una categoría o proveedor con los botones "+".
     */
    public void refrescarCombos() {
        try {
            cmbCategoria.removeAllItems(); cmbCategoria.addItem(null);
            for(Categoria categoria : categoriaService.findActivas()) cmbCategoria.addItem(categoria);
            
            cmbProveedor.removeAllItems(); cmbProveedor.addItem(null);
            for(Proveedor proveedor : proveedorService.findActivos()) cmbProveedor.addItem(proveedor);
        } catch (Exception e) {
            UiErrores.carga(this, "las categorias y proveedores", e);
        }
    }
    
    /**
     * Deja seleccionada la categoría o proveedor que ya tiene el producto. El combo ofrece solo
     * los activos; si el del producto fue desactivado, se lo agrega para este producto, así
     * guardar la ficha no se lo cambia sin que nadie lo vea. Las entidades se comparan por id.
     */
    private static <T> void seleccionarOAgregar(JComboBox<T> combo, T actual) {
        if (actual == null) return;
        boolean esta = false;
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (actual.equals(combo.getItemAt(i))) esta = true;
        }
        if (!esta) combo.addItem(actual);
        combo.setSelectedItem(actual);
    }
    
    /** Registra quién será avisado cuando se guarde el producto. */
    public void setCallback(ProductoEditCallback callback) { this.callback = callback; }
    
    // Botones "+"
    /**
     * Abre el diálogo de categoría, la guarda con CategoriaService.save y recarga los combos
     * para que aparezca. Ese guardado exige el permiso CATEGORIAS_GESTION (distinto del de
     * productos) y deja auditoría; si el usuario no lo tiene, se informa el error. Al guardar avisa al callback
     * (alCrearCategoria) para que la pantalla de productos actualice su filtro de categorías.
     */
    private void crearCategoria(ActionEvent e) {
        CategoriaDialog dialog = new CategoriaDialog(this, "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                refrescarCombos();
                if (callback != null) callback.alCrearCategoria();
            } catch (Exception ex) {
                UiErrores.operacion(this, "guardar la categoria", ex);
            }
        }
    }
    /**
     * Igual que la categoría, pero con el diálogo de proveedor y ProveedorService.save, que exige
     * el permiso PROVEEDORES_GESTION. Al guardar avisa al callback (alCrearProveedor).
     */
    private void crearProveedor(ActionEvent e) {
        ProveedorDialog dialog = new ProveedorDialog(this, "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                refrescarCombos();
                if (callback != null) callback.alCrearProveedor();
            } catch (Exception ex) {
                UiErrores.operacion(this, "guardar el proveedor", ex);
            }
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Crea los campos y botones, con sus atajos de teclado (mnemónicos) y nombres para lectores de pantalla. */
    private void construirPantalla() {
        txtCodigoBarras = new JTextField(20);
        txtNombre = new JTextField(30);
        txtPrecioVenta = new JTextField(15);
        txtPrecioCompra = new JTextField(15);
        txtStockActual = new JTextField(15);
        txtStockMinimo = new JTextField(15);
        txtFechaVencimiento = new JTextField(10);
        txtFechaVencimiento.setToolTipText("dd/MM/yyyy");
        Accesibilidad.nombreExplicito(txtStockMinimo, "Stock mínimo");
        
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        chkControlaVencimiento = new JCheckBox("Controla Vencimiento");
        chkControlaVencimiento.setMnemonic(KeyEvent.VK_R);
        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(KeyEvent.VK_T);
        chkActivo.setSelected(true);   // un producto nuevo nace activo
        
        // Botones
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        
        btnNuevaCategoria = new JButton("+");
        Accesibilidad.nombreExplicito(btnNuevaCategoria, "Nueva categoría");
        btnNuevaCategoria.setMargin(new Insets(2, 4, 2, 4));
        btnNuevoProveedor = new JButton("+");
        Accesibilidad.nombreExplicito(btnNuevoProveedor, "Nuevo proveedor");
        btnNuevoProveedor.setMargin(new Insets(2, 4, 2, 4));
    }
    
    /** Distribuye los campos en una grilla de dos columnas (etiqueta y campo) y los botones abajo. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        JPanel panelForm = new JPanel(new GridBagLayout());
        panelForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // Filas del formulario (GridBagLayout)
        agregarFila(panelForm, ubicacion, 0, Accesibilidad.etiqueta("Código Barras (*):", txtCodigoBarras, KeyEvent.VK_C), txtCodigoBarras);
        agregarFila(panelForm, ubicacion, 1, Accesibilidad.etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N), txtNombre);
        agregarFila(panelForm, ubicacion, 2, Accesibilidad.etiqueta("Categoría (*):", cmbCategoria, KeyEvent.VK_A),
            conBotonAlLado(cmbCategoria, btnNuevaCategoria));
        agregarFila(panelForm, ubicacion, 3, Accesibilidad.etiqueta("Proveedor:", cmbProveedor, KeyEvent.VK_P),
            conBotonAlLado(cmbProveedor, btnNuevoProveedor));
        agregarFila(panelForm, ubicacion, 4, Accesibilidad.etiqueta("Precio Venta (*):", txtPrecioVenta, KeyEvent.VK_V), txtPrecioVenta);
        agregarFila(panelForm, ubicacion, 5, Accesibilidad.etiqueta("Precio Costo (*):", txtPrecioCompra, KeyEvent.VK_O), txtPrecioCompra);

        JPanel pnlStock = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlStock.add(txtStockActual);
        pnlStock.add(new JLabel(" / "));
        pnlStock.add(txtStockMinimo);
        agregarFila(panelForm, ubicacion, 6, Accesibilidad.etiqueta("Stock Actual / Mín:", txtStockActual, KeyEvent.VK_S), pnlStock);

        JPanel pnlVenc = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pnlVenc.add(txtFechaVencimiento);
        pnlVenc.add(chkControlaVencimiento);
        agregarFila(panelForm, ubicacion, 7, Accesibilidad.etiqueta("Vencimiento (dd/MM/yyyy):", txtFechaVencimiento, KeyEvent.VK_E), pnlVenc);

        // 8: Activo, debajo de los campos
        ubicacion.gridx = 1; ubicacion.gridy = 8;
        panelForm.add(chkActivo, ubicacion);

        // Panel de botones
        JPanel panelBtn = new JPanel(new BorderLayout());
        panelBtn.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        panelBtn.add(btnLimpiar, BorderLayout.WEST);   // Limpiar a la izquierda
        panelBtn.add(btnGuardar, BorderLayout.EAST);   // Guardar a la derecha
        // Sin botón Cancelar: se cierra con la X de la ventana

        add(panelForm, BorderLayout.CENTER);
        add(panelBtn, BorderLayout.SOUTH);
    }

    /** Combo que ocupa el ancho, con el botón "+" para dar de alta uno nuevo a su derecha. */
    private static JPanel conBotonAlLado(JComponent combo, JButton boton) {
        JPanel panel = new JPanel(new BorderLayout(5, 0));
        panel.add(combo, BorderLayout.CENTER);
        panel.add(boton, BorderLayout.EAST);
        return panel;
    }
    
    /**
     * Canal de aviso hacia la pantalla que abrió el formulario, para que se refresque.
     * El que implementa decide qué hacer en cada caso (normalmente, recargar su tabla o sus combos).
     */
    public interface ProductoEditCallback {
        /** Se llama después de guardar el producto con éxito. */
        void alGuardarProducto(Producto producto);
        /** Pensado para avisar que se creó una categoría desde el botón "+". */
        void alCrearCategoria();
        /** Pensado para avisar que se creó un proveedor desde el botón "+". */
        void alCrearProveedor();
    }
}