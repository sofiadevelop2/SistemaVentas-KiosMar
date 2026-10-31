package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;

import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.ui.soporte.Theme;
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

/**
 * Pantalla (ventana interna del escritorio principal) para registrar una compra de mercadería a un
 * proveedor. Es la entrada de stock: al guardar, los productos comprados suman a su existencia.
 * <p>
 * Qué ve y qué puede hacer el usuario:
 * <ul>
 *   <li>Arriba: proveedor (con un botón "+" para darlo de alta sin salir), número de factura y
 *       fecha de vencimiento de la deuda.</li>
 *   <li>Izquierda: buscador de productos con sugerencias mientras se escribe, botón "Nuevo (+)" para
 *       crear un producto en el momento, tabla del detalle y observaciones.</li>
 *   <li>Derecha: subtotal, total y forma de pago. Se pueden combinar varias formas (pago mixto);
 *       lo que no se abona queda como saldo a deber al proveedor (cuenta corriente).</li>
 * </ul>
 * <p>
 * Reglas que aplica la pantalla: cantidad y costo mayores a cero, cada pago con monto válido, suma
 * de pagos no mayor al total y fecha de vencimiento no anterior a hoy cuando queda deuda.
 * La fecha de vencimiento solo se habilita si hay saldo pendiente.
 * <p>
 * Colabora con {@code CompraService}, que vuelve a validar todo, exige el permiso
 * {@code COMPRAS_NUEVA} y guarda compra, detalles, stock, pagos y egresos de caja en una única
 * transacción (si algo falla se deshace todo). {@code ProveedorService} y {@code ProductoService}
 * proveen el listado de proveedores, la búsqueda y las altas rápidas.
 */
public class NuevaCompraFrame extends JInternalFrame {

    // Servicios: capa de reglas de negocio. La pantalla solo arma los datos y delega el guardado.
    private final CompraService compraService;
    private final ProveedorService proveedorService;
    private final ProductoService productoService;
    // Usuario logueado: se pasa a los services para validar permisos y registrar la auditoría.
    private final Usuario usuarioActual;

    private JComboBox<Proveedor> cmbProveedor;
    private JButton btnNuevoProveedor;   // alta rápida, para no abandonar la compra
    private JTextField txtFactura;

    // Forma de pago MIXTA: botones multi-selección + una fila de monto por forma activa.
    // togglesPago: un botón por forma de pago, indexado por el código de la forma.
    // metodosActivos: las formas hoy seleccionadas, cada una con su fila de monto (en orden de selección).
    private final Map<String, JToggleButton> togglesPago = new LinkedHashMap<>();
    private final Map<String, MetodoRow> metodosActivos = new LinkedHashMap<>();
    private JPanel pMetodosContainer;

    // Selector de fecha de vencimiento (se habilita si queda saldo a deber)
    private JSpinner txtFechaVenc;
    private JLabel lblFechaVenc;

    // Detalle de la compra en pantalla. Su fila i corresponde al elemento i de detallesList: se
    // agregan y quitan siempre juntos para que no se desincronicen.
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
    // Total de la compra (suma de subtotales). Es la base para calcular lo abonado y el saldo.
    private BigDecimal totalActual = BigDecimal.ZERO;

    private JTextArea txtObservaciones;

    // Renglones de la compra (producto, cantidad, costo unitario) que se envían al service al guardar.
    private List<CompraDetalle> detallesList;

    // Colores de estado: verde = sin deuda / pago completo, rojo = hay deuda o el pago se excede.
    private static final Color VERDE_OK   = Theme.TEXT_OK;
    private static final Color ROJO_DEUDA = Theme.TEXT_DANGER;
    private static final Color AZUL_SEL   = Theme.TEXT_INFO;

    /**
     * Crea la ventana (redimensionable, cerrable, maximizable e iconificable) y carga los proveedores.
     *
     * @param usuarioActual usuario logueado; el service verifica que pueda registrar compras
     */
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

