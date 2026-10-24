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
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;

/**
 * Pantalla de historial de ventas. Es una ventana interna del escritorio de la aplicación
 * que se abre desde el menú con el permiso {@code VENTAS_HISTORIAL}.
 * <ul>
 *   <li>Lista las ventas de un rango de fechas (por defecto, el último mes) y
 *       permite buscar por texto en varias columnas.</li>
 *   <li>Al pie muestra cuántas ventas hay, cuánto se facturó y cuántas fueron anuladas.
 *       Las anuladas no suman al facturado.</li>
 *   <li>"Anular" (permiso {@code VENTAS_ANULAR}): pide motivo y confirmación, anula la
 *       venta y deja constancia en la auditoría.</li>
 *   <li>"Ver Detalle / Devolver" (permiso {@code DEVOLVER_VENTAS}): abre
 *       {@code DetalleVentaDialog}, donde se devuelven ítems.</li>
 *   <li>"Ver Ticket": muestra el comprobante de la venta en texto.</li>
 * </ul>
 * Colabora con {@code VentaService} (consulta, anulación y ticket), {@code UsuarioService}
 * (permisos) y {@code AuditoriaService} (registro de anulaciones). Los botones sobre una
 * fila se habilitan solo cuando hay una venta seleccionada; el permiso se vuelve a
 * verificar al apretar el botón y también lo exige el service.
 */
public class HistorialVentasFrame extends JInternalFrame {

    /** Usuario logueado; sus permisos habilitan o no las acciones. */
    private final Usuario usuarioActual;
    /** Service de usuarios, usado para consultar permisos. */
    private final UsuarioService usuarioService;
    /** Service de auditoría: deja constancia de las anulaciones de venta. */
    private final AuditoriaService auditoriaService;
    /** Service de ventas: consulta, anulación, devoluciones y texto del ticket. */
    private final VentaService ventaService;

    /** Texto libre: se busca en ID, número, cliente, total, estado, tipo y usuario. */
    private JTextField txtBusquedaGeneral;
    /** Fecha inicial y final del rango consultado (selectores de fecha). */
    private javax.swing.JSpinner spnDesde;
    private javax.swing.JSpinner spnHasta;
    private JButton btnBuscar;
    /** Renglón de contexto: cantidad de ventas y total facturado. */
    private JLabel lblResumenVentas;
    /** Renglón de alerta: cantidad de ventas anuladas, que explican diferencias en el total facturado. */
    private JLabel lblResumen;
    private JButton btnLimpiar;
    private JButton btnAnular;
    private JButton btnDetalle;
    private JButton btnTicket;
    /** Tabla visual de ventas; sus datos viven en {@code modelVentas}. */
    private JTable tblVentas;
    /** Datos de la tabla; la columna ID (0) está oculta pero se usa para identificar la venta elegida. */
    private DefaultTableModel modelVentas;

    private List<Venta> ventas;

    /**
     * Construye la pantalla y carga las ventas del período por defecto (último mes).
     *
     * @param usuarioActual usuario logueado; define qué acciones puede hacer y se pasa a los services
     */
    public HistorialVentasFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
        this.ventaService = new VentaService();

