package com.kiosco.ui;

import com.kiosco.constants.EstadoCompra;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Compra;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;

/**
 * Pantalla de historial de compras a proveedores (las compras de mercadería que hace
 * el kiosco). Es una ventana interna del escritorio de la aplicación.
 * <ul>
 *   <li>Lista las compras de un rango de fechas (por defecto, los últimos 6 meses).</li>
 *   <li>Permite filtrar por texto (ID, proveedor, factura o estado) y por estado
 *       (logístico: Recibida / Cancelada; o de pago: Pagada / Pago parcial / Sin pagos).</li>
 *   <li>Muestra al pie la cantidad de compras, el total comprado y cuánto se debe aún
 *       a los proveedores (compras con saldo pendiente).</li>
 *   <li>"Ver Detalle" (o doble clic en una fila) abre {@code DetalleCompraDialog}.</li>
 *   <li>"Anular Compra" cancela la compra y descuenta del stock lo que había ingresado.</li>
 * </ul>
 * Colabora con {@code CompraService}, que valida los permisos: el menú muestra esta
 * pantalla con {@code COMPRAS_HISTORIAL}, y anular exige además {@code COMPRAS_ANULAR}.
 * Las filas con saldo pendiente se pintan en rojo suave y las canceladas en rojo.
 */
public class HistorialComprasFrame extends JInternalFrame {

    /** Usuario logueado; el service valida sus permisos en cada operación. */
    private final Usuario usuarioActual;
    /** Service de compras: consulta, resume saldos y anula compras. */
    private final CompraService compraService;

    /** Texto libre para buscar por ID, proveedor, factura o estado. */
    private JTextField txtBusquedaGeneral;
    /** Fecha inicial y final del rango consultado (selectores de fecha). */
    private javax.swing.JSpinner txtDesde;
    private javax.swing.JSpinner txtHasta;

    private JButton btnBuscar;
    private JButton btnAnular;
    /** Pie: compras y total; etiqueta con las que tienen saldo; botones de acción. */
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();
    private JButton btnLimpiar;
    private JButton btnVerDetalle;
    /** Filtro por estado logístico o de pago. */
    private javax.swing.JComboBox<String> cmbEstadoFiltro;
    /** Tabla visual de compras; sus datos viven en {@code tableModel}. */
    private JTable tbl;
    /** Datos de la tabla, uno por compra mostrada. La columna ID (0) está oculta pero se usa para identificar la selección. */
    private DefaultTableModel tableModel;

    /** Compras actualmente mostradas en la tabla (ya filtradas); "Ver Detalle" y "Anular" buscan sobre esta lista. */
    private List<Compra> compras;

