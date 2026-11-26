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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la ficha completa de un producto, para crearlo o editarlo.
//
// Ejemplo: "Nuevo Producto" → código 7791234567893, Helado palito frutilla, categoría Helados,
// venta $1.500, costo $1.000, stock 24, mínimo 10 → Guardar.
// Campos: código de barras, nombre, categoría, proveedor, precios, stock actual y mínimo,
// vencimiento (opcional) y "Activo". Los "+" al lado de categoría y proveedor crean uno sin salir.
// Al guardar:
// 1) La pantalla revisa lo obligatorio y que el nombre no se repita.
// 2) Arma el producto con lo escrito.
// 3) ProductoService.save revisa el permiso y las reglas, y guarda todo junto (producto,
//    movimiento de stock y Logs).
// Si algo falla, avisa y la ficha queda abierta. Se cierra con la X. Avisa a la pantalla que la
// abrió con ProductoEditCallback.
//
// Mapa del archivo:
// - ProductoEditFrame: Arma la ficha centrada.
// LÓGICA (lo que hace la pantalla):
// - agregarFila: Agrega una fila: la etiqueta a la izquierda y su campo a la derecha.
// - conectarEventos: Conecta los botones.
// - cargarDatos: Carga las listas y, si se edita, pone los datos del producto.
// - confirmaVentaAPerdida: Si el precio de venta es menor que el costo, pregunta "¿Guardar igual?"
//   (se perdería plata en cada unidad).
// - preciosMayoresACero: Marca en rojo el precio de venta o de costo que sea 0 o menos, y avisa.
// - guardarProducto: Botón "Guardar".
// - enteroOCero: Pasa un campo de stock a número.
// - armarProductoDelFormulario: Arma el producto con lo escrito.
// - limpiarCampos: Deja la ficha como para un producto nuevo (con "Activo" tildado).
// - refrescarCombos: Vuelve a leer categorías y proveedores y recarga las listas (al abrir y
//   después de crear uno con "+").
// - seleccionarOAgregar: Elige en la lista la categoría o el proveedor del producto.
// - setCallback: Quién se entera cuando se guarda (normalmente, la pantalla Productos).
// - crearCategoria: Botón "+" de categoría: abre CategoriaDialog, la guarda (pide
//   CATEGORIAS_GESTION) y recarga las listas.
// - crearProveedor: Botón "+" de proveedor: igual, con ProveedorDialog (pide PROVEEDORES_GESTION).
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los campos y botones, cada uno con su Alt+letra y su nombre para el
//   lector de pantalla.
// - ubicarComponentes: Acomoda la ficha en una grilla de 2 columnas (etiqueta y campo) y los
//   botones abajo.
// - conBotonAlLado: Un combo a lo ancho con el botón "+" a la derecha, para dar de alta uno nuevo.
//
// Quién lo usa: ProductManagementFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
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
    
    // Arma la ficha centrada. producto = el que se edita, o null para uno nuevo.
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

    // Agrega una fila: la etiqueta a la izquierda y su campo a la derecha.
    private static void agregarFila(JPanel form, GridBagConstraints ubicacion, int fila, JComponent etiqueta, JComponent campo) {
        ubicacion.gridx = 0; ubicacion.gridy = fila;
        form.add(etiqueta, ubicacion);
        ubicacion.gridx = 1;
        form.add(campo, ubicacion);
    }
    
    // Conecta los botones. La fecha de vencimiento se puede escribir solo si "Controla Vencimiento"
    // está tildado.
    private void conectarEventos() {
        btnGuardar.addActionListener(this::guardarProducto);
        btnLimpiar.addActionListener(e -> limpiarCampos());
        btnNuevaCategoria.addActionListener(this::crearCategoria);
        btnNuevoProveedor.addActionListener(this::crearProveedor);
        
        chkControlaVencimiento.addActionListener(e -> txtFechaVencimiento.setEnabled(chkControlaVencimiento.isSelected()));
        txtFechaVencimiento.setEnabled(false); // Inicialmente deshabilitado
    }
    
    // Carga las listas y, si se edita, pone los datos del producto.
    // Para uno nuevo: stock 0, mínimo 5 y precios vacíos (así, si no se completan, se marcan en rojo).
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
    
    // Si el precio de venta es menor que el costo, pregunta "¿Guardar igual?" (se perdería plata en
    // cada unidad). Ejemplo: venta $900, costo $1.000 → pregunta. Devuelve true si se puede guardar.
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

    // Marca en rojo el precio de venta o de costo que sea 0 o menos, y avisa. (Si no es un número, lo
    // avisa después el armado del producto.)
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

    // Botón "Guardar".
    // Ejemplo: sin código de barras → el campo en rojo (en esta pantalla es obligatorio: en Ventas se
    // vende con lector, y sin código habría que buscarlo a mano cada vez).
    // 1) Obligatorios vacíos en rojo: código, nombre, categoría y los dos precios (y que no sean 0).
    // 2) Que el nombre no se repita (sin contarse a sí mismo al editar).
    // 3) Arma el producto; si venta < costo, pregunta.
    // 4) ProductoService.save.
    // 5) Bien: avisa a quien la abrió, muestra "guardado" y cierra.
    // Dato mal cargado → aviso; sin permiso → aviso de permiso; falla de base → error. La ficha queda abierta.
    private void guardarProducto(ActionEvent e) {
        // 1) Obligatorios en rojo, todos de una vez.
        if (!Formularios.completos(this, txtCodigoBarras, txtNombre, cmbCategoria, txtPrecioVenta, txtPrecioCompra)) return;
        // Un precio en 0 tampoco sirve: se marca en rojo igual que uno vacío.
        if (!preciosMayoresACero()) return;
        try {
            // Proveedor y stock son opcionales (a veces se compra en el súper; el stock arranca en 0).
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

            // 2) ¿Nombre repetido?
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
    
    // Pasa un campo de stock a número. Vacío → 0; "abc" → error (quien llama muestra el mensaje).
    private int enteroOCero(String texto) {
        String recortado = texto == null ? "" : texto.trim();
        return recortado.isEmpty() ? 0 : Integer.parseInt(recortado);
    }

    // Arma el producto con lo escrito. Al editar cambia el mismo objeto (conserva su id); si no, uno nuevo.
    // - Precios con coma o punto, como BigDecimal (exacto para la plata). Costo vacío → 0.
    // - Stock entero y no negativo; vacío → 0.
    // - Vencimiento solo si "Controla Vencimiento" está tildado (dd/MM/yyyy; 31/02 se rechaza).
    // - Siempre controla stock.
    // Si un dato está mal, lanza un error con el mensaje para mostrar.
    private Producto armarProductoDelFormulario() {
        Producto aGuardar = (producto != null) ? producto : new Producto();
        
        aGuardar.setCodigoBarras(txtCodigoBarras.getText().trim().isEmpty() ? null : txtCodigoBarras.getText().trim());
        aGuardar.setNombre(txtNombre.getText().trim());
        aGuardar.setCategoria((Categoria) cmbCategoria.getSelectedItem());
        aGuardar.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
        
        // Precios.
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
            // Fechas.leerFecha rechaza un día que no existe (31/02) y acepta "1/3/2027".
            aGuardar.setFechaVencimiento(Fechas.leerFecha(txtFechaVencimiento.getText()));
        } else {
            aGuardar.setFechaVencimiento(null);
        }
        
        aGuardar.setActivo(chkActivo.isSelected());
        aGuardar.setControlaStock(true); // desde este formulario el producto siempre lleva control de stock
        
        return aGuardar;
    }
    
    // Deja la ficha como para un producto nuevo (con "Activo" tildado).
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
        // También "Activo": si no, después de editar uno inactivo, el siguiente nacería inactivo.
        chkActivo.setSelected(true);
    }
    
    // Auxiliares
    // Vuelve a leer categorías y proveedores y recarga las listas (al abrir y después de crear uno con
    // "+"). La primera opción es vacía; la categoría igual es obligatoria al guardar.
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
    
    // Elige en la lista la categoría o el proveedor del producto. Si estaba desactivado (no aparece
    // en la lista), se agrega solo para este producto, así guardar no se lo cambia sin que se vea.
    private static <T> void seleccionarOAgregar(JComboBox<T> combo, T actual) {
        if (actual == null) return;
        boolean esta = false;
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (actual.equals(combo.getItemAt(i))) esta = true;
        }
        if (!esta) combo.addItem(actual);
        combo.setSelectedItem(actual);
    }
    
    // Quién se entera cuando se guarda (normalmente, la pantalla Productos).
    public void setCallback(ProductoEditCallback callback) { this.callback = callback; }
    
    // Botones "+"
    // Botón "+" de categoría: abre CategoriaDialog, la guarda (pide CATEGORIAS_GESTION) y recarga las
    // listas. Avisa a quien abrió la ficha (alCrearCategoria).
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
    // Botón "+" de proveedor: igual, con ProveedorDialog (pide PROVEEDORES_GESTION). Avisa con alCrearProveedor.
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
    
    // Crea los campos y botones, cada uno con su Alt+letra y su nombre para el lector de pantalla.
    // "Activo" arranca marcado: un producto nuevo nace activo.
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
        
        // Botones.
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
    
    // Acomoda la ficha en una grilla de 2 columnas (etiqueta y campo) y los botones abajo.
    // Ejemplo:
    //   Código Barras (*): [7790895000997]
    //   Nombre (*): [Coca 500]
    //   Categoría (*): [Bebidas ▼][+]   Proveedor: [Distribuidora Sur ▼][+]
    //   Precio Venta (*): [1200]   Precio Costo (*): [800]
    //   Stock Actual / Mín: [10] [5]   Vencimiento (dd/MM/yyyy): [31/12/2026]
    //   [x] Activo
    //   [Limpiar] ............ [Guardar]
    // No hay "Cancelar": se cierra con la X. Los "+" dan de alta una categoría o un proveedor sin salir.
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        JPanel panelForm = new JPanel(new GridBagLayout());
        panelForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // Las filas del formulario.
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

        // Fila 8: Activo.
        ubicacion.gridx = 1; ubicacion.gridy = 8;
        panelForm.add(chkActivo, ubicacion);

        // Botones.
        JPanel panelBtn = new JPanel(new BorderLayout());
        panelBtn.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        panelBtn.add(btnLimpiar, BorderLayout.WEST);   // Limpiar a la izquierda
        panelBtn.add(btnGuardar, BorderLayout.EAST);   // Guardar a la derecha

        add(panelForm, BorderLayout.CENTER);
        add(panelBtn, BorderLayout.SOUTH);
    }

    // Un combo a lo ancho con el botón "+" a la derecha, para dar de alta uno nuevo. Ejemplo: [Bebidas ▼][+].
    private static JPanel conBotonAlLado(JComponent combo, JButton boton) {
        JPanel panel = new JPanel(new BorderLayout(5, 0));
        panel.add(combo, BorderLayout.CENTER);
        panel.add(boton, BorderLayout.EAST);
        return panel;
    }
    
    // Para avisarle a la pantalla que abrió la ficha qué pasó, así se refresca.
    // Ejemplo: Productos recarga su tabla en alGuardarProducto.
    public interface ProductoEditCallback {
        // Se llama después de guardar el producto con éxito.
        void alGuardarProducto(Producto producto);
        // Pensado para avisar que se creó una categoría desde el botón "+".
        void alCrearCategoria();
        // Pensado para avisar que se creó un proveedor desde el botón "+".
        void alCrearProveedor();
    }
}