        // Se arma en pasos: componentes, distribución, eventos y ventana; al final se cargan los datos.
        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow(); // dispara la carga inicial de datos
    }

    /**
     * Crea filtros, botones y la tabla. Anular y Ver Ticket arrancan deshabilitados
     * porque actúan sobre una fila y todavía no hay ninguna elegida. La tabla es de
     * solo lectura, de selección única, con el ID oculto y la columna Estado dibujada como etiqueta de color.
     */
    private void initializeComponents() {
        txtBusquedaGeneral = new JTextField(30);
        txtBusquedaGeneral.setToolTipText("Buscar en todas las columnas (ID, Número Venta, Cliente, Total, Estado, etc.)");

        spnDesde = com.kiosco.ui.soporte.Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = com.kiosco.ui.soporte.Theme.dateSpinner(LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnAnular = new JButton("Anular");
        btnAnular.setEnabled(false); // se habilita al seleccionar una venta
        btnAnular.setOpaque(true);
        btnAnular.setBorderPainted(false);
        btnAnular.setBackground(com.kiosco.ui.soporte.Theme.BADGE_INFO_BG);
        btnAnular.setForeground(com.kiosco.ui.soporte.Theme.BADGE_INFO_TEXT);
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
        ocultarColumna(tblVentas, 0); // oculta el ID (sigue accesible en el modelo)
        tblVentas.getColumnModel().getColumn(5).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer()); // Estado

    }

    /** Arma la pantalla: filtros arriba, tabla en el centro y resumen con botones de acción abajo. */
    private void setupLayout() {
        setLayout(new BorderLayout());

        JPanel filtros = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        // Fila 1: búsqueda de texto, ocupando todo el ancho disponible.
        // Misma distribución que HistorialComprasFrame: "Buscar" y "Limpiar" van
        // juntos al final de la fila de filtros estructurados (fechas).
        gbc.gridx = 0; gbc.gridy = 0;
        filtros.add(new JLabel("Buscar:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 5; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        filtros.add(txtBusquedaGeneral, gbc);
        gbc.gridwidth = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;

        // Fila 2: fechas y botones Buscar/Limpiar.
        //
        // btnAnular, btnDetalle y btnTicket no van acá: son acciones sobre la fila
        // seleccionada y no controles del filtro, por lo que están en una barra de
        // acciones propia abajo (resumen a la izquierda, botones a la derecha),
        // igual que en HistorialComprasFrame.
        gbc.gridx = 0; gbc.gridy = 1;
        filtros.add(new JLabel("Desde:"), gbc);
        gbc.gridx = 1;
        filtros.add(spnDesde, gbc);
        gbc.gridx = 2;
        filtros.add(new JLabel("Hasta:"), gbc);
        gbc.gridx = 3;
        filtros.add(spnHasta, gbc);
        gbc.gridx = 4;
        filtros.add(btnBuscar, gbc);
        gbc.gridx = 5;
        filtros.add(btnLimpiar, gbc);

        filtros.setBorder(BorderFactory.createTitledBorder("Filtros"));

        add(filtros, BorderLayout.NORTH);
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(tblVentas,
            "No hay ventas en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);

        // Resumen en dos renglones, igual que en Historial de Caja: uno de contexto
        // (cantidad y facturado) y otro en negrita con las anuladas, que pueden
        // explicar por qué el facturado no es el esperado.
        lblResumenVentas = new JLabel(" ");
        lblResumenVentas.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        lblResumenVentas.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);

        lblResumen = new JLabel(" ");
        lblResumen.setFont(com.kiosco.ui.soporte.Theme.FONT_RESUMEN);
        lblResumen.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);

        JPanel panelResumen = new JPanel();
        panelResumen.setLayout(new javax.swing.BoxLayout(panelResumen, javax.swing.BoxLayout.Y_AXIS));
        panelResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        lblResumenVentas.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        lblResumen.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        panelResumen.add(lblResumenVentas);
        panelResumen.add(lblResumen);

        // Barra de acciones sobre la fila seleccionada. "Ver Detalle / Devolver"
        // solo se habilita si el usuario tiene el permiso DEVOLVER_VENTAS.
        btnDetalle.setEnabled(usuarioService.hasPermission(usuarioActual, Permisos.DEVOLVER_VENTAS));
        JPanel pBotones = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT));
        pBotones.add(btnTicket);
        pBotones.add(btnDetalle);
        pBotones.add(btnAnular);

        JPanel pSur = new JPanel(new BorderLayout());
        pSur.add(panelResumen, BorderLayout.WEST);
        pSur.add(pBotones, BorderLayout.EAST);
        add(pSur, BorderLayout.SOUTH);
    }

    /** Conecta los botones y habilita Anular y Ver Ticket solo cuando hay una venta seleccionada. */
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

    /**
     * Muestra el ticket (comprobante en texto) de la venta seleccionada en una vista previa.
     * El texto lo arma {@code VentaService} leyendo la venta, sus ítems y sus pagos de la
     * base; esta pantalla solo lo muestra. Si falla la lectura, informa el error.
     */
    private void verTicketSeleccionado() {
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione una venta");
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);

        try {
            // El service devuelve el texto del ticket; abrir la ventana es tarea de la UI.
            String textoTicket = ventaService.generarTextoTicket(ventaId, usuarioActual);
            TicketPreviewDialog.mostrar(textoTicket);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "generar el ticket", ex);
        }
    }

    /**
     * Abre el diálogo de detalle y devolución de la venta seleccionada (requiere el
     * permiso {@code DEVOLVER_VENTAS}). Al cerrarse el diálogo recarga la lista, porque
     * una devolución cambia el total de la venta.
     */
    private void verDetalleSeleccionada() {
        if (!usuarioService.hasPermission(usuarioActual, Permisos.DEVOLVER_VENTAS)) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Acceso denegado");
            return;
        }
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione una venta");
            return;
        }
        int modelRow = tblVentas.convertRowIndexToModel(row);

        // Venta liviana para el diálogo (id + datos de display); el detalle se carga por el Service.
        // Se arma con lo que ya muestra la tabla en vez de volver a leer la venta completa.
        Venta v = new Venta();
        v.setId((Integer) modelVentas.getValueAt(modelRow, 0));
        v.setNumeroVenta(String.valueOf(modelVentas.getValueAt(modelRow, 1)));
        v.setClienteNombre(String.valueOf(modelVentas.getValueAt(modelRow, 3)));
        v.setEstadoVenta(String.valueOf(modelVentas.getValueAt(modelRow, 5)));

        java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(this);
        java.awt.Frame owner = (w instanceof java.awt.Frame) ? (java.awt.Frame) w : null;
        DetalleVentaDialog dialog = new DetalleVentaDialog(owner, v, usuarioActual, ventaService);
        dialog.setVisible(true);

        // Se refresca por si hubo devoluciones (cambian el total de la venta).
        handleBuscar();
    }

    /** Configura título, tamaño y opciones de la ventana interna, y dispara la carga inicial. */
    private void setupWindow() {
        setTitle("Historial de Ventas");
        setSize(1050, 650);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);

        // Carga inicial de ventas.
        cargarDatos();
    }

    /** Carga las ventas del rango de fechas que muestran los selectores de fecha, sin filtro de texto previo. */
    private void cargarDatos() {
        handleBuscar(); // carga acotada por el rango de fechas por defecto
    }

    /**
     * Devuelve la forma de pago principal (la de mayor monto) de la venta; "-" si no hay pagos.
     * Una venta puede pagarse con varias formas (pago mixto, p. ej. efectivo y fiado), pero
     * la tabla tiene una sola columna "Pago", así que se muestra la de mayor importe.
     * Si la consulta falla devuelve "-" en vez de interrumpir el armado de la tabla.
     */
    private String formaPagoPrincipal(java.util.List<com.kiosco.model.VentaPago> pagos) {
        if (pagos == null || pagos.isEmpty()) return "-";
        com.kiosco.model.VentaPago top = pagos.get(0);
        for (com.kiosco.model.VentaPago vp : pagos) {
            if (vp.getMonto() != null && (top.getMonto() == null || vp.getMonto().compareTo(top.getMonto()) > 0)) {
                top = vp;
            }
        }
        return top.getFormaPago() != null ? top.getFormaPago() : "-";
    }

    /** Oculta una columna del JTable manteniéndola accesible en el modelo. */
    private void ocultarColumna(JTable tabla, int col) {
        javax.swing.table.TableColumn c = tabla.getColumnModel().getColumn(col);
        c.setMinWidth(0); c.setMaxWidth(0); c.setPreferredWidth(0); c.setWidth(0);
    }

    /**
     * Vuelca las ventas en la tabla y actualiza el resumen de cantidad, facturado y anuladas.
     * El facturado suma solo las ventas no anuladas. Los pagos llegan ya leídos (una consulta
     * por lote, en segundo plano) para mostrar la forma de pago principal.
     */
    private void renderTable(List<Venta> ventas,
                             java.util.Map<Integer, java.util.List<com.kiosco.model.VentaPago>> pagosPorVenta) {
        modelVentas.setRowCount(0);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        int mostradas = 0, anuladas = 0;
        java.math.BigDecimal facturado = java.math.BigDecimal.ZERO;

        // Cada dato se valida contra nulos para mostrar un valor por defecto en vez de fallar.
        for (Venta v : ventas) {
            if (v == null) continue; // se omiten ventas nulas

            // Fecha
            String fechaStr = (v.getFechaVenta() != null) ? v.getFechaVenta().format(fmt) : "Sin Fecha";
            
            // Usuario (puede ser null si se borró el usuario)
            String usuarioStr = "Desconocido";
            if (v.getUsuario() != null && v.getUsuario().getNombreCompleto() != null) {
                usuarioStr = v.getUsuario().getNombreCompleto();
            }

            // Cliente (sin nombre se muestra como Consumidor Final)
            String clienteStr = "Consumidor Final";
            if (v.getClienteNombre() != null) {
                clienteStr = v.getClienteNombre();
            }

            // Total
            String totalStr = (v.getTotalVenta() != null) ? com.kiosco.util.Formato.moneda(v.getTotalVenta()) : "$0.00";

            modelVentas.addRow(new Object[]{
                v.getId(),
                v.getNumeroVenta() != null ? v.getNumeroVenta() : "-",
                fechaStr,
                clienteStr,
                totalStr,
                v.getEstadoVenta() != null ? v.getEstadoVenta() : "N/A",
                v.getTipoVenta() != null ? v.getTipoVenta() : "N/A",
                formaPagoPrincipal(pagosPorVenta.get(v.getId())),
                usuarioStr
            });

            mostradas++;
            boolean anulada = com.kiosco.constants.EstadoVenta.ANULADA.equals(v.getEstadoVenta());
            if (anulada) anuladas++;
            // Las anuladas no suman al facturado, para que el total del pie
            // coincida con lo que la caja registró como ingreso.
            else if (v.getTotalVenta() != null) facturado = facturado.add(v.getTotalVenta());
        }

        // Resumen: cantidad de ventas y total facturado, más cuántas se anularon.
        lblResumenVentas.setText("Ventas: " + mostradas
            + "   ·   Facturado: " + com.kiosco.util.Formato.moneda(facturado));

        // El rojo aparece solo cuando hay anuladas. Sin anuladas el renglón lo
        // aclara en vez de quedar vacío, para que no parezca que algo no cargó.
        lblResumen.setText(anuladas > 0
            ? anuladas + (anuladas == 1 ? " venta anulada (no suma al facturado)"
                                        : " ventas anuladas (no suman al facturado)")
            : "Sin ventas anuladas");
        lblResumen.setForeground(anuladas > 0
            ? com.kiosco.ui.soporte.Theme.TEXT_DANGER
            : com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);
    }

    /** Lo que trae la búsqueda en segundo plano: las ventas a mostrar y sus pagos. */
    private static final class ResultadoBusqueda {
        final List<Venta> ventas;
        final java.util.Map<Integer, java.util.List<com.kiosco.model.VentaPago>> pagos;
        ResultadoBusqueda(List<Venta> ventas, java.util.Map<Integer, java.util.List<com.kiosco.model.VentaPago>> pagos) {
            this.ventas = ventas;
            this.pagos = pagos;
        }
    }

    /**
     * Consulta las ventas del rango de fechas (en SQL) y luego filtra en memoria por
     * el texto de búsqueda general (ID, número, cliente, total, estado, tipo o usuario).
     * El texto no distingue mayúsculas de minúsculas. Si el usuario no tiene permiso de
     * historial, el service rechaza la consulta y se muestra el aviso correspondiente.
     * <p>
     * La consulta, el filtrado y la lectura de pagos corren en segundo plano
     * ({@link com.kiosco.ui.soporte.TareaEnSegundoPlano}): con un año de ventas la ventana sigue
     * respondiendo. Los filtros se leen antes, en la pantalla.
     */
    private void handleBuscar() {
        // El rango de fechas se acota en SQL (no se trae todo a memoria); el texto se filtra después.
        LocalDate desde = com.kiosco.ui.soporte.Theme.spinnerDate(spnDesde);
        LocalDate hasta = com.kiosco.ui.soporte.Theme.spinnerDate(spnHasta);
        String busqueda = txtBusquedaGeneral.getText().trim().toLowerCase();
        com.kiosco.ui.soporte.TareaEnSegundoPlano.ejecutar(this, "el historial de ventas",
            () -> {
                List<Venta> filtradas = filtrar(ventaService.findByFecha(desde, hasta, usuarioActual), busqueda);
                java.util.Map<Integer, java.util.List<com.kiosco.model.VentaPago>> pagos;
                try {
                    pagos = ventaService.pagosPorVentas(filtradas.stream()
                        .filter(java.util.Objects::nonNull).map(Venta::getId)
                        .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toList()), usuarioActual);
                } catch (Exception e) {
                    pagos = new java.util.HashMap<>(); // la columna "Pago" muestra "-" y el resto se arma igual
                }
                return new ResultadoBusqueda(filtradas, pagos);
            },
            r -> renderTable(r.ventas, r.pagos));
    }

    /** Ventas que contienen el texto (sin distinguir mayúsculas) en ID, número, cliente, total, estado, tipo o usuario. */
    private static List<Venta> filtrar(List<Venta> todas, String busquedaLower) {
        if (busquedaLower.isEmpty()) return todas;
        List<Venta> filtradas = new ArrayList<>();
        for (Venta v : todas) {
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
        return filtradas;
    }
    
    /** Borra el texto de búsqueda, restablece el rango (último mes) y recarga. */
    private void handleLimpiar() {
        txtBusquedaGeneral.setText("");
        spnDesde.setValue(java.util.Date.from(LocalDate.now().minusMonths(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new java.util.Date());

        cargarDatos();
    }

    /**
     * Anula la venta seleccionada (requiere el permiso {@code VENTAS_ANULAR}).
     * <p>Pasos: 1) verificar permiso y selección, 2) rechazar si ya está anulada,
     * 3) pedir el motivo, 4) pedir confirmación, 5) llamar a {@code VentaService.anularVenta}
     * y 6) registrar la anulación en la auditoría y recargar la lista.</p>
     * El service es quien aplica las reglas de fondo: repone el stock, revierte el dinero
     * (caja o deuda del cliente) y solo permite anular ventas de un turno de caja abierto
     * y sin ítems devueltos. Si alguna regla falla, se muestra el motivo y la venta queda igual.
     */
    private void anularSeleccionada() {
        if (!usuarioService.hasPermission(usuarioActual, Permisos.VENTAS_ANULAR)) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Acceso denegado");
            return;
        }

        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione una venta");
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);
        String estado = (String) modelVentas.getValueAt(modelRow, 5);

        if (EstadoVenta.ANULADA.equalsIgnoreCase(estado)) {
            com.kiosco.ui.soporte.Avisos.info(this, "La venta ya está anulada");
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
            // La auditoría se registra solo si anularVenta terminó bien (si lanza error, no se llega a esa línea).
            ventaService.anularVenta(ventaId, usuarioActual, motivo);
            auditoriaService.registrarAnulacionVenta(usuarioActual, ventaId, motivo);
            handleBuscar();
            com.kiosco.ui.soporte.Avisos.exito(this, "Venta anulada");
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            // Captura amplia a propósito: también las excepciones de validación de
            // anularVenta deben mostrarse al usuario y no quedar silenciadas.
            com.kiosco.ui.soporte.UiErrores.operacion(this, "anular la venta", ex);
        }
    }
}
