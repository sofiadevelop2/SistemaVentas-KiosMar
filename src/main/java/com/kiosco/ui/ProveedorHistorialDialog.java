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
 * La ventana con todas las compras a un proveedor y los pagos de la que se elija.
 * Ejemplo: Distribuidora Norte → 5 compras; se elige la del 10/11 → abajo sus pagos y "Saldo
 * pendiente: $26.000 · Total: $36.000". Sin elegir ninguna, abajo se ve lo que se le debe en total.
 * Solo para mirar: las dos tablas no se editan. Se cierra con la X.
 *
 * Mapa del archivo:
 * - ProveedorHistorialDialog: Arma la ventana y carga las compras del proveedor.
 * LÓGICA (lo que hace la pantalla):
 * - cargar: Trae las compras del proveedor y llena la tabla.
 * - cargarPagos: Muestra los pagos de la compra elegida.
 * - mostrarTotalesDelProveedor: Abajo, el total del proveedor: todo lo que se le debe y todo lo
 *   comprado.
 * - mostrarTotales: Rearma la línea de abajo.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Construye la interfaz: encabezado, tabla de compras y tabla de pagos (se
 *   cierra con la X).
 * - crearTablaCompras: Tabla de compras: un solo Estado en letras de color (igual que en los
 *   detalles), el saldo en rojo si queda algo por pagar, montos como plata y la fila de una compra
 *   cancelada en gris.
 * - sinMarcaDeFoco: Borde gris fijo para el marco de una tabla: sin esto, el tema resalta con un
 *   borde oscuro la tabla que tiene el cursor del teclado (la primera, al abrir la ventana).
 */
public class ProveedorHistorialDialog extends JDialog {

    // Proveedor cuyo historial se muestra.
    private final Proveedor proveedor;
    private final CompraService compraService = new CompraService();
    private final CuentaPagarService cuentaPagarService = new CuentaPagarService();

    // Saldo pendiente y total de la compra elegida, debajo de sus pagos; se rearman al elegir otra.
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

