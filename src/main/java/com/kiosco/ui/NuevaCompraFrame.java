package com.kiosco.ui;

import com.kiosco.constants.FormaPago;

import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.util.Theme;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

public class NuevaCompraFrame extends JInternalFrame {

    private final CompraService compraService;
    private final ProveedorService proveedorService;
    private final ProductoService productoService;
    private final Usuario usuarioActual;

    private JComboBox<Proveedor> cmbProveedor;
    private JButton btnNuevoProveedor;   // alta rápida, para no abandonar la compra
    private JTextField txtFactura;

    // Forma de pago MIXTA: botones multi-selección + una fila de monto por forma activa
    private final Map<String, JToggleButton> togglesPago = new LinkedHashMap<>();
    private final Map<String, MetodoRow> metodosActivos = new LinkedHashMap<>();
    private JPanel pMetodosContainer;

    // Selector de fecha de vencimiento (se habilita si queda saldo a deber)
    private JSpinner txtFechaVenc;
    private JLabel lblFechaVenc;

    private JTable tableDetalles;
    private DefaultTableModel tableModel;

    // Búsqueda de producto con autocomplete (como el carrito del POS)
    private JTextField txtBuscarProd;
    private JButton btnNuevoProducto;    // idem para productos
    private javax.swing.JWindow winBuscarProd;
    private javax.swing.DefaultListModel<Producto> modelBuscarProd;
    private javax.swing.JList<Producto> listBuscarProd;

    // Resumen (panel derecho)
    private JLabel lblSubtotal;
    private JLabel lblTotal;
    private JLabel lblAbonado;
    private JLabel lblSaldo;
    private JLabel lblHintPago;
    private JButton btnGuardar;
    private BigDecimal totalActual = BigDecimal.ZERO;

    private JTextArea txtObservaciones;

    private List<CompraDetalle> detallesList;

    private static final Color VERDE_OK   = new Color(0x16A34A);
    private static final Color ROJO_DEUDA = new Color(0xDC2626);
    private static final Color AZUL_SEL   = new Color(0x9DB4E8);

    public NuevaCompraFrame(Usuario usuarioActual) {
        super("Registrar Nueva Compra", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.proveedorService = new ProveedorService();
        this.productoService = new ProductoService();
        this.detallesList = new ArrayList<>();

        initComponents();
        setSize(1000, 720);
        loadProveedores();
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);

        cmbProveedor = new JComboBox<>();
        txtFactura = new JTextField(15);

        SpinnerDateModel dateModel = new SpinnerDateModel();
        txtFechaVenc = new JSpinner(dateModel);
        txtFechaVenc.setEditor(new JSpinner.DateEditor(txtFechaVenc, "dd/MM/yyyy"));
        txtFechaVenc.setEnabled(false);
        lblFechaVenc = secLabel("VENCIMIENTO");
        lblFechaVenc.setEnabled(false);

        // ===== NORTE: DATOS DE LA COMPRA =====
        JPanel pTop = new JPanel(new BorderLayout(0, 8));
        pTop.setOpaque(false);
        pTop.setBorder(BorderFactory.createEmptyBorder(14, 16, 6, 16));
        pTop.add(secLabel("DATOS DE LA COMPRA"), BorderLayout.NORTH);

        JPanel pTopRow = new JPanel(new GridLayout(1, 3, 14, 0));
        pTopRow.setOpaque(false);

        // Alta rápida de proveedor, mismo patrón que el "+" de Editar Producto:
        // si el proveedor es nuevo, antes había que cancelar la compra entera.
        btnNuevoProveedor = new JButton("+");
        btnNuevoProveedor.setMargin(new Insets(2, 6, 2, 6));
        btnNuevoProveedor.setToolTipText("Dar de alta un proveedor sin salir de la compra");
        JPanel pProv = new JPanel(new BorderLayout(5, 0));
        pProv.setOpaque(false);
        pProv.add(cmbProveedor, BorderLayout.CENTER);
        pProv.add(btnNuevoProveedor, BorderLayout.EAST);
        btnNuevoProveedor.addActionListener(e -> handleNuevoProveedor());
        pTopRow.add(campo("PROVEEDOR", pProv));
        pTopRow.add(campo("N° FACTURA", txtFactura));
        JPanel pVenc = new JPanel(new BorderLayout(0, 4));
        pVenc.setOpaque(false);
        pVenc.add(lblFechaVenc, BorderLayout.NORTH);
        pVenc.add(txtFechaVenc, BorderLayout.CENTER);
        pTopRow.add(pVenc);
        pTop.add(pTopRow, BorderLayout.CENTER);
        add(pTop, BorderLayout.NORTH);

        // ===== CENTRO: dos columnas =====
        JPanel pCenter = new JPanel(new BorderLayout(14, 0));
        pCenter.setOpaque(false);
        pCenter.setBorder(BorderFactory.createEmptyBorder(0, 16, 14, 16));
        pCenter.add(buildLeft(), BorderLayout.CENTER);
        pCenter.add(buildRight(), BorderLayout.EAST);
        add(pCenter, BorderLayout.CENTER);

        calcularTotal();
    }

