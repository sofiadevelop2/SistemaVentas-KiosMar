package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.math.BigDecimal;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.service.CategoriaService;

/**
 * Alta mínima de producto, para usar en medio de otra tarea.
 *
 * Existe aparte de {@link ProductoEditFrame} a propósito: ese formulario pide
 * nueve campos, y en el medio de cargar una compra eso es abandonar la tarea.
 * Acá se piden los dos que el negocio exige de verdad —nombre y precio de
 * venta, los únicos que valida ProductoService y los únicos NOT NULL en la
 * tabla— más código y categoría, que casi siempre se saben en ese momento.
 *
 * Dos valores se resuelven solos y no se preguntan:
 *
 *  - El PROVEEDOR viene dado: se está creando el producto adentro de una compra
 *    a ese proveedor. Se muestra para que quede claro, sin poder cambiarlo.
 *  - El STOCK arranca en 0. La mercadería entra por la compra que se está
 *    cargando; ponerle stock acá la contaría dos veces.
 *
 * Lo que falte (stock mínimo, vencimiento, precio de costo) se completa después
 * desde Productos, con el formulario largo.
 */
public class ProductoRapidoDialog extends JDialog {

    private final CategoriaService categoriaService = new CategoriaService();
    private final com.kiosco.service.ProveedorService proveedorService =
        new com.kiosco.service.ProveedorService();

    /** Proveedor impuesto por el contexto (la compra). Null si no hay contexto. */
    private final Proveedor proveedorFijo;
    /** true cuando se abre desde una compra: el stock lo va a poner esa compra. */
    private final boolean desdeCompra;

    private JTextField txtNombre;
    private JTextField txtCodigo;
    private JTextField txtPrecioVenta;
    private JComboBox<Categoria> cmbCategoria;
    private JComboBox<Proveedor> cmbProveedor;   // solo si NO viene de una compra
    private JTextField txtStockInicial;          // idem

    private Producto producto;
    private boolean confirmado = false;

    /**
     * Alta desde una compra: el proveedor viene dado y el stock arranca en 0,
     * porque la mercadería la va a sumar esa misma compra.
     */
    public static ProductoRapidoDialog paraCompra(Window parent, Proveedor proveedor) {
        return new ProductoRapidoDialog(parent, proveedor, true);
    }

    /**
     * Alta suelta (por ejemplo desde el punto de venta): se puede elegir el
     * proveedor —opcional, como en el resto del sistema— y hay que decir con
     * cuánto stock entra, porque no hay ninguna compra que lo cargue.
     *
     * Ese campo no es un lujo: {@code VentaService.validarStockSuficiente}
     * rechaza la venta si el stock quedaría negativo, y solo perdona al
     * administrador. Un producto creado en 0 no se le podría vender a nadie.
     */
    public static ProductoRapidoDialog suelto(Window parent) {
        return new ProductoRapidoDialog(parent, null, false);
    }

    private ProductoRapidoDialog(Window parent, Proveedor proveedor, boolean desdeCompra) {
        super(parent, "Nuevo producto (alta rápida)", ModalityType.APPLICATION_MODAL);
        this.proveedorFijo = proveedor;
        this.desdeCompra = desdeCompra;
        initComponents();
        pack();
        setLocationRelativeTo(parent);
    }

    private void initComponents() {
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
        cmbCategoria = new JComboBox<>();
        try {
            for (Categoria c : categoriaService.findAll()) cmbCategoria.addItem(c);
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "las categorías", e);
        }

        int y = 0;
        g.gridx = 0; g.gridy = y; form.add(new JLabel("Nombre (*):"), g);
        g.gridx = 1; form.add(txtNombre, g); y++;

        g.gridx = 0; g.gridy = y; form.add(new JLabel("Código de barras:"), g);
        g.gridx = 1; form.add(txtCodigo, g); y++;

        g.gridx = 0; g.gridy = y; form.add(new JLabel("Precio de venta (*):"), g);
        g.gridx = 1; form.add(txtPrecioVenta, g); y++;

        g.gridx = 0; g.gridy = y; form.add(new JLabel("Categoría:"), g);
        g.gridx = 1; form.add(cmbCategoria, g); y++;

