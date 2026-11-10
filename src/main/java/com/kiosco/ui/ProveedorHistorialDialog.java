package com.kiosco.ui;

import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.FormaPago;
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
 *   <li>Una tabla con todas sus compras (fecha, factura, total, saldo, vencimiento y un solo estado,
 *       con los mismos colores que el Historial de Compras; el saldo pendiente en rojo).</li>
 *   <li>Debajo, los pagos de la compra que se elija (fecha, forma de pago, monto, referencia y quién
 *       lo registró). Al abrir no hay ninguna elegida, como en las demás pantallas.</li>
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
    // Columnas de la tabla de compras que pinta el renderer.
    private static final int COL_SALDO = 3;
    private static final int COL_ESTADO = 5;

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
     * Construye la interfaz: encabezado, tabla de compras y tabla de pagos (se cierra con la X).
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
        DefaultTableCellRenderer moneda = new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
        tblPagos.getColumnModel().getColumn(2).setCellRenderer(moneda);

        JScrollPane spCompras = new JScrollPane(tblCompras);
        spCompras.setBorder(BorderFactory.createTitledBorder("Compras"));
        JScrollPane spPagos = new JScrollPane(tblPagos);

        // Aviso arriba de los pagos: "Elegí una compra…" mientras no hay ninguna elegida, o que el
        // proveedor no tiene compras. Con una compra elegida se oculta (sus pagos pueden ser cero).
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

        // Sin botón Cerrar: la ventana ya tiene la X.

        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                cargarPagos();
                lblSinCompras.setVisible(tblCompras.getSelectedRow() < 0);
            }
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
     * Tabla de compras, con los mismos criterios que el Historial de Compras: un solo Estado con
     * su color (verde, ámbar, rojo o gris), el saldo en rojo si queda algo por pagar, montos como
     * plata y la fila de una compra cancelada en gris. Filas blancas: lo que distingue a cada
     * compra es su estado.
     */
    private void crearTablaCompras() {
        comprasModel = new DefaultTableModel(
            new String[]{"Fecha", "Factura", "Total", "Saldo", "Vencimiento", "Estado"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tblCompras = new JTable(comprasModel);
        tblCompras.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblCompras.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, v, s, f, row, col);
                if (v instanceof BigDecimal) {
                    setText(Formato.moneda((BigDecimal) v));
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else {
                    setHorizontalAlignment(SwingConstants.LEFT);
                }
                if (!s) {
                    int m = t.convertRowIndexToModel(row);
                    String estado = String.valueOf(comprasModel.getValueAt(m, COL_ESTADO));
                    c.setBackground(Theme.ROW_BACKGROUND);
                    if ("Cancelada".equals(estado)) {
                        c.setForeground(Theme.TEXT_INACTIVE);
                    } else if (col == COL_ESTADO) {
                        c.setForeground(HistorialComprasFrame.colorDeEstado(estado));
                    } else if (col == COL_SALDO && v instanceof BigDecimal && ((BigDecimal) v).signum() > 0) {
                        c.setForeground(Theme.TEXT_DANGER);
                    } else {
                        c.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return c;
            }
        });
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
     *   <li>4) Deja la tabla sin compra elegida, con un aviso: "Elegí una compra para ver sus
     *       pagos" o, si no hay ninguna, que el proveedor no tiene compras.</li>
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
                    c.getEstadoPago()   // un solo estado, igual que en Historial de Compras
                });
            }

            lblSaldoTotal.setText("Saldo total a pagar: " + Formato.moneda(saldoTotal));
            lblSaldoTotal.setForeground(saldoTotal.compareTo(BigDecimal.ZERO) > 0
                ? Theme.BADGE_DANGER_TEXT : Theme.BADGE_ACTIVE_TEXT);

            // Sin compra elegida: los pagos aparecen al elegir una, como en Cuentas a Pagar.
            lblSinCompras.setText(comprasModel.getRowCount() == 0
                ? "Este proveedor no tiene compras registradas."
                : "Elegí una compra para ver sus pagos.");
            lblSinCompras.setVisible(true);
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
                    FormaPago.etiqueta(p.getFormaPago()),   // "Transferencia / QR", no el código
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