    /** Formato de fecha dd/MM/yyyy para la columna Fecha. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Construye la pantalla y carga las compras del período por defecto (últimos 6 meses).
     *
     * @param usuarioActual usuario logueado; el service lo usa para validar permisos
     */
    public HistorialComprasFrame(Usuario usuarioActual) {
        super("Historial de Compras", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.compras = new ArrayList<>();

        initializeComponents();
        setupLayout();
        setupEvents();
        // Carga inicial de datos.
        cargarDatos();
    }

    /**
     * Crea los filtros, los botones y la tabla (con colores según el estado de cada fila).
     * La tabla no es editable: el historial solo se consulta.
     */
    private void initializeComponents() {
        txtBusquedaGeneral = new JTextField(30);
        txtBusquedaGeneral.setToolTipText("Buscar por ID, Proveedor, Factura, etc.");

        txtDesde = com.kiosco.ui.soporte.Theme.dateSpinner(java.time.LocalDate.now().minusMonths(6));
        txtHasta = com.kiosco.ui.soporte.Theme.dateSpinner(java.time.LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnAnular = new JButton("Anular Compra");
        com.kiosco.ui.soporte.Theme.destructive(btnAnular); // no se deshace: mismo estilo que Eliminar
        btnAnular.setToolTipText("Revierte el stock que ingresó con esta compra");
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalle = new JButton("Ver Detalle");
        // Opciones del filtro: estados logísticos (columna Estado) y estados de pago
        // derivados del saldo (columna Estado Pago). No incluye PENDIENTE porque
        // toda compra se registra directamente como RECIBIDA, así que ese filtro
        // nunca devolvería resultados.
        cmbEstadoFiltro = new javax.swing.JComboBox<>(new String[]{
            "Todos", EstadoCompra.RECIBIDA, EstadoCompra.CANCELADA,
            "Pagada", "Pago parcial", "Sin pagos"});

        // Configuración de la tabla.
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tableModel.addColumn("ID");
        tableModel.addColumn("Fecha");
        tableModel.addColumn("Proveedor");
        tableModel.addColumn("Factura");
        tableModel.addColumn("Forma Pago");
        tableModel.addColumn("Total");
        tableModel.addColumn("Saldo Pend.");
        tableModel.addColumn("Estado");        // logístico
        tableModel.addColumn("Estado Pago");   // derivado de saldo_pendiente

        tbl = new JTable(tableModel);
        tbl.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // Oculta la columna ID (sigue accesible en el modelo).
        javax.swing.table.TableColumn colIdCompra = tbl.getColumnModel().getColumn(0);
        colIdCompra.setMinWidth(0); colIdCompra.setMaxWidth(0); colIdCompra.setPreferredWidth(0); colIdCompra.setWidth(0);
        tbl.getColumnModel().getColumn(7).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer()); // Estado

        // Renderer de filas (el "pintor" de cada celda): rojo si la compra está anulada/cancelada;
        // rojo suave si tiene saldo pendiente > 0 (se le debe al proveedor); blanco en el resto.
        // No pinta las filas seleccionadas, para no tapar el color de selección.
        // convertRowIndexToModel traduce la fila de la vista a la del modelo (por si se reordena).
        tbl.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
                // Importes como moneda y a la derecha ("$236.257,00", no "236257.00").
                if (value instanceof java.math.BigDecimal) {
                    setText(com.kiosco.util.Formato.moneda((java.math.BigDecimal) value));
                    setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
                } else {
                    setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
                }
                if (!isSel) {
                    int m = table.convertRowIndexToModel(row);
                    String estado = (String) tableModel.getValueAt(m, 7);
                    java.math.BigDecimal saldo = java.math.BigDecimal.ZERO;
                    try {
                        Object sv = tableModel.getValueAt(m, 6);
                        if (sv instanceof java.math.BigDecimal) saldo = (java.math.BigDecimal) sv;
                        else if (sv != null) saldo = new java.math.BigDecimal(sv.toString());
                    } catch (Exception ex) { /* saldo 0 */ }

                    if ("ANULADA".equalsIgnoreCase(estado) || EstadoCompra.CANCELADA.equalsIgnoreCase(estado)) {
                        c.setBackground(com.kiosco.ui.soporte.Theme.FILA_PELIGRO);
                        c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_DANGER);
                    } else if (saldo.compareTo(java.math.BigDecimal.ZERO) > 0) {
                        c.setBackground(com.kiosco.ui.soporte.Theme.FILA_PELIGRO); // deuda pendiente
                        c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_DANGER);
                    } else {
                        c.setBackground(Color.WHITE);
                        c.setForeground(Color.BLACK);
                    }
                }
                return c;
            }
        });
    }
    

    /** Arma la pantalla: panel de filtros arriba, tabla en el centro y resumen con botones abajo. */
    private void setupLayout() {
        setLayout(new BorderLayout());

        // Una sola fila, sin marco con título (como los demás listados): búsqueda de texto
        // (ocupa lo que sobra), fechas, estado y Buscar/Limpiar, que aplican todo junto.
        JPanel pFiltros = new JPanel(new GridBagLayout());
        pFiltros.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 4, 0, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridy = 0;
        gbc.gridx=0; pFiltros.add(new JLabel("Buscar:"), gbc);
        gbc.gridx=1; gbc.fill=GridBagConstraints.HORIZONTAL; gbc.weightx=1.0;
        pFiltros.add(txtBusquedaGeneral, gbc);
        gbc.fill=GridBagConstraints.NONE; gbc.weightx=0;
        gbc.gridx=2; pFiltros.add(new JLabel("Desde:"), gbc);
        gbc.gridx=3; pFiltros.add(txtDesde, gbc);
        gbc.gridx=4; pFiltros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx=5; pFiltros.add(txtHasta, gbc);
        gbc.gridx=6; pFiltros.add(new JLabel("Estado:"), gbc);
        gbc.gridx=7; pFiltros.add(cmbEstadoFiltro, gbc);
        gbc.gridx=8; pFiltros.add(btnBuscar, gbc);
        gbc.gridx=9; pFiltros.add(btnLimpiar, gbc);

        add(pFiltros, BorderLayout.NORTH);
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(tbl,
            "No hay compras en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);
        
        // Mismo orden que Historial de Ventas: la acción irreversible (Anular) al final.
        barraResumen.agregarAccion(btnVerDetalle);
        barraResumen.agregarAccion(btnAnular);
        add(barraResumen, BorderLayout.SOUTH);
    }

    /** Conecta botones, el combo de estado y el doble clic en una fila (abre el detalle). */
    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(this::handleLimpiar);
        btnVerDetalle.addActionListener(this::handleVerDetalle);
        btnAnular.addActionListener(this::handleAnular);
        cmbEstadoFiltro.addActionListener(this::handleBuscar);
        
        // Doble clic en la tabla abre el detalle.
        tbl.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) handleVerDetalle(null);
            }
        });
    }

