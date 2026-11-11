package com.kiosco.ui;

import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.FormaPago;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Proveedor;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.CuadroDeTotales;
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
 *   <li>Arriba, "Proveedor: nombre". Dentro del recuadro Compras, debajo de la tabla, las mismas
 *       líneas de totales que los detalles: lo que se le debe ("Saldo pendiente") y lo comprado
 *       ("Total"), sin contar las canceladas.</li>
 *   <li>Una tabla con todas sus compras (fecha, factura, total, saldo, vencimiento y un solo estado,
 *       como badge de color igual que en los detalles; el saldo pendiente en rojo).</li>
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

    // Totales debajo de la tabla de compras; se rearman cada vez que se cargan las compras.
    private JPanel pie;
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
        super(parent, "Historial del proveedor", ModalityType.APPLICATION_MODAL);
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

        // Arriba, el proveedor como en los detalles (rótulo en negrita, dato normal); la barra de la
        // ventana dice "Historial del proveedor", así el nombre no se repite.
        String nombre = proveedor.getNombre() == null ? "-"
            : proveedor.getNombre().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        add(new JLabel("<html><b>Proveedor:</b> " + nombre + "</html>"), BorderLayout.NORTH);
        // Totales de las compras: van dentro del recuadro Compras (se llenan en cargar()).
        pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);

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

        JPanel pnlCompras = new JPanel(new BorderLayout());
        pnlCompras.setBorder(BorderFactory.createTitledBorder("Compras"));
        pnlCompras.add(new JScrollPane(tblCompras), BorderLayout.CENTER);
        pnlCompras.add(pie, BorderLayout.SOUTH);
        JScrollPane spPagos = new JScrollPane(tblPagos);

        // Aviso solo si el proveedor no tiene ninguna compra (si no, las dos tablas vacías confunden).
        lblSinCompras = new JLabel("Este proveedor no tiene compras registradas.");
        lblSinCompras.setForeground(Theme.TEXT_SECONDARY);
        lblSinCompras.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        lblSinCompras.setVisible(false);

        JPanel pnlPagos = new JPanel(new BorderLayout());
        pnlPagos.setBorder(BorderFactory.createTitledBorder("Pagos de la compra seleccionada"));
        pnlPagos.add(lblSinCompras, BorderLayout.NORTH);
        pnlPagos.add(spPagos, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, pnlCompras, pnlPagos);
        split.setResizeWeight(0.62);
        add(split, BorderLayout.CENTER);

        // Sin botón Cerrar: la ventana ya tiene la X.

        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarPagos();
        });
    }

    /**
     * Tabla de compras: un solo Estado como badge (fondo suave de color, igual que en los
     * detalles), el saldo en rojo si queda algo por pagar, montos como plata y la fila de una
     * compra cancelada en gris. Filas blancas: lo que distingue a cada compra es su estado.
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
                    if (col == COL_ESTADO) {
                        Color[] badge = Theme.coloresPara(estado);
                        c.setBackground(badge[0]);
                        c.setForeground(badge[1]);
                    } else if ("Cancelada".equals(estado)) {
                        c.setForeground(Theme.TEXT_INACTIVE);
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
     *   <li>2) Por cada una agrega una fila y suma su saldo pendiente (un saldo nulo cuenta como cero)
     *       y su total. Todas las compras se muestran en la tabla, pero las CANCELADAS no suman: ya
     *       no se deben, aunque conserven un saldo viejo. Se usa {@code BigDecimal} porque es el
     *       tipo exacto para dinero.</li>
     *   <li>3) Rearma los totales debajo de la tabla (saldo pendiente y total comprado).</li>
     *   <li>4) Deja la tabla sin compra elegida; si no hay ninguna compra, muestra el aviso.</li>
     * </ul>
     * Si la consulta falla, se informa el error y el diálogo queda vacío.
     */
    private void cargar() {
        try {
            compras = compraService.findByProveedor(proveedor.getId());
            comprasModel.setRowCount(0);
            BigDecimal saldoTotal = BigDecimal.ZERO;
            BigDecimal totalComprado = BigDecimal.ZERO;

            for (Compra c : compras) {
                BigDecimal saldo = c.getSaldoPendienteOCero();
                if (!EstadoCompra.CANCELADA.equals(c.getEstadoCompra())) {
                    saldoTotal = saldoTotal.add(saldo);
                    if (c.getTotalCompra() != null) totalComprado = totalComprado.add(c.getTotalCompra());
                }
                comprasModel.addRow(new Object[]{
                    c.getFechaCompra() != null ? c.getFechaCompra().format(DF) : "",
                    c.getNumeroFactura(),
                    c.getTotalCompra(),
                    saldo,
                    c.getFechaVencimiento() != null ? c.getFechaVencimiento().format(DF) : "-",
                    c.getEstadoPago()   // un solo estado, igual que en Historial de Compras
                });
            }

            pie.removeAll();
            pie.add(CuadroDeTotales.lineas(saldoTotal, totalComprado), BorderLayout.CENTER);
            pie.revalidate();

            // Sin compra elegida: los pagos aparecen al elegir una, como en Cuentas a Pagar.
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
