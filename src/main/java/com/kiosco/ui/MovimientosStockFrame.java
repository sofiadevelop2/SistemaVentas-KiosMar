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
 *
 * <p>Para qué sirve: cada vez que el stock de un producto cambia (compra recibida, compra
 * cancelada, ajuste manual de stock) queda un registro con la cantidad, el stock anterior y el nuevo.
 * Esta pantalla permite revisar ese rastro, por ejemplo para entender por qué un producto tiene
 * menos unidades de las esperadas. Es solo de consulta: no modifica stock.
 *
 * <p>Qué ve el usuario: una tabla con Fecha, Producto, Tipo (ENTRADA en verde, SALIDA en rojo),
 * Cantidad, Stock anterior y nuevo, Motivo, Usuario y Origen (por ejemplo "COMPRA #40"), más un
 * resumen con la cantidad de movimientos, entradas y salidas. Si el movimiento nació de una
 * compra, el botón "Ver Comprobante" (o doble clic en la fila) abre el detalle de esa compra.
 *
 * <p>Cómo filtra: el rango de fechas (por defecto, los últimos 6 meses) se aplica en la consulta a
 * la base para no traer todo el historial a memoria; el texto de producto y el tipo se aplican
 * después, sobre lo ya cargado. El menú de {@code MainWindow} muestra esta pantalla a quien tiene el
 * permiso {@code PRODUCTOS_STOCK}.
 *
 * <p>Colabora con {@code ProductoService} (movimientos) y {@code CompraService} (compra de origen).
 * Es un {@code JInternalFrame}: una ventana interna dentro del escritorio de {@code MainWindow}.
 */
public class MovimientosStockFrame extends JInternalFrame {

    // Índices de las columnas de texto que muestran el contenido completo como tooltip.
    private static final int COL_PRODUCTO = 1;
    private static final int COL_MOTIVO   = 6;
    private static final int COL_USUARIO  = 7;
    private static final int COL_ORIGEN   = 8;

    /** Service del que se leen los movimientos de stock del rango de fechas. */
    private final ProductoService productoService;
    /** Usuario logueado: el service lo usa para comprobar el permiso de ver movimientos. */
    private final Usuario usuarioActual;
    /** Service que busca la compra de origen cuando se abre un comprobante. */
    private final com.kiosco.service.CompraService compraService;

    /** Texto a buscar dentro del nombre del producto (no distingue mayúsculas). */
    private JTextField txtProducto;
    /** Filtro por tipo: Todos, ENTRADA o SALIDA. */
    private JComboBox<String> cmbTipo;
    /** Rango de fechas de la consulta (ambos días inclusive). */
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    /** Abre la compra que originó el movimiento; solo se habilita en filas con comprobante. */
    private JButton btnVerComprobante;
    /** Pie con el total de movimientos, entradas y salidas mostrados, y "Ver Comprobante". */
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();

    private JTable tabla;
    private DefaultTableModel model;
    /** Movimientos del rango consultado, antes de aplicar el filtro de producto y tipo. */
    private List<MovimientoStock> movimientos;

    /**
     * Los movimientos que se están mostrando, en el mismo orden que las filas.
     *
     * La tabla guarda texto para leer; esta lista guarda el objeto, de donde sale la referencia al
     * comprobante. Así no hace falta parsear "COMPRA #40" desde la celda para saber a qué compra ir.
     */
    private final List<MovimientoStock> filasVisibles = new java.util.ArrayList<>();

