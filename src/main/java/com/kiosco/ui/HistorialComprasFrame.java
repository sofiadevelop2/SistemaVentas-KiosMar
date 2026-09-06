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
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Compra;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;

public class HistorialComprasFrame extends JInternalFrame {

    private final Usuario usuarioActual;
    private final CompraService compraService;

    private JTextField txtBusquedaGeneral;
    private javax.swing.JSpinner txtDesde;
    private javax.swing.JSpinner txtHasta;

    private JButton btnBuscar;
    private JButton btnAnular;
    private JLabel lblResumen;
    private JButton btnLimpiar;
    private JButton btnVerDetalle; // Nuevo botón
    private javax.swing.JComboBox<String> cmbEstadoFiltro;
    private JTable tbl;
    private DefaultTableModel tableModel;

    private List<Compra> compras;

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public HistorialComprasFrame(Usuario usuarioActual) {
        super("Historial de Compras", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.compras = new ArrayList<>();

        initializeComponents();
        setupLayout();
        setupEvents();
        // Cargar datos al iniciar
        cargarDatos();
    }

    private void initializeComponents() {
        txtBusquedaGeneral = new JTextField(30);
        txtBusquedaGeneral.setToolTipText("Buscar por ID, Proveedor, Factura, etc.");

        txtDesde = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now().minusMonths(6));
        txtHasta = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnAnular = new JButton("Anular Compra");
        btnAnular.setToolTipText("Revierte el stock que ingresó con esta compra");
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalle = new JButton("Ver Detalle"); // Nuevo
        // Logísticos (columna Estado) + estado de pago derivado del saldo (columna Estado Pago).
        // Sin PENDIENTE: ninguna compra puede quedar en ese estado. registrarCompra
        // marca RECIBIDA en el mismo acto, y recibirCompra —lo único que consumía
        // el estado intermedio— se eliminó. Un filtro que nunca puede devolver
        // nada no informa: hace dudar de la búsqueda.
        cmbEstadoFiltro = new javax.swing.JComboBox<>(new String[]{
            "Todos", EstadoCompra.RECIBIDA, EstadoCompra.CANCELADA,
            "Pagada", "Pago parcial", "Sin pagos"});

        // Configuración de Tabla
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
        // FIX 3: ocultar columna ID (sigue accesible en el modelo)
        javax.swing.table.TableColumn colIdCompra = tbl.getColumnModel().getColumn(0);
        colIdCompra.setMinWidth(0); colIdCompra.setMaxWidth(0); colIdCompra.setPreferredWidth(0); colIdCompra.setWidth(0);
        tbl.getColumnModel().getColumn(7).setCellRenderer(com.kiosco.util.Theme.badgeRenderer()); // Estado

        // RENDERER: rojo si está anulada/cancelada o si tiene saldo pendiente > 0
        tbl.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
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
                        c.setBackground(new Color(255, 230, 230));
                        c.setForeground(Color.RED);
                    } else if (saldo.compareTo(java.math.BigDecimal.ZERO) > 0) {
                        c.setBackground(new Color(255, 235, 235)); // deuda pendiente
                        c.setForeground(new Color(150, 0, 0));
                    } else {
                        c.setBackground(Color.WHITE);
                        c.setForeground(Color.BLACK);
                    }
                }
                return c;
            }
        });
    }
    

    private void setupLayout() {
        setLayout(new BorderLayout());

        JPanel pFiltros = new JPanel(new GridBagLayout());
        pFiltros.setBorder(BorderFactory.createTitledBorder("Filtros y Búsqueda"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        // Fila 1: Busqueda General
        gbc.gridx=0; gbc.gridy=0; pFiltros.add(new JLabel("General:"), gbc);
        gbc.gridx=1; gbc.gridwidth=3; gbc.fill=GridBagConstraints.HORIZONTAL; pFiltros.add(txtBusquedaGeneral, gbc);
        gbc.gridx=4; gbc.gridwidth=1; gbc.fill=GridBagConstraints.NONE; pFiltros.add(btnLimpiar, gbc);

        // Fila 2: Fechas y Botones
        gbc.gridx=0; gbc.gridy=1; pFiltros.add(new JLabel("Desde:"), gbc);
        gbc.gridx=1; pFiltros.add(txtDesde, gbc);
        gbc.gridx=2; pFiltros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx=3; pFiltros.add(txtHasta, gbc);
        gbc.gridx=4; pFiltros.add(btnBuscar, gbc);
        gbc.gridx=5; pFiltros.add(new JLabel("Estado:"), gbc);
        gbc.gridx=6; pFiltros.add(cmbEstadoFiltro, gbc);

        add(pFiltros, BorderLayout.NORTH);
        add(new JScrollPane(tbl), BorderLayout.CENTER);
        
        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        JPanel pBotones = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT));
        pBotones.add(btnAnular);
        pBotones.add(btnVerDetalle);
        JPanel pSur = new JPanel(new BorderLayout());
        pSur.add(lblResumen, BorderLayout.WEST);
        pSur.add(pBotones, BorderLayout.EAST);
        add(pSur, BorderLayout.SOUTH);
    }

    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(this::handleLimpiar);
        btnVerDetalle.addActionListener(this::handleVerDetalle);
        btnAnular.addActionListener(this::handleAnular);
        cmbEstadoFiltro.addActionListener(this::handleBuscar);
        
        // Doble click en tabla
        tbl.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) handleVerDetalle(null);
            }
        });
    }

