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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana con todas las compras a un proveedor y los pagos de la que se elija.
// Ejemplo: Distribuidora Norte → 5 compras; se elige la del 10/11 → abajo sus pagos y "Saldo
// pendiente: $26.000 · Total: $36.000". Sin elegir ninguna, abajo se ve lo que se le debe en total.
// Solo para mirar: las dos tablas no se editan. Se cierra con la X.
//
// Mapa del archivo:
// - ProveedorHistorialDialog: Arma la ventana y carga las compras del proveedor.
// LÓGICA (lo que hace la pantalla):
// - cargar: Trae las compras del proveedor y llena la tabla.
// - cargarPagos: Muestra los pagos de la compra elegida.
// - mostrarTotalesDelProveedor: Abajo, el total del proveedor: todo lo que se le debe y todo lo
//   comprado.
// - mostrarTotales: Rearma la línea de abajo.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana del historial del proveedor (igual que los detalles):
// - crearTablaCompras: La tabla de compras (filas blancas; lo que cambia es la letra): - la plata
//   con formato ("$19.200,00"); - el Estado en su color (Pagada verde, Pago parcial ámbar, Sin
//   pagos rojo); - el Saldo en rojo si queda algo por pagar; - una compra cancelada, toda en gris.
// - sinMarcaDeFoco: Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al
//   abrir sale con borde oscuro, como si estuviera elegida.
//
// Quién lo usa: ProveedoresFrame.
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
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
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
    // Aviso para un proveedor al que nunca se le compró; solo se ve cuando la tabla de compras está vacía.
    private JLabel lblSinCompras;
    // Compras mostradas, en el mismo orden que las filas de la tabla (la tabla no se reordena),
    // para poder buscar la compra de la fila seleccionada y traer sus pagos.
    private List<Compra> compras;

    private static final DateTimeFormatter DF  = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DFH = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    // Columnas de la tabla de compras que pinta el renderer.
    private static final int COL_SALDO = 3;
    private static final int COL_ESTADO = 5;

    // Arma la ventana y carga las compras del proveedor.
    public ProveedorHistorialDialog(Window parent, Proveedor proveedor) {
        super(parent, "Historial del proveedor", ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        construirPantalla();
        cargar();
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Trae las compras del proveedor y llena la tabla.
    // 1) Pide las compras (la más nueva primero).
    // 2) Una fila por compra: fecha, factura, total, lo que se debe, vencimiento y estado.
    // 3) Abajo, lo que se le debe y lo comprado en total.
    // 4) Sin compra elegida; si no hay ninguna compra, muestra el aviso.
    // Si falla, avisa y la ventana queda vacía.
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

    // Muestra los pagos de la compra elegida.
    // 1) Vacía la tabla de pagos.
    // 2) Sin compra elegida: abajo, los totales del proveedor.
    // 3) Con una elegida: sus pagos (sin fecha → "-"; sin usuario → "Sistema"), y abajo lo que se
    //    debe de esa compra (cero si está cancelada) y su total.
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

    // Abajo, el total del proveedor: todo lo que se le debe y todo lo comprado. Las canceladas no suman.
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

    // Rearma la línea de abajo. Ejemplo: "Saldo pendiente: $26.000 · Total: $36.000".
    private void mostrarTotales(BigDecimal saldo, BigDecimal total) {
        pie.removeAll();
        pie.add(CuadroDeTotales.lineas(saldo, total), BorderLayout.CENTER);
        pie.revalidate();
        pie.repaint();
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la ventana del historial del proveedor (igual que los detalles):
    // Ejemplo:
    //   Proveedor: Distribuidora Sur
    //   (compras: Fecha, Factura, Total, Saldo, Vencimiento, Estado)
    //   (pagos de la compra elegida, 3 filas)     Saldo pendiente: $9.200,00   Total: $19.200,00
    // 1) Arriba, el nombre del proveedor (la barra de la ventana ya dice "Historial del proveedor").
    // 2) Las compras, con el espacio que sobra.
    // 3) Debajo, los pagos de la compra elegida, siempre 3 filas de alto (así el saldo y el total no
    //    se mueven), con el saldo y el total al pie.
    // 4) Si no tiene ninguna compra, un aviso: "Este proveedor no tiene compras registradas."
    // Nadie escribe en las tablas, y no hay "Cerrar": la ventana tiene la X.
    private void construirPantalla() {
        setLayout(new BorderLayout(0, 8));
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        // 1) El proveedor (rótulo en negrita).
        String nombre = proveedor.getNombre() == null ? "-"
            : proveedor.getNombre().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        add(new JLabel("<html><b>Proveedor:</b> " + nombre + "</html>"), BorderLayout.NORTH);
        // Saldo y total de la compra elegida (en cero si no hay ninguna).
        pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);

        crearTablaCompras();

        // 3) Pagos de la compra elegida.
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
        // 3 filas de alto fijo (si hay más, aparece la barra).
        tblPagos.setRowHeight(24);
        tblPagos.setPreferredScrollableViewportSize(new Dimension(600, 3 * tblPagos.getRowHeight()));
        JScrollPane spPagos = sinMarcaDeFoco(new JScrollPane(tblPagos));

        // 4) Aviso si no tiene compras (dos tablas vacías confunden).
        lblSinCompras = new JLabel("Este proveedor no tiene compras registradas.");
        lblSinCompras.setForeground(Theme.TEXT_SECONDARY);
        lblSinCompras.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        lblSinCompras.setVisible(false);

        JPanel pnlPagos = new JPanel(new BorderLayout());
        pnlPagos.setBorder(BorderFactory.createTitledBorder("Pagos de la compra seleccionada"));
        pnlPagos.add(lblSinCompras, BorderLayout.NORTH);
        pnlPagos.add(spPagos, BorderLayout.CENTER);
        pnlPagos.add(pie, BorderLayout.SOUTH);

        // 2) Compras arriba, pagos debajo.
        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setOpaque(false);
        centro.add(pnlCompras, BorderLayout.CENTER);
        centro.add(pnlPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);


        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarPagos();
        });
    }

    // La tabla de compras (filas blancas; lo que cambia es la letra):
    // - la plata con formato ("$19.200,00");
    // - el Estado en su color (Pagada verde, Pago parcial ámbar, Sin pagos rojo);
    // - el Saldo en rojo si queda algo por pagar;
    // - una compra cancelada, toda en gris.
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

    // Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al abrir sale con
    // borde oscuro, como si estuviera elegida.
    private static JScrollPane sinMarcaDeFoco(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        return scroll;
    }
}
