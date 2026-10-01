package com.kiosco.ui;

import com.kiosco.constants.FormaPago;

import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Usuario;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.util.Theme;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

import java.awt.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class CuentasPagarFrame extends JInternalFrame {

    private static final int COL_ID          = 0;
    private static final int COL_FECHA       = 1;
    private static final int COL_PROVEEDOR   = 2;
    private static final int COL_FACTURA     = 3;
    private static final int COL_TOTAL       = 4;
    private static final int COL_SALDO       = 5;
    private static final int COL_VENCIMIENTO = 6;

    private TableRowSorter<DefaultTableModel> sorter;

    private final Usuario usuarioActual;
    private final CuentaPagarService cuentaPagarService;

    // Componentes UI
    private JTable tblCompras;
    private DefaultTableModel comprasModel;

    private JTable tblPagos;
    /** Aviso de "no hay nada elegido"; se esconde apenas hay una factura. */
    private JLabel lblSinSeleccion;
    private DefaultTableModel pagosModel;

    private JButton btnRegistrarPago;
    private JButton btnAnularPago;
    private JCheckBox chkVerHistorial;
    private JCheckBox chkSoloConSaldo;
    private JTextField txtBuscar;
    private JLabel lblResumen;

    // Datos
    private List<Compra> compras;
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public CuentasPagarFrame(Usuario usuarioActual) {
        super("Cuentas a Pagar - Proveedores", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.cuentaPagarService = new CuentaPagarService();
        this.compras = new ArrayList<>();

        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();
        
        // Carga inicial
        SwingUtilities.invokeLater(this::cargarDatos);
    }

    private void initializeComponents() {
        // --- 1. Tabla de Compras (Arriba) ---
        comprasModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            /**
             * El modelo guarda VALORES; el formato lo pone el renderer.
             *
             * Sin esto la tabla no se puede ordenar: las fechas iban como texto
             * "dd/MM/yyyy" (que ordena 01/12/2025 antes que 05/03/2026) y los
             * importes, aunque ya eran BigDecimal, se comparaban por toString
             * porque la columna no declaraba su tipo — "$9,00" después de
             * "$10,00". Es el mismo defecto que en Productos hizo que ordenar por
             * precio lanzara ClassCastException.
             */
            @Override
            public Class<?> getColumnClass(int c) {
                switch (c) {
                    case COL_ID:          return Integer.class;
                    case COL_FECHA:
                    case COL_VENCIMIENTO: return LocalDate.class;
                    case COL_TOTAL:
                    case COL_SALDO:       return BigDecimal.class;
                    default:              return String.class;
                }
            }
        };
        // Definición de Columnas
        comprasModel.addColumn("ID");          // 0
        comprasModel.addColumn("Fecha");       // 1
        comprasModel.addColumn("Proveedor");   // 2
        comprasModel.addColumn("Factura");     // 3
        comprasModel.addColumn("Total");       // 4
        comprasModel.addColumn("Saldo Pend."); // 5
        comprasModel.addColumn("Vencimiento"); // 6
        comprasModel.addColumn("Estado");      // 7  (logístico)
        comprasModel.addColumn("Estado Pago"); // 8  (derivado de saldo_pendiente)

        tblCompras = new JTable(comprasModel);
        tblCompras.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        // Ocultar columna ID
        tblCompras.getColumnModel().getColumn(0).setMinWidth(0);
        tblCompras.getColumnModel().getColumn(0).setMaxWidth(0);
        tblCompras.getColumnModel().getColumn(0).setWidth(0);

        // Aplicar renderer de colores inmediatamente
        aplicarColoresTabla();
        configurarOrdenamiento();

        // --- 2. Tabla de Pagos (Abajo) ---
        pagosModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        pagosModel.addColumn("Fecha");
        pagosModel.addColumn("Forma");
        pagosModel.addColumn("Monto");
        pagosModel.addColumn("Referencia");
        pagosModel.addColumn("Usuario");

        tblPagos = new JTable(pagosModel);
        tblPagos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        // --- 3. Controles ---
        btnRegistrarPago = new JButton("Registrar Pago");
        btnRegistrarPago.setEnabled(false);

        btnAnularPago = new JButton("Anular Pago Seleccionado");
        btnAnularPago.setEnabled(false);
        btnAnularPago.setForeground(new Color(150, 0, 0)); // Rojo para advertencia

        chkVerHistorial = new JCheckBox("Ver Historial Completo (Pagadas)");
        chkVerHistorial.setFont(new Font("Arial", Font.BOLD, 12));

        // Era la única lista larga del sistema sin filtro NI orden, y es la de la
        // plata que se debe: con 34 facturas ya había que recorrerla a ojo para
        // encontrar a un proveedor.
        txtBuscar = new JTextField(18);
        txtBuscar.setToolTipText("Filtra por proveedor o número de factura");
        chkSoloConSaldo = new JCheckBox("Solo con saldo");

        lblResumen = new JLabel(" ");
    }

    private void setupLayout() {
        setLayout(new BorderLayout());

        // Panel Superior (Botones y Filtros)
        JPanel top = new JPanel(new BorderLayout());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 10));
        actions.add(btnRegistrarPago);
        actions.add(btnAnularPago);
        actions.add(new JLabel(" | "));
        actions.add(new JLabel("Buscar:"));
        actions.add(txtBuscar);
        actions.add(chkSoloConSaldo);
        actions.add(chkVerHistorial);
        
        top.add(actions, BorderLayout.NORTH);
        top.add(lblResumen, BorderLayout.SOUTH);

        // Panel Inferior (Detalle de Pagos + Botón Anular)
        JPanel pnlDetalle = new JPanel(new BorderLayout());
        pnlDetalle.setBorder(BorderFactory.createTitledBorder("Historial de Pagos de la Factura Seleccionada"));
        
        // Una tabla vacía sin explicación se lee como que algo falló. El aviso
        // es solo para "no hay ninguna factura elegida": una factura elegida sin
        // pagos SÍ corresponde que muestre la tabla vacía, porque el badge de
        // Estado Pago ya dice "Sin pagos".
        lblSinSeleccion = new JLabel("Seleccioná una factura para ver su historial de pagos.");
        lblSinSeleccion.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);
        lblSinSeleccion.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        pnlDetalle.add(lblSinSeleccion, BorderLayout.NORTH);
        pnlDetalle.add(new JScrollPane(tblPagos), BorderLayout.CENTER);

        // Split Central
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        split.setResizeWeight(0.60); // 60% para compras, 40% para pagos
        split.setTopComponent(new JScrollPane(tblCompras));
        split.setBottomComponent(pnlDetalle);

        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
    }

    private void setupEvents() {
        // Acción: Cargar datos al cambiar el check
        chkVerHistorial.addActionListener(e -> cargarDatos());
        // Los filtros de la vista NO reconsultan: solo re-filtran lo cargado.
        chkSoloConSaldo.addActionListener(e -> aplicarFiltros());
        txtBuscar.addActionListener(e -> aplicarFiltros());
        txtBuscar.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override public void keyReleased(java.awt.event.KeyEvent ev) { aplicarFiltros(); }
        });

        // Acción: Registrar Pago
        btnRegistrarPago.addActionListener(e -> handlePagarProveedor());

        // Acción: Anular Pago
        btnAnularPago.addActionListener(e -> handleAnularPago());

        // Selección Tabla Compras -> Habilita botones y carga detalle
        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boolean selected = tblCompras.getSelectedRow() >= 0;
                btnRegistrarPago.setEnabled(selected);
                
                if (selected) {
                    cargarPagosSeleccionado();
                } else {
                    pagosModel.setRowCount(0);
                }
            }
        });

        // Selección Tabla Pagos -> Habilita botón anular
        tblPagos.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                btnAnularPago.setEnabled(tblPagos.getSelectedRow() >= 0);
            }
        });
    }

    private void setupWindow() {
        setSize(1100, 700);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    // --- Lógica de Carga de Datos ---

    private void cargarDatos() {
        try {
            // Decidir qué lista traer del servicio según el CheckBox
            if (chkVerHistorial.isSelected()) {
                compras = cuentaPagarService.getAllCompras(); 
            } else {
                compras = cuentaPagarService.getComprasPendientes();
            }

            comprasModel.setRowCount(0);
            BigDecimal totalVisible = BigDecimal.ZERO;

            for (Compra c : compras) {
                BigDecimal saldo = c.getSaldoPendienteOCero();
                totalVisible = totalVisible.add(saldo);

                comprasModel.addRow(new Object[]{
                    c.getId(),
                    c.getFechaCompra() != null ? c.getFechaCompra().toLocalDate() : null,
                    c.getProveedor() != null ? c.getProveedor().getNombre() : "S/P",
                    c.getNumeroFactura(),
                    c.getTotalCompra(),
                    saldo,
                    c.getFechaVencimiento(),   // null si la compra fue al contado
                    c.getEstadoCompra(), // PENDIENTE / RECIBIDA (logístico)
                    c.getEstadoPago()    // Sin pagos / Pago parcial / Pagada (derivado)
                });
            }

            aplicarFiltros();

            // Auto-selección: Si hay datos, seleccionar el primero para ver sus pagos
            if (comprasModel.getRowCount() > 0) {
                tblCompras.setRowSelectionInterval(0, 0);
                cargarPagosSeleccionado();
            } else {
                pagosModel.setRowCount(0);
                btnRegistrarPago.setEnabled(false);
                actualizarAvisoSinSeleccion();
            }

        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los datos de cuentas a pagar", ex);
        }
    }

    /**
     * Aplica los filtros de la vista y recalcula el total con lo que queda.
     *
     * Filtra en la VISTA, no re-consultando: así el modelo y la lista {@code
     * compras} siguen alineados fila a fila, que es de lo que depende
     * {@link #getCompraSeleccionada}. Y el total se suma sobre las filas que se
     * ven — antes decía "Saldo Pendiente Total Visible" pero sumaba todo lo
     * cargado, así que con cualquier filtro el rótulo mentía.
     */
    private void aplicarFiltros() {
        String texto = txtBuscar.getText().trim().toLowerCase();
        boolean soloConSaldo = chkSoloConSaldo.isSelected();

        if (texto.isEmpty() && !soloConSaldo) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                    if (soloConSaldo) {
                        Object v = e.getModel().getValueAt(e.getIdentifier(), COL_SALDO);
                        if (!(v instanceof BigDecimal)
                            || ((BigDecimal) v).compareTo(BigDecimal.ZERO) <= 0) return false;
                    }
                    if (texto.isEmpty()) return true;
                    // Busca por proveedor o por número de factura, que es como se
                    // busca una deuda: "¿cuánto le debo a X?" o "la factura 1234".
                    for (int c : new int[]{COL_PROVEEDOR, COL_FACTURA}) {
                        Object v = e.getModel().getValueAt(e.getIdentifier(), c);
                        if (v != null && v.toString().toLowerCase().contains(texto)) return true;
                    }
                    return false;
                }
            });
        }

        BigDecimal totalVisible = BigDecimal.ZERO;
        for (int fila = 0; fila < tblCompras.getRowCount(); fila++) {
            Object v = comprasModel.getValueAt(
                tblCompras.convertRowIndexToModel(fila), COL_SALDO);
            if (v instanceof BigDecimal) totalVisible = totalVisible.add((BigDecimal) v);
        }

        lblResumen.setText(" Registros: " + tblCompras.getRowCount()
            + "   |   Saldo pendiente de lo que se ve: "
            + com.kiosco.util.Formato.moneda(totalVisible));

        if (tblCompras.getRowCount() > 0) {
            tblCompras.setRowSelectionInterval(0, 0);
        } else {
            // Un filtro que no trae nada deja la tabla de abajo en blanco: acá es
            // donde más se necesita el aviso.
            pagosModel.setRowCount(0);
            btnRegistrarPago.setEnabled(false);
        }
        actualizarAvisoSinSeleccion();
    }

    private Compra getCompraSeleccionada() {
        int row = tblCompras.getSelectedRow();
        if (row < 0) return null;
        
        int modelRow = tblCompras.convertRowIndexToModel(row);
        if (modelRow < 0 || modelRow >= compras.size()) return null;
        
        return compras.get(modelRow);
    }

    /** Muestra el aviso solo cuando no hay ninguna factura elegida. */
    private void actualizarAvisoSinSeleccion() {
        if (lblSinSeleccion != null) {
            lblSinSeleccion.setVisible(tblCompras.getSelectedRow() < 0);
        }
    }

    private void cargarPagosSeleccionado() {
        actualizarAvisoSinSeleccion();
        Compra compra = getCompraSeleccionada();
        if (compra == null) {
            pagosModel.setRowCount(0);
            return;
        }

        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            pagosModel.setRowCount(0);

            for (CompraPago p : pagos) {
                pagosModel.addRow(new Object[]{
                    p.getFechaPago() != null ? p.getFechaPago().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-",
                    p.getFormaPago(),
                    p.getMonto(),
                    p.getReferencia(),
                    p.getUsuario() != null ? p.getUsuario().getNombre() : "Sistema"
                });
            }
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el detalle de pagos", ex);
        }
    }

    // --- Manejadores de Acciones ---

    private void handlePagarProveedor() {
        Compra compra = getCompraSeleccionada();
        if (compra == null) return;

        BigDecimal saldo = compra.getSaldoPendienteOCero();
        
        // Validación de negocio
        if (!compra.tieneSaldoPendiente()) {
            JOptionPane.showMessageDialog(this, "Esta factura ya está pagada.", "Info", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        // Un solo diálogo en vez de tres encadenados. Los showInputDialog salían
        // con el título "Input" y botones OK/Cancel en inglés, y había que pasar
        // por tres para registrar un pago: monto, medio y referencia.
        JTextField txtMonto = new JTextField(saldo.toPlainString(), 12);
        JComboBox<String> cmbForma = new JComboBox<>(new String[]{
            FormaPago.EFECTIVO, FormaPago.TRANSFERENCIA, FormaPago.TARJETA, FormaPago.OTRO});
        JTextField txtRef = new JTextField(12);

        JPanel form = new JPanel(new java.awt.GridBagLayout());
        java.awt.GridBagConstraints g = new java.awt.GridBagConstraints();
        g.insets = new java.awt.Insets(4, 4, 4, 4);
        g.anchor = java.awt.GridBagConstraints.WEST;
        g.fill = java.awt.GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.gridwidth = 2;
        JLabel lblSaldo = new JLabel("Saldo pendiente: "
            + com.kiosco.util.Formato.moneda(saldo));
        lblSaldo.setFont(lblSaldo.getFont().deriveFont(java.awt.Font.BOLD));
        form.add(lblSaldo, g);
        g.gridwidth = 1;

        g.gridx = 0; g.gridy = 1; form.add(new JLabel("Monto a pagar:"), g);
        g.gridx = 1; form.add(txtMonto, g);
        g.gridx = 0; g.gridy = 2; form.add(new JLabel("Medio de pago:"), g);
        g.gridx = 1; form.add(cmbForma, g);
        g.gridx = 0; g.gridy = 3; form.add(new JLabel("Referencia (opcional):"), g);
        g.gridx = 1; form.add(txtRef, g);

        // Botones que nombran su acción y foco en el que no hace nada, igual que
        // en los demás diálogos del sistema.
        Object[] opciones = { "Cancelar", "Registrar pago" };
        int r = JOptionPane.showOptionDialog(this, form,
            "Registrar pago a proveedor",
            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
            null, opciones, opciones[0]);
        if (r != 1) return;   // cerrar con X o Escape (-1) también cancela

        try {
            BigDecimal monto = new BigDecimal(txtMonto.getText().trim().replace(",", "."));

            if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("El monto debe ser mayor a 0");
            if (monto.compareTo(saldo) > 0) throw new IllegalArgumentException("El pago excede la deuda pendiente.");

            String forma = (String) cmbForma.getSelectedItem();
            String ref = txtRef.getText().trim();

            // Llamada al servicio
            cuentaPagarService.registrarPago(compra.getId(), monto, forma, ref, usuarioActual);
            
            JOptionPane.showMessageDialog(this, "Pago registrado con éxito.");
            cargarDatos(); // Refresco automático

        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Monto inválido.");
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "registrar el pago al proveedor", ex);
        }
    }

private void handleAnularPago() {
        int row = tblPagos.getSelectedRow();
        if (row < 0) return;

        int opt = JOptionPane.showConfirmDialog(this, 
            "¿Está seguro de anular este pago? El saldo de la deuda aumentará.",
            "Confirmar Anulación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (opt != JOptionPane.YES_OPTION) return;

        try {
            Compra compra = getCompraSeleccionada();
            // Importante: Volver a buscar la lista actualizada o usar la que ya tienes en memoria
            // para asegurar que el índice 'row' coincida con el objeto correcto.
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            
            if (row >= pagos.size()) return; // Protección por si la lista cambió
            
            CompraPago pago = pagos.get(row); 

            // CORRECCIÓN AQUÍ: Pasamos pago.getId() en lugar del objeto 'pago'
            cuentaPagarService.anularPago(pago.getId(), usuarioActual);
            
            JOptionPane.showMessageDialog(this, "Pago anulado correctamente.");
            cargarDatos(); // Refresco automático de ambas tablas

        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "anular el pago", ex);
        }
    }
    /**
     * Orden por columna, con nulos al final en descendente.
     *
     * "Vencimiento" es el caso: una compra al contado no tiene fecha de
     * vencimiento, y el orden natural de Swing haría compareTo sobre el null y
     * reventaría con NPE al primer clic en ese encabezado.
     *
     * El primer clic en Saldo ordena de mayor a menor: en una pantalla de deudas,
     * "¿a quién le debo más?" es la pregunta, no al revés.
     */
    private void configurarOrdenamiento() {
        sorter = new TableRowSorter<DefaultTableModel>(comprasModel) {
            @Override
            public void toggleSortOrder(int column) {
                if (column == COL_TOTAL || column == COL_SALDO) {
                    java.util.List<? extends SortKey> k = getSortKeys();
                    boolean yaDesc = !k.isEmpty() && k.get(0).getColumn() == column
                        && k.get(0).getSortOrder() == SortOrder.DESCENDING;
                    setSortKeys(java.util.Collections.singletonList(new SortKey(column,
                        yaDesc ? SortOrder.ASCENDING : SortOrder.DESCENDING)));
                } else {
                    super.toggleSortOrder(column);
                }
            }
        };
        sorter.setComparator(COL_TOTAL, NUMERO_CON_NULOS);
        sorter.setComparator(COL_SALDO, NUMERO_CON_NULOS);
        sorter.setComparator(COL_FECHA, FECHA_CON_NULOS);
        sorter.setComparator(COL_VENCIMIENTO, FECHA_CON_NULOS);
        tblCompras.setRowSorter(sorter);
    }

    private static final java.util.Comparator<BigDecimal> NUMERO_CON_NULOS = (a, b) -> {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    };

    private static final java.util.Comparator<LocalDate> FECHA_CON_NULOS = (a, b) -> {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    };

    // --- Renderer: formatea por columna y colorea la fila por urgencia de pago ---
    private void aplicarColoresTabla() {
        DefaultTableCellRenderer r = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

                // Formato. Antes no había ninguno: los importes se veían como
                // "150.00" (el toString del BigDecimal) en vez de "$150,00", en la
                // pantalla donde se mira cuánto se le debe a cada proveedor.
                int modelo = table.convertColumnIndexToModel(column);
                if (value instanceof BigDecimal) {
                    setText(com.kiosco.util.Formato.moneda((BigDecimal) value));
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else if (value instanceof LocalDate) {
                    setText(((LocalDate) value).format(DF));
                    setHorizontalAlignment(SwingConstants.LEFT);
                } else {
                    if (value == null && modelo == COL_VENCIMIENTO) setText("-");
                    setHorizontalAlignment(SwingConstants.LEFT);
                }

                if (!isSelected) {
                    // El saldo y el vencimiento salen del MODELO por su índice, no
                    // de las columnas 5 y 6 de la vista: con la tabla ordenable y
                    // columnas movibles, ese 5 puede no ser el saldo.
                    int filaModelo = table.convertRowIndexToModel(row);
                    Object v = table.getModel().getValueAt(filaModelo, COL_SALDO);
                    boolean conSaldo = (v instanceof BigDecimal)
                        && ((BigDecimal) v).compareTo(BigDecimal.ZERO) > 0;
                    Object fv = table.getModel().getValueAt(filaModelo, COL_VENCIMIENTO);
                    LocalDate venc = (fv instanceof LocalDate) ? (LocalDate) fv : null;
                    LocalDate hoy = LocalDate.now();

                    if (!conSaldo) {
                        c.setBackground(Color.WHITE);
                        c.setForeground(Color.GRAY);                // saldada
                    } else if (venc != null && venc.isBefore(hoy)) {
                        c.setBackground(Theme.BADGE_DANGER_BG);     // vencida
                        c.setForeground(Theme.BADGE_DANGER_TEXT);
                    } else if (venc != null && !venc.isAfter(hoy.plusDays(7))) {
                        c.setBackground(Theme.BADGE_WARNING_BG);    // vence esta semana
                        c.setForeground(Theme.BADGE_WARNING_TEXT);
                    } else {
                        // Deuda sin apuro. Antes toda fila con saldo iba en rojo
                        // claro, así que el rojo no distinguía "vencida" de "la pago
                        // el mes que viene" — que es lo único que se viene a mirar acá.
                        c.setBackground(Theme.CARD_WHITE);
                        c.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return c;
            }
        };

        // Un mismo renderer en TODAS las columnas: con el modelo tipado ya no
        // alcanza setDefaultRenderer(Object.class) —Swing elige el renderer por
        // getColumnClass, así que BigDecimal y LocalDate se irían por otro lado y
        // perderían el color de la fila.
        for (int i = 0; i < comprasModel.getColumnCount(); i++) {
            tblCompras.getColumnModel().getColumn(i).setCellRenderer(r);
        }
    }
}