package com.kiosco.ui;

import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProveedorService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Diálogo modal de alta mínima de producto, pensado para usarse en medio de otra tarea: cargar una
 * compra (NuevaCompraFrame) o atender una venta en el mostrador (PointOfSaleFrame).
 *
 * Este diálogo solo pide y valida los datos y arma un Producto en memoria; NO lo guarda.
 * Quien lo abre consulta isConfirmado() y getProducto() y lo entrega a
 * ProductoService.save, que exige el permiso PRODUCTOS_GESTION, valida de nuevo,
 * guarda y audita. Para los combos usa CategoriaService y ProveedorService.
 *
 * Existe aparte de ProductoEditFrame a propósito: ese formulario pide nueve campos, y en el
 * medio de cargar una compra eso implica abandonar la tarea. Acá se piden solo los datos que exige
 * ProductoService: nombre, precio de venta, precio de costo y categoría, más el código de
 * barras, que casi siempre se conoce en ese momento.
 *
 * Hay dos modos, según la fábrica con la que se cree:
 * - paraCompra: el proveedor viene dado por la compra y se muestra sin poder cambiarlo; el
 *   stock arranca en 0 porque la mercadería entra por esa misma compra, y ponerle stock acá la
 *   contaría dos veces.
 * - suelto: se puede elegir un proveedor (opcional) y hay que indicar el stock inicial.
 *
 * Lo que falte (stock mínimo, vencimiento) se completa después desde Productos, con el formulario
 * largo. Mientras tanto el producto se crea con mínimo 0 y activo.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ProductoRapidoDialog: Constructor privado: se usa a través de paraCompra o suelto, que fijan
 *   el modo.
 * LÓGICA (lo que hace la pantalla):
 * - paraCompra: Crea el diálogo en modo "desde una compra": el proveedor viene dado (el de la
 *   compra en curso) y el stock arranca en 0, porque la mercadería la suma esa misma compra.
 * - suelto: Alta suelta (por ejemplo desde el punto de venta): se puede elegir el proveedor
 *   (opcional, como en el resto del sistema) y hay que indicar con cuánto stock entra, porque no
 *   hay ninguna compra que lo cargue.
 * - agregarFila: Agrega una fila etiqueta + campo en la fila y y devuelve la fila siguiente.
 * - limpiarCampos: Vacía los campos y deja los valores iniciales (stock inicial en 0, primera
 *   categoría, sin proveedor).
 * - guardarProducto: Valida los datos y arma el Producto en memoria.
 * - isConfirmado: Indica si el usuario confirmó el alta; si es false, el producto no debe
 *   guardarse.
 * - getProducto: Devuelve el producto armado (todavía sin guardar en la base), o null si no se
 *   confirmó.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma el formulario.
 * - crearComboProveedor: Combo de proveedores.
 * - armarBotones: Barra inferior: Limpiar a la izquierda y Guardar (botón por defecto, con Enter)
 *   a la derecha.
 */
public class ProductoRapidoDialog extends JDialog {

    // Servicios usados solo para cargar las listas de los combos (categorías y proveedores).
    private final CategoriaService categoriaService = new CategoriaService();
    private final ProveedorService proveedorService =
        new ProveedorService();

    /** Proveedor impuesto por el contexto (la compra). Null si no hay contexto o la compra no tiene proveedor. */
    private final Proveedor proveedorFijo;
    /** true cuando se abre desde una compra: el stock lo va a poner esa compra. */
    private final boolean desdeCompra;

    private JTextField txtNombre;
    private JTextField txtCodigo;
    private JTextField txtPrecioVenta;
    private JTextField txtCosto;
    private JComboBox<Categoria> cmbCategoria;
    private JComboBox<Proveedor> cmbProveedor;   // solo si NO viene de una compra
    private JTextField txtStockInicial;          // idem

    // Producto armado al confirmar; null mientras no se haya guardado en el diálogo.
    private Producto producto;
    // true solo si el usuario completó la validación y apretó Guardar (no si cerró la ventana).
    private boolean confirmado = false;

