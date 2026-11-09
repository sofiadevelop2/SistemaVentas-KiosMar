package com.kiosco.ui;

import com.kiosco.constants.EstadoCompra;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Proveedor;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.*;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;


/**
 * Diálogo modal de solo lectura con el historial de cuenta de un proveedor. Se abre desde la pantalla
 * de proveedores ({@code ProveedoresFrame}) para responder "qué le compré y cuánto le debo".
 * <p>Qué ve el usuario:</p>
 * <ul>
 *   <li>Arriba, el nombre del proveedor y el "Saldo total a pagar" (rojo si hay deuda, verde si no).</li>
 *   <li>Una tabla con todas sus compras (fecha, factura, total, saldo, vencimiento, estado de la compra
 *       y estado de pago). Las compras con saldo pendiente se resaltan en rojo.</li>
 *   <li>Debajo, los pagos de la compra seleccionada (fecha, forma de pago, monto, referencia y quién
 *       lo registró). Al abrir se selecciona la primera compra.</li>
 * </ul>
 * <p>No modifica nada: solo lee. Las compras las trae {@code CompraService} y los pagos
 * {@code CuentaPagarService} (cuentas a pagar: lo que el kiosco le debe a sus proveedores). Los pagos
 * se registran y anulan en otra pantalla, no acá. El diálogo no pide permiso propio; el acceso lo
 * controla quien lo abre.</p>
 */
public class ProveedorHistorialDialog extends JDialog {

    // Proveedor cuyo historial se muestra.
    private final Proveedor proveedor;
    private final CompraService compraService = new CompraService();
    private final CuentaPagarService cuentaPagarService = new CuentaPagarService();

    // Suma de los saldos pendientes de las compras listadas; se pinta según haya deuda o no.
    private JLabel lblSaldoTotal;
    private JTable tblCompras;
    private JTable tblPagos;
    private DefaultTableModel comprasModel;
    private DefaultTableModel pagosModel;
    /** Aviso para un proveedor al que nunca se le compró; solo se ve cuando la tabla de compras está vacía. */
    private JLabel lblSinCompras;
    // Compras mostradas, en el mismo orden que las filas de la tabla (la tabla no se reordena),
    // para poder buscar la compra de la fila seleccionada y traer sus pagos.
    private List<Compra> compras;