/**
 * Pide la carga de datos para más tarde, en el hilo de eventos de Swing (EDT,
 * el hilo que dibuja la interfaz). Así la ventana se muestra primero y la consulta
 * corre después, sin trabar la apertura.
 */
private void cargarDatos() {
    // Consulta acotada por el rango de fechas de los selectores (en SQL, no trae todo).
    SwingUtilities.invokeLater(() -> handleBuscar(null));
}

    /**
     * Consulta las compras del rango de fechas (en SQL) y luego filtra en memoria
     * por texto (ID, proveedor, factura o estado) y por el estado elegido en el combo.
     * <ul>
     *   <li>El rango va desde las 00:00 de la fecha inicial hasta las 23:59:59 de la final,
     *       para incluir todo el último día.</li>
     *   <li>El texto no distingue mayúsculas de minúsculas.</li>
     *   <li>El estado elegido coincide si es el estado logístico o el de pago de la compra.</li>
     *   <li>Sin permiso de historial, el service rechaza la consulta y se avisa al usuario.</li>
     * </ul>
     * El resultado queda en {@code compras} y se vuelca a la tabla con {@code renderTable}.
     */
    private void handleBuscar(ActionEvent e) {
        try {
            LocalDate desde = com.kiosco.ui.soporte.Theme.spinnerDate(txtDesde);
            LocalDate hasta = com.kiosco.ui.soporte.Theme.spinnerDate(txtHasta);
            // El rango de fechas se acota en SQL (no se trae todo a memoria); texto y estado se filtran después.
            List<Compra> todas = compraService.findByFecha(desde.atStartOfDay(), hasta.atTime(23, 59, 59), usuarioActual);
            // Resultado del filtrado en memoria.
            List<Compra> filtradas = new ArrayList<>();

            String texto = txtBusquedaGeneral.getText().trim().toLowerCase();

            for (Compra c : todas) {
                // Filtro por texto.
                boolean coincideTexto = texto.isEmpty() ||
                    String.valueOf(c.getId()).contains(texto) ||
                    (c.getProveedor() != null && c.getProveedor().getNombre().toLowerCase().contains(texto)) ||
                    (c.getNumeroFactura() != null && c.getNumeroFactura().toLowerCase().contains(texto)) ||
                    (c.getEstadoCompra() != null && c.getEstadoCompra().toLowerCase().contains(texto));

                // Filtro por estado (combo).
                String estadoSel = (String) cmbEstadoFiltro.getSelectedItem();
                // Coincide por estado logístico (getEstadoCompra) o por estado de pago derivado (getEstadoPago)
                boolean coincideEstado = estadoSel == null || "Todos".equals(estadoSel)
                    || (c.getEstadoCompra() != null && c.getEstadoCompra().equalsIgnoreCase(estadoSel))
                    || estadoSel.equalsIgnoreCase(c.getEstadoPago());

                if (coincideTexto && coincideEstado) {
                    filtradas.add(c);
                }
            }
            compras = filtradas; // "Ver Detalle" y "Anular" buscan sobre lo mostrado
            renderTable(filtradas);

        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "el historial de compras", ex);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        }
    }
    
    /** Restablece los filtros (texto vacío, últimos 6 meses, estado "Todos") y recarga. */
    private void handleLimpiar(ActionEvent e) {
        txtBusquedaGeneral.setText("");
        txtDesde.setValue(java.util.Date.from(java.time.LocalDate.now().minusMonths(6).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        txtHasta.setValue(new java.util.Date());
        cmbEstadoFiltro.setSelectedIndex(0); // Todos
        cargarDatos();
    }
    
    /**
     * Anula la compra seleccionada y devuelve el stock que había ingresado.
     *
     * Permite deshacer una compra mal cargada. El service revierte el stock, exige
     * el permiso COMPRAS_ANULAR y deja constancia en la auditoría. La compra no se
     * borra: queda con estado CANCELADA para conservar el rastro.
     * <p>
     * Pasos: 1) tomar la compra elegida en la tabla, 2) pedir confirmación explicando
     * el efecto sobre el stock, 3) llamar a {@code CompraService.cancelarCompra},
     * 4) recargar la lista. El service rechaza anular una compra ya cancelada o ya pagada;
     * esos casos se muestran como advertencia, no como falla del sistema.</p>
     */
    private void handleAnular(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione una compra para anular.");
            return;
        }

        // El id sale de la columna oculta; con él se busca la compra completa en la lista cargada.
        Integer id = (Integer) tbl.getValueAt(row, 0);
        Compra compra = compras.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst().orElse(null);
        if (compra == null) return;

        String proveedor = compra.getProveedor() != null
            ? compra.getProveedor().getNombre() : "sin proveedor";
        // Solo una compra RECIBIDA ingresó mercadería; solo en ese caso anular descuenta stock.
        boolean devuelveStock = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());

        // Los botones nombran su acción (no Sí/No) y el foco inicial queda en
        // "Volver", la opción que no modifica nada.
        String mensaje =
            "<html><body style='width:340px'>"
          + "Vas a anular la compra <b>#" + compra.getId() + "</b> a <b>" + proveedor + "</b>"
          + (compra.getNumeroFactura() != null && !compra.getNumeroFactura().isBlank()
                ? ", factura " + compra.getNumeroFactura() : "")
          + ".<br><br>"
          + (devuelveStock
                ? "<b><font color='#B91C1C'>Se va a descontar del stock la mercadería que "
                  + "ingresó con esta compra.</font></b><br><br>"
                : "Esta compra no ingresó stock, así que el inventario no cambia.<br><br>")
          + "La compra queda registrada como CANCELADA: no se borra, para no perder "
          + "el rastro."
          + "</body></html>";

        Object[] opciones = { "Volver", "Anular compra" };
        int r = JOptionPane.showOptionDialog(this, mensaje, "Anular compra",
            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
            null, opciones, opciones[0]);
        if (r != 1) return;   // cerrar con X o Escape (-1) también cae acá

        try {
            java.math.BigDecimal pagado = compraService.cancelarCompra(id, usuarioActual);
            String aviso = pagado.signum() > 0
                ? "\n\nYa se le habían pagado " + com.kiosco.util.Formato.moneda(pagado)
                  + " al proveedor. El sistema NO los devuelve a la caja: cuando el proveedor "
                  + "los reintegre (efectivo, transferencia o saldo a favor), registralo como "
                  + "Ingreso en Control de Caja."
                : "";
            com.kiosco.ui.soporte.Avisos.info(this, (devuelveStock
                    ? "Compra anulada. El stock fue devuelto."
                    : "Compra anulada.") + aviso);
            handleBuscar(null);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // Reglas de negocio (por ejemplo, compra ya cancelada o ya pagada): no son fallas.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "anular la compra", ex);
        }
    }

    /**
     * Abre el diálogo de detalle de la compra seleccionada (botón Ver Detalle o doble
     * clic). Si no hay fila elegida, avisa. Recibe {@code null} cuando lo invoca el doble clic.
     */
    private void handleVerDetalle(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione una compra para ver el detalle.");
            return;
        }
        
        Integer id = (Integer) tbl.getValueAt(row, 0);
        // Se busca la compra completa en la lista cargada.
        Compra compraSeleccionada = compras.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElse(null);
        
        if (compraSeleccionada != null) {
            // Se abre el diálogo de detalle.
            java.awt.Window parent = SwingUtilities.getWindowAncestor(this);
            DetalleCompraDialog dialog = new DetalleCompraDialog(parent, compraSeleccionada);
            dialog.setVisible(true);
        }
    }

    /**
     * Vuelca las compras en la tabla y actualiza el resumen del pie: cantidad de compras,
     * total comprado, cuántas tienen saldo pendiente (y cuánto suman) y cuántas están anuladas.
     * El total suma todas las compras mostradas, incluidas las canceladas; el saldo
     * pendiente excluye las canceladas.
     */
    private void renderTable(List<Compra> list) {
        tableModel.setRowCount(0);
        java.math.BigDecimal total = java.math.BigDecimal.ZERO;
        int anuladas = 0;

        // El saldo pendiente NO se calcula acá: lo resume CompraService, para que
        // todas las pantallas usen el mismo cálculo de lo que se debe a proveedores
        // y las cifras coincidan.
        CompraService.ResumenSaldos saldos = CompraService.resumirSaldos(list);

        for (Compra c : list) {
            if (c.getTotalCompra() != null) total = total.add(c.getTotalCompra());
            if (EstadoCompra.CANCELADA.equals(c.getEstadoCompra())) anuladas++;
            tableModel.addRow(new Object[]{
                c.getId(),
                c.getFechaCompra() != null ? c.getFechaCompra().format(DF) : "",
                c.getProveedor() != null ? c.getProveedor().getNombre() : "Sin Prov.",
                c.getNumeroFactura(),
                // Texto para el usuario ("Transferencia / QR"), no el código guardado.
                c.getFormaPago() != null ? com.kiosco.constants.FormaPago.etiqueta(c.getFormaPago()) : "",
                c.getTotalCompra(),
                c.getSaldoPendienteOCero(),
                c.getEstadoCompra(),
                c.getEstadoPago()
            });
        }

        // Resumen: cantidad de compras y total comprado. Lo que falta pagar va en la etiqueta,
        // solo si hay: es lo que requiere acción.
        java.util.List<String> partes = new java.util.ArrayList<>();
        partes.add(list.size() + (list.size() == 1 ? " compra" : " compras"));
        partes.add("Total " + com.kiosco.util.Formato.moneda(total));
        if (anuladas > 0) partes.add(anuladas + (anuladas == 1 ? " anulada" : " anuladas"));
        barraResumen.setDatos(partes.toArray(new String[0]));
        barraResumen.setAlerta(saldos.cantidad == 0 ? null
            : saldos.cantidad + (saldos.cantidad == 1 ? " con saldo" : " con saldo")
                + " · se debe " + com.kiosco.util.Formato.moneda(saldos.total));
    }
}