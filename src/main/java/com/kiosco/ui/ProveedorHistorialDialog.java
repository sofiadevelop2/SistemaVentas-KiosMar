package com.kiosco.ui;

import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Proveedor;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.util.Theme;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Historial de un proveedor: todas sus compras, los pagos de cada compra
 * y el saldo total que se le debe hoy. Solo agrupa datos ya existentes.
 */
public class ProveedorHistorialDialog extends JDialog {

    private final Proveedor proveedor;
    private final CompraService compraService = new CompraService();
    private final CuentaPagarService cuentaPagarService = new CuentaPagarService();

    private JLabel lblSaldoTotal;
    private JTable tblCompras;
    private JTable tblPagos;
    private DefaultTableModel comprasModel;
    private DefaultTableModel pagosModel;
    /** Aviso para un proveedor al que nunca se le compró. */
    private JLabel lblSinCompras;
    private List<Compra> compras;

    private static final DateTimeFormatter DF  = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DFH = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public ProveedorHistorialDialog(Window parent, Proveedor proveedor) {
        super(parent, "Historial - " + proveedor.getNombre(), ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        initUI();
        cargar();
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 8));
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        // Encabezado: nombre + saldo total
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel lblTit = new JLabel(proveedor.getNombre());
        lblTit.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblTit.setForeground(Theme.TEXT_PRIMARY);
        header.add(lblTit, BorderLayout.WEST);
        lblSaldoTotal = new JLabel(" ");
        lblSaldoTotal.setFont(new Font("Segoe UI", Font.BOLD, 16));
        header.add(lblSaldoTotal, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // Tabla de compras (coloreada por saldo)
        comprasModel = new DefaultTableModel(
            new String[]{"Fecha", "Factura", "Total", "Saldo", "Vencimiento", "Estado", "Estado Pago"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblCompras = new JTable(comprasModel);
        tblCompras.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblCompras.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, v, s, f, row, col);
                if (!s) {
                    boolean conSaldo = false;
                    try {
                        Object sv = t.getValueAt(row, 3); // Saldo
                        BigDecimal sal = (sv instanceof BigDecimal) ? (BigDecimal) sv : new BigDecimal(sv.toString());
                        conSaldo = sal.compareTo(BigDecimal.ZERO) > 0;
                    } catch (Exception e) { conSaldo = false; }
                    c.setBackground(conSaldo ? new Color(255, 235, 235) : Color.WHITE);
                    c.setForeground(conSaldo ? new Color(150, 0, 0) : Color.GRAY);
                }
                return c;
            }
        });

        // Tabla de pagos de la compra seleccionada
        pagosModel = new DefaultTableModel(
            new String[]{"Fecha", "Forma", "Monto", "Referencia", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblPagos = new JTable(pagosModel);

        JScrollPane spCompras = new JScrollPane(tblCompras);
        spCompras.setBorder(BorderFactory.createTitledBorder("Compras"));
        JScrollPane spPagos = new JScrollPane(tblPagos);

        // Un proveedor sin compras deja las DOS tablas vacías y sin explicación.
        // El aviso es solo para ese caso: con al menos una compra se autoselecciona
        // la primera, y si esa compra no tiene pagos la tabla vacía de abajo es
        // correcta tal cual.
        lblSinCompras = new JLabel("Este proveedor no tiene compras registradas.");
        lblSinCompras.setForeground(Theme.TEXT_SECONDARY);
        lblSinCompras.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        lblSinCompras.setVisible(false);

        JPanel pnlPagos = new JPanel(new BorderLayout());
        pnlPagos.setBorder(BorderFactory.createTitledBorder("Pagos de la compra seleccionada"));
        pnlPagos.add(lblSinCompras, BorderLayout.NORTH);
        pnlPagos.add(spPagos, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, spCompras, pnlPagos);
        split.setResizeWeight(0.62);
        add(split, BorderLayout.CENTER);

        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        JPanel pSouth = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pSouth.setOpaque(false);
        pSouth.add(btnCerrar);
        add(pSouth, BorderLayout.SOUTH);

        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarPagos();
        });
    }

    private void cargar() {
        try {
            compras = compraService.findByProveedor(proveedor.getId());
            comprasModel.setRowCount(0);
            BigDecimal saldoTotal = BigDecimal.ZERO;

            for (Compra c : compras) {
                BigDecimal saldo = c.getSaldoPendienteOCero();
                saldoTotal = saldoTotal.add(saldo);
                comprasModel.addRow(new Object[]{
                    c.getFechaCompra() != null ? c.getFechaCompra().format(DF) : "",
                    c.getNumeroFactura(),
                    c.getTotalCompra(),
                    saldo,
                    c.getFechaVencimiento() != null ? c.getFechaVencimiento().format(DF) : "-",
                    c.getEstadoCompra(),
                    c.getEstadoPago()
                });
            }

            lblSaldoTotal.setText("Saldo total a pagar: $" + com.kiosco.util.Formato.numero(saldoTotal));
            lblSaldoTotal.setForeground(saldoTotal.compareTo(BigDecimal.ZERO) > 0
                ? new Color(0xDC2626) : new Color(0x16A34A));

            if (comprasModel.getRowCount() > 0) {
                tblCompras.setRowSelectionInterval(0, 0);
                cargarPagos();
            }
            lblSinCompras.setVisible(comprasModel.getRowCount() == 0);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "el historial del proveedor", ex);
        }
    }

    private void cargarPagos() {
        int row = tblCompras.getSelectedRow();
        pagosModel.setRowCount(0);
        if (row < 0 || compras == null || row >= compras.size()) return;
        Compra c = compras.get(row);
        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(c.getId());
            for (CompraPago p : pagos) {
                pagosModel.addRow(new Object[]{
                    p.getFechaPago() != null ? p.getFechaPago().format(DFH) : "-",
                    p.getFormaPago(),
                    p.getMonto(),
                    p.getReferencia(),
                    p.getUsuario() != null ? p.getUsuario().getNombre() : "Sistema"
                });
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los pagos del proveedor", ex);
        }
    }
}
