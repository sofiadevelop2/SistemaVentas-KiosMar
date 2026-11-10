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
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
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
 *   <li>Pie: total de la compra y botón Cerrar.</li>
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
    /** Tabla de pagos y el resumen "Pagado · Saldo pendiente" que va debajo. */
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

    /** Arma la interfaz: cabecera, productos, pagos y pie con el total y el botón Cerrar. */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // --- CABECERA --- (los datos en letra normal, como en el Detalle de Venta)
        JPanel pHeader = new JPanel(new GridLayout(3, 2, 5, 5));
        pHeader.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        pHeader.add(new JLabel("Proveedor:"));
        pHeader.add(valor(compra.getNombreProveedor()));
        pHeader.add(new JLabel("N° Factura:"));
        pHeader.add(valor(compra.getNumeroFactura()));
        pHeader.add(new JLabel("Fecha:"));
        pHeader.add(valor(compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "-"));
        add(pHeader, BorderLayout.NORTH);

        // --- PRODUCTOS ---
        model = new DefaultTableModel(new String[]{"Producto", "Cantidad", "Costo Unit.", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getColumnModel().getColumn(2).setCellRenderer(moneda());
        table.getColumnModel().getColumn(3).setCellRenderer(moneda());
        JPanel pProductos = new JPanel(new BorderLayout());
        pProductos.setBorder(BorderFactory.createTitledBorder("Productos"));
        pProductos.add(new JScrollPane(table), BorderLayout.CENTER);

        // --- PAGOS ---
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        tablePagos = new JTable(modelPagos);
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
        JPanel pFooter = new JPanel(new BorderLayout());
        JLabel lblTotal = new JLabel("TOTAL: " + Formato.moneda(compra.getTotalCompra()));
        lblTotal.setFont(Theme.FONT_TITULO);
        lblTotal.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        pFooter.add(lblTotal, BorderLayout.WEST);
        pFooter.add(btnCerrar, BorderLayout.EAST);
        add(pFooter, BorderLayout.SOUTH);
    }

    /** Dato de la cabecera; "-" si viene nulo o vacío (p. ej. una compra sin número de factura). */
    private JLabel valor(String texto) {
        return new JLabel(texto == null || texto.isBlank() ? "-" : texto);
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
     * Lee los pagos de la compra y arma el resumen: lo pagado (la suma de los pagos) y el saldo
     * pendiente que guarda la compra (lo que quedó "A cuenta" o falta pagar). Una compra
     * cancelada ya no se debe: lo dice en lugar del saldo.
     */
    private void cargarPagos() {
        BigDecimal pagado = BigDecimal.ZERO;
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
                if (p.getMonto() != null) pagado = pagado.add(p.getMonto());
            }
        } catch (Exception e) {
            UiErrores.carga(this, "los pagos de la compra", e);
        }
        String resumen;
        if ("Cancelada".equals(compra.getEstadoPago())) {
            resumen = "Pagado: " + Formato.moneda(pagado) + "  ·  Compra cancelada: no se debe nada";
        } else if (modelPagos.getRowCount() == 0) {
            resumen = "Sin pagos: se debe todo (" + Formato.moneda(compra.getSaldoPendienteOCero()) + ")";
        } else {
            resumen = "Pagado: " + Formato.moneda(pagado)
                + "  ·  Saldo pendiente: " + Formato.moneda(compra.getSaldoPendienteOCero());
        }
        lblResumenPagos.setText(resumen);
    }
}
