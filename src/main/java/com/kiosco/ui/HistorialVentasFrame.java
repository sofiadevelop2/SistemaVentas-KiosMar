package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.EstadoVenta;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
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
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;

public class HistorialVentasFrame extends JInternalFrame {

    private final Usuario usuarioActual;
    private final UsuarioService usuarioService;
    private final AuditoriaService auditoriaService;
    private final VentaService ventaService;

    private JTextField txtBusquedaGeneral;
    private javax.swing.JSpinner spnDesde;
    private javax.swing.JSpinner spnHasta;
    private JButton btnBuscar;
    /** Renglón de contexto: cuántas ventas y cuánto se facturó. */
    private JLabel lblResumenVentas;
    /** Renglón de alerta: las anuladas, que son lo único que puede sorprender. */
    private JLabel lblResumen;
    private JButton btnLimpiar;
    private JButton btnAnular;
    private JButton btnDetalle;
    private JButton btnTicket;
    private JTable tblVentas;
    private DefaultTableModel modelVentas;
    private final com.kiosco.dao.VentaPagoDAO ventaPagoDAO = new com.kiosco.dao.VentaPagoDAO();

    private List<Venta> ventas;

    public HistorialVentasFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
        this.ventaService = new VentaService();

        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();

        cargarDatos();
    }

    private void initializeComponents() {
        txtBusquedaGeneral = new JTextField(30);
        txtBusquedaGeneral.setToolTipText("Buscar en todas las columnas (ID, Número Venta, Cliente, Total, Estado, etc.)");

        spnDesde = com.kiosco.util.Theme.dateSpinner(LocalDate.now().minusMonths(6));
        spnHasta = com.kiosco.util.Theme.dateSpinner(LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnAnular = new JButton("Anular");
        btnAnular.setEnabled(false); // se habilita al seleccionar una venta
        btnAnular.setOpaque(true);
        btnAnular.setBorderPainted(false);
        btnAnular.setBackground(new Color(0xCDE7FA)); // celeste pastel
        btnAnular.setForeground(new Color(0x1D4ED8));
        btnDetalle = new JButton("Ver Detalle / Devolver");
        btnTicket = new JButton("Ver Ticket");
        btnTicket.setEnabled(false);

        modelVentas = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        modelVentas.addColumn("ID");
        modelVentas.addColumn("Número");
        modelVentas.addColumn("Fecha");
        modelVentas.addColumn("Cliente");
        modelVentas.addColumn("Total");
        modelVentas.addColumn("Estado");
        modelVentas.addColumn("Tipo");
        modelVentas.addColumn("Pago");
        modelVentas.addColumn("Usuario");

        tblVentas = new JTable(modelVentas);
        tblVentas.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ocultarColumna(tblVentas, 0); // FIX 3: ocultar ID (sigue accesible en el modelo)
        tblVentas.getColumnModel().getColumn(5).setCellRenderer(com.kiosco.util.Theme.badgeRenderer()); // Estado

    }

    private void setupLayout() {
        setLayout(new BorderLayout());

        JPanel filtros = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        // Búsqueda general
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        filtros.add(new JLabel("Búsqueda General:"), gbc);
        gbc.gridx = 2; gbc.gridwidth = 3; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        filtros.add(txtBusquedaGeneral, gbc);
        gbc.gridx = 5; gbc.gridwidth = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;
        filtros.add(btnLimpiar, gbc);

        // Filtros de fecha
        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;
        filtros.add(new JLabel("Desde:"), gbc);
        gbc.gridx = 1;
        filtros.add(spnDesde, gbc);

        gbc.gridx = 2;
        filtros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx = 3;
        filtros.add(spnHasta, gbc);
        gbc.gridx = 4; gbc.gridwidth = 2;
        filtros.add(btnBuscar, gbc);

        gbc.gridx = 6; gbc.gridwidth = 1;
        filtros.add(btnAnular, gbc);

        gbc.gridx = 7;
        btnDetalle.setEnabled(usuarioService.hasPermission(usuarioActual, Permisos.DEVOLVER_VENTAS));
        filtros.add(btnDetalle, gbc);

        gbc.gridx = 8;
        filtros.add(btnTicket, gbc);

        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));

        add(filtros, BorderLayout.NORTH);
        add(new JScrollPane(tblVentas), BorderLayout.CENTER);

        // Dos renglónes en vez de uno, igual que el resumen de Historial de Caja:
        // el conteo y las anuladas iban en la misma línea separados por barras, con
        // el mismo peso. Que haya ventas anuladas es lo que puede explicar por qué
        // el facturado no es el que uno esperaba, y quedaba al final de todo.
        lblResumenVentas = new JLabel(" ");
        lblResumenVentas.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        lblResumenVentas.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);

        lblResumen = new JLabel(" ");
        lblResumen.setFont(new java.awt.Font("Arial", java.awt.Font.BOLD, 13));
        lblResumen.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);

        JPanel panelResumen = new JPanel();
        panelResumen.setLayout(new javax.swing.BoxLayout(panelResumen, javax.swing.BoxLayout.Y_AXIS));
        panelResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        lblResumenVentas.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblResumen.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        panelResumen.add(lblResumenVentas);
        panelResumen.add(lblResumen);
        add(panelResumen, BorderLayout.SOUTH);
    }

    private void setupEvents() {
        btnBuscar.addActionListener(e -> handleBuscar());
        btnLimpiar.addActionListener(e -> handleLimpiar());
        btnAnular.addActionListener(e -> anularSeleccionada());
        btnDetalle.addActionListener(e -> verDetalleSeleccionada());
        btnTicket.addActionListener(e -> verTicketSeleccionado());
        tblVentas.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boolean haySeleccion = tblVentas.getSelectedRow() >= 0;
                btnAnular.setEnabled(haySeleccion);
                btnTicket.setEnabled(haySeleccion);
            }
        });
    }

    private void verTicketSeleccionado() {
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una venta", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);

        try {
            // El Service devuelve el texto; abrir la ventana es cosa de la UI.
            String textoTicket = ventaService.generarTextoTicket(ventaId, usuarioActual);
            TicketPreviewDialog.mostrar(textoTicket);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "generar el ticket", ex);
        }
    }

    private void verDetalleSeleccionada() {
        if (!usuarioService.hasPermission(usuarioActual, Permisos.DEVOLVER_VENTAS)) {
            JOptionPane.showMessageDialog(this, "Acceso denegado", "Permisos", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una venta", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int modelRow = tblVentas.convertRowIndexToModel(row);

        // Venta liviana para el diálogo (id + datos de display); el detalle se carga por el Service.
        Venta v = new Venta();
        v.setId((Integer) modelVentas.getValueAt(modelRow, 0));
        v.setNumeroVenta(String.valueOf(modelVentas.getValueAt(modelRow, 1)));
        v.setClienteNombre(String.valueOf(modelVentas.getValueAt(modelRow, 3)));
        v.setEstadoVenta(String.valueOf(modelVentas.getValueAt(modelRow, 5)));

        java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(this);
        java.awt.Frame owner = (w instanceof java.awt.Frame) ? (java.awt.Frame) w : null;
        DetalleVentaDialog dialog = new DetalleVentaDialog(owner, v, usuarioActual, ventaService);
        dialog.setVisible(true);

        // Refrescar por si hubo devoluciones (cambia total/estado en reportes)
        handleBuscar();
    }

    private void setupWindow() {
        setTitle("Historial de Ventas");
        setSize(1050, 650);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);

        // Cargar todas las ventas al iniciar
        cargarDatos();
    }

    private void cargarDatos() {
        handleBuscar(); // carga acotada por el rango de fechas por defecto
    }

    /** Forma de pago principal (mayor monto) de la venta; "-" si no hay pagos. FIX 6. */
    private String formaPagoPrincipal(Integer ventaId) {
        if (ventaId == null) return "-";
        try {
            java.util.List<com.kiosco.model.VentaPago> pagos = ventaPagoDAO.findByVentaId(ventaId);
            if (pagos == null || pagos.isEmpty()) return "-";
            com.kiosco.model.VentaPago top = pagos.get(0);
            for (com.kiosco.model.VentaPago vp : pagos) {
                if (vp.getMonto() != null && (top.getMonto() == null || vp.getMonto().compareTo(top.getMonto()) > 0)) {
                    top = vp;
                }
            }
            return top.getFormaPago() != null ? top.getFormaPago() : "-";
        } catch (Exception e) {
            return "-";
        }
    }

    /** Oculta una columna del JTable manteniéndola accesible en el modelo. FIX 3. */
    private void ocultarColumna(JTable tabla, int col) {
        javax.swing.table.TableColumn c = tabla.getColumnModel().getColumn(col);
        c.setMinWidth(0); c.setMaxWidth(0); c.setPreferredWidth(0); c.setWidth(0);
    }

    private void renderTable(List<Venta> ventas) {
        modelVentas.setRowCount(0);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        int mostradas = 0, anuladas = 0;
        java.math.BigDecimal facturado = java.math.BigDecimal.ZERO;

        // CORRECCIÓN: Validación exhaustiva de nulos para evitar el error "de la v"
        for (Venta v : ventas) {
            if (v == null) continue; // Saltar si el objeto venta es nulo

            // Validar Fecha
            String fechaStr = (v.getFechaVenta() != null) ? v.getFechaVenta().format(fmt) : "Sin Fecha";
            
            // Validar Usuario (Puede ser null si se borró el usuario)
            String usuarioStr = "Desconocido";
            if (v.getUsuario() != null && v.getUsuario().getNombreCompleto() != null) {
                usuarioStr = v.getUsuario().getNombreCompleto();
            }

            // Validar Cliente
            String clienteStr = "Consumidor Final";
            if (v.getClienteNombre() != null) {
                clienteStr = v.getClienteNombre();
            }

            // Validar Total
            String totalStr = (v.getTotalVenta() != null) ? com.kiosco.util.Formato.moneda(v.getTotalVenta()) : "$0.00";

            modelVentas.addRow(new Object[]{
                v.getId(),
                v.getNumeroVenta() != null ? v.getNumeroVenta() : "-",
                fechaStr,
                clienteStr,
                totalStr,
                v.getEstadoVenta() != null ? v.getEstadoVenta() : "N/A",
                v.getTipoVenta() != null ? v.getTipoVenta() : "N/A",
                formaPagoPrincipal(v.getId()),
                usuarioStr
            });

            mostradas++;
            boolean anulada = com.kiosco.constants.EstadoVenta.ANULADA.equals(v.getEstadoVenta());
            if (anulada) anuladas++;
            // Las anuladas no suman al facturado: si sumaran, el total del pie no
            // coincidiría con lo que la caja dice que entró.
            else if (v.getTotalVenta() != null) facturado = facturado.add(v.getTotalVenta());
        }

        // Mismo patrón que Movimientos de Stock: el conteo y el desglose que
        // uno viene a mirar. Acá, cuánto se facturó y cuántas se anularon.
        lblResumenVentas.setText("Ventas: " + mostradas
            + "   ·   Facturado: " + com.kiosco.util.Formato.moneda(facturado));

        // El rojo aparece solo cuando hay algo que explica el número de arriba.
        // Sin anuladas el renglón dice que no las hay, en vez de quedar vacío: un
        // pie en blanco se lee como que algo no cargó.
        lblResumen.setText(anuladas > 0
            ? anuladas + (anuladas == 1 ? " venta anulada (no suma al facturado)"
                                        : " ventas anuladas (no suman al facturado)")
            : "Sin ventas anuladas");
        lblResumen.setForeground(anuladas > 0
            ? new Color(200, 0, 0)
            : com.kiosco.util.Theme.TEXT_SECONDARY);
    }

    private void handleBuscar() {
        try {
            // Acotar por rango de fechas en SQL (no traer todo a memoria); el texto se filtra después.
            LocalDate desde = com.kiosco.util.Theme.spinnerDate(spnDesde);
            LocalDate hasta = com.kiosco.util.Theme.spinnerDate(spnHasta);
            List<Venta> todas = ventaService.findByFecha(desde, hasta);
            List<Venta> filtradas = new ArrayList<>();
            
            // Si hay búsqueda general, filtrar por texto
            String busquedaGeneral = txtBusquedaGeneral.getText().trim();
            if (!busquedaGeneral.isEmpty()) {
                String busquedaLower = busquedaGeneral.toLowerCase();
                
                for (Venta v : todas) {
                    // Buscar en ID, Número Venta, Cliente, Total, Estado, Tipo, Usuario
                    if (String.valueOf(v.getId()).contains(busquedaLower) ||
                        (v.getNumeroVenta() != null && v.getNumeroVenta().toLowerCase().contains(busquedaLower)) ||
                        (v.getClienteNombre() != null && v.getClienteNombre().toLowerCase().contains(busquedaLower)) ||
                        (v.getTotalVenta() != null && com.kiosco.util.Formato.moneda(v.getTotalVenta()).contains(busquedaLower)) ||
                        (v.getEstadoVenta() != null && v.getEstadoVenta().toLowerCase().contains(busquedaLower)) ||
                        (v.getTipoVenta() != null && v.getTipoVenta().toLowerCase().contains(busquedaLower)) ||
                        (v.getUsuario() != null && v.getUsuario().getNombreCompleto().toLowerCase().contains(busquedaLower))) {
                        filtradas.add(v);
                    }
                }
            } else {
                // Si no hay búsqueda general, mostrar todas
                filtradas = todas;
            }
            renderTable(filtradas);

        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el historial de ventas", ex);
        }
    }
    
    private void handleLimpiar() {
        // Limpiar búsqueda y resetear el rango de fechas
        txtBusquedaGeneral.setText("");
        spnDesde.setValue(java.util.Date.from(LocalDate.now().minusMonths(6).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new java.util.Date());

        // Recargar todas las ventas
        cargarDatos();
    }

    private void anularSeleccionada() {
        if (!usuarioService.hasPermission(usuarioActual, Permisos.VENTAS_ANULAR)) {
            JOptionPane.showMessageDialog(this, "Acceso denegado", "Permisos", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una venta", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);
        String estado = (String) modelVentas.getValueAt(modelRow, 5);

        if (EstadoVenta.ANULADA.equalsIgnoreCase(estado)) {
            JOptionPane.showMessageDialog(this, "La venta ya está anulada", "Info", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        String motivo = JOptionPane.showInputDialog(this, "Motivo de anulación:", "Anular venta", JOptionPane.QUESTION_MESSAGE);
        if (motivo == null) {
            return;
        }

        int option = JOptionPane.showConfirmDialog(this, "¿Confirmar anulación de la venta #" + ventaId + "?", "Confirmar", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (option != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            ventaService.anularVenta(ventaId, usuarioActual, motivo);
            auditoriaService.registrarAnulacionVenta(usuarioActual, ventaId, motivo);
            handleBuscar();
            JOptionPane.showMessageDialog(this, "Venta anulada", "OK", JOptionPane.INFORMATION_MESSAGE);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            // Catch amplio a propósito: antes solo capturaba SQLException y se tragaba en
            // silencio cualquier RuntimeException (ej. validaciones de anularVenta), dejando
            // al usuario sin feedback. Ahora cualquier fallo se muestra.
            com.kiosco.util.UiErrores.operacion(this, "anular la venta", ex);
        }
    }
}
