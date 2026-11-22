package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.CuadroDeTotales;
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
 * - Cabecera: proveedor, número de factura, fecha y el estado como badge de color.
 * - Productos: un renglón por producto comprado, con cantidad, costo unitario y subtotal.
 * - Pagos: cada pago con fecha, forma, monto y referencia (el inicial y los que se
 *   registraron después en Cuentas a Pagar), y debajo, en el mismo recuadro, el saldo
 *   pendiente y el total, igual que en el Detalle de Venta.
 *   Así se entiende una compra "Mixto" o una que quedó en parte "A cuenta".
 * - Se cierra con la X de la ventana.
 * Se abre desde HistorialComprasFrame y MovimientosStockFrame. Es "modal":
 * mientras está abierta bloquea la ventana de atrás. Los ítems se piden a
 * CompraService y los pagos a CuentaPagarService; si una lectura falla, se
 * avisa con un mensaje y esa tabla queda vacía. No exige un permiso propio: lo controla la
 * pantalla que la abre.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - DetalleCompraDialog: Arma y deja lista la ventana (todavía no la muestra: quien la crea llama
 *   a setVisible(true)).
 * LÓGICA (lo que hace la pantalla):
 * - valor: Dato de la cabecera; "-" si viene nulo o vacío (p.
 * - moneda: Muestra un BigDecimal como plata ("$992,00"), a la derecha; el modelo guarda el
 *   número.
 * - cargarDetalles: Lee los ítems de la compra y los vuelca en la tabla de productos.
 * - cargarPagos: Lee los pagos de la compra; si ninguno tiene referencia, oculta esa columna.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma la interfaz: cabecera en una línea, productos y pagos (con saldo y
 *   total).
 * - dato: "Rótulo: valor" para la línea de arriba: el rótulo en negrita, el dato en letra normal.
 * - sinMarcaDeFoco: Borde gris fijo para el marco de una tabla: sin esto, el tema resalta con un
 *   borde oscuro la tabla que tiene el cursor del teclado (la primera, al abrir la ventana).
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
    /** Tabla de productos; sus datos viven en model. */
    private JTable table;
    private DefaultTableModel model;
    /** Tabla de pagos de la compra. */
    private JTable tablePagos;
    private DefaultTableModel modelPagos;

    /**
     * Arma y deja lista la ventana (todavía no la muestra: quien la crea llama a
     * setVisible(true)).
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

        // Mismo tamaño que el Detalle de Venta y el historial del proveedor (900 x 640). Los
        // productos ocupan el espacio que sobra (con barra si son muchos). La tabla de pagos tiene
        // siempre 3 filas de alto: si hay más aparece la barra, y el saldo y el total quedan
        // siempre en el mismo lugar.
        table.setRowHeight(26);
        tablePagos.setRowHeight(24);
        tablePagos.setPreferredScrollableViewportSize(new Dimension(600, 3 * tablePagos.getRowHeight()));
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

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
            for (CompraDetalle detalle : detalles) {
                // Nombre a mostrar: el del producto; si no está cargado, su id.
                String nombreProducto = detalle.getProducto() != null ? detalle.getProducto().getNombre() : "ID: " + detalle.getProductoId();
                model.addRow(new Object[]{nombreProducto, detalle.getCantidad(), detalle.getPrecioUnitario(), detalle.getSubtotal()});
            }
        } catch (Exception e) {
            UiErrores.carga(this, "el detalle de la compra", e);
        }
    }

    /**
     * Lee los pagos de la compra; si ninguno tiene referencia, oculta esa columna.
     */
    private void cargarPagos() {
        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            modelPagos.setRowCount(0);
            for (CompraPago pago : pagos) {
                modelPagos.addRow(new Object[]{
                    pago.getFechaPago() != null ? pago.getFechaPago().format(DTF) : "-",
                    FormaPago.etiqueta(pago.getFormaPago()),
                    pago.getMonto(),
                    pago.getReferencia() != null ? pago.getReferencia() : ""
                });
            }
        } catch (Exception e) {
            UiErrores.carga(this, "los pagos de la compra", e);
        }
        // "Referencia" (dato opcional del pago) se oculta si ningún pago la tiene: vacía confunde.
        boolean hayReferencia = false;
        for (int i = 0; i < modelPagos.getRowCount(); i++) {
            Object referencia = modelPagos.getValueAt(i, 3);
            if (referencia != null && !referencia.toString().isBlank()) hayReferencia = true;
        }
        if (!hayReferencia && tablePagos.getColumnCount() == 4) {
            tablePagos.removeColumn(tablePagos.getColumnModel().getColumn(3));
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Arma la interfaz: cabecera en una línea, productos y pagos (con saldo y total). */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // --- CABECERA --- Todo en una línea, como en el Detalle de Venta: rótulos en negrita.
        // El estado va como badge (fondo suave de color), igual que en el Detalle de Venta.
        JPanel cabecera = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        cabecera.add(new JLabel("<html>" + dato("Proveedor", valor(compra.getNombreProveedor()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("N° Factura", valor(compra.getNumeroFactura()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("Fecha", compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "-")
            + "&nbsp;&nbsp;&nbsp;&nbsp;<b>Estado:</b></html>"));
        cabecera.add(Theme.badge(compra.getEstadoPago()));
        cabecera.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 10));
        add(cabecera, BorderLayout.NORTH);

        // --- PRODUCTOS ---
        model = new DefaultTableModel(new String[]{"Producto", "Cantidad", "Costo Unit.", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        table = new JTable(model);
        table.getTableHeader().setBackground(Theme.COOL_CREAM); // títulos de columna en crema, como el carrito
        table.getColumnModel().getColumn(2).setCellRenderer(moneda());
        table.getColumnModel().getColumn(3).setCellRenderer(moneda());
        table.getColumnModel().getColumn(0).setPreferredWidth(260); // Producto: el nombre entero
        JPanel pProductos = new JPanel(new BorderLayout());
        pProductos.setBorder(BorderFactory.createTitledBorder("Productos"));
        pProductos.add(sinMarcaDeFoco(new JScrollPane(table)), BorderLayout.CENTER);

        // --- PAGOS ---
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tablePagos = new JTable(modelPagos);
        tablePagos.getColumnModel().getColumn(2).setCellRenderer(moneda());
        JPanel pPagos = new JPanel(new BorderLayout());
        pPagos.setBorder(BorderFactory.createTitledBorder("Pagos"));
        pPagos.add(sinMarcaDeFoco(new JScrollPane(tablePagos)), BorderLayout.CENTER);
        // Debajo de los pagos, dentro del mismo recuadro: saldo pendiente (cero si está pagada o
        // cancelada) y total de la compra, igual que en el Detalle de Venta.
        pPagos.add(CuadroDeTotales.lineas(compra.getSaldoQueSeDebe(), compra.getTotalCompra()), BorderLayout.SOUTH);

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        centro.add(pProductos, BorderLayout.CENTER);
        centro.add(pPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);
    }

    /** "Rótulo: valor" para la línea de arriba: el rótulo en negrita, el dato en letra normal. */
    private static String dato(String rotulo, String valor) {
        String valorSeguro = valor == null ? "-" : valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<b>" + rotulo + ":</b> " + valorSeguro;
    }

    /**
     * Borde gris fijo para el marco de una tabla: sin esto, el tema resalta con un borde oscuro
     * la tabla que tiene el cursor del teclado (la primera, al abrir la ventana).
     */
    private static JScrollPane sinMarcaDeFoco(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        return scroll;
    }
}
