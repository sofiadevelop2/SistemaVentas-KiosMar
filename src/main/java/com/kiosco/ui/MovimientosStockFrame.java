package com.kiosco.ui;

import com.kiosco.constants.TipoMovimientoStock;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;

/**
 * Consulta del historial de movimientos de stock (entradas/salidas) por producto,
 * con filtros por texto de producto, tipo y rango de fechas.
 */
public class MovimientosStockFrame extends JInternalFrame {

    private static final int COL_PRODUCTO = 1;
    private static final int COL_MOTIVO   = 6;
    private static final int COL_USUARIO  = 7;
    private static final int COL_ORIGEN   = 8;

    private final ProductoService productoService;
    private final com.kiosco.service.CompraService compraService;

    private JTextField txtProducto;
    private JComboBox<String> cmbTipo;
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnVerComprobante;
    private JLabel lblResumen;

    private JTable tabla;
    private DefaultTableModel model;
    private List<MovimientoStock> movimientos;

    /**
     * Los movimientos que se están mostrando, en el mismo orden que las filas.
     *
     * La tabla guarda texto para leer; esta lista guarda el objeto, que es de
     * donde sale la referencia al comprobante. Sin ella habría que volver a
     * parsear "COMPRA #40" desde la celda para saber a qué compra ir — la misma
     * clase de vuelta que ya causó el bug del color en Historial de Caja.
     */
    private final List<MovimientoStock> filasVisibles = new java.util.ArrayList<>();

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public MovimientosStockFrame(Usuario usuarioActual) {
        super("Movimientos de Stock", true, true, true, true);
        this.productoService = new ProductoService();
        this.compraService = new com.kiosco.service.CompraService();
        initComponents();
        setSize(1050, 680);
        cargarDatos();
    }