    /** Constructor privado: se usa a través de paraCompra o suelto, que fijan el modo. */
    private ProductoRapidoDialog(Window parent, Proveedor proveedor, boolean desdeCompra) {
        super(parent, "Nuevo producto (alta rápida)", ModalityType.APPLICATION_MODAL);
        this.proveedorFijo = proveedor;
        this.desdeCompra = desdeCompra;
        construirPantalla();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Crea el diálogo en modo "desde una compra": el proveedor viene dado (el de la compra en curso) y
     * el stock arranca en 0, porque la mercadería la suma esa misma compra.
     *
     * @param parent ventana sobre la que se centra el diálogo
     * @param proveedor proveedor de la compra; puede ser null si la compra no tiene uno elegido
     * (se muestra "(sin proveedor)")
     */
    public static ProductoRapidoDialog paraCompra(Window parent, Proveedor proveedor) {
        return new ProductoRapidoDialog(parent, proveedor, true);
    }

    /**
     * Alta suelta (por ejemplo desde el punto de venta): se puede elegir el proveedor (opcional,
     * como en el resto del sistema) y hay que indicar con cuánto stock entra, porque no hay ninguna
     * compra que lo cargue.
     *
     * El stock inicial es necesario: VentaService.validarStockSuficiente rechaza la venta si
     * el stock quedaría negativo y solo exceptúa al administrador. Un producto creado en 0 no se
     * podría vender a nadie más.
     */
    public static ProductoRapidoDialog suelto(Window parent) {
        return new ProductoRapidoDialog(parent, null, false);
    }

    /** Agrega una fila etiqueta + campo en la fila y y devuelve la fila siguiente. */
    private static int agregarFila(JPanel form, GridBagConstraints g, int y, JComponent etiqueta, JComponent campo) {
        g.gridx = 0; g.gridy = y; form.add(etiqueta, g);
        g.gridx = 1; form.add(campo, g);
        return y + 1;
    }

    /** Vacía los campos y deja los valores iniciales (stock inicial en 0, primera categoría, sin proveedor). */
    private void limpiarCampos() {
        txtNombre.setText("");
        txtCodigo.setText("");
        txtPrecioVenta.setText("");
        txtCosto.setText("");
        if (cmbCategoria.getItemCount() > 0) cmbCategoria.setSelectedIndex(0);
        if (cmbProveedor != null) cmbProveedor.setSelectedIndex(0);   // "(ninguno)"
        if (txtStockInicial != null) txtStockInicial.setText("0");
        txtNombre.requestFocus();
    }

    /**
     * Valida los datos y arma el Producto en memoria. NO lo guarda en la base: quien abre el
     * diálogo decide cuándo persistirlo (con ProductoService.save), igual que hacen los demás
     * diálogos del sistema.
     *
     * - 1) El nombre no puede estar vacío.
     * - 2) El precio de venta debe ser un número (acepta coma o punto) mayor a cero. Se usa
     *   BigDecimal, el tipo exacto para dinero.
     * - 3) El precio de costo, igual, mayor a cero; y tiene que haber una categoría elegida.
     * - 4) Solo en el alta suelta: el stock inicial debe ser un entero no negativo.
     * - 5) Si todo es válido, arma el producto y cierra el diálogo; ante el primer error muestra el
     *   mensaje, vuelve el foco al campo y deja el diálogo abierto.
     * Valores que se fijan sin preguntar: mínimo 0 y producto activo. En modo compra el stock
     * queda en 0 y el proveedor es el de la compra.
     */
    private void guardarProducto() {
        if (!Formularios.completos(this, txtNombre, txtPrecioVenta, txtCosto, cmbCategoria)) return;
        String nombre = txtNombre.getText().trim();
        if (nombre.isEmpty()) {
            Avisos.advertencia(this, "El nombre es obligatorio.");
            txtNombre.requestFocus();
            return;
        }

        BigDecimal precio;
        try {
            precio = Formato.parsearImporte(txtPrecioVenta.getText());
        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "El precio de venta tiene que ser un número.");
            txtPrecioVenta.requestFocus();
            return;
        }
        if (precio.compareTo(BigDecimal.ZERO) <= 0) {
            Avisos.advertencia(this, "El precio de venta debe ser mayor a cero.");
            txtPrecioVenta.requestFocus();
            return;
        }

        // Costo obligatorio (decisión de Sofia, lo exige ProductoService): sin él la rentabilidad
        // no sirve. En una compra no se escribe dos veces: es el costo que se sugiere en su línea.
        BigDecimal costo;
        try {
            costo = Formato.parsearImporte(txtCosto.getText());
        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "El precio de costo tiene que ser un número.");
            txtCosto.requestFocus();
            return;
        }
        if (costo.compareTo(BigDecimal.ZERO) <= 0) {
            Avisos.advertencia(this, "El precio de costo debe ser mayor a cero.");
            txtCosto.requestFocus();
            return;
        }