    /** Formato de la columna Fecha. */
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /**
     * Construye la pantalla y carga los movimientos del rango por defecto (últimos 6 meses).
     *
     * @param usuarioActual usuario logueado; el service verifica que tenga permiso PRODUCTOS_STOCK
     */
    public MovimientosStockFrame(Usuario usuarioActual) {
        super("Movimientos de Stock", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.compraService = new com.kiosco.service.CompraService();
        initComponents();
        setSize(1050, 680);
        cargarDatos();
    }

    /** Arma los filtros, la tabla (con renderers de color y tooltip), el resumen inferior y los eventos. */
    private void initComponents() {
        setLayout(new BorderLayout());

        // --- Filtros: una sola fila, sin marco con título (como los demás listados) ---
        JPanel pFiltros = new JPanel(new GridBagLayout());
        pFiltros.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 4, 0, 4);
        gbc.anchor = GridBagConstraints.WEST;

        txtProducto = new JTextField(20);
        cmbTipo = new JComboBox<>(new String[]{"Todos", TipoMovimientoStock.ENTRADA, TipoMovimientoStock.SALIDA});
        spnDesde = com.kiosco.ui.soporte.Theme.dateSpinner(LocalDate.now().minusMonths(6));
        spnHasta = com.kiosco.ui.soporte.Theme.dateSpinner(LocalDate.now());
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");

        gbc.gridy = 0;
        gbc.gridx = 0; pFiltros.add(new JLabel("Producto:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        pFiltros.add(txtProducto, gbc);
        gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;
        gbc.gridx = 2; pFiltros.add(new JLabel("Tipo:"), gbc);
        gbc.gridx = 3; pFiltros.add(cmbTipo, gbc);
        gbc.gridx = 4; pFiltros.add(new JLabel("Desde:"), gbc);
        gbc.gridx = 5; pFiltros.add(spnDesde, gbc);
        gbc.gridx = 6; pFiltros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx = 7; pFiltros.add(spnHasta, gbc);
        gbc.gridx = 8; pFiltros.add(btnBuscar, gbc);
        gbc.gridx = 9; pFiltros.add(btnLimpiar, gbc);

        add(pFiltros, BorderLayout.NORTH);

        // --- Tabla ---
        model = new DefaultTableModel(
            new String[]{"Fecha", "Producto", "Tipo", "Cantidad", "Stock Ant.", "Stock Nuevo", "Motivo", "Usuario", "Origen"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tabla = new JTable(model);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.getColumnModel().getColumn(2).setCellRenderer(new TipoRenderer()); // Tipo (verde/rojo)

        // Tooltip con el texto completo en todas las columnas de texto: los motivos
        // ("AJUSTE MANUAL / EDICIÓN DE PRODUCTO") no entran en el ancho de la columna y se
        // cortarían con puntos suspensivos; el largo depende de lo que se haya tipeado.
        javax.swing.table.DefaultTableCellRenderer conTooltip = new TextoConTooltipRenderer();
        for (int c : new int[]{COL_PRODUCTO, COL_MOTIVO, COL_USUARIO, COL_ORIGEN}) {
            tabla.getColumnModel().getColumn(c).setCellRenderer(conTooltip);
        }

        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(tabla,
            "No hay movimientos de stock en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);


        btnVerComprobante = new JButton("Ver Comprobante");
        btnVerComprobante.setToolTipText("Abre la compra que originó este movimiento");
        btnVerComprobante.setEnabled(false);
        barraResumen.agregarAccion(btnVerComprobante);
        add(barraResumen, BorderLayout.SOUTH);

        // El botón solo tiene sentido si la fila elegida vino de un comprobante (COMPRA);
        // los AJUSTE y los movimientos sin referencia no tienen a dónde llevar.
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

    /**
     * Consulta los movimientos del rango de fechas elegido y refresca la tabla.
     *
     * <p>El rango va de las 00:00 del día "desde" a las 23:59:59 del día "hasta", de modo que ambos
     * días entran completos. Cualquier error de lectura se informa con el mensaje estándar de carga.
     */
    private void cargarDatos() {
        try {
            // Acotar por rango de fechas en SQL (no traer todo a memoria); producto/tipo se filtran después.
            LocalDate desde = com.kiosco.ui.soporte.Theme.spinnerDate(spnDesde);
            LocalDate hasta = com.kiosco.ui.soporte.Theme.spinnerDate(spnHasta);
            movimientos = productoService.getMovimientosStock(usuarioActual, desde.atStartOfDay(), hasta.atTime(23, 59, 59));
            filtrar();
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los movimientos de stock", ex);
        }
    }

    /** Habilita el botón solo si la fila seleccionada vino de un comprobante. */
    private void actualizarBotonComprobante() {
        btnVerComprobante.setEnabled(movimientoSeleccionado() != null);
    }

    /**
     * El movimiento de la fila elegida, o null si no hay ninguna. Convierte el índice de la fila de
     * la vista al del modelo, y de ahí busca en {@code filasVisibles}, que lleva el mismo orden que la tabla.
     */
    private MovimientoStock movimientoConReferencia() {
        int row = tabla.getSelectedRow();
        if (row < 0) return null;
        int idx = tabla.convertRowIndexToModel(row);
        if (idx < 0 || idx >= filasVisibles.size()) return null;
        return filasVisibles.get(idx);
    }

    /**
     * El movimiento elegido solo si tiene un comprobante que abrir, o null. Hoy el comprobante es
     * una compra: movimientos de tipo COMPRA o COMPRA_CANCELADA con número de compra. Los ajustes
     * manuales y otros movimientos no tienen documento detrás.
     */
    private MovimientoStock movimientoSeleccionado() {
        MovimientoStock m = movimientoConReferencia();
        if (m == null) return null;
        boolean esCompra = ReferenciaTipo.COMPRA.equals(m.getReferenciaTipo())
                        || ReferenciaTipo.COMPRA_CANCELADA.equals(m.getReferenciaTipo());
        return (esCompra && m.getReferenciaId() != null) ? m : null;
    }

    /**
     * Abre la compra que originó el movimiento, con DetalleCompraDialog: el mismo cuadro que abre
     * "Ver Detalle" en el Historial de Compras.
     *
     * <p>Si la compra ya no existe en la base se avisa con un mensaje; si falla la lectura se
     * informa el error. No hace nada si la fila elegida no tiene comprobante.
     */
    private void abrirComprobante() {
        MovimientoStock m = movimientoSeleccionado();
        if (m == null) return;
        try {
            com.kiosco.model.Compra compra = compraService.findById(m.getReferenciaId());
            if (compra == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "La compra #" + m.getReferenciaId() + " ya no existe.");
                return;
            }
            new DetalleCompraDialog(SwingUtilities.getWindowAncestor(this), compra).setVisible(true);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "el comprobante de la compra", ex);
        }
    }

    /**
     * Vuelve a llenar la tabla con los movimientos ya cargados, aplicando el texto de producto y el
     * tipo, y calcula el resumen de entradas y salidas. No consulta la base: trabaja sobre
     * {@code movimientos}. Cada fila agregada a la tabla también se agrega a {@code filasVisibles}
     * para poder recuperar el movimiento completo desde la fila elegida.
     */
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

        int total = model.getRowCount();
        barraResumen.setDatos(total + (total == 1 ? " movimiento" : " movimientos"),
            entradas + (entradas == 1 ? " entrada" : " entradas"),
            salidas + (salidas == 1 ? " salida" : " salidas"));
    }

    /**
     * Texto de la columna Origen: "COMPRA #40" en vez de "COMPRA" a secas. El tipo de referencia
     * dice de qué clase de operación vino el movimiento; el número dice cuál, que es lo que permite
     * ubicar el comprobante. Devuelve "-" si el movimiento no tiene referencia (por ejemplo, algunos ajustes).
     */
    private String origen(MovimientoStock m) {
        String tipo = m.getReferenciaTipo();
        if (tipo == null || tipo.isBlank()) return "-";
        return m.getReferenciaId() != null ? tipo + " #" + m.getReferenciaId() : tipo;
    }

    /**
     * Muestra el texto completo al pasar el mouse. La tabla no es editable y no tiene cuadro de
     * detalle, así que el tooltip es la única forma de leer una celda cortada. Solo se pone cuando
     * el texto existe, para no dejar un tooltip vacío sobre las celdas en blanco.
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
                if (TipoMovimientoStock.ENTRADA.equals(tipo)) c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_OK);
                else if (TipoMovimientoStock.SALIDA.equals(tipo)) c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_DANGER);
                else c.setForeground(Color.BLACK);
            }
            return c;
        }
    }
}