    /** Arma la ventana y carga las compras del proveedor. */
    public ProveedorHistorialDialog(Window parent, Proveedor proveedor) {
        super(parent, "Historial del proveedor", ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        construirPantalla();
        cargar();
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Trae las compras del proveedor y llena la tabla.
     * 1) Pide las compras (la más nueva primero).
     * 2) Una fila por compra: fecha, factura, total, lo que se debe, vencimiento y estado.
     * 3) Abajo, lo que se le debe y lo comprado en total.
     * 4) Sin compra elegida; si no hay ninguna compra, muestra el aviso.
     * Si falla, avisa y la ventana queda vacía.
     */
    private void cargar() {
        try {
            // 1) Las compras.
            compras = compraService.findByProveedor(proveedor.getId());
            comprasModel.setRowCount(0);

            // 2) Una fila por compra.
            for (Compra compra : compras) {
                BigDecimal saldo = compra.getSaldoPendienteOCero();
                comprasModel.addRow(new Object[]{
                    compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "",
                    compra.getNumeroFactura(),
                    compra.getTotalCompra(),
                    saldo,
                    compra.getFechaVencimiento() != null ? compra.getFechaVencimiento().format(DF) : "-",
                    compra.getEstadoPago()   // un solo estado, igual que en Historial de Compras
                });
            }

            // 3) Totales del proveedor (se ven sin elegir una compra).
            mostrarTotalesDelProveedor();

            // 4) Sin compra elegida (los pagos aparecen al elegir una). ¿Ninguna compra? Aviso.
            lblSinCompras.setVisible(comprasModel.getRowCount() == 0);
        } catch (Exception ex) {
            UiErrores.carga(this, "el historial del proveedor", ex);
        }
    }

    /**
     * Muestra los pagos de la compra elegida.
     * 1) Vacía la tabla de pagos.
     * 2) Sin compra elegida: abajo, los totales del proveedor.
     * 3) Con una elegida: sus pagos (sin fecha → "-"; sin usuario → "Sistema"), y abajo lo que se
     *    debe de esa compra (cero si está cancelada) y su total.
     */
    private void cargarPagos() {
        int row = tblCompras.getSelectedRow();
        pagosModel.setRowCount(0);
        if (row < 0 || compras == null || row >= compras.size()) {
            mostrarTotalesDelProveedor();
            return;
        }
        Compra compra = compras.get(row);
        // Cancelada: ya no se debe, aunque haya quedado un saldo viejo.
        mostrarTotales(EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()) ? BigDecimal.ZERO : compra.getSaldoPendienteOCero(),
            compra.getTotalCompra());
        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            for (CompraPago pago : pagos) {
                pagosModel.addRow(new Object[]{
                    pago.getFechaPago() != null ? pago.getFechaPago().format(DFH) : "-",
                    FormaPago.etiqueta(pago.getFormaPago()),   // "Transferencia / QR", no el código
                    pago.getMonto(),
                    pago.getReferencia(),
                    pago.getUsuario().getNombreCompleto()
                });
            }
        } catch (Exception ex) {
            UiErrores.carga(this, "los pagos del proveedor", ex);
        }
    }

    /**
     * Abajo, el total del proveedor: todo lo que se le debe y todo lo comprado. Las canceladas no suman.
     */
    private void mostrarTotalesDelProveedor() {
        BigDecimal saldoTotal = BigDecimal.ZERO;
        BigDecimal totalComprado = BigDecimal.ZERO;
        if (compras != null) {
            for (Compra compra : compras) {
                if (EstadoCompra.CANCELADA.equals(compra.getEstadoCompra())) continue;
                saldoTotal = saldoTotal.add(compra.getSaldoPendienteOCero());
                if (compra.getTotalCompra() != null) totalComprado = totalComprado.add(compra.getTotalCompra());
            }
        }
        mostrarTotales(saldoTotal, totalComprado);
    }

    /** Rearma la línea de abajo. Ejemplo: "Saldo pendiente: $26.000 · Total: $36.000". */
    private void mostrarTotales(BigDecimal saldo, BigDecimal total) {
        pie.removeAll();
        pie.add(CuadroDeTotales.lineas(saldo, total), BorderLayout.CENTER);
        pie.revalidate();
        pie.repaint();
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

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
        // Saldo pendiente y total de la compra elegida, dentro del recuadro de pagos (en cero si no
        // hay ninguna elegida), igual que en los detalles de venta y de compra.
        pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);

        crearTablaCompras();

        // Tabla de pagos de la compra seleccionada
        pagosModel = new DefaultTableModel(
            new String[]{"Fecha", "Forma", "Monto", "Referencia", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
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
        pnlCompras.add(sinMarcaDeFoco(new JScrollPane(tblCompras)), BorderLayout.CENTER);
        // Pagos: siempre 3 filas de alto (si hay más, aparece la barra), así el saldo y el total
        // quedan siempre en el mismo lugar, como en los detalles.
        tblPagos.setRowHeight(24);
        tblPagos.setPreferredScrollableViewportSize(new Dimension(600, 3 * tblPagos.getRowHeight()));
        JScrollPane spPagos = sinMarcaDeFoco(new JScrollPane(tblPagos));

        // Aviso solo si el proveedor no tiene ninguna compra (si no, las dos tablas vacías confunden).
        lblSinCompras = new JLabel("Este proveedor no tiene compras registradas.");
        lblSinCompras.setForeground(Theme.TEXT_SECONDARY);
        lblSinCompras.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        lblSinCompras.setVisible(false);

        JPanel pnlPagos = new JPanel(new BorderLayout());
        pnlPagos.setBorder(BorderFactory.createTitledBorder("Pagos de la compra seleccionada"));
        pnlPagos.add(lblSinCompras, BorderLayout.NORTH);
        pnlPagos.add(spPagos, BorderLayout.CENTER);
        pnlPagos.add(pie, BorderLayout.SOUTH);

        // Igual que los detalles: las compras ocupan el espacio que sobra y los pagos van debajo.
        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setOpaque(false);
        centro.add(pnlCompras, BorderLayout.CENTER);
        centro.add(pnlPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);

        // Sin botón Cerrar: la ventana ya tiene la X.

        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarPagos();
        });
    }

    /**
     * Tabla de compras: un solo Estado en letras de color (igual que en los detalles), el saldo en rojo si queda algo por pagar, montos como plata y la fila de una
     * compra cancelada en gris. Filas blancas: lo que distingue a cada compra es su estado.
     */
    private void crearTablaCompras() {
        comprasModel = new DefaultTableModel(
            new String[]{"Fecha", "Factura", "Total", "Saldo", "Vencimiento", "Estado"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tblCompras = new JTable(comprasModel);
        tblCompras.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tblCompras.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean seleccionado, boolean conFoco, int row, int col) {
                Component componente = super.getTableCellRendererComponent(tabla, valor, seleccionado, conFoco, row, col);
                if (valor instanceof BigDecimal) {
                    setText(Formato.moneda((BigDecimal) valor));
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else {
                    setHorizontalAlignment(SwingConstants.LEFT);
                }
                if (!seleccionado) {
                    int filaModelo = tabla.convertRowIndexToModel(row);
                    String estado = String.valueOf(comprasModel.getValueAt(filaModelo, COL_ESTADO));
                    componente.setBackground(Theme.ROW_BACKGROUND);
                    if (col == COL_ESTADO) {
                        componente.setForeground(HistorialComprasFrame.colorDeEstado(estado)); // solo la letra en color
                    } else if (Compra.PAGO_CANCELADA.equals(estado)) {
                        componente.setForeground(Theme.TEXT_INACTIVE);
                    } else if (col == COL_SALDO && valor instanceof BigDecimal && ((BigDecimal) valor).signum() > 0) {
                        componente.setForeground(Theme.TEXT_DANGER);
                    } else {
                        componente.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return componente;
            }
        });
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