    /** Construye la ventana: datos de la compra arriba y, al centro, las columnas de productos y de resumen/pago. */
    private void initComponents() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);

        cmbProveedor = new JComboBox<>();
        txtFactura = new JTextField(15);
        // Al tipear se quita la marca de "falta la factura".
        txtFactura.getDocument().addDocumentListener(onChange(
            () -> com.kiosco.ui.soporte.Formularios.marcarError(txtFactura, null)));

        // Fecha de vencimiento de la deuda con el proveedor. Arranca deshabilitada: solo tiene sentido
        // si queda saldo a deber (ver recomputarPago).
        SpinnerDateModel dateModel = new SpinnerDateModel();
        txtFechaVenc = new JSpinner(dateModel);
        txtFechaVenc.setEditor(new JSpinner.DateEditor(txtFechaVenc, "dd/MM/yyyy"));
        txtFechaVenc.setEnabled(false);
        lblFechaVenc = secLabel("VENCIMIENTO");
        lblFechaVenc.setEnabled(false);
        lblFechaVenc.setLabelFor(txtFechaVenc);
        lblFechaVenc.setDisplayedMnemonic(java.awt.event.KeyEvent.VK_V);
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(txtFechaVenc, "Fecha de vencimiento");

        // ===== NORTE: DATOS DE LA COMPRA =====
        JPanel pTop = new JPanel(new BorderLayout(0, 8));
        pTop.setOpaque(false);
        pTop.setBorder(BorderFactory.createEmptyBorder(14, 16, 6, 16));
        pTop.add(secLabel("DATOS DE LA COMPRA"), BorderLayout.NORTH);

        JPanel pTopRow = new JPanel(new GridLayout(1, 3, 14, 0));
        pTopRow.setOpaque(false);

        // Alta rápida de proveedor, mismo patrón que el "+" de Editar Producto: permite crear un
        // proveedor nuevo sin cancelar la compra.
        btnNuevoProveedor = new JButton("+");
        btnNuevoProveedor.setMargin(new Insets(2, 6, 2, 6));
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnNuevoProveedor, "Nuevo proveedor");
        btnNuevoProveedor.setToolTipText("Dar de alta un proveedor sin salir de la compra");
        JPanel pProv = new JPanel(new BorderLayout(5, 0));
        pProv.setOpaque(false);
        pProv.add(cmbProveedor, BorderLayout.CENTER);
        pProv.add(btnNuevoProveedor, BorderLayout.EAST);
        btnNuevoProveedor.addActionListener(e -> handleNuevoProveedor());
        pTopRow.add(campo("PROVEEDOR", pProv, cmbProveedor, java.awt.event.KeyEvent.VK_P));
        pTopRow.add(campo("N° FACTURA", txtFactura, txtFactura, java.awt.event.KeyEvent.VK_F));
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

    /**
     * Columna izquierda: buscador de productos, tabla del detalle y observaciones.
     * La tabla no es editable: para corregir un renglón se lo quita y se vuelve a agregar.
     */
    private JComponent buildLeft() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);

        // Card PRODUCTOS
        JPanel prod = card();
        prod.setLayout(new BorderLayout(0, 8));

        txtBuscarProd = new JTextField();
        JButton btnQuitar = new JButton("Quitar seleccionado");

        // Alta rápida de producto, mismo lugar que en el POS (punto de venta): permite crear un
        // producto que todavía no existe sin abandonar la compra.
        btnNuevoProducto = new JButton("Nuevo (+)");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnNuevoProducto, "Nuevo producto");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(txtBuscarProd, "Buscar producto por nombre o código de barras");
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnQuitar, "Quitar el producto seleccionado de la compra");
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
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(tableDetalles, "Productos de la compra");
        // Ocultar columna ID (el usuario no la necesita): igual queda disponible en el modelo de la tabla.
        javax.swing.table.TableColumn colId = tableDetalles.getColumnModel().getColumn(0);
        colId.setMinWidth(0); colId.setMaxWidth(0); colId.setPreferredWidth(0); colId.setWidth(0);
        configurarAutocompleteProducto();
        prod.add(new JScrollPane(tableDetalles), BorderLayout.CENTER);

        // Card OBSERVACIONES
        JPanel obs = card();
        obs.setLayout(new BorderLayout(0, 8));
        JLabel lblObs = secLabel("OBSERVACIONES");
        obs.add(lblObs, BorderLayout.NORTH);
        txtObservaciones = new JTextArea(3, 20);
        lblObs.setLabelFor(txtObservaciones);
        lblObs.setDisplayedMnemonic(java.awt.event.KeyEvent.VK_O);
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(txtObservaciones, "Observaciones");
        txtObservaciones.setLineWrap(true);
        txtObservaciones.setWrapStyleWord(true);
        obs.add(new JScrollPane(txtObservaciones), BorderLayout.CENTER);

        btnNuevoProducto.addActionListener(e -> handleNuevoProducto());
        btnQuitar.addActionListener(e -> eliminarFila());

        left.add(prod, BorderLayout.CENTER);
        left.add(obs, BorderLayout.SOUTH);
        return left;
    }

    /**
     * Columna derecha: subtotal, total, botones de forma de pago, una fila de monto por cada forma
     * elegida, lo abonado, el saldo (deuda) y los botones Registrar / Cancelar.
     */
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
        capTotal.setFont(Theme.FONT_RESUMEN);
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
        lblHintPago.setFont(Theme.FONT_HEADER);
        lblHintPago.setForeground(Theme.TEXT_PRIMARY);
        addRow(right, leftAlign(lblHintPago));
        right.add(Box.createVerticalStrut(18));

        btnGuardar = new JButton("Registrar compra · $0.00");
        btnGuardar.setFont(Theme.FONT_DESTACADO);
        Theme.primary(btnGuardar);
        btnGuardar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        addRow(right, btnGuardar);
        right.add(Box.createVerticalStrut(8));

        JButton btnCancelar = new JButton("Cancelar");
        btnCancelar.setMnemonic(java.awt.event.KeyEvent.VK_C);
        btnCancelar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        addRow(right, btnCancelar);

        btnGuardar.addActionListener(this::handleGuardar);
        btnCancelar.addActionListener(e -> dispose());
        return right;
    }

    /**
     * Un botón de selección múltiple por cada medio con el que se le paga a un proveedor
     * ({@link MedioPago#paraCompras()}). Al marcar uno aparece su fila de monto; al desmarcarlo,
     * desaparece. Lo que no se cubre con pagos queda "a crédito" con el proveedor.
     */
    private JComponent buildTogglesPago() {
        List<MedioPago> medios = MedioPago.paraCompras();
        JPanel grid = new JPanel(new GridLayout(1, medios.size(), 8, 8));
        grid.setOpaque(false);
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        for (MedioPago medio : medios) {
            String forma = medio.getCodigo();
            JToggleButton b = new JToggleButton(medio.getEtiqueta());
            b.setFocusPainted(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            estiloToggle(b, false);
            b.addActionListener(e -> toggleMetodo(forma, b.isSelected()));
            togglesPago.put(forma, b);
            grid.add(b);
        }
        return grid;
    }

    /** Pinta el botón de forma de pago: fondo y borde resaltados si está seleccionado. */
    private void estiloToggle(JToggleButton b, boolean sel) {
        b.setOpaque(true);
        b.setBackground(sel ? Theme.SELECTION_BACK : Theme.CARD_WHITE);
        b.setForeground(Theme.TEXT_PRIMARY);
        b.setBorder(BorderFactory.createLineBorder(sel ? AZUL_SEL : Theme.BORDER_LIGHT, sel ? 2 : 1));
    }

    /**
     * Activa o desactiva una forma de pago.
     * Al activarla se crea su fila de monto, ya sugerida con lo que falta pagar (total menos lo
     * ya cargado en las otras formas); al desactivarla se quita la fila. En ambos casos se
     * recalcula lo abonado y el saldo.
     *
     * @param forma código de la forma de pago (ver {@code FormaPago})
     * @param on    {@code true} para activarla
     */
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

    /** Arma la fila de una forma de pago: nombre, campo de monto (recalcula al tipear) y botón para quitarla. */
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
        lbl.setLabelFor(m.txtMonto);
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(m.txtMonto, "Monto " + nombreForma(forma));
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(btnX, "Quitar forma de pago " + nombreForma(forma));
        lbl.setPreferredSize(new Dimension(95, 22));
        fila.add(lbl, BorderLayout.WEST);
        fila.add(m.txtMonto, BorderLayout.CENTER);
        fila.add(btnX, BorderLayout.EAST);
        m.panel = fila;
        return m;
    }

    /** Suma de los montos escritos en las formas activas; un monto vacío o inválido cuenta como cero. */
    private BigDecimal sumaMetodos() {
        BigDecimal s = BigDecimal.ZERO;
        for (MetodoRow m : metodosActivos.values()) s = s.add(parseMonto(m.txtMonto.getText()));
        return s;
    }

    /** Lo que falta pagar según lo ya cargado (nunca negativo); es el monto que se propone al activar otra forma. */
    private BigDecimal restanteSugerido() {
        BigDecimal r = totalActual.subtract(sumaMetodos());
        return r.compareTo(BigDecimal.ZERO) > 0 ? r : BigDecimal.ZERO;
    }

    /**
     * Recalcula lo abonado, el saldo y el mensaje de ayuda cada vez que cambia el total o un monto.
     * <ul>
     *   <li>Saldo mayor a cero: queda deuda con el proveedor; se pinta en rojo y se habilita la
     *       fecha de vencimiento.</li>
     *   <li>Saldo menor a cero: los pagos superan el total; se avisa en rojo (el guardado lo rechaza).</li>
     *   <li>Sin pagos: la compra completa queda a deber.</li>
     *   <li>Saldo cero: pago total.</li>
     * </ul>
     */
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
        } else if (totalActual.signum() == 0) {
            lblHintPago.setText(" "); // compra vacía: todavía no hay nada que pagar ni deber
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

    /** Llena el combo con los proveedores existentes; si falla la lectura, informa el error. */
    private void loadProveedores() {
         try {
            List<Proveedor> lista = proveedorService.findAll();
            cmbProveedor.removeAllItems();
            for (Proveedor p : lista) cmbProveedor.addItem(p);
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los proveedores", ex);
        }
    }

    /**
     * Alta rápida de proveedor desde la compra. Al volver deja seleccionado el
     * que se acaba de crear, que es el que se va a usar.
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
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el proveedor", ex);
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
     * directo a la lista de la compra.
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
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    // --- Autocomplete de producto (estilo carrito del POS) ---
    /**
     * Prepara el buscador de productos con sugerencias.
     * Al tipear se consulta el service y se muestra una lista flotante (ventana sin foco, para que
     * el cursor siga en el campo de texto) con nombre, costo y stock; al hacer clic en una
     * sugerencia se agrega el producto. Escape o perder el foco cierran la lista.
     * En la lista se muestra el último costo de compra y, si el producto no lo tiene, el precio de venta.
     */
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

    /**
     * Se ejecuta con cada cambio del texto de búsqueda. Pide al service hasta unos pocos productos
     * activos que coincidan por nombre o código de barras y posiciona la lista justo debajo del campo
     * (máximo 8 filas visibles). Si no hay texto o resultados, o falla la consulta, oculta la lista
     * sin mostrar errores para no interrumpir el tipeo.
     */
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

    /** Oculta la lista de sugerencias, si existe. */
    private void ocultarPopupProd() { if (winBuscarProd != null) winBuscarProd.setVisible(false); }

    /**
     * Agrega un renglón a la compra: pide cantidad y costo unitario en un cuadro de diálogo.
     * El costo se propone con el último precio de compra del producto. Valida que la cantidad sea un
     * entero mayor a cero y el costo mayor a $0 (se acepta coma o punto decimal). El costo se maneja
     * como {@code BigDecimal} para no perder centavos con la aritmética de coma flotante.
     * El renglón se guarda en {@code detallesList} y en la tabla, y se recalcula el total.
     *
     * @param p producto a comprar
     */
    private void agregarProducto(Producto p) {
        JTextField txtCant   = new JTextField("1", 6);
        JTextField txtPrecio = new JTextField(
            p.getPrecioCompra() != null ? p.getPrecioCompra().toPlainString() : "0.00", 10);

        JPanel panel = new JPanel(new GridLayout(2, 2, 6, 6));
        panel.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Cantidad:", txtCant, java.awt.event.KeyEvent.VK_C));
        panel.add(txtCant);
        panel.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Costo Unitario:", txtPrecio, java.awt.event.KeyEvent.VK_U));
        panel.add(txtPrecio);

        int result = JOptionPane.showConfirmDialog(
            this, panel, "Agregar: " + p.getNombre(),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        if (result != JOptionPane.OK_OPTION) return;

        try {
            int cant = Integer.parseInt(txtCant.getText().trim());
            BigDecimal precio = new BigDecimal(txtPrecio.getText().replace(",", ".").trim());

            if (cant <= 0) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "La cantidad debe ser mayor a 0.");
                return;
            }
            if (precio.compareTo(BigDecimal.ZERO) <= 0) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "El costo debe ser mayor a $0.");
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
            com.kiosco.ui.soporte.Avisos.error(this, "Ingrese valores numéricos válidos.");
        }
    }

    /** Quita de la compra el renglón seleccionado (de la lista y de la tabla) y recalcula el total; si no hay selección, avisa. */
    private void eliminarFila() {
        int row = tableDetalles.getSelectedRow();
        if (row >= 0) {
            detallesList.remove(row);
            tableModel.removeRow(row);
            calcularTotal();
        } else {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione un producto de la tabla para quitarlo.");
        }
    }

    /** Suma los subtotales de los renglones, actualiza los rótulos de subtotal y total, y recalcula el pago. */
    /**
     * Deja la pantalla lista para la próxima compra, sin cerrarla: sin productos ni formas de
     * pago, con la factura y las observaciones vacías. El proveedor queda elegido (suele cargarse
     * más de una factura del mismo).
     */
    private void prepararNuevaCompra() {
        detallesList.clear();
        tableModel.setRowCount(0);
        for (String forma : new ArrayList<>(metodosActivos.keySet())) {
            togglesPago.get(forma).setSelected(false);
            toggleMetodo(forma, false);
        }
        txtFactura.setText("");
        txtObservaciones.setText("");
        calcularTotal();
        txtFactura.requestFocusInWindow();
    }

    private void calcularTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle d : detallesList) total = total.add(d.getSubtotal());
        totalActual = total;
        lblSubtotal.setText(money(total));
        lblTotal.setText(money(total));
        recomputarPago();
    }

    /**
     * Registra la compra. Pasos:
     * <ul>
     *   <li>1) Exige al menos un producto y el N° de factura.</li>
     *   <li>2) Arma un {@code CompraPago} por cada forma activa; cada monto debe ser mayor a cero.</li>
     *   <li>3) Verifica que lo abonado no supere el total.</li>
     *   <li>4) Completa la compra (proveedor, factura, observaciones, total, detalles).</li>
     *   <li>5) Si queda saldo a deber, exige una fecha de vencimiento no anterior a hoy; si no hay
     *       saldo, la compra no lleva vencimiento.</li>
     *   <li>6) Llama a {@code CompraService.registrarCompra}, que suma el stock y los pagos en una
     *       sola transacción; si es exitoso, informa y deja la pantalla vacía para cargar otra
     *       compra (no se cierra).</li>
     * </ul>
     * Errores: sin permiso se muestra el aviso correspondiente; cualquier otro fallo (regla de negocio
     * o base de datos) se informa como error de la operación y la ventana queda abierta para corregir.
     */
    private void handleGuardar(ActionEvent e) {
        if (detallesList.isEmpty()) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Agregue productos.");
            return;
        }
        // El service también lo exige; acá se marca el campo para que se vea cuál falta.
        if (txtFactura.getText().trim().isEmpty()) {
            com.kiosco.ui.soporte.Formularios.marcarError(txtFactura, "Ingresá el número de factura.");
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Ingresá el número de factura.");
            txtFactura.requestFocusInWindow();
            return;
        }

        try {
            // 1) Armar los pagos a partir de las formas activas (cada monto debe ser mayor a cero).
            List<CompraPago> pagos = new ArrayList<>();
            BigDecimal abono = BigDecimal.ZERO;
            for (MetodoRow m : metodosActivos.values()) {
                BigDecimal monto = parseMonto(m.txtMonto.getText());
                if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                    com.kiosco.ui.soporte.Avisos.advertencia(this, "Ingresá un monto válido para " + nombreForma(m.forma) + ".");
                    return;
                }
                CompraPago cp = new CompraPago();
                cp.setFormaPago(m.forma);
                cp.setMonto(monto);
                pagos.add(cp);
                abono = abono.add(monto);
            }

            if (abono.compareTo(totalActual) > 0) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "La suma de los pagos (" + money(abono) + ") no puede superar el total (" + money(totalActual) + ").");
                return;
            }

            // 2) Completar la compra con los datos de cabecera y los renglones.
            Compra compra = new Compra();
            compra.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
            if (compra.getProveedor() != null) compra.setProveedorId(compra.getProveedor().getId());
            compra.setNumeroFactura(txtFactura.getText().trim());
            compra.setObservaciones(txtObservaciones.getText().trim());
            compra.setTotalCompra(totalActual);
            compra.setDetalles(detallesList);

            // 3) Si queda saldo, la compra es a crédito con el proveedor y necesita fecha de vencimiento.
            BigDecimal saldo = totalActual.subtract(abono);
            if (saldo.compareTo(BigDecimal.ZERO) > 0) {
                Date date = (Date) txtFechaVenc.getValue();
                java.time.LocalDate vencimiento = date.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
                if (vencimiento.isBefore(java.time.LocalDate.now())) {
                    com.kiosco.ui.soporte.Avisos.advertencia(this, "La fecha de vencimiento no puede ser anterior a hoy.");
                    return;
                }
                compra.setFechaVencimiento(vencimiento);
            } else {
                compra.setFechaVencimiento(null);
            }

            // 4) Guardado real: stock, pagos y egresos de caja en una transacción.
            compraService.registrarCompra(compra, pagos, usuarioActual);

            com.kiosco.ui.soporte.Avisos.exito(this, "Compra registrada exitosamente.");
            prepararNuevaCompra();

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "registrar la compra", ex);
        }
    }

    // ── Helpers de UI ──────────────────────────────────────────────
    // Construyen y alinean componentes visuales; no tienen lógica de negocio, salvo el análisis de montos.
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

    /** Igual que {@link #campo(String, JComponent)}, con la etiqueta asociada al control y Alt+tecla. */
    private JPanel campo(String label, JComponent comp, JComponent control, int tecla) {
        JPanel p = campo(label, comp);
        JLabel l = (JLabel) ((BorderLayout) p.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        l.setLabelFor(control);
        l.setDisplayedMnemonic(tecla);
        com.kiosco.ui.soporte.Accesibilidad.nombreExplicito(control, "PROVEEDOR".equals(label) ? "Proveedor" : "Número de factura");
        return p;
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

    /**
     * Convierte el texto de un monto a número aceptando coma o punto decimal. Un texto vacío o no
     * numérico devuelve cero, así los totales se pueden recalcular mientras se tipea.
     */
    private BigDecimal parseMonto(String s) {
        try {
            s = s.replace(",", ".").trim();
            return s.isEmpty() ? BigDecimal.ZERO : new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** Da formato de moneda a un importe, igual que en el resto del sistema. */
    private String money(BigDecimal v) {
        return com.kiosco.util.Formato.moneda(v);
    }

    /** Texto visible de una forma de pago. */
    private String nombreForma(String f) {
        return FormaPago.etiqueta(f);
    }

    // Fila de un método de pago activo: el código de la forma, su panel visual y el campo donde se escribe el monto.
    private static class MetodoRow {
        String forma;
        JPanel panel;
        JTextField txtMonto;
    }
}