    // --- Columna izquierda: Productos + Observaciones ---
    private JComponent buildLeft() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);

        // Card PRODUCTOS
        JPanel prod = card();
        prod.setLayout(new BorderLayout(0, 8));

        txtBuscarProd = new JTextField();
        JButton btnQuitar = new JButton("Quitar seleccionado");

        // Alta rápida de producto, mismo lugar que en el POS: si el producto que
        // estás recibiendo todavía no existe, no hay que abandonar la compra.
        btnNuevoProducto = new JButton("Nuevo (+)");
        btnNuevoProducto.setToolTipText("Dar de alta un producto sin salir de la compra");

        JPanel prodDerecha = new JPanel(new BorderLayout(6, 0));
        prodDerecha.setOpaque(false);
        prodDerecha.add(btnNuevoProducto, BorderLayout.CENTER);
        prodDerecha.add(btnQuitar, BorderLayout.EAST);

        JPanel prodTools = new JPanel(new BorderLayout(8, 0));
        prodTools.setOpaque(false);
        prodTools.add(txtBuscarProd, BorderLayout.CENTER);
        prodTools.add(prodDerecha, BorderLayout.EAST);

        JPanel prodHead = new JPanel(new BorderLayout(0, 8));
        prodHead.setOpaque(false);
        prodHead.add(secLabel("PRODUCTOS"), BorderLayout.NORTH);
        prodHead.add(prodTools, BorderLayout.SOUTH);
        prod.add(prodHead, BorderLayout.NORTH);

        String[] cols = {"ID", "Producto", "Cant.", "Costo unit.", "Subtotal"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        tableDetalles = new JTable(tableModel);
        // Ocultar columna ID (el usuario no la necesita)
        javax.swing.table.TableColumn colId = tableDetalles.getColumnModel().getColumn(0);
        colId.setMinWidth(0); colId.setMaxWidth(0); colId.setPreferredWidth(0); colId.setWidth(0);
        configurarAutocompleteProducto();
        prod.add(new JScrollPane(tableDetalles), BorderLayout.CENTER);

        // Card OBSERVACIONES
        JPanel obs = card();
        obs.setLayout(new BorderLayout(0, 8));
        obs.add(secLabel("OBSERVACIONES"), BorderLayout.NORTH);
        txtObservaciones = new JTextArea(3, 20);
        txtObservaciones.setLineWrap(true);
        txtObservaciones.setWrapStyleWord(true);
        obs.add(new JScrollPane(txtObservaciones), BorderLayout.CENTER);

        btnNuevoProducto.addActionListener(e -> handleNuevoProducto());
        btnQuitar.addActionListener(e -> eliminarFila());

        left.add(prod, BorderLayout.CENTER);
        left.add(obs, BorderLayout.SOUTH);
        return left;
    }

    // --- Columna derecha: Resumen + Forma de pago (mixto) ---
    private JComponent buildRight() {
        JPanel right = card();
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        right.setPreferredSize(new Dimension(340, 10));

        lblSubtotal = valueLabel("$0.00", 13, Theme.TEXT_PRIMARY);
        addRow(right, rowLabelValue(secLabel("Subtotal:"), lblSubtotal));
        right.add(Box.createVerticalStrut(10));
        addRow(right, sep());
        right.add(Box.createVerticalStrut(10));

        JLabel capTotal = secLabel("TOTAL:");
        capTotal.setFont(new Font("Segoe UI", Font.BOLD, 13));
        capTotal.setForeground(Theme.TEXT_PRIMARY);
        lblTotal = valueLabel("$0.00", 24, Theme.TEXT_PRIMARY);
        addRow(right, rowLabelValue(capTotal, lblTotal));
        right.add(Box.createVerticalStrut(16));

        addRow(right, leftAlign(secLabel("FORMA DE PAGO  (podés combinar varias)")));
        right.add(Box.createVerticalStrut(6));
        addRow(right, buildTogglesPago());
        right.add(Box.createVerticalStrut(8));

        // Contenedor de las filas de monto por forma activa
        pMetodosContainer = new JPanel();
        pMetodosContainer.setOpaque(false);
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        addRow(right, pMetodosContainer);
        right.add(Box.createVerticalStrut(10));

        lblAbonado = valueLabel("$0.00", 13, Theme.TEXT_PRIMARY);
        addRow(right, rowLabelValue(secLabel("ABONADO:"), lblAbonado));
        right.add(Box.createVerticalStrut(6));

        lblSaldo = valueLabel("$0.00", 22, VERDE_OK);
        addRow(right, rowLabelValue(secLabel("SALDO (DEUDA)"), lblSaldo));
        right.add(Box.createVerticalStrut(8));

        lblHintPago = new JLabel(" ");
        lblHintPago.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblHintPago.setForeground(Theme.TEXT_PRIMARY);
        addRow(right, leftAlign(lblHintPago));
        right.add(Box.createVerticalStrut(18));

        btnGuardar = new JButton("Registrar compra · $0.00");
        btnGuardar.setFont(new Font("Segoe UI", Font.BOLD, 14));
        Theme.primary(btnGuardar);
        btnGuardar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        addRow(right, btnGuardar);
        right.add(Box.createVerticalStrut(8));

        JButton btnCancelar = new JButton("Cancelar");
        btnCancelar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        addRow(right, btnCancelar);

        btnGuardar.addActionListener(this::handleGuardar);
        btnCancelar.addActionListener(e -> dispose());
        return right;
    }

    private JComponent buildTogglesPago() {
        JPanel grid = new JPanel(new GridLayout(2, 2, 8, 8));
        grid.setOpaque(false);
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        // Las etiquetas salen de FormaPago.etiqueta(): antes estaban escritas
        // acá y en el switch de más abajo, en el mismo archivo.
        String[] formas = {
            FormaPago.EFECTIVO, FormaPago.DEBITO,
            FormaPago.TRANSFERENCIA, FormaPago.CREDITO
        };
        for (String forma : formas) {
            JToggleButton b = new JToggleButton(FormaPago.etiqueta(forma));
            b.setFocusPainted(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            estiloToggle(b, false);
            b.addActionListener(e -> toggleMetodo(forma, b.isSelected()));
            togglesPago.put(forma, b);
            grid.add(b);
        }
        return grid;
    }

    private void estiloToggle(JToggleButton b, boolean sel) {
        b.setOpaque(true);
        b.setBackground(sel ? Theme.SELECTION_BACK : Theme.CARD_WHITE);
        b.setForeground(Theme.TEXT_PRIMARY);
        b.setBorder(BorderFactory.createLineBorder(sel ? AZUL_SEL : Theme.BORDER_LIGHT, sel ? 2 : 1));
    }

    private void toggleMetodo(String forma, boolean on) {
        if (on) {
            MetodoRow m = construirMetodoRow(forma);
            metodosActivos.put(forma, m);
            pMetodosContainer.add(m.panel);
            m.txtMonto.setText(restanteSugerido().toPlainString());
        } else {
            MetodoRow m = metodosActivos.remove(forma);
            if (m != null) pMetodosContainer.remove(m.panel);
        }
        estiloToggle(togglesPago.get(forma), on);
        pMetodosContainer.revalidate();
        pMetodosContainer.repaint();
        recomputarPago();
    }

    private MetodoRow construirMetodoRow(String forma) {
        MetodoRow m = new MetodoRow();
        m.forma = forma;
        m.txtMonto = new JTextField(8);
        m.txtMonto.setHorizontalAlignment(JTextField.RIGHT);
        m.txtMonto.getDocument().addDocumentListener(onChange(this::recomputarPago));

        JButton btnX = new JButton("✕");
        btnX.setMargin(new Insets(0, 6, 0, 6));
        btnX.addActionListener(e -> { togglesPago.get(forma).setSelected(false); toggleMetodo(forma, false); });

        JPanel fila = new JPanel(new BorderLayout(6, 0));
        fila.setOpaque(false);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel lbl = new JLabel(nombreForma(forma));
        lbl.setPreferredSize(new Dimension(95, 22));
        fila.add(lbl, BorderLayout.WEST);
        fila.add(m.txtMonto, BorderLayout.CENTER);
        fila.add(btnX, BorderLayout.EAST);
        m.panel = fila;
        return m;
    }

    private BigDecimal sumaMetodos() {
        BigDecimal s = BigDecimal.ZERO;
        for (MetodoRow m : metodosActivos.values()) s = s.add(parseMonto(m.txtMonto.getText()));
        return s;
    }

    private BigDecimal restanteSugerido() {
        BigDecimal r = totalActual.subtract(sumaMetodos());
        return r.compareTo(BigDecimal.ZERO) > 0 ? r : BigDecimal.ZERO;
    }

    private void recomputarPago() {
        BigDecimal abono = sumaMetodos();
        BigDecimal saldo = totalActual.subtract(abono);
        lblAbonado.setText(money(abono));
        lblSaldo.setText(money(saldo));
        boolean hayDeuda = saldo.compareTo(BigDecimal.ZERO) > 0;
        boolean abonaDeMas = saldo.compareTo(BigDecimal.ZERO) < 0;
        lblSaldo.setForeground(hayDeuda ? ROJO_DEUDA : VERDE_OK);

        txtFechaVenc.setEnabled(hayDeuda);
        lblFechaVenc.setEnabled(hayDeuda);

        if (abonaDeMas) {
            lblHintPago.setText("La suma supera el total por " + money(abono.subtract(totalActual)));
            lblHintPago.setForeground(ROJO_DEUDA);
        } else if (abono.compareTo(BigDecimal.ZERO) <= 0) {
            lblHintPago.setText("Queda todo a deber");
            lblHintPago.setForeground(Theme.TEXT_PRIMARY);
        } else if (hayDeuda) {
            lblHintPago.setText("Abonás " + money(abono) + " · debés " + money(saldo));
            lblHintPago.setForeground(Theme.TEXT_PRIMARY);
        } else {
            lblHintPago.setText("Pago total");
            lblHintPago.setForeground(VERDE_OK);
        }

        btnGuardar.setText("Registrar compra · " + money(totalActual));
    }

    private void loadProveedores() {
         try {
            List<Proveedor> lista = proveedorService.findAll();
            cmbProveedor.removeAllItems();
            for (Proveedor p : lista) cmbProveedor.addItem(p);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los proveedores", ex);
        }
    }

    /**
     * Alta rápida de proveedor desde la compra. Al volver deja seleccionado el
     * que se acaba de crear: es el que se estaba por usar.
     */
    private void handleNuevoProveedor() {
        ProveedorDialog dialog = new ProveedorDialog(
            SwingUtilities.getWindowAncestor(this), "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (!dialog.isConfirmed()) return;
        try {
            Proveedor guardado = proveedorService.save(dialog.getProveedor(), usuarioActual);
            loadProveedores();
            seleccionarProveedor(guardado);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el proveedor", ex);
        }
    }

    /** Deja seleccionado en el combo el proveedor recién creado, por id. */
    private void seleccionarProveedor(Proveedor p) {
        if (p == null || p.getId() == null) return;
        for (int i = 0; i < cmbProveedor.getItemCount(); i++) {
            Proveedor item = cmbProveedor.getItemAt(i);
            if (item != null && p.getId().equals(item.getId())) {
                cmbProveedor.setSelectedIndex(i);
                return;
            }
        }
    }

    /**
     * Alta rápida de producto desde la compra: se crea con lo mínimo y se agrega
     * de una a la lista de la compra, que es para lo que se lo estaba creando.
     * El proveedor sale del combo, porque es a quien se le está comprando.
     */
    private void handleNuevoProducto() {
        Proveedor prov = (Proveedor) cmbProveedor.getSelectedItem();
        ProductoRapidoDialog dialog = ProductoRapidoDialog.paraCompra(
            SwingUtilities.getWindowAncestor(this), prov);
        dialog.setVisible(true);
        if (!dialog.isConfirmado()) return;
        try {
            Producto guardado = productoService.save(dialog.getProducto(), usuarioActual);
            agregarProducto(guardado);
            txtBuscarProd.setText("");
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    // --- Autocomplete de producto (estilo carrito del POS) ---
    private void configurarAutocompleteProducto() {
        modelBuscarProd = new javax.swing.DefaultListModel<>();
        listBuscarProd = new javax.swing.JList<>(modelBuscarProd);
        listBuscarProd.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i, boolean s, boolean f) {
                java.awt.Component c = super.getListCellRendererComponent(l, v, i, s, f);
                if (v instanceof Producto) {
                    Producto p = (Producto) v;
                    Object costo = p.getPrecioCompra() != null ? p.getPrecioCompra() : p.getPrecioVenta();
                    setText(p.getNombre() + "   —   $" + costo + "   (stock " + p.getStockActual() + ")");
                }
                return c;
            }
        });
        listBuscarProd.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                int idx = listBuscarProd.locationToIndex(e.getPoint());
                if (idx >= 0) {
                    Producto p = modelBuscarProd.get(idx);
                    ocultarPopupProd();
                    txtBuscarProd.setText("");
                    agregarProducto(p);
                }
            }
        });
        winBuscarProd = new javax.swing.JWindow(javax.swing.SwingUtilities.getWindowAncestor(this));
        winBuscarProd.setFocusableWindowState(false);
        winBuscarProd.setAlwaysOnTop(true);
        winBuscarProd.add(new JScrollPane(listBuscarProd));

        txtBuscarProd.getDocument().addDocumentListener(onChange(this::buscarProductoIncremental));
        txtBuscarProd.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) { ocultarPopupProd(); }
        });
        txtBuscarProd.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override public void keyPressed(java.awt.event.KeyEvent e) {
                if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ESCAPE) ocultarPopupProd();
            }
        });
    }

    private void buscarProductoIncremental() {
        String t = txtBuscarProd.getText().trim();
        if (t.isEmpty()) { ocultarPopupProd(); return; }
        try {
            java.util.List<Producto> res = productoService.buscarPorNombreOCodigo(t);
            modelBuscarProd.clear();
            if (res.isEmpty() || !txtBuscarProd.isShowing()) { ocultarPopupProd(); return; }
            for (Producto p : res) modelBuscarProd.addElement(p);
            listBuscarProd.setSelectedIndex(0);
            java.awt.Point loc = txtBuscarProd.getLocationOnScreen();
            winBuscarProd.setSize(Math.max(txtBuscarProd.getWidth(), 280), Math.min(res.size(), 8) * 22 + 6);
            winBuscarProd.setLocation(loc.x, loc.y + txtBuscarProd.getHeight());
            winBuscarProd.setVisible(true);
        } catch (Exception ex) { ocultarPopupProd(); }
    }

    private void ocultarPopupProd() { if (winBuscarProd != null) winBuscarProd.setVisible(false); }

    private void agregarProducto(Producto p) {
        JTextField txtCant   = new JTextField("1", 6);
        JTextField txtPrecio = new JTextField(
            p.getPrecioCompra() != null ? p.getPrecioCompra().toPlainString() : "0.00", 10);

        JPanel panel = new JPanel(new GridLayout(2, 2, 6, 6));
        panel.add(new JLabel("Cantidad:"));
        panel.add(txtCant);
        panel.add(new JLabel("Costo Unitario:"));
        panel.add(txtPrecio);

        int result = JOptionPane.showConfirmDialog(
            this, panel, "Agregar: " + p.getNombre(),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        if (result != JOptionPane.OK_OPTION) return;

        try {
            int cant = Integer.parseInt(txtCant.getText().trim());
            BigDecimal precio = new BigDecimal(txtPrecio.getText().replace(",", ".").trim());

            if (cant <= 0) {
                JOptionPane.showMessageDialog(this, "La cantidad debe ser mayor a 0.");
                return;
            }
            if (precio.compareTo(BigDecimal.ZERO) <= 0) {
                JOptionPane.showMessageDialog(this, "El costo debe ser mayor a $0.");
                return;
            }

            CompraDetalle det = new CompraDetalle();
            det.setProductoId(p.getId());
            det.setProducto(p);
            det.setPrecioUnitario(precio);
            det.setCantidad(cant);

            detallesList.add(det);
            tableModel.addRow(new Object[]{
                p.getId(), p.getNombre(), cant, precio, det.getSubtotal()
            });
            calcularTotal();

        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Ingrese valores numéricos válidos.", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void eliminarFila() {
        int row = tableDetalles.getSelectedRow();
        if (row >= 0) {
            detallesList.remove(row);
            tableModel.removeRow(row);
            calcularTotal();
        } else {
            JOptionPane.showMessageDialog(this, "Seleccione un producto de la tabla para quitarlo.");
        }
    }

    private void calcularTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle d : detallesList) total = total.add(d.getSubtotal());
        totalActual = total;
        lblSubtotal.setText(money(total));
        lblTotal.setText(money(total));
        recomputarPago();
    }

    private void handleGuardar(ActionEvent e) {
        if (detallesList.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Agregue productos.");
            return;
        }

        try {
            // Armar los pagos a partir de las formas activas
            List<CompraPago> pagos = new ArrayList<>();
            BigDecimal abono = BigDecimal.ZERO;
            for (MetodoRow m : metodosActivos.values()) {
                BigDecimal monto = parseMonto(m.txtMonto.getText());
                if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                    JOptionPane.showMessageDialog(this, "Ingresá un monto válido para " + nombreForma(m.forma) + ".");
                    return;
                }
                CompraPago cp = new CompraPago();
                cp.setFormaPago(m.forma);
                cp.setMonto(monto);
                pagos.add(cp);
                abono = abono.add(monto);
            }

            if (abono.compareTo(totalActual) > 0) {
                JOptionPane.showMessageDialog(this,
                    "La suma de los pagos (" + money(abono) + ") no puede superar el total (" + money(totalActual) + ").");
                return;
            }

            Compra compra = new Compra();
            compra.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
            if (compra.getProveedor() != null) compra.setProveedorId(compra.getProveedor().getId());
            compra.setNumeroFactura(txtFactura.getText().trim());
            compra.setObservaciones(txtObservaciones.getText().trim());
            compra.setTotalCompra(totalActual);
            compra.setDetalles(detallesList);

            BigDecimal saldo = totalActual.subtract(abono);
            if (saldo.compareTo(BigDecimal.ZERO) > 0) {
                Date date = (Date) txtFechaVenc.getValue();
                java.time.LocalDate vencimiento = date.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
                if (vencimiento.isBefore(java.time.LocalDate.now())) {
                    JOptionPane.showMessageDialog(this, "La fecha de vencimiento no puede ser anterior a hoy.");
                    return;
                }
                compra.setFechaVencimiento(vencimiento);
            } else {
                compra.setFechaVencimiento(null);
            }

            compraService.registrarCompra(compra, pagos, usuarioActual);

            JOptionPane.showMessageDialog(this, "Compra registrada exitosamente.");
            dispose();

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "registrar la compra", ex);
        }
    }

    // ── Helpers de UI ──────────────────────────────────────────────
    private JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(Theme.CARD_WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        return p;
    }

    private JLabel secLabel(String t) {
        JLabel l = new JLabel(t);
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setForeground(Theme.TEXT_SECONDARY);
        return l;
    }

    private JLabel valueLabel(String t, int size, Color c) {
        JLabel l = new JLabel(t);
        l.setFont(new Font("Segoe UI", Font.BOLD, size));
        l.setForeground(c);
        return l;
    }

    private JPanel campo(String label, JComponent comp) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.add(secLabel(label), BorderLayout.NORTH);
        p.add(comp, BorderLayout.CENTER);
        return p;
    }

    private JComponent rowLabelValue(JComponent cap, JComponent val) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        p.add(cap, BorderLayout.WEST);
        p.add(val, BorderLayout.EAST);
        return p;
    }

    private JComponent leftAlign(JComponent c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height + 4));
        p.add(c, BorderLayout.WEST);
        return p;
    }

    private JComponent sep() {
        JSeparator s = new JSeparator();
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        s.setForeground(Theme.BORDER_LIGHT);
        return s;
    }

    private void addRow(JPanel box, JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(c);
    }

    private DocumentListener onChange(Runnable r) {
        return new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    private BigDecimal parseMonto(String s) {
        try {
            s = s.replace(",", ".").trim();
            return s.isEmpty() ? BigDecimal.ZERO : new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private String money(BigDecimal v) {
        return com.kiosco.util.Formato.moneda(v);
    }

    private String nombreForma(String f) {
        return FormaPago.etiqueta(f);
    }

    // Fila de un método de pago activo
    private static class MetodoRow {
        String forma;
        JPanel panel;
        JTextField txtMonto;
    }
}