// Cambia el método cargarDatos por este:
private void cargarDatos() {
    // Carga acotada por el rango de fechas por defecto (consulta en SQL, no findAll).
    SwingUtilities.invokeLater(() -> handleBuscar(null));
}

    private void handleBuscar(ActionEvent e) {
        try {
            LocalDate desde = com.kiosco.util.Theme.spinnerDate(txtDesde);
            LocalDate hasta = com.kiosco.util.Theme.spinnerDate(txtHasta);
            // Acotar por rango de fechas en SQL (no traer todo a memoria); texto/estado se filtran después.
            List<Compra> todas = compraService.findByFecha(desde.atStartOfDay(), hasta.atTime(23, 59, 59));
            List<Compra> filtradas = new ArrayList<>();

            String texto = txtBusquedaGeneral.getText().trim().toLowerCase();

            for (Compra c : todas) {
                // Filtro Texto
                boolean coincideTexto = texto.isEmpty() ||
                    String.valueOf(c.getId()).contains(texto) ||
                    (c.getProveedor() != null && c.getProveedor().getNombre().toLowerCase().contains(texto)) ||
                    (c.getNumeroFactura() != null && c.getNumeroFactura().toLowerCase().contains(texto)) ||
                    (c.getEstadoCompra() != null && c.getEstadoCompra().toLowerCase().contains(texto));

                // Filtro Estado (combo rápido)
                String estadoSel = (String) cmbEstadoFiltro.getSelectedItem();
                // Coincide por estado logístico (getEstadoCompra) o por estado de pago derivado (getEstadoPago)
                boolean coincideEstado = estadoSel == null || "Todos".equals(estadoSel)
                    || (c.getEstadoCompra() != null && c.getEstadoCompra().equalsIgnoreCase(estadoSel))
                    || estadoSel.equalsIgnoreCase(c.getEstadoPago());

                if (coincideTexto && coincideEstado) {
                    filtradas.add(c);
                }
            }
            compras = filtradas; // para que "Ver Detalle" busque sobre lo mostrado
            renderTable(filtradas);

        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el historial de compras", ex);
        }
    }
    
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
     * Hasta ahora no había forma de deshacer una compra desde la aplicación: se
     * registraba, el stock se movía, y una cantidad mal cargada solo se
     * arreglaba tocando la base a mano. El Service ya sabía hacerlo (revierte
     * stock, exige COMPRAS_ANULAR y audita); faltaba el botón.
     */
    private void handleAnular(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una compra para anular.");
            return;
        }

        Integer id = (Integer) tbl.getValueAt(row, 0);
        Compra compra = compras.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst().orElse(null);
        if (compra == null) return;

        String proveedor = compra.getProveedor() != null
            ? compra.getProveedor().getNombre() : "sin proveedor";
        boolean devuelveStock = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());

        // Botones que nombran su acción, no Sí/No: misma razón que en el diálogo
        // de baja. Y el foco arranca en "Volver", que es lo que no rompe nada.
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
            compraService.cancelarCompra(id, usuarioActual);
            JOptionPane.showMessageDialog(this,
                devuelveStock
                    ? "Compra anulada. El stock fue devuelto."
                    : "Compra anulada.",
                "Listo", JOptionPane.INFORMATION_MESSAGE);
            handleBuscar(null);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // Reglas del negocio (ya cancelada, ya pagada): no son fallas.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede anular", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "anular la compra", ex);
        }
    }

    private void handleVerDetalle(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una compra para ver el detalle.");
            return;
        }
        
        Integer id = (Integer) tbl.getValueAt(row, 0);
        // Buscar la compra completa en la lista cargada
        Compra compraSeleccionada = compras.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElse(null);
        
        if (compraSeleccionada != null) {
            // Abrir diálogo de detalle
            java.awt.Window parent = SwingUtilities.getWindowAncestor(this);
            DetalleCompraDialog dialog = new DetalleCompraDialog(parent, compraSeleccionada);
            dialog.setVisible(true);
        }
    }

    private void renderTable(List<Compra> list) {
        tableModel.setRowCount(0);
        java.math.BigDecimal total = java.math.BigDecimal.ZERO;
        int anuladas = 0;

        // El saldo pendiente NO se calcula acá: lo resume CompraService, que es
        // el mismo método que va a consumir cualquier otra pantalla que necesite
        // el dato. Dos sumas de "lo que le debemos a los proveedores" en dos
        // archivos distintos es como empiezan las cifras que no coinciden.
        CompraService.ResumenSaldos saldos = CompraService.resumirSaldos(list);

        for (Compra c : list) {
            if (c.getTotalCompra() != null) total = total.add(c.getTotalCompra());
            if (EstadoCompra.CANCELADA.equals(c.getEstadoCompra())) anuladas++;
            tableModel.addRow(new Object[]{
                c.getId(),
                c.getFechaCompra() != null ? c.getFechaCompra().format(DF) : "",
                c.getProveedor() != null ? c.getProveedor().getNombre() : "Sin Prov.",
                c.getNumeroFactura(),
                c.getFormaPago(),
                c.getTotalCompra(),
                c.getSaldoPendienteOCero(),
                c.getEstadoCompra(),
                c.getEstadoPago()
            });
        }

        // Mismo patrón que Movimientos de Stock: cuántas hay y el desglose que
        // importa. Acá lo que importa es cuánto se compró y cuánto falta pagar,
        // que es lo que uno viene a mirar a esta pantalla.
        lblResumen.setText(" Compras: " + list.size()
            + "   |   Total: " + com.kiosco.util.Formato.moneda(total)
            + "   ·   Con saldo: " + saldos.cantidad
            + " (" + com.kiosco.util.Formato.moneda(saldos.total) + ")"
            + (anuladas > 0 ? "   ·   Anuladas: " + anuladas : ""));
    }
}