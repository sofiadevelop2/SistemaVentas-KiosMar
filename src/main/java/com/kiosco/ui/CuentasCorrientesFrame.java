package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.TipoMovimientoCC;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.math.BigDecimal;
import java.sql.SQLException;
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
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.CcMovimiento;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;
import com.kiosco.service.ClienteService;
import com.kiosco.service.CuentaCorrienteService;

/**
 * Cuentas corrientes & fiados — pantalla única: lista de cuentas + acciones
 * (registrar pago, configurar límite) ARRIBA, y el historial de movimientos del
 * cliente seleccionado ABAJO. Reemplaza al antiguo HistorialCuentaCorrienteFrame.
 */
public class CuentasCorrientesFrame extends JInternalFrame {

    /**
     * Índices de COLUMNA DEL MODELO.
     *
     * Se leen siempre contra el modelo, nunca contra la vista: la tabla deja
     * mover columnas con el mouse, y {@code JTable.getValueAt} traduce el
     * índice de columna de vista a modelo. Con estos números pasados ahí
     * directamente, arrastrar el encabezado "Deuda Actual" a otro lugar hacía
     * que cobrar leyera la columna de al lado. Ver {@link #valorFila(int, int)}.
     */
    private static final int COL_ID          = 0;
    private static final int COL_CLIENTE     = 1;
    private static final int COL_LIMITE      = 3;
    private static final int COL_DEUDA       = 4;
    private static final int COL_DISPONIBLE  = 5;
    private static final int COL_ESTADO      = 6;
    /** Oculta, como {@link #COL_ID}: identifica al cliente para abrir su ficha. */
    private static final int COL_ID_CLIENTE  = 7;
    /** Columna Tipo del historial de movimientos (la tabla de abajo). */
    private static final int COL_MOV_TIPO    = 1;

    private final CuentaCorrienteService ccService;
    private final ClienteService clienteService;
    private final Usuario usuarioActual;

    // Cuentas
    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JButton btnEditarCliente;

