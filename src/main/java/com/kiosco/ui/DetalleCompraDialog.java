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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana con el detalle de una compra: cabecera, productos y pagos. Solo para mirar.
// Ejemplo: Compra #7 · Distribuidora Norte · factura A-0001-123 → 24 helados a $1.500 y un pago
// de $10.000 en efectivo; abajo "Saldo pendiente: $26.000 · Total: $36.000".
// Se abre desde Historial de Compras y Movimientos de Stock. Mientras está abierta, la ventana de
// atrás espera (es "modal"). El permiso lo revisa la pantalla que la abre.
//
// Mapa del archivo:
// - DetalleCompraDialog: Arma la ventana de la compra (todavía no la muestra: quien la crea llama
//   a setVisible(true)).
// LÓGICA (lo que hace la pantalla):
// - valor: Un dato de la cabecera; "-" si está vacío.
// - moneda: Muestra un número como plata, a la derecha.
// - cargarDetalles: Trae los productos de la compra y los pone en la tabla.
// - cargarPagos: Trae los pagos de la compra y los pone en la tabla.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana del detalle (igual que el Detalle de Venta).
// - dato: "Rótulo: valor", con el rótulo en negrita.
// - sinMarcaDeFoco: Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al
//   abrir sale con borde oscuro, como si estuviera elegida.
//
// Quién lo usa: HistorialComprasFrame, MovimientosStockFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class DetalleCompraDialog extends JDialog {

    // Formato de fecha dd/MM/yyyy, el mismo que usa el resto de las pantallas.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // Fecha y hora de cada pago.
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Compra cuyo detalle se muestra.
    private final Compra compra;
    private final CompraService compraService = new CompraService();
    private final CuentaPagarService cuentaPagarService = new CuentaPagarService();
    // Tabla de productos; sus datos viven en model.
    private JTable table;
    private DefaultTableModel model;
    // Tabla de pagos de la compra.
    private JTable tablePagos;
    private DefaultTableModel modelPagos;

    // Arma la ventana de la compra (todavía no la muestra: quien la crea llama a setVisible(true)).
    // 1) Arma la pantalla. 2) Carga los productos. 3) Carga los pagos.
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

    // Un dato de la cabecera; "-" si está vacío. Ejemplo: compra sin factura → "-".
    private static String valor(String texto) {
        return texto == null || texto.isBlank() ? "-" : texto;
    }

    // Muestra un número como plata, a la derecha. Ejemplo: 992 → "$992,00".
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
    }

    // Trae los productos de la compra y los pone en la tabla.
    // Ejemplo: "Helado palito frutilla · 24 · $1.500 · $36.000". Si falla, avisa y la tabla queda vacía.
    private void cargarDetalles() {
        try {
            List<CompraDetalle> detalles = compraService.getDetallesDeCompra(compra.getId());
            model.setRowCount(0);
            for (CompraDetalle detalle : detalles) {
                // El nombre del producto; si no vino, su id.
                String nombreProducto = detalle.getProducto() != null ? detalle.getProducto().getNombre() : "ID: " + detalle.getProductoId();
                model.addRow(new Object[]{nombreProducto, detalle.getCantidad(), detalle.getPrecioUnitario(), detalle.getSubtotal()});
            }
        } catch (Exception e) {
            // No se pudieron leer: aviso y tabla vacía.
            UiErrores.carga(this, "el detalle de la compra", e);
        }
    }

    // Trae los pagos de la compra y los pone en la tabla.
    // 1) Trae los pagos (fecha, forma, monto, referencia). Si falla, avisa.
    // 2) Si ningún pago tiene referencia, esconde esa columna (vacía confunde).
    private void cargarPagos() {
        try {
            // 1) Traer los pagos.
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
            // No se pudieron leer: aviso y tabla vacía.
            UiErrores.carga(this, "los pagos de la compra", e);
        }
        // 2) ¿Alguno tiene referencia? Si no, se esconde la columna.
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

    // Arma la ventana del detalle (igual que el Detalle de Venta).
    // Ejemplo:
    //   Proveedor: Distribuidora Sur  N° Factura: A-0003-00001234  Fecha: 20/11/2026  Estado: Pago parcial
    //   Productos: Coca 500 · 24 · $800,00 · $19.200,00
    //   Pagos: Efectivo $10.000,00       Saldo pendiente: $9.200,00     Total: $19.200,00
    // 1) Arriba, los datos en una línea (rótulos en negrita, el estado en color).
    // 2) Los productos.
    // 3) Los pagos y, debajo, el saldo pendiente (cero si está pagada o cancelada) y el total.
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // 1) Datos en una línea.
        JPanel cabecera = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        cabecera.add(new JLabel("<html>" + dato("Proveedor", valor(compra.getNombreProveedor()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("N° Factura", valor(compra.getNumeroFactura()))
            + "&nbsp;&nbsp;&nbsp;&nbsp;" + dato("Fecha", compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "-")
            + "&nbsp;&nbsp;&nbsp;&nbsp;<b>Estado:</b></html>"));
        cabecera.add(Theme.badge(compra.getEstadoPago()));
        cabecera.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 10));
        add(cabecera, BorderLayout.NORTH);

        // 2) Productos.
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

        // 3) Pagos.
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tablePagos = new JTable(modelPagos);
        tablePagos.getColumnModel().getColumn(2).setCellRenderer(moneda());
        JPanel pPagos = new JPanel(new BorderLayout());
        pPagos.setBorder(BorderFactory.createTitledBorder("Pagos"));
        pPagos.add(sinMarcaDeFoco(new JScrollPane(tablePagos)), BorderLayout.CENTER);
        // ...con el saldo pendiente y el total abajo.
        pPagos.add(CuadroDeTotales.lineas(compra.getSaldoQueSeDebe(), compra.getTotalCompra()), BorderLayout.SOUTH);

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        centro.add(pProductos, BorderLayout.CENTER);
        centro.add(pPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);
    }

    // "Rótulo: valor", con el rótulo en negrita. Ejemplo: dato("Proveedor", "Distribuidora Sur").
    private static String dato(String rotulo, String valor) {
        String valorSeguro = valor == null ? "-" : valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<b>" + rotulo + ":</b> " + valorSeguro;
    }

    // Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al abrir sale con
    // borde oscuro, como si estuviera elegida.
    private static JScrollPane sinMarcaDeFoco(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        return scroll;
    }
}