        if (cmbCategoria.getSelectedItem() == null) {
            Avisos.advertencia(this, "La categoría es obligatoria. Si todavía no hay ninguna, "
                + "creala primero en Categorías.");
            cmbCategoria.requestFocus();
            return;
        }

        int stock = 0;
        if (!desdeCompra) {
            try {
                stock = Integer.parseInt(txtStockInicial.getText().trim());
            } catch (NumberFormatException ex) {
                Avisos.advertencia(this, "El stock inicial tiene que ser un número entero.");
                txtStockInicial.requestFocus();
                return;
            }
            if (stock < 0) {
                Avisos.advertencia(this, "El stock inicial no puede ser negativo.");
                txtStockInicial.requestFocus();
                return;
            }
        }

        Producto producto = new Producto();
        producto.setNombre(nombre);
        String cod = txtCodigo.getText().trim();
        producto.setCodigoBarras(cod.isEmpty() ? null : cod);
        producto.setPrecioVenta(precio);
        producto.setPrecioCompra(costo);
        producto.setCategoria((Categoria) cmbCategoria.getSelectedItem());
        producto.setProveedor(desdeCompra ? proveedorFijo : (Proveedor) cmbProveedor.getSelectedItem());
        producto.setStockActual(stock);
        producto.setStockMinimo(0);
        // Los mismos valores que pone la base por defecto. Sin esto quedaban en null: el producto no
        // controlaba stock y la pestaña Stock de Reportes fallaba al leer el vencimiento.
        producto.setControlaStock(true);
        producto.setControlaVencimiento(false);
        producto.setActivo(true);