    // Movimientos (historial del cliente seleccionado)
    private JTable tblMov;
    private DefaultTableModel modelMov;
    private JComboBox<String> cmbTipo;
    private JTextField txtDesde, txtHasta;
    private JLabel lblResumen;
    private List<CcMovimiento> movimientosCargados;

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public CuentasCorrientesFrame(Usuario usuarioActual) {
        super("Cuentas Corrientes & Fiados", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.ccService = new CuentaCorrienteService();
        this.clienteService = new ClienteService();

        initComponents();
        setSize(1100, 720);
        loadData();
    }

    private void initComponents() {
        setLayout(new BorderLayout());

        // ===== ARRIBA: cuentas + acciones =====
        JPanel pTop = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pTop.add(new JLabel("Buscar Cliente:"));
        txtBuscar = new JTextField(20);
        pTop.add(txtBuscar);
        JButton btnRefrescar = new JButton("Actualizar");
        btnRefrescar.addActionListener(e -> loadData());
        pTop.add(btnRefrescar);
        txtBuscar.addActionListener(e -> loadData());

        JPanel pAcc = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton btnConfig = new JButton("Configurar Límite/Estado");
        JButton btnPago = new JButton("Registrar Pago de Deuda");
        btnConfig.addActionListener(e -> abrirConfiguracion());
        btnPago.addActionListener(e -> abrirDialogoPago());
        pAcc.add(btnConfig);
        pAcc.add(btnPago);

        // Los datos del cliente se editan acá con el MISMO diálogo que Gestión
        // de Clientes, en vez de obligar a cambiar de pantalla y volver a
        // buscarlo. El alta, la baja y la reactivación siguen viviendo solo
        // allá: acá se corrige un teléfono mal cargado sin perder de vista
        // la deuda.
        btnEditarCliente = new JButton("Editar datos del cliente");
        btnEditarCliente.setEnabled(false); // hasta que haya una cuenta elegida
        btnEditarCliente.addActionListener(e -> editarCliente());
        pAcc.add(btnEditarCliente);

        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pTop, BorderLayout.NORTH);
        pNorth.add(pAcc, BorderLayout.CENTER);
        add(pNorth, BorderLayout.NORTH);

        // Tabla de cuentas
        // "ID Cliente" va al final y oculta: el modelo guardaba el nombre como
        // texto y no había con qué identificar al cliente para abrir su ficha.
        String[] cols = {"ID", "Cliente", "DNI", "Límite", "Deuda Actual", "Disponible", "Estado", "ID Cliente"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new EstadoDeudaRenderer());
        ocultarColumna(COL_ID);
        ocultarColumna(COL_ID_CLIENTE);
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());
        // Las tres columnas de plata salían por el toString del BigDecimal
        // ("1500.00") en la pantalla donde se mira cuánto debe cada cliente.
        for (int col : new int[]{COL_LIMITE, COL_DEUDA, COL_DISPONIBLE}) {
            table.getColumnModel().getColumn(col).setCellRenderer(new MonedaRenderer());
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) onSeleccionarCuenta();
        });

        JPanel pCuentas = new JPanel(new BorderLayout());
        pCuentas.setBorder(BorderFactory.createTitledBorder("Cuentas"));
        pCuentas.add(new JScrollPane(table), BorderLayout.CENTER);

        // ===== ABAJO: historial de movimientos =====
        JPanel pMov = new JPanel(new BorderLayout(5, 5));
        pMov.setBorder(BorderFactory.createTitledBorder("Historial de movimientos del cliente seleccionado"));

        JPanel pFiltros = new JPanel(new FlowLayout(FlowLayout.LEFT));
        cmbTipo = new JComboBox<>(new String[]{"Todos", TipoMovimientoCC.DEUDA, TipoMovimientoCC.PAGO});
        txtDesde = new JTextField("", 8);
        txtHasta = new JTextField("", 8);
        txtDesde.setToolTipText("dd/MM/yyyy (vacío = sin límite inferior)");
        txtHasta.setToolTipText("dd/MM/yyyy (vacío = sin límite superior)");
        JButton btnAplicar = new JButton("Aplicar filtros");
        btnAplicar.addActionListener(e -> filtrarMovimientos());
        cmbTipo.addActionListener(e -> filtrarMovimientos());
        pFiltros.add(new JLabel("Tipo:"));  pFiltros.add(cmbTipo);
        pFiltros.add(new JLabel("Desde:")); pFiltros.add(txtDesde);
        pFiltros.add(new JLabel("Hasta:")); pFiltros.add(txtHasta);
        pFiltros.add(btnAplicar);

        modelMov = new DefaultTableModel(
            new String[]{"Fecha", "Tipo", "Monto", "Saldo Ant.", "Saldo Nuevo", "Descripción", "Venta", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblMov = new JTable(modelMov);
        tblMov.getColumnModel().getColumn(2).setCellRenderer(new MontoRenderer());

        lblResumen = new JLabel("Seleccioná una cuenta para ver su historial.");
        lblResumen.setFont(new Font("SansSerif", Font.BOLD, 13));
        lblResumen.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));

        pMov.add(pFiltros, BorderLayout.NORTH);
        pMov.add(new JScrollPane(tblMov), BorderLayout.CENTER);
        pMov.add(lblResumen, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, pCuentas, pMov);
        split.setResizeWeight(0.45);
        add(split, BorderLayout.CENTER);
    }

    /**
     * El valor de una celda, siempre resuelto contra el MODELO.
     *
     * Único punto de acceso a los datos de una fila: cobrar, configurar el
     * límite, editar al cliente y pintar la fila tenían cada uno su propio
     * {@code table.getValueAt(row, N)} con el número de columna a mano. Ese
     * método interpreta el N como columna DE LA VISTA y lo traduce a modelo,
     * así que alcanzaba con que alguien arrastrara un encabezado para que
     * "Registrar Pago de Deuda" leyera otra columna. La fila sí la convertía
     * bien; la columna no.
     *
     * Acá el índice de columna es del modelo y solo se convierte la fila, que
     * es lo que puede cambiar de orden. Mismo patrón que ClientesFrame.
     *
     * @param row fila EN COORDENADAS DE LA VISTA (lo que devuelve getSelectedRow)
     * @param col columna del modelo (una de las constantes COL_*)
     */
    private Object valorFila(int row, int col) {
        if (row < 0) return null;
        return tableModel.getValueAt(table.convertRowIndexToModel(row), col);
    }

    /** Deja la columna en el modelo pero fuera de la vista (ids internos). */
    private void ocultarColumna(int col) {
        javax.swing.table.TableColumn c = table.getColumnModel().getColumn(col);
        c.setMinWidth(0); c.setMaxWidth(0); c.setPreferredWidth(0); c.setWidth(0);
    }

    // ── Cuentas ──
    private void loadData() {
        try {
            List<CuentaCorriente> lista = ccService.findAll();
            tableModel.setRowCount(0);
            String filtro = txtBuscar.getText().toLowerCase();

            for (CuentaCorriente cc : lista) {
                if (!filtro.isEmpty() && !cc.getCliente().getNombreCompleto().toLowerCase().contains(filtro)) continue;

                // Mostramos TODAS las cuentas (con o sin deuda). El renderer pinta en
                // rojo a los que deben; los que están al día quedan en blanco.
                tableModel.addRow(new Object[]{
                    cc.getId(),
                    cc.getCliente().getNombreCompleto(),
                    cc.getCliente().getDocumento(),
                    cc.getLimiteCredito(),
                    cc.getSaldoDeuda(),
                    cc.getCreditoDisponible(),
                    cc.getEstado(),
                    cc.getCliente().getId()
                });
            }
        } catch (SQLException e) {
            com.kiosco.util.UiErrores.carga(this, "los datos de cuentas corrientes", e);
        }

        // Limpiar historial al recargar
        movimientosCargados = null;
        modelMov.setRowCount(0);
        lblResumen.setText("Seleccioná una cuenta para ver su historial.");
    }

    private void onSeleccionarCuenta() {
        int row = table.getSelectedRow();
        btnEditarCliente.setEnabled(row >= 0);
        if (row < 0) {
            movimientosCargados = null;
            modelMov.setRowCount(0);
            lblResumen.setText("Seleccioná una cuenta para ver su historial.");
            return;
        }
        Integer id = (Integer) valorFila(row, COL_ID);
        try {
            movimientosCargados = ccService.getMovimientos(id);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los movimientos de la cuenta", ex);
        }

        // Resumen desde la fila seleccionada
        BigDecimal limite = (BigDecimal) valorFila(row, COL_LIMITE);
        BigDecimal deuda  = (BigDecimal) valorFila(row, COL_DEUDA);
        BigDecimal disp   = (BigDecimal) valorFila(row, COL_DISPONIBLE);
        lblResumen.setText("Saldo: " + com.kiosco.util.Formato.moneda(deuda)
            + "   |   Límite: " + com.kiosco.util.Formato.moneda(limite)
            + "   |   Disponible: " + com.kiosco.util.Formato.moneda(disp));

        filtrarMovimientos();
    }

    private void filtrarMovimientos() {
        modelMov.setRowCount(0);
        if (movimientosCargados == null) return;

        String tipo = (String) cmbTipo.getSelectedItem();
        LocalDate desde = parseFecha(txtDesde.getText());
        LocalDate hasta = parseFecha(txtHasta.getText());

        for (CcMovimiento m : movimientosCargados) {
            if (tipo != null && !"Todos".equals(tipo) && !tipo.equals(m.getTipoMovimiento())) continue;

            LocalDate fecha = m.getFechaMovimiento() != null ? m.getFechaMovimiento().toLocalDate() : null;
            if (fecha != null) {
                if (desde != null && fecha.isBefore(desde)) continue;
                if (hasta != null && fecha.isAfter(hasta)) continue;
            }

            String ventaNro = (m.getVenta() != null && m.getVenta().getNumeroVenta() != null) ? m.getVenta().getNumeroVenta() : "-";
            String usuario = (m.getUsuario() != null && m.getUsuario().getUsername() != null) ? m.getUsuario().getUsername() : "-";
            String fechaStr = m.getFechaMovimiento() != null
                ? m.getFechaMovimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "";

            modelMov.addRow(new Object[]{
                fechaStr, m.getTipoMovimiento(), m.getMonto(),
                m.getSaldoAnterior(), m.getSaldoNuevo(),
                m.getDescripcion() != null ? m.getDescripcion() : "", ventaNro, usuario
            });
        }
    }

    private LocalDate parseFecha(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try { return LocalDate.parse(s.trim(), DMY); }
        catch (Exception e) { return null; }
    }

    // ── Acciones ──
    private void abrirDialogoPago() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una cuenta para cobrar.");
            return;
        }

        Integer id = (Integer) valorFila(row, COL_ID);
        String cliente = (String) valorFila(row, COL_CLIENTE);
        BigDecimal deuda = (BigDecimal) valorFila(row, COL_DEUDA);

        if (deuda.compareTo(BigDecimal.ZERO) <= 0) {
            JOptionPane.showMessageDialog(this, "Este cliente no tiene deuda.");
            return;
        }

        String input = JOptionPane.showInputDialog(this,
            "Cliente: " + cliente
          + "\nDeuda total: " + com.kiosco.util.Formato.moneda(deuda)
          + "\n\nIngrese monto a cobrar:", deuda);
        if (input != null && !input.isEmpty()) {
            try {
                BigDecimal monto = new BigDecimal(input);
                if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new NumberFormatException();
                if (monto.compareTo(deuda) > 0) {
                    JOptionPane.showMessageDialog(this, "El monto no puede superar la deuda.");
                    return;
                }

                int opt = JOptionPane.showConfirmDialog(this, "¿Confirma el cobro de $" + monto + "?", "Confirmar", JOptionPane.YES_NO_OPTION);
                if (opt == JOptionPane.YES_OPTION) {
                    ccService.registrarPagoDeuda(id, monto, FormaPago.EFECTIVO, usuarioActual);
                    loadData();
                    JOptionPane.showMessageDialog(this, "Pago registrado correctamente.");
                }
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, "Monto inválido.");
            } catch (com.kiosco.constants.SinPermisoException e) {
                com.kiosco.util.UiErrores.sinPermiso(this, e);
            } catch (Exception e) {
                com.kiosco.util.UiErrores.operacion(this, "registrar el pago", e);
            }
        }
    }

    /**
     * Abre la ficha del cliente de la cuenta elegida, con ClienteDialog.
     *
     * El Cliente se relee por id en vez de usar el que vino colgado de la
     * CuentaCorriente: ese llegó de un EntityManager ya cerrado, y guardarlo
     * sería persistir una entidad desprendida. Es lo mismo que hace
     * ClientesFrame al editar.
     */
    private void editarCliente() {
        int row = table.getSelectedRow();
        if (row < 0) return;

        Integer idCliente = (Integer) valorFila(row, COL_ID_CLIENTE);
        if (idCliente == null) return;

        try {
            Cliente cliente = clienteService.findById(idCliente);
            if (cliente == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el cliente.");
                return;
            }

            ClienteDialog dlg = new ClienteDialog(
                SwingUtilities.getWindowAncestor(this), "Editar cliente", cliente);
            dlg.setVisible(true);
            if (!dlg.isConfirmed()) return;

            clienteService.save(dlg.getCliente(), usuarioActual);
            loadData();
            volverASeleccionar(idCliente);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el cliente", ex);
        }
    }

    /**
     * Vuelve a parar la selección en el cliente recién editado.
     *
     * loadData() limpia la tabla y con ella la selección, y el historial de
     * abajo se vacía: sin esto, guardar un cambio de teléfono te dejaba
     * mirando una pantalla en blanco y buscando de nuevo al cliente.
     *
     * Si después de editar la fila ya no entra en el filtro de búsqueda
     * (le cambiaron el nombre), no hay nada que seleccionar y se deja así.
     */
    private void volverASeleccionar(Integer idCliente) {
        for (int i = 0; i < table.getRowCount(); i++) {
            if (idCliente.equals(valorFila(i, COL_ID_CLIENTE))) {
                table.setRowSelectionInterval(i, i);
                table.scrollRectToVisible(table.getCellRect(i, 0, true));
                return;
            }
        }
    }

    private void abrirConfiguracion() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccione una cuenta para configurar su límite.");
            return;
        }

        Integer idCC = (Integer) valorFila(row, COL_ID);
        String cliente = (String) valorFila(row, COL_CLIENTE);
        BigDecimal limiteActual = (BigDecimal) valorFila(row, COL_LIMITE);
        BigDecimal deudaActual = (BigDecimal) valorFila(row, COL_DEUDA);
        if (limiteActual == null) limiteActual = BigDecimal.ZERO;
        if (deudaActual == null) deudaActual = BigDecimal.ZERO;

        JTextField txtNuevoLimite = new JTextField(limiteActual.toPlainString());
        JPanel panel = new JPanel(new java.awt.GridLayout(0, 1, 4, 4));
        panel.add(new JLabel("Cliente: " + cliente));
        panel.add(new JLabel("Límite actual: $" + limiteActual));
        panel.add(new JLabel("Deuda actual: $" + deudaActual));
        panel.add(new JLabel("Nuevo límite de crédito:"));
        panel.add(txtNuevoLimite);

        int opt = JOptionPane.showConfirmDialog(this, panel, "Configurar Límite de Crédito - " + cliente,
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opt != JOptionPane.OK_OPTION) return;

        BigDecimal nuevoLimite;
        try {
            nuevoLimite = new BigDecimal(txtNuevoLimite.getText().trim().replace(",", "."));
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "El límite debe ser un número válido.", "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (nuevoLimite.compareTo(BigDecimal.ZERO) < 0) {
            JOptionPane.showMessageDialog(this, "El límite no puede ser negativo.", "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (nuevoLimite.compareTo(deudaActual) < 0) {
            JOptionPane.showMessageDialog(this,
                "El nuevo límite ($" + nuevoLimite + ") no puede ser menor a la deuda actual ($" + deudaActual + ").",
                "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            ccService.actualizarConfiguracion(idCC, nuevoLimite, usuarioActual);
            loadData();
            JOptionPane.showMessageDialog(this, "Límite de crédito actualizado a $" + nuevoLimite + ".",
                "Éxito", JOptionPane.INFORMATION_MESSAGE);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el limite de credito", ex);
        }
    }

    // ── Renderers ──
    /** Pinta en rojo las cuentas con deuda; gris las bloqueadas. */
    class EstadoDeudaRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            if (!isSelected) {
                BigDecimal deuda = (BigDecimal) valorFila(row, COL_DEUDA);
                String estado = (String) valorFila(row, COL_ESTADO);
                if ("BLOQUEADA".equals(estado)) {
                    c.setBackground(Color.GRAY);
                    c.setForeground(Color.WHITE);
                } else if (deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0) {
                    c.setBackground(new Color(255, 220, 220));
                    c.setForeground(Color.RED);
                } else {
                    c.setBackground(Color.WHITE);
                    c.setForeground(Color.BLACK);
                }
            }
            return c;
        }
    }

    /**
     * Plata con el formato del sistema, sin perder el color de la fila.
     *
     * Extiende EstadoDeudaRenderer en vez de DefaultTableCellRenderer a
     * propósito. El modelo no declara getColumnClass, así que todas las columnas
     * son Object y el setDefaultRenderer(Object.class) de arriba pintaba la fila
     * entera. Un renderer de columna le gana al default: colgándolo de
     * DefaultTableCellRenderer, Límite/Deuda/Disponible quedaban en blanco justo
     * en las filas con deuda, que son las que el rojo señala.
     */
    private class MonedaRenderer extends EstadoDeudaRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.RIGHT);
            if (value instanceof java.math.BigDecimal) {
                setText(com.kiosco.util.Formato.moneda((java.math.BigDecimal) value));
            }
            return c;
        }
    }

    /** Colorea el Monto del historial: rojo si DEUDA, verde si PAGO. */
    private class MontoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.RIGHT);
            if (value instanceof java.math.BigDecimal) {
                setText(com.kiosco.util.Formato.moneda((java.math.BigDecimal) value));
            }
            if (!isSelected) {
                // Contra el modelo, igual que valorFila() en la tabla de arriba:
                // el 1 es la columna Tipo DEL MODELO.
                String tipo = String.valueOf(
                    modelMov.getValueAt(table.convertRowIndexToModel(row), COL_MOV_TIPO));
                if (TipoMovimientoCC.DEUDA.equals(tipo)) c.setForeground(Color.RED);
                else if (TipoMovimientoCC.PAGO.equals(tipo)) c.setForeground(new Color(0, 128, 0));
                else c.setForeground(Color.BLACK);
            }
            return c;
        }
    }
}
