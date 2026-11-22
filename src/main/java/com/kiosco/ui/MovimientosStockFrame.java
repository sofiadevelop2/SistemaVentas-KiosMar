package com.kiosco.ui;

import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.model.Compra;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.ProductoService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Consulta del historial de movimientos de stock (entradas/salidas) por producto,
 * con filtros por texto de producto, tipo y rango de fechas.
 *
 * Para qué sirve: cada vez que el stock de un producto cambia (compra recibida, compra
 * cancelada, ajuste manual de stock) queda un registro con la cantidad, el stock anterior y el nuevo.
 * Esta pantalla permite revisar ese rastro, por ejemplo para entender por qué un producto tiene
 * menos unidades de las esperadas. Es solo de consulta: no modifica stock.
 *
 * Qué ve el usuario: una tabla con Fecha, Producto, Tipo ("Entrada" en verde, "Salida" en rojo),
 * Cantidad, Stock anterior y nuevo, Motivo (por ejemplo "Compra #40") y Usuario. Si el
 * movimiento nació de una compra, el botón "Ver Comprobante" (o doble clic en la fila) abre el
 * detalle de esa compra.
 *
 * Cómo filtra: el rango de fechas (por defecto, el último mes) se aplica en la consulta a
 * la base para no traer todo el historial a memoria; el texto de producto y el tipo se aplican
 * después, sobre lo ya cargado. El menú de MainWindow muestra esta pantalla a quien tiene el
 * permiso PRODUCTOS_STOCK.
 *
 * Colabora con ProductoService (movimientos) y CompraService (compra de origen).
 * Es un JInternalFrame: una ventana interna dentro del escritorio de MainWindow.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - MovimientosStockFrame: Construye la pantalla y carga los movimientos del rango por defecto
 *   (último mes).
 * LÓGICA (lo que hace la pantalla):
 * - cargarDatos: Consulta los movimientos del rango de fechas elegido y refresca la tabla.
 * - actualizarBotonComprobante: Habilita el botón solo si la fila seleccionada vino de un
 *   comprobante.
 * - movimientoConReferencia: El movimiento de la fila elegida, o null si no hay ninguna.
 * - movimientoSeleccionado: El movimiento elegido solo si tiene un comprobante que abrir, o null.
 * - abrirComprobante: Abre la compra que originó el movimiento, con DetalleCompraDialog: el mismo
 *   cuadro que abre "Ver Detalle" en el Historial de Compras.
 * - sinAcentos: El texto en minúsculas y sin acentos, para que "cafe" encuentre "Café" (igual que
 *   la búsqueda de Productos, que lo resuelve la base de datos).
 * - filtrar: Aplica los filtros de texto, tipo y fechas sobre los movimientos ya traídos y llena
 *   la tabla.
 * - origen: Texto de la columna Origen: "COMPRA #40" en vez de "COMPRA" a secas.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma los filtros y la barra de acciones arriba, la tabla (con renderers de
 *   color y tooltip) y los eventos.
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
    private final CompraService compraService;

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
    private final List<MovimientoStock> filasVisibles = new ArrayList<>();

    /** Formato de la columna Fecha. */
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /**
     * Construye la pantalla y carga los movimientos del rango por defecto (último mes).
     *
     * @param usuarioActual usuario logueado; el service verifica que tenga permiso PRODUCTOS_STOCK
     */
    public MovimientosStockFrame(Usuario usuarioActual) {
        super("Movimientos de Stock", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.compraService = new CompraService();
        construirPantalla();
        setSize(1050, 680);
        cargarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Consulta los movimientos del rango de fechas elegido y refresca la tabla.
     *
     * El rango va de las 00:00 del día "desde" a las 23:59:59 del día "hasta", de modo que ambos
     * días entran completos. Cualquier error de lectura se informa con el mensaje estándar de carga.
     */
    private void cargarDatos() {
        try {
            // Acotar por rango de fechas en SQL (no traer todo a memoria); producto/tipo se filtran después.
            LocalDate desde = Theme.spinnerDate(spnDesde);
            LocalDate hasta = Theme.spinnerDate(spnHasta);
            movimientos = productoService.getMovimientosStock(usuarioActual, desde.atStartOfDay(), hasta.atTime(23, 59, 59));
            filtrar();
        } catch (Exception ex) {
            UiErrores.carga(this, "los movimientos de stock", ex);
        }
    }

    /** Habilita el botón solo si la fila seleccionada vino de un comprobante. */
    private void actualizarBotonComprobante() {
        btnVerComprobante.setEnabled(movimientoSeleccionado() != null);
    }

    /**
     * El movimiento de la fila elegida, o null si no hay ninguna. Convierte el índice de la fila de
     * la vista al del modelo, y de ahí busca en filasVisibles, que lleva el mismo orden que la tabla.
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
        MovimientoStock movimiento = movimientoConReferencia();
        if (movimiento == null) return null;
        boolean esCompra = ReferenciaTipo.COMPRA.equals(movimiento.getReferenciaTipo())
                        || ReferenciaTipo.COMPRA_CANCELADA.equals(movimiento.getReferenciaTipo());
        return (esCompra && movimiento.getReferenciaId() != null) ? movimiento : null;
    }

    /**
     * Abre la compra que originó el movimiento, con DetalleCompraDialog: el mismo cuadro que abre
     * "Ver Detalle" en el Historial de Compras.
     *
     * Si la compra ya no existe en la base se avisa con un mensaje; si falla la lectura se
     * informa el error. No hace nada si la fila elegida no tiene comprobante.
     */
    private void abrirComprobante() {
        MovimientoStock movimiento = movimientoSeleccionado();
        if (movimiento == null) return;
        try {
            Compra compra = compraService.findById(movimiento.getReferenciaId());
            if (compra == null) {
                Avisos.advertencia(this, "La compra #" + movimiento.getReferenciaId() + " ya no existe.");
                return;
            }
            new DetalleCompraDialog(SwingUtilities.getWindowAncestor(this), compra).setVisible(true);
        } catch (Exception ex) {
            UiErrores.carga(this, "el comprobante de la compra", ex);
        }
    }

    /**
     * Vuelve a llenar la tabla con los movimientos ya cargados, aplicando el texto de producto
     * (sin distinguir mayúsculas ni acentos) y el tipo. No consulta la base: trabaja sobre
     * movimientos. Cada fila agregada a la tabla también se agrega a filasVisibles
     * para poder recuperar el movimiento completo desde la fila elegida.
     */
    /**
     * El texto en minúsculas y sin acentos, para que "cafe" encuentre "Café" (igual que la
     * búsqueda de Productos, que lo resuelve la base de datos).
     */
    private static String sinAcentos(String texto) {
        return java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").toLowerCase();
    }

    /** Aplica los filtros de texto, tipo y fechas sobre los movimientos ya traídos y llena la tabla. */
    private void filtrar() {
        model.setRowCount(0);
        filasVisibles.clear();
        if (movimientos == null) return;

        String texto = sinAcentos(txtProducto.getText().trim());
        String tipoSel = (String) cmbTipo.getSelectedItem();

        for (MovimientoStock movimiento : movimientos) {
            String prodNom = (movimiento.getProducto() != null && movimiento.getProducto().getNombre() != null)
                ? movimiento.getProducto().getNombre() : "";
            if (!texto.isEmpty() && !sinAcentos(prodNom).contains(texto)) continue;

            if (tipoSel != null && !"Todos".equals(tipoSel) && !tipoSel.equals(movimiento.getTipoMovimiento())) continue;

            String usuario = (movimiento.getUsuario() != null && movimiento.getUsuario().getNombreCompleto() != null)
                ? movimiento.getUsuario().getNombreCompleto() : "-";

            model.addRow(new Object[]{
                movimiento.getFechaMovimiento() != null ? movimiento.getFechaMovimiento().format(DTF) : "",
                prodNom,
                movimiento.getTipoMovimiento(),
                movimiento.getCantidad(),
                movimiento.getStockAnterior(),
                movimiento.getStockNuevo(),
                movimiento.getMotivo() != null ? movimiento.getMotivo() : "",
                usuario,
                origen(movimiento)
            });
            filasVisibles.add(movimiento);
        }
        actualizarBotonComprobante();
    }

    /**
     * Texto de la columna Origen: "COMPRA #40" en vez de "COMPRA" a secas. El tipo de referencia
     * dice de qué clase de operación vino el movimiento; el número dice cuál, que es lo que permite
     * ubicar el comprobante. Devuelve "-" si el movimiento no tiene referencia (por ejemplo, algunos ajustes).
     */
    private String origen(MovimientoStock movimiento) {
        String tipo = movimiento.getReferenciaTipo();
        if (tipo == null || tipo.isBlank()) return "-";
        return movimiento.getReferenciaId() != null ? tipo + " #" + movimiento.getReferenciaId() : tipo;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Arma los filtros y la barra de acciones arriba, la tabla (con renderers de color y tooltip) y los eventos. */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // --- Filtros: una sola fila, sin marco con título (como los demás listados) ---
        JPanel pFiltros = FilaDeControles.panel();

        txtProducto = new JTextField(20);
        cmbTipo = new JComboBox<>(new String[]{"Todos", TipoMovimientoStock.ENTRADA, TipoMovimientoStock.SALIDA});
        cmbTipo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                // "ENTRADA" -> "Entrada": el código queda en el combo, se muestra con mayúscula inicial.
                return super.getListCellRendererComponent(lista, Theme.textoDeEstado(String.valueOf(valor)), i, seleccionado, conFoco);
            }
        });
        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");

        pFiltros.add(new JLabel("Producto:"));
        pFiltros.add(txtProducto);
        pFiltros.add(new JLabel("Desde:"));
        pFiltros.add(spnDesde);
        pFiltros.add(new JLabel("Hasta:"));
        pFiltros.add(spnHasta);
        pFiltros.add(btnBuscar);
        pFiltros.add(btnLimpiar);

        // --- Tabla ---
        model = new DefaultTableModel(
            new String[]{"Fecha", "Producto", "Tipo", "Cantidad", "Stock Ant.", "Stock Nuevo", "Motivo", "Usuario", "Origen"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tabla = new JTable(model);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.getColumnModel().getColumn(2).setCellRenderer(new TipoRenderer()); // Tipo (verde/rojo)

        // Tooltip con el texto completo en todas las columnas de texto: los motivos
        // ("AJUSTE MANUAL / EDICIÓN DE PRODUCTO") no entran en el ancho de la columna y se
        // cortarían con puntos suspensivos; el largo depende de lo que se haya tipeado.
        DefaultTableCellRenderer conTooltip = new TextoConTooltipRenderer();
        for (int columna : new int[]{COL_PRODUCTO, COL_MOTIVO, COL_USUARIO}) {
            tabla.getColumnModel().getColumn(columna).setCellRenderer(conTooltip);
        }
        // "Origen" repite lo que ya dice "Motivo" ("Venta V-00001086"): se saca de la vista (sigue
        // en el modelo) y ese ancho se le da a Producto y Motivo, para que no se corten.
        tabla.removeColumn(tabla.getColumnModel().getColumn(COL_ORIGEN));
        tabla.getColumnModel().getColumn(COL_PRODUCTO).setPreferredWidth(240);
        tabla.getColumnModel().getColumn(COL_MOTIVO).setPreferredWidth(240);

        add(Theme.tablaConEstadoVacio(tabla,
            "No hay movimientos de stock en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);

        btnVerComprobante = new JButton("Ver Comprobante");
        btnVerComprobante.setToolTipText("Abre la compra que originó este movimiento");
        btnVerComprobante.setEnabled(false);

        // Segundo renglón: el filtro Tipo (que filtra esta tabla) seguido de "Ver Comprobante".
        JPanel pAcciones = FilaDeControles.panel();
        pAcciones.add(new JLabel("Tipo:"));
        pAcciones.add(cmbTipo);
        pAcciones.add(Box.createHorizontalStrut(10));
        pAcciones.add(btnVerComprobante);

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(pFiltros, BorderLayout.NORTH);
        arriba.add(pAcciones, BorderLayout.CENTER);
        add(arriba, BorderLayout.NORTH);

        // El botón solo tiene sentido si la fila elegida vino de un comprobante (COMPRA);
        // los AJUSTE y los movimientos sin referencia no tienen a dónde llevar.
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotonComprobante());
        btnVerComprobante.addActionListener(e -> abrirComprobante());
        tabla.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent evt) {
                if (evt.getClickCount() == 2) abrirComprobante();
            }
        });

        cmbTipo.addActionListener(e -> cargarDatos()); // el filtro Tipo ahora sí aplica al cambiarlo
        // Producto: se filtra mientras se escribe, como en los demás listados. No consulta la
        // base: filtrar() trabaja sobre los movimientos ya traídos del rango de fechas.
        txtProducto.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
        });
        btnBuscar.addActionListener(e -> cargarDatos()); // re-consulta acotada por el rango de fechas
        btnLimpiar.addActionListener(e -> {
            txtProducto.setText("");
            cmbTipo.setSelectedIndex(0);
            spnDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            spnHasta.setValue(new Date());
            cargarDatos();
        });
    }

    /**
     * Muestra el texto completo al pasar el mouse. La tabla no es editable y no tiene cuadro de
     * detalle, así que el tooltip es la única forma de leer una celda cortada. Solo se pone cuando
     * el texto existe, para no dejar un tooltip vacío sobre las celdas en blanco.
     */
    private class TextoConTooltipRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, value, sel, foc, row, col);
            String texto = value != null ? value.toString() : "";
            setToolTipText(texto.isBlank() || "-".equals(texto) ? null : texto);
            return componente;
        }
    }

    /** Escribe el Tipo con mayúscula inicial y en color: "Entrada" verde, "Salida" rojo. */
    private class TipoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, value, sel, foc, row, col);
            setHorizontalAlignment(SwingConstants.CENTER);
            setText(Theme.textoDeEstado(String.valueOf(value))); // "ENTRADA" -> "Entrada"
            if (!sel) {
                String tipo = String.valueOf(value);
                if (TipoMovimientoStock.ENTRADA.equals(tipo)) componente.setForeground(Theme.TEXT_OK);
                else if (TipoMovimientoStock.SALIDA.equals(tipo)) componente.setForeground(Theme.TEXT_DANGER);
                else componente.setForeground(Theme.TEXT_PRIMARY);
            }
            return componente;
        }
    }
}