        this.producto = producto;
        this.confirmado = true;
        dispose();
    }

    /** Indica si el usuario confirmó el alta; si es false, el producto no debe guardarse. */
    public boolean isConfirmado() { return confirmado; }

    /** Devuelve el producto armado (todavía sin guardar en la base), o null si no se confirmó. */
    public Producto getProducto() { return producto; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Arma el formulario. Los campos fijos son nombre, código, precio de venta y categoría. Según el
     * modo se agrega, para la compra, el proveedor como texto fijo; para el alta suelta, el combo de
     * proveedor (con "(ninguno)" como primera opción) y el campo de stock inicial. Enter equivale a
     * Guardar (botón por defecto).
     */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 14, 8, 14));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        txtNombre = new JTextField(22);
        txtCodigo = new JTextField(22);
        txtPrecioVenta = new JTextField(22);
        txtCosto = new JTextField(22);
        cmbCategoria = new JComboBox<>();
        try {
            for (Categoria categoria : categoriaService.findActivas()) cmbCategoria.addItem(categoria);
        } catch (Exception e) {
            UiErrores.carga(this, "las categorías", e);
        }

        int y = 0;
        y = agregarFila(form, g, y, Accesibilidad.etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N), txtNombre);
        y = agregarFila(form, g, y, Accesibilidad.etiqueta("Código de barras:", txtCodigo, KeyEvent.VK_C), txtCodigo);
        y = agregarFila(form, g, y, Accesibilidad.etiqueta("Precio de venta (*):", txtPrecioVenta, KeyEvent.VK_P), txtPrecioVenta);
        y = agregarFila(form, g, y, Accesibilidad.etiqueta("Precio de costo (*):", txtCosto, KeyEvent.VK_O), txtCosto);
        y = agregarFila(form, g, y, Accesibilidad.etiqueta("Categoría (*):", cmbCategoria, KeyEvent.VK_A), cmbCategoria);

        JLabel lblProveedor = new JLabel("Proveedor:");
        lblProveedor.setDisplayedMnemonic(KeyEvent.VK_R);
        g.gridx = 0; g.gridy = y; form.add(lblProveedor, g);
        if (desdeCompra) {
            // No se elige: es el de la compra que se está cargando.
            JLabel lblProv = new JLabel(proveedorFijo != null
                ? proveedorFijo.getNombre() : "(sin proveedor)");
            lblProv.setFont(lblProv.getFont().deriveFont(Font.BOLD));
            lblProveedor.setLabelFor(lblProv);
            g.gridx = 1; form.add(lblProv, g); y++;
        } else {
            cmbProveedor = crearComboProveedor();
            lblProveedor.setLabelFor(cmbProveedor);
            Accesibilidad.nombre(cmbProveedor, "Proveedor");
            g.gridx = 1; form.add(cmbProveedor, g); y++;

            // Sin este campo el producto entraría en 0 y no se podría vender:
            // VentaService rechaza el stock negativo salvo para el administrador.
            txtStockInicial = new JTextField("0", 22);
            y = agregarFila(form, g, y, Accesibilidad.etiqueta("Stock inicial:", txtStockInicial, KeyEvent.VK_S), txtStockInicial);
        }

        g.gridx = 0; g.gridy = y; g.gridwidth = 2;
        JLabel nota = new JLabel(desdeCompra
            ? "<html><i>Entra con stock 0: la mercadería la suma esta compra."
              + "<br>El resto de los datos se completa después desde Productos.</i></html>"
            : "<html><i>El resto de los datos se completa después desde Productos.</i></html>");
        nota.setForeground(Theme.TEXT_INACTIVE);   // color con contraste de al menos 4,6:1 (accesibilidad)
        form.add(nota, g);

        add(form, BorderLayout.CENTER);
        add(armarBotones(), BorderLayout.SOUTH);
    }

    /**
     * Combo de proveedores. Es opcional, como en el resto del sistema: ni ProductoService ni la
     * columna proveedor_id lo exigen. La primera opción es "(ninguno)".
     */
    private JComboBox<Proveedor> crearComboProveedor() {
        JComboBox<Proveedor> combo = new JComboBox<>();
        combo.addItem(null);
        try {
            for (Proveedor proveedor : proveedorService.findActivos()) combo.addItem(proveedor);
        } catch (Exception e) {
            UiErrores.carga(this, "los proveedores", e);
        }
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(
                    JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                super.getListCellRendererComponent(lista, valor, i, seleccionado, conFoco);
                setText(valor == null ? "(ninguno)" : ((Proveedor) valor).getNombre());
                return this;
            }
        });
        return combo;
    }

    /** Barra inferior: Limpiar a la izquierda y Guardar (botón por defecto, con Enter) a la derecha. */
    private JPanel armarBotones() {
        JButton btnGuardar = new JButton("Guardar");
        JButton btnLimpiar = new JButton("Limpiar Campos");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        btnGuardar.addActionListener(e -> guardarProducto());
        btnLimpiar.addActionListener(e -> limpiarCampos());

        JPanel pBot = new JPanel(new BorderLayout());
        pBot.setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
        pBot.add(btnLimpiar, BorderLayout.WEST);
        pBot.add(btnGuardar, BorderLayout.EAST);
        getRootPane().setDefaultButton(btnGuardar);
        return pBot;
    }
}
