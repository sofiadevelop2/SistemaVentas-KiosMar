package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;


/**
 * Ventana emergente (diálogo) que muestra el detalle de una compra hecha a un
 * proveedor. Es de solo lectura: no permite modificar nada.
 * <ul>
 *   <li>Cabecera: proveedor, número de factura y fecha de la compra.</li>
 *   <li>Productos: un renglón por producto comprado, con cantidad, costo unitario y subtotal.</li>
 *   <li>Pagos: cada pago con fecha, forma, monto y referencia (el inicial y los que se
 *       registraron después en Cuentas a Pagar), y al pie lo pagado y el saldo pendiente.
 *       Así se entiende una compra "Mixto" o una que quedó en parte "A cuenta".</li>
 *   <li>Pie: total de la compra. Se cierra con la X de la ventana.</li>
 * </ul>
 * Se abre desde {@code HistorialComprasFrame} y {@code MovimientosStockFrame}. Es "modal":
 * mientras está abierta bloquea la ventana de atrás. Los ítems se piden a
 * {@code CompraService} y los pagos a {@code CuentaPagarService}; si una lectura falla, se
 * avisa con un mensaje y esa tabla queda vacía. No exige un permiso propio: lo controla la
 * pantalla que la abre.
 */
public class DetalleCompraDialog extends JDialog {

    /** Formato de fecha dd/MM/yyyy, el mismo que usa el resto de las pantallas. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Fecha y hora de cada pago. */
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Compra cuyo detalle se muestra. */
    private final Compra compra;
    private final CompraService compraService = new CompraService();
    private final CuentaPagarService cuentaPagarService = new CuentaPagarService();
    /** Tabla de productos; sus datos viven en {@code model}. */
    private JTable table;
    private DefaultTableModel model;
    /** Tabla de pagos y, debajo, el saldo pendiente (solo si queda algo por pagar). */
    private JTable tablePagos;
    private DefaultTableModel modelPagos;
    private JLabel lblResumenPagos;

    /**
     * Arma y deja lista la ventana (todavía no la muestra: quien la crea llama a
     * {@code setVisible(true)}).
     *
     * @param parent ventana sobre la que se centra y a la que bloquea mientras está abierta
     * @param compra compra a mostrar; se usan sus datos de cabecera y su id para buscar ítems y pagos
     */
    public DetalleCompraDialog(Window parent, Compra compra) {
        super(parent, "Detalle de Compra #" + compra.getId(), ModalityType.APPLICATION_MODAL);
        this.compra = compra;

        construirPantalla();
        cargarDetalles();
        cargarPagos();

        // El alto de cada tabla se ajusta a lo que tiene, con un mínimo y un máximo, para que
        // una compra de 1 ítem no quede como una tira angosta ni una de 40 tape la pantalla.
        table.setRowHeight(26);
        table.setPreferredScrollableViewportSize(new Dimension(600, filas(model, 3, 10) * table.getRowHeight()));
        tablePagos.setRowHeight(24);
        tablePagos.setPreferredScrollableViewportSize(new Dimension(600, filas(modelPagos, 2, 5) * tablePagos.getRowHeight()));
        pack();
        setMinimumSize(new Dimension(560, 380));
        setLocationRelativeTo(parent);
    }

    private static int filas(DefaultTableModel m, int minimo, int maximo) {
        return Math.min(Math.max(m.getRowCount(), minimo), maximo);
    }

