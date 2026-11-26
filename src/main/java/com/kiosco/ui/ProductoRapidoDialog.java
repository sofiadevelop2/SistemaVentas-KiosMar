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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana corta para crear un producto sin dejar lo que se está haciendo.
// Ejemplo: en Nueva Compra llega "Helado palito limón", que no existe → "Nuevo (+)" → nombre,
// código, precio, costo y categoría → Guardar → ya se puede agregar a la compra.
// Pide solo lo que exige ProductoService (la ficha completa de Productos pide nueve campos).
// Lo demás (mínimo, vencimiento) se completa después; mientras tanto queda con mínimo 0 y activo.
// Dos formas de abrirla:
// - paraCompra: el proveedor es el de la compra y el stock arranca en 0 (lo suma la compra).
// - suelto (desde Ventas): se elige el proveedor y se dice con cuánto stock entra.
// No va a la base: quien la abre lo guarda con ProductoService si isConfirmado() es true.
//
// Mapa del archivo:
// - ProductoRapidoDialog: Arma la ventana.
// LÓGICA (lo que hace la pantalla):
// - paraCompra: Abre la ventana desde una compra: el proveedor es el de la compra (o "(sin
//   proveedor)") y el stock arranca en 0, porque lo suma esa compra.
// - suelto: Abre la ventana suelta (por ejemplo, desde Ventas): se elige el proveedor (opcional) y
//   hay que decir con cuánto stock entra.
// - agregarFila: Agrega una fila etiqueta + campo y devuelve el número de la fila siguiente.
// - limpiarCampos: Vacía los campos y deja lo de arranque (stock 0, primera categoría, sin
//   proveedor).
// - guardarProducto: Botón "Guardar": revisa los datos y arma el producto (no lo guarda en la
//   base).
// - isConfirmado: true si se guardó; si es false, no hay que guardar nada.
// - getProducto: El producto armado (todavía sin guardar en la base), o null si no se confirmó.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el formulario de alta rápida (el "Nuevo (+)" de Ventas y de Nueva
//   Compra).
// - crearComboProveedor: El combo de proveedores, opcional como en todo el sistema: la primera
//   opción es "(ninguno)".
// - armarBotones: Barra inferior: Limpiar a la izquierda y Guardar (botón por defecto, con Enter)
//   a la derecha.
//
// Quién lo usa: NuevaCompraFrame, PointOfSaleFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ProductoRapidoDialog extends JDialog {

    // Servicios usados solo para cargar las listas de los combos (categorías y proveedores).
    private final CategoriaService categoriaService = new CategoriaService();
    private final ProveedorService proveedorService =
        new ProveedorService();

    // Proveedor impuesto por el contexto (la compra). Null si no hay contexto o la compra no tiene proveedor.
    private final Proveedor proveedorFijo;
    // true cuando se abre desde una compra: el stock lo va a poner esa compra.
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

    // Arma la ventana. Es privado: se abre con paraCompra(...) o suelto(...).
    private ProductoRapidoDialog(Window parent, Proveedor proveedor, boolean desdeCompra) {
        super(parent, "Nuevo producto (alta rápida)", ModalityType.APPLICATION_MODAL);
        this.proveedorFijo = proveedor;
        this.desdeCompra = desdeCompra;
        construirPantalla();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Abre la ventana desde una compra: el proveedor es el de la compra (o "(sin proveedor)") y el
    // stock arranca en 0, porque lo suma esa compra.
    public static ProductoRapidoDialog paraCompra(Window parent, Proveedor proveedor) {
        return new ProductoRapidoDialog(parent, proveedor, true);
    }

    // Abre la ventana suelta (por ejemplo, desde Ventas): se elige el proveedor (opcional) y hay que
    // decir con cuánto stock entra. Sin stock no se podría vender (salvo el administrador).
    public static ProductoRapidoDialog suelto(Window parent) {
        return new ProductoRapidoDialog(parent, null, false);
    }

    // Agrega una fila etiqueta + campo y devuelve el número de la fila siguiente.
    private static int agregarFila(JPanel form, GridBagConstraints g, int y, JComponent etiqueta, JComponent campo) {
        g.gridx = 0; g.gridy = y; form.add(etiqueta, g);
        g.gridx = 1; form.add(campo, g);
        return y + 1;
    }

    // Vacía los campos y deja lo de arranque (stock 0, primera categoría, sin proveedor).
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

    // Botón "Guardar": revisa los datos y arma el producto (no lo guarda en la base).
    // Ejemplo: precio "abc" → "El precio de venta debe ser un número" y el cursor vuelve a ese campo.
    // 1) Nombre obligatorio.
    // 2) Precio de venta: un número mayor a cero (acepta coma o punto).
    // 3) Costo mayor a cero, y una categoría elegida.
    // 4) Solo en la suelta: stock inicial, un entero de 0 o más.
    // 5) Arma el producto (mínimo 0, activo, controla stock) y cierra.
    private void guardarProducto() {
        // 1) Obligatorios (los vacíos, en rojo).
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

        // 3) Costo obligatorio: sin él la rentabilidad no sirve. En una compra se usa también como
        //    costo sugerido de su línea.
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
        // 4) Stock inicial, solo en la suelta.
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

        // 5) Armar el producto.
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
        // Los mismos valores que pone la base por defecto (si quedaran vacíos, el producto no
        // controlaría stock y el reporte de Stock fallaría).
        producto.setControlaStock(true);
        producto.setControlaVencimiento(false);
        producto.setActivo(true);

        this.producto = producto;
        this.confirmado = true;
        dispose();
    }

    // true si se guardó; si es false, no hay que guardar nada.
    public boolean isConfirmado() { return confirmado; }

    // El producto armado (todavía sin guardar en la base), o null si no se confirmó.
    public Producto getProducto() { return producto; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma el formulario de alta rápida (el "Nuevo (+)" de Ventas y de Nueva Compra).
    // Ejemplo: Nombre (*): [Alfajor triple] / Código de barras: [779...] / Precio de venta (*): [900] /
    // Precio de costo (*): [600] / Categoría (*): [Golosinas ▼]
    // 1) Siempre: nombre, código, precios de venta y de costo, y categoría.
    // 2) Desde una compra: el proveedor es el de la compra (se muestra, no se elige).
    // 3) Suelto (desde Ventas): el proveedor se elige ("(ninguno)" primero) y se carga el stock inicial
    //    (si no, entraría en 0 y no se podría vender).
    // 4) Una nota de ayuda abajo. Enter = Guardar.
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

            // Stock inicial: en 0 no se podría vender (solo el administrador vende sin stock).
            txtStockInicial = new JTextField("0", 22);
            y = agregarFila(form, g, y, Accesibilidad.etiqueta("Stock inicial:", txtStockInicial, KeyEvent.VK_S), txtStockInicial);
        }

        g.gridx = 0; g.gridy = y; g.gridwidth = 2;
        JLabel nota = new JLabel(desdeCompra
            ? "<html><i>Entra con stock 0: la mercadería la suma esta compra."
              + "<br>El resto de los datos se completa después desde Productos.</i></html>"
            : "<html><i>El resto de los datos se completa después desde Productos.</i></html>");
        nota.setForeground(Theme.TEXT_INACTIVE);   // gris que igual se lee bien
        form.add(nota, g);

        add(form, BorderLayout.CENTER);
        add(armarBotones(), BorderLayout.SOUTH);
    }

    // El combo de proveedores, opcional como en todo el sistema: la primera opción es "(ninguno)".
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

    // Barra inferior: Limpiar a la izquierda y Guardar (botón por defecto, con Enter) a la derecha.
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