    private static final DateTimeFormatter DF  = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DFH = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /**
     * Arma el diálogo y carga los datos del proveedor desde la base.
     *
     * @param parent    ventana sobre la que se centra
     * @param proveedor proveedor a consultar (no puede ser {@code null}: su nombre va en el título)
     */
    public ProveedorHistorialDialog(Window parent, Proveedor proveedor) {
        super(parent, "Historial - " + proveedor.getNombre(), ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        construirPantalla();
        cargar();
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    /**
     * Construye la interfaz: encabezado, tabla de compras, tabla de pagos y botón Cerrar.
     * Las dos tablas son de solo lectura. Al cambiar la compra seleccionada se recargan sus pagos.
     */
    private void construirPantalla() {
        setLayout(new BorderLayout(0, 8));
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        add(armarEncabezado(), BorderLayout.NORTH);

        crearTablaCompras();

        // Tabla de pagos de la compra seleccionada
        pagosModel = new DefaultTableModel(
            new String[]{"Fecha", "Forma", "Monto", "Referencia", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblPagos = new JTable(pagosModel);

        JScrollPane spCompras = new JScrollPane(tblCompras);
        spCompras.setBorder(BorderFactory.createTitledBorder("Compras"));
        JScrollPane spPagos = new JScrollPane(tblPagos);

        // Un proveedor sin compras deja las dos tablas vacías; el aviso se muestra
        // solo en ese caso. Con al menos una compra se autoselecciona la primera y,
        // si no tiene pagos, la tabla de pagos vacía es el estado correcto.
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

        add(armarBotonCerrar(), BorderLayout.SOUTH);

        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarPagos();
        });
    }

    /** Encabezado: nombre del proveedor a la izquierda y saldo total a la derecha. */
    private JPanel armarEncabezado() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel lblTit = new JLabel(proveedor.getNombre());
        lblTit.setFont(Theme.FONT_TITULO_GRANDE);
        lblTit.setForeground(Theme.TEXT_PRIMARY);
        header.add(lblTit, BorderLayout.WEST);
        lblSaldoTotal = new JLabel(" ");
        lblSaldoTotal.setFont(Theme.FONT_TITULO);
        header.add(lblSaldoTotal, BorderLayout.EAST);
        return header;
    }

    /**
     * Tabla de compras. Cada fila se pinta de rojo si su saldo es mayor que cero (deuda
     * pendiente) y en gris tenue si ya está saldada; la fila seleccionada conserva el color
     * de selección.
     */
    private void crearTablaCompras() {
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
                    c.setBackground(conSaldo ? Theme.BADGE_DANGER_BG : Theme.ROW_BACKGROUND);
                    c.setForeground(conSaldo ? Theme.BADGE_DANGER_TEXT : Theme.TEXT_SECONDARY);
                }
                return c;
            }
        });
    }

    /** Barra inferior con el botón Cerrar a la derecha. */
    private JPanel armarBotonCerrar() {
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        JPanel pSouth = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pSouth.setOpaque(false);
        pSouth.add(btnCerrar);
        return pSouth;
    }

    /**
     * Lee las compras del proveedor y llena la tabla y el saldo total.
     *
     * <ul>
     *   <li>1) Pide al service las compras del proveedor (más recientes primero).</li>
     *   <li>2) Por cada una agrega una fila y suma su saldo pendiente (un saldo nulo cuenta como cero).
     *       Todas las compras se muestran en la tabla, pero las CANCELADAS no suman al saldo: ya no
     *       se deben, aunque conserven un saldo viejo. Se usa {@code BigDecimal} porque es el tipo
     *       exacto para dinero.</li>
     *   <li>3) Muestra el saldo total y lo pinta rojo si es mayor que cero, verde si no.</li>
     *   <li>4) Si hay compras selecciona la primera (lo que carga sus pagos); si no hay, muestra el
     *       aviso de que no tiene compras.</li>
     * </ul>
     * Si la consulta falla, se informa el error y el diálogo queda vacío.
     */
    private void cargar() {
        try {
            compras = compraService.findByProveedor(proveedor.getId());
            comprasModel.setRowCount(0);
            BigDecimal saldoTotal = BigDecimal.ZERO;

            for (Compra c : compras) {
                BigDecimal saldo = c.getSaldoPendienteOCero();
                if (!EstadoCompra.CANCELADA.equals(c.getEstadoCompra()))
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

            lblSaldoTotal.setText("Saldo total a pagar: $" + Formato.numero(saldoTotal));
            lblSaldoTotal.setForeground(saldoTotal.compareTo(BigDecimal.ZERO) > 0
                ? Theme.BADGE_DANGER_TEXT : Theme.BADGE_ACTIVE_TEXT);

            if (comprasModel.getRowCount() > 0) {
                tblCompras.setRowSelectionInterval(0, 0);
                cargarPagos();
            }
            lblSinCompras.setVisible(comprasModel.getRowCount() == 0);
        } catch (Exception ex) {
            UiErrores.carga(this, "el historial del proveedor", ex);
        }
    }

    /**
     * Llena la tabla de pagos con los de la compra seleccionada. Primero la vacía; si no hay fila
     * seleccionada no muestra nada. Si el pago no tiene fecha se muestra "-", y si no tiene usuario
     * asociado se muestra "Sistema". Si la consulta falla, se informa el error.
     */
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
                    p.getUsuario().getNombreCompleto()
                });
            }
        } catch (Exception ex) {
            UiErrores.carga(this, "los pagos del proveedor", ex);
        }
    }
}