    /** Arma la interfaz: cabecera en una línea, productos, pagos y el total al pie. */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // --- CABECERA --- Todo en una línea, como en el Detalle de Venta: rótulos en negrita.
        JLabel cabecera = new JLabel("<html>" + dato("Proveedor", valor(compra.getNombreProveedor()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("N° Factura", valor(compra.getNumeroFactura()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("Fecha", compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "-")
            + "</html>");
        cabecera.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        add(cabecera, BorderLayout.NORTH);

        // --- PRODUCTOS ---
        model = new DefaultTableModel(new String[]{"Producto", "Cantidad", "Costo Unit.", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getTableHeader().setBackground(Theme.COOL_CREAM); // títulos de columna en crema, como el carrito
        table.getColumnModel().getColumn(2).setCellRenderer(moneda());
        table.getColumnModel().getColumn(3).setCellRenderer(moneda());
        table.getColumnModel().getColumn(0).setPreferredWidth(260); // Producto: el nombre entero
        JPanel pProductos = new JPanel(new BorderLayout());
        pProductos.setBorder(BorderFactory.createTitledBorder("Productos"));
        pProductos.add(new JScrollPane(table), BorderLayout.CENTER);

        // --- PAGOS ---
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tablePagos = new JTable(modelPagos);
        tablePagos.getTableHeader().setBackground(Theme.COOL_CREAM);
        tablePagos.getColumnModel().getColumn(2).setCellRenderer(moneda());
        lblResumenPagos = new JLabel(" ");
        lblResumenPagos.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        JPanel pPagos = new JPanel(new BorderLayout());
        pPagos.setBorder(BorderFactory.createTitledBorder("Pagos"));
        pPagos.add(new JScrollPane(tablePagos), BorderLayout.CENTER);
        pPagos.add(lblResumenPagos, BorderLayout.SOUTH);

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        centro.add(pProductos, BorderLayout.CENTER);
        centro.add(pPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);

        // --- PIE (TOTAL) --- El total es el que quedó guardado en la compra (no se recalcula acá).
        // Sin botón Cerrar: la ventana ya tiene la X.
        JLabel lblTotal = new JLabel("TOTAL: " + Formato.moneda(compra.getTotalCompra()));
        lblTotal.setFont(Theme.FONT_TITULO);
        lblTotal.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        add(lblTotal, BorderLayout.SOUTH);
    }

    /** "<b>Rótulo:</b> valor" para la línea de arriba: el rótulo en negrita, el dato en letra normal. */
    private static String dato(String rotulo, String valor) {
        String v = valor == null ? "-" : valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<b>" + rotulo + ":</b> " + v;
    }

    /** Dato de la cabecera; "-" si viene nulo o vacío (p. ej. una compra sin número de factura). */
    private static String valor(String texto) {
        return texto == null || texto.isBlank() ? "-" : texto;
    }

    /** Muestra un BigDecimal como plata ("$992,00"), a la derecha; el modelo guarda el número. */
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
    }

    /** Lee los ítems de la compra y los vuelca en la tabla de productos. */
    private void cargarDetalles() {
        try {
            List<CompraDetalle> detalles = compraService.getDetallesDeCompra(compra.getId());
            model.setRowCount(0);
            for (CompraDetalle d : detalles) {
                // Nombre a mostrar: el del producto; si no está cargado, su id.
                String nombreProducto = d.getProducto() != null ? d.getProducto().getNombre() : "ID: " + d.getProductoId();
                model.addRow(new Object[]{nombreProducto, d.getCantidad(), d.getPrecioUnitario(), d.getSubtotal()});
            }
        } catch (Exception e) {
            UiErrores.carga(this, "el detalle de la compra", e);
        }
    }

    /**
     * Lee los pagos de la compra. Debajo, solo si queda algo por pagar, el saldo pendiente (lo
     * que quedó "A cuenta" o falta pagar); una compra cancelada dice que ya no se debe.
     */
    private void cargarPagos() {
        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            modelPagos.setRowCount(0);
            for (CompraPago p : pagos) {
                modelPagos.addRow(new Object[]{
                    p.getFechaPago() != null ? p.getFechaPago().format(DTF) : "-",
                    FormaPago.etiqueta(p.getFormaPago()),
                    p.getMonto(),
                    p.getReferencia() != null ? p.getReferencia() : ""
                });
            }
        } catch (Exception e) {
            UiErrores.carga(this, "los pagos de la compra", e);
        }
        // Solo lo que el TOTAL no dice: cuánto queda por pagar (si queda algo). "Pagado" no se
        // muestra porque, sumado al saldo, repite el total.
        String resumen;
        if ("Cancelada".equals(compra.getEstadoPago())) {
            resumen = "Compra cancelada: no se debe nada";
        } else if (compra.tieneSaldoPendiente()) {
            resumen = "Saldo pendiente: " + Formato.moneda(compra.getSaldoPendienteOCero());
        } else {
            resumen = null;
        }
        lblResumenPagos.setVisible(resumen != null);
        if (resumen != null) lblResumenPagos.setText(resumen);
    }
}