    private void initComponents() {
        setLayout(new BorderLayout());

        // --- Filtros ---
        JPanel pFiltros = new JPanel(new GridBagLayout());
        pFiltros.setBorder(BorderFactory.createTitledBorder("Filtros"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        txtProducto = new JTextField(20);
        cmbTipo = new JComboBox<>(new String[]{"Todos", TipoMovimientoStock.ENTRADA, TipoMovimientoStock.SALIDA});
        spnDesde = com.kiosco.util.Theme.dateSpinner(LocalDate.now().minusMonths(6));
        spnHasta = com.kiosco.util.Theme.dateSpinner(LocalDate.now());
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");

        gbc.gridx = 0; gbc.gridy = 0; pFiltros.add(new JLabel("Producto:"), gbc);
        gbc.gridx = 1; pFiltros.add(txtProducto, gbc);
        gbc.gridx = 2; pFiltros.add(new JLabel("Tipo:"), gbc);
        gbc.gridx = 3; pFiltros.add(cmbTipo, gbc);

        gbc.gridx = 0; gbc.gridy = 1; pFiltros.add(new JLabel("Desde:"), gbc);
        gbc.gridx = 1; pFiltros.add(spnDesde, gbc);
        gbc.gridx = 2; pFiltros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx = 3; pFiltros.add(spnHasta, gbc);
        gbc.gridx = 4; pFiltros.add(btnBuscar, gbc);
        gbc.gridx = 5; pFiltros.add(btnLimpiar, gbc);

        add(pFiltros, BorderLayout.NORTH);

        // --- Tabla ---
        model = new DefaultTableModel(
            new String[]{"Fecha", "Producto", "Tipo", "Cantidad", "Stock Ant.", "Stock Nuevo", "Motivo", "Usuario", "Origen"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tabla = new JTable(model);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.getColumnModel().getColumn(2).setCellRenderer(new TipoRenderer()); // Tipo (verde/rojo)

        // Tooltip con el texto completo en TODAS las columnas de texto. Los motivos
        // ("AJUSTE MANUAL / EDICIÓN DE PRODUCTO") no entran en el ancho de la
        // columna y se cortaban con puntos suspensivos, justo en las filas raras,
        // que son las que uno quiere leer enteras. Ensanchar la columna no
        // alcanzaba: el largo depende de lo que se haya tipeado.
        javax.swing.table.DefaultTableCellRenderer conTooltip = new TextoConTooltipRenderer();
        for (int c : new int[]{COL_PRODUCTO, COL_MOTIVO, COL_USUARIO, COL_ORIGEN}) {
            tabla.getColumnModel().getColumn(c).setCellRenderer(conTooltip);
        }

        add(new JScrollPane(tabla), BorderLayout.CENTER);

        JPanel pSur = new JPanel(new BorderLayout());
        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        pSur.add(lblResumen, BorderLayout.CENTER);

        btnVerComprobante = new JButton("Ver Comprobante");
        btnVerComprobante.setToolTipText("Abre la compra que originó este movimiento");
        btnVerComprobante.setEnabled(false);
        JPanel pBoton = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 4));
        pBoton.add(btnVerComprobante);
        pSur.add(pBoton, BorderLayout.EAST);
        add(pSur, BorderLayout.SOUTH);

        // El botón solo tiene sentido si la fila elegida vino de un comprobante:
        // de 53 movimientos reales, 30 son de COMPRA y el resto (AJUSTE y los
        // viejos sin referencia) no tienen a dónde llevar.
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotonComprobante());
        btnVerComprobante.addActionListener(e -> abrirComprobante());
        tabla.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2) abrirComprobante();
            }
        });

        btnBuscar.addActionListener(e -> cargarDatos()); // re-consulta acotada por el rango de fechas
        btnLimpiar.addActionListener(e -> {
            txtProducto.setText("");
            cmbTipo.setSelectedIndex(0);
            spnDesde.setValue(java.util.Date.from(LocalDate.now().minusMonths(6).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
            spnHasta.setValue(new java.util.Date());
            cargarDatos();
        });
    }

    private void cargarDatos() {
        try {
            // Acotar por rango de fechas en SQL (no traer todo a memoria); producto/tipo se filtran después.
            LocalDate desde = com.kiosco.util.Theme.spinnerDate(spnDesde);
            LocalDate hasta = com.kiosco.util.Theme.spinnerDate(spnHasta);
            movimientos = productoService.getMovimientosStock(desde.atStartOfDay(), hasta.atTime(23, 59, 59));
            filtrar();
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los movimientos de stock", ex);
        }
    }

    /** Habilita el botón solo si la fila seleccionada vino de un comprobante. */
    private void actualizarBotonComprobante() {
        btnVerComprobante.setEnabled(movimientoSeleccionado() != null);
    }

    /** El movimiento de la fila elegida, o null si no hay ninguna. */
    private MovimientoStock movimientoConReferencia() {
        int row = tabla.getSelectedRow();
        if (row < 0) return null;
        int idx = tabla.convertRowIndexToModel(row);
        if (idx < 0 || idx >= filasVisibles.size()) return null;
        return filasVisibles.get(idx);
    }

    /** El movimiento elegido SI se puede abrir su comprobante, o null. */
    private MovimientoStock movimientoSeleccionado() {
        MovimientoStock m = movimientoConReferencia();
        if (m == null) return null;
        boolean esCompra = ReferenciaTipo.COMPRA.equals(m.getReferenciaTipo())
                        || ReferenciaTipo.COMPRA_CANCELADA.equals(m.getReferenciaTipo());
        return (esCompra && m.getReferenciaId() != null) ? m : null;
    }

    /**
     * Abre la compra que originó el movimiento.
     *
     * Reusa DetalleCompraDialog, el mismo cuadro que abre "Ver Detalle" en el
     * Historial de Compras: el comprobante es el mismo, no hay razón para tener
     * dos formas de mostrarlo.
     */
    private void abrirComprobante() {
        MovimientoStock m = movimientoSeleccionado();
        if (m == null) return;
        try {
            com.kiosco.model.Compra compra = compraService.findById(m.getReferenciaId());
            if (compra == null) {
                JOptionPane.showMessageDialog(this,
                    "La compra #" + m.getReferenciaId() + " ya no existe.",
                    "Comprobante", JOptionPane.WARNING_MESSAGE);
                return;
            }
            new DetalleCompraDialog(SwingUtilities.getWindowAncestor(this), compra).setVisible(true);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "el comprobante de la compra", ex);
        }
    }

    private void filtrar() {
        model.setRowCount(0);
        filasVisibles.clear();
        if (movimientos == null) return;

        String texto = txtProducto.getText().trim().toLowerCase();
        String tipoSel = (String) cmbTipo.getSelectedItem();

        int entradas = 0, salidas = 0;
        for (MovimientoStock m : movimientos) {
            String prodNom = (m.getProducto() != null && m.getProducto().getNombre() != null)
                ? m.getProducto().getNombre() : "";
            if (!texto.isEmpty() && !prodNom.toLowerCase().contains(texto)) continue;

            if (tipoSel != null && !"Todos".equals(tipoSel) && !tipoSel.equals(m.getTipoMovimiento())) continue;

            if (TipoMovimientoStock.ENTRADA.equals(m.getTipoMovimiento())) entradas++;
            else if (TipoMovimientoStock.SALIDA.equals(m.getTipoMovimiento())) salidas++;

            String usuario = (m.getUsuario() != null)
                ? (m.getUsuario().getUsername() != null ? m.getUsuario().getUsername() : m.getUsuario().getNombre())
                : "-";

            model.addRow(new Object[]{
                m.getFechaMovimiento() != null ? m.getFechaMovimiento().format(DTF) : "",
                prodNom,
                m.getTipoMovimiento(),
                m.getCantidad(),
                m.getStockAnterior(),
                m.getStockNuevo(),
                m.getMotivo() != null ? m.getMotivo() : "",
                usuario,
                origen(m)
            });
            filasVisibles.add(m);
        }
        actualizarBotonComprobante();

        lblResumen.setText(" Movimientos: " + model.getRowCount()
            + "   |   Entradas: " + entradas + "   ·   Salidas: " + salidas);
    }

    /**
     * "COMPRA #40" en vez de "COMPRA" a secas.
     *
     * El tipo solo dice de qué clase de operación vino; el número dice CUÁL, que
     * es lo que uno necesita para ir a buscarla. Sin el id no había forma de
     * llegar al comprobante más que rastreándolo a mano por fecha y producto.
     */
    private String origen(MovimientoStock m) {
        String tipo = m.getReferenciaTipo();
        if (tipo == null || tipo.isBlank()) return "-";
        return m.getReferenciaId() != null ? tipo + " #" + m.getReferenciaId() : tipo;
    }

    /**
     * Muestra el texto completo al pasar el mouse.
     *
     * Una celda que se corta con puntos suspensivos no tiene ninguna otra forma
     * de leerse entera: la tabla no es editable y no hay cuadro de detalle. El
     * tooltip solo se pone cuando el texto EXISTE, para no dejar un tooltip vacío
     * flotando sobre las celdas en blanco.
     */
    private class TextoConTooltipRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component c = super.getTableCellRendererComponent(t, value, sel, foc, row, col);
            String texto = value != null ? value.toString() : "";
            setToolTipText(texto.isBlank() || "-".equals(texto) ? null : texto);
            return c;
        }
    }

    /** Colorea el Tipo: ENTRADA verde, SALIDA rojo. */
    private class TipoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component c = super.getTableCellRendererComponent(t, value, sel, foc, row, col);
            setHorizontalAlignment(SwingConstants.CENTER);
            if (!sel) {
                String tipo = String.valueOf(value);
                if (TipoMovimientoStock.ENTRADA.equals(tipo)) c.setForeground(new Color(0, 128, 0));
                else if (TipoMovimientoStock.SALIDA.equals(tipo)) c.setForeground(Color.RED);
                else c.setForeground(Color.BLACK);
            }
            return c;
        }
    }
}