        g.gridx = 0; g.gridy = y; form.add(new JLabel("Proveedor:"), g);
        if (desdeCompra) {
            // No se elige: es el de la compra que se está cargando.
            JLabel lblProv = new JLabel(proveedorFijo != null
                ? proveedorFijo.getNombre() : "(sin proveedor)");
            lblProv.setFont(lblProv.getFont().deriveFont(java.awt.Font.BOLD));
            g.gridx = 1; form.add(lblProv, g); y++;
        } else {
            // Opcional, como en el resto del sistema: ni ProductoService ni la
            // columna proveedor_id lo exigen. La primera opción es "(ninguno)".
            cmbProveedor = new JComboBox<>();
            cmbProveedor.addItem(null);
            try {
                for (Proveedor pr : proveedorService.findAll()) cmbProveedor.addItem(pr);
            } catch (Exception e) {
                com.kiosco.util.UiErrores.carga(this, "los proveedores", e);
            }
            cmbProveedor.setRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override public java.awt.Component getListCellRendererComponent(
                        javax.swing.JList<?> l, Object v, int i, boolean s, boolean f) {
                    super.getListCellRendererComponent(l, v, i, s, f);
                    setText(v == null ? "(ninguno)" : ((Proveedor) v).getNombre());
                    return this;
                }
            });
            g.gridx = 1; form.add(cmbProveedor, g); y++;

            // Sin este campo el producto entraría en 0 y no se podría vender:
            // VentaService rechaza el stock negativo salvo para el administrador.
            g.gridx = 0; g.gridy = y; form.add(new JLabel("Stock inicial:"), g);
            txtStockInicial = new JTextField("0", 22);
            g.gridx = 1; form.add(txtStockInicial, g); y++;
        }

        g.gridx = 0; g.gridy = y; g.gridwidth = 2;
        JLabel nota = new JLabel(desdeCompra
            ? "<html><i>Entra con stock 0: la mercadería la suma esta compra."
              + "<br>El resto de los datos se completa después desde Productos.</i></html>"
            : "<html><i>El resto de los datos se completa después desde Productos.</i></html>");
        nota.setForeground(java.awt.Color.GRAY);
        form.add(nota, g);

        JButton btnGuardar = new JButton("Guardar");
        JButton btnLimpiar = new JButton("Limpiar Campos");
        btnGuardar.addActionListener(e -> onGuardar());
        btnLimpiar.addActionListener(e -> limpiarCampos());

        JPanel pBot = new JPanel(new BorderLayout());
        pBot.setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
        pBot.add(btnLimpiar, BorderLayout.WEST);
        pBot.add(btnGuardar, BorderLayout.EAST);

        add(form, BorderLayout.CENTER);
        add(pBot, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(btnGuardar);
    }

    private void limpiarCampos() {
        txtNombre.setText("");
        txtCodigo.setText("");
        txtPrecioVenta.setText("");
        if (cmbCategoria.getItemCount() > 0) cmbCategoria.setSelectedIndex(0);
        if (cmbProveedor != null) cmbProveedor.setSelectedIndex(0);   // "(ninguno)"
        if (txtStockInicial != null) txtStockInicial.setText("0");
        txtNombre.requestFocus();
    }

    /**
     * Arma el Producto en memoria. NO lo guarda: quien abre el diálogo decide
     * cuándo persistirlo, igual que hacen los demás *Dialog del sistema.
     */
    private void onGuardar() {
        String nombre = txtNombre.getText().trim();
        if (nombre.isEmpty()) {
            JOptionPane.showMessageDialog(this, "El nombre es obligatorio.",
                "Validación", JOptionPane.WARNING_MESSAGE);
            txtNombre.requestFocus();
            return;
        }

        BigDecimal precio;
        try {
            precio = new BigDecimal(txtPrecioVenta.getText().trim().replace(",", "."));
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "El precio de venta tiene que ser un número.",
                "Validación", JOptionPane.WARNING_MESSAGE);
            txtPrecioVenta.requestFocus();
            return;
        }
        if (precio.compareTo(BigDecimal.ZERO) <= 0) {
            JOptionPane.showMessageDialog(this, "El precio de venta debe ser mayor a cero.",
                "Validación", JOptionPane.WARNING_MESSAGE);
            txtPrecioVenta.requestFocus();
            return;
        }

        int stock = 0;
        if (!desdeCompra) {
            try {
                stock = Integer.parseInt(txtStockInicial.getText().trim());
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "El stock inicial tiene que ser un número entero.",
                    "Validación", JOptionPane.WARNING_MESSAGE);
                txtStockInicial.requestFocus();
                return;
            }
            if (stock < 0) {
                JOptionPane.showMessageDialog(this, "El stock inicial no puede ser negativo.",
                    "Validación", JOptionPane.WARNING_MESSAGE);
                txtStockInicial.requestFocus();
                return;
            }
        }

        Producto p = new Producto();
        p.setNombre(nombre);
        String cod = txtCodigo.getText().trim();
        p.setCodigoBarras(cod.isEmpty() ? null : cod);
        p.setPrecioVenta(precio);
        // Cero y no null: hay reportes que hacen aritmética sobre el costo.
        p.setPrecioCompra(BigDecimal.ZERO);
        p.setCategoria((Categoria) cmbCategoria.getSelectedItem());
        p.setProveedor(desdeCompra ? proveedorFijo : (Proveedor) cmbProveedor.getSelectedItem());
        p.setStockActual(stock);
        p.setStockMinimo(0);
        p.setActivo(true);

        this.producto = p;
        this.confirmado = true;
        dispose();
    }

    public boolean isConfirmado() { return confirmado; }

    public Producto getProducto() { return producto; }
}
