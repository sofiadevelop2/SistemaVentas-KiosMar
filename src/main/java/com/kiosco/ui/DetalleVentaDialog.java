package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.Permisos;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;
import com.kiosco.model.VentaPago;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;
import com.kiosco.ui.soporte.Avisos;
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
 * Ventana emergente (diálogo modal: bloquea la ventana de atrás mientras está abierta)
 * con el detalle de una venta. Se abre desde el historial de ventas.
 * - Cabecera: número de venta, cliente (o "Consumidor Final" si no hay) y estado.
 * - Tabla: por cada producto, cantidad original, cantidad ya devuelta, cantidad
 *   disponible para devolver, precio unitario y subtotal.
 * - Botón "Devolver ítem": pide la cantidad y registra una devolución parcial.
 * El botón solo se habilita si el usuario tiene el permiso DEVOLVER_VENTAS y
 * la venta no está anulada. La devolución en sí la hace VentaService.devolverItem,
 * que repite esas validaciones, repone el stock y reembolsa (cuenta corriente o caja)
 * en una única transacción; esta pantalla solo pide los datos y muestra el resultado.
 * Tiene la misma estructura que DetalleCompraDialog.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - DetalleVentaDialog: Arma y deja lista la ventana (quien la crea llama luego a
 *   setVisible(true)).
 * LÓGICA (lo que hace la pantalla):
 * - cargarPagos: Lee los pagos de la venta (forma, monto, fecha, referencia) y los vuelca en la
 *   tabla Pagos.
 * - cargarDetalles: Consulta los ítems de la venta (con cantidad devuelta y disponible) y los
 *   vuelca en la tabla, reemplazando lo que hubiera.
 * - actualizarBotonDevolver: "Devolver ítem seleccionado" se habilita con un producto elegido (y
 *   si se puede devolver).
 * - devolverSeleccionado: Botón Devolver ítem: controla permiso y fila elegida, pide la cantidad y
 *   llama a VentaService.devolverItem.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma la interfaz, igual que el Detalle de Compra: cabecera con los datos de
 *   la venta y "Devolver ítem", los productos, los pagos (cómo pagó el cliente) y, dentro de ese
 *   mismo recuadro, el total a la derecha (una venta se cobra completa: no tiene saldo pendiente).
 * - dato: "Rótulo: valor" para la línea de arriba: el rótulo en negrita, el dato en letra normal.
 * - sinMarcaDeFoco: Borde gris fijo para el marco de una tabla: sin esto, el tema resalta con un
 *   borde oscuro la tabla que tiene el cursor del teclado (la primera, al abrir la ventana).
 */
public class DetalleVentaDialog extends JDialog {

    /** Venta cuyo detalle se muestra. */
    private final Venta venta;
    /** Usuario logueado; se registra como autor de la devolución. */
    private final Usuario usuarioActual;
    /** Service que lee los ítems y registra las devoluciones; se recibe ya creado para compartirlo con la pantalla que abre el diálogo. */
    private final VentaService ventaService;
    /** Indica si se habilita la devolución: usuario con permiso y venta no anulada. */
    private final boolean puedeDevolver;
    /** Venta de un turno ya cerrado y el usuario no puede anular: no la puede devolver. */
    private final boolean esDeTurnoAnterior;
    /** "Devolver ítem seleccionado": gris hasta que se elige un producto. */
    private JButton btnDevolver;

    /** Tabla visual de ítems; sus datos viven en model. */
    private JTable table;
    /** Datos de la tabla; la columna 0 (id del detalle) está oculta en la vista. */
    private DefaultTableModel model;
    /** Tabla de pagos de la venta (cómo pagó el cliente). */
    private JTable tablePagos;
    private DefaultTableModel modelPagos;
    /** Fecha y hora de cada pago. */
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /**
     * Arma y deja lista la ventana (quien la crea llama luego a setVisible(true)).
     * Calcula si se puede devolver: la venta no debe estar anulada y el usuario debe
     * tener el permiso DEVOLVER_VENTAS.
     *
     * @param parent ventana sobre la que se centra
     * @param venta venta a mostrar
     * @param usuarioActual usuario logueado; se usa para chequear el permiso y queda como autor de la devolución
     * @param ventaService service con el que se leen los ítems y se registran las devoluciones
     */
    public DetalleVentaDialog(Frame parent, Venta venta, Usuario usuarioActual, VentaService ventaService) {
        super(parent, "Detalle de Venta " + venta.getNumeroVenta(), ModalityType.APPLICATION_MODAL);
        this.venta = venta;
        this.usuarioActual = usuarioActual;
        this.ventaService = ventaService;
        // Una venta anulada ya tuvo su stock repuesto y su dinero revertido, así que
        // devolver sobre ella duplicaría ambos. La validación definitiva está en
        // VentaService.devolverItem(); acá solo se deshabilita el botón para
        // que el usuario no lo apriete y reciba un error.
        boolean estaAnulada = EstadoVenta.ANULADA.equals(venta.getEstadoVenta());
        UsuarioService permisos = new UsuarioService();
        // Una venta de un turno ya cerrado la devuelve solo quien puede anular (R2-04): para el
        // Vendedor el botón queda deshabilitado y explica por qué.
        this.esDeTurnoAnterior = venta.getCajaTurno() != null
            && !EstadoCaja.ABIERTO.equals(venta.getCajaTurno().getEstado())
            && !permisos.tienePermiso(usuarioActual, Permisos.VENTAS_ANULAR);
        this.puedeDevolver = !estaAnulada && !esDeTurnoAnterior &&
            permisos.tienePermiso(usuarioActual, Permisos.DEVOLVER_VENTAS);

        // 1) construir la interfaz  2) cargar los ítems  3) dimensionar y centrar.
        construirPantalla();
        cargarDetalles();
        cargarPagos();

        // Mismo tamaño que el Detalle de Compra y el historial del proveedor (900 x 640). Los
        // productos ocupan el espacio que sobra (con barra si son muchos). La tabla de pagos tiene
        // siempre 3 filas de alto: si hay más aparece la barra, y el total queda
        // siempre en el mismo lugar.
        table.setRowHeight(26);
        tablePagos.setRowHeight(24);
        tablePagos.setPreferredScrollableViewportSize(new Dimension(840, 3 * tablePagos.getRowHeight()));
        setSize(900, 640);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Lee los pagos de la venta (forma, monto, fecha, referencia) y los vuelca en la tabla Pagos. */
    private void cargarPagos() {
        try {
            List<VentaPago> pagos = ventaService.pagosPorVentas(List.of(venta.getId()), usuarioActual)
                .getOrDefault(venta.getId(), List.of());
            modelPagos.setRowCount(0);
            for (VentaPago pago : pagos) {
                modelPagos.addRow(new Object[]{
                    pago.getFechaPago() != null ? pago.getFechaPago().format(DTF) : "-",
                    FormaPago.etiqueta(pago.getFormaPago()),   // "Fiado", no el código guardado
                    pago.getMonto(),
                    pago.getReferencia() != null ? pago.getReferencia() : ""
                });
            }
        } catch (Exception e) {
            UiErrores.carga(this, "los pagos de la venta", e);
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

    /**
     * Consulta los ítems de la venta (con cantidad devuelta y disponible) y los vuelca
     * en la tabla, reemplazando lo que hubiera. Se vuelve a llamar después de cada
     * devolución para que las columnas "Devuelto" y "Se puede devolver" se actualicen.
     * Si la consulta falla, avisa con un mensaje de error de carga.
     */
    private void cargarDetalles() {
        try {
            model.setRowCount(0);
            List<VentaDetalle> detalles = ventaService.getDetallesDeVenta(venta.getId());
            for (VentaDetalle detalle : detalles) {
                // Si nunca se devolvió nada, la base guarda null: se muestra como 0.
                int dev = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
                String nombre = (detalle.getProducto() != null && detalle.getProducto().getNombre() != null)
                    ? detalle.getProducto().getNombre() : "—";
                model.addRow(new Object[]{
                    detalle.getId(),
                    nombre,
                    detalle.getCantidad(),
                    dev,
                    detalle.getCantidadDisponible(),
                    detalle.getPrecioUnitario(),
                    detalle.getSubtotal()
                });
            }
        } catch (Exception ex) {
            UiErrores.carga(this, "el detalle de la venta", ex);
        }
    }

    /**
     * Registra la devolución del ítem seleccionado en la tabla.
     *
     * Regla de negocio: la cantidad debe estar entre 1 y las unidades disponibles
     * (vendidas menos ya devueltas), para no devolver más de lo que se vendió.
     * Pasos: 1) verificar permiso, 2) verificar que haya un ítem elegido con unidades
     * disponibles, 3) pedir y validar la cantidad, 4) llamar a
     * VentaService.devolverItem, que repone stock, recalcula el total de la
     * venta y reembolsa (baja la deuda si fue fiado, o saca dinero de caja si fue en
     * efectivo; esto último exige un turno de caja abierto). 5) recargar la tabla.
     * Si el service rechaza la operación (permiso, caja cerrada, etc.), se muestra
     * el motivo y no se cambia nada, porque el service trabaja en una transacción.
     */
    /** "Devolver ítem seleccionado" se habilita con un producto elegido (y si se puede devolver). */
    private void actualizarBotonDevolver() {
        btnDevolver.setEnabled(puedeDevolver && table.getSelectedRow() >= 0);
    }

    /** Botón Devolver ítem: controla permiso y fila elegida, pide la cantidad y llama a VentaService.devolverItem. */
    private void devolverSeleccionado() {
        if (!puedeDevolver) {
            Avisos.advertencia(this, "No tenés permiso para devolver ítems.");
            return;
        }
        // El id y las unidades disponibles se leen del modelo (el id está oculto en la vista).
        int row = table.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccioná un ítem.");
            return;
        }
        Integer detalleId = (Integer) model.getValueAt(row, 0);
        int disponible = ((Number) model.getValueAt(row, 4)).intValue();
        if (disponible <= 0) {
            Avisos.advertencia(this, "Este ítem no tiene unidades disponibles para devolver.");
            return;
        }

        String input = JOptionPane.showInputDialog(this,
            "Cantidad a devolver (disponible: " + disponible + "):", "1");
        if (input == null) return;

        // Se valida en pantalla para dar un mensaje claro; el service vuelve a validar.
        int cant;
        try {
            cant = Integer.parseInt(input.trim());
        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "Cantidad inválida.");
            return;
        }
        if (cant <= 0 || cant > disponible) {
            Avisos.advertencia(this, "La cantidad debe estar entre 1 y " + disponible + ".");
            return;
        }

        try {
            String resumen = ventaService.devolverItem(venta.getId(), detalleId, cant, usuarioActual);
            // Dice cuánto sale de la caja y cuánto hay que devolver por transferencia.
            Avisos.info(this, resumen);
            cargarDetalles();
        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar la devolucion", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Arma la interfaz, igual que el Detalle de Compra: cabecera con los datos de la venta y
     * "Devolver ítem", los productos, los pagos (cómo pagó el cliente) y, dentro de
     * ese mismo recuadro, el total a la derecha (una venta se cobra completa: no tiene saldo pendiente).
     * El botón Devolver queda deshabilitado si no se puede devolver, con un texto de ayuda
     * (tooltip) que explica el motivo.
     */
    private void construirPantalla() {
        setLayout(new BorderLayout(5, 5));

        // Cabecera: datos a la izquierda y "Devolver ítem" a la derecha, arriba de la tabla.
        // Sin botón Cerrar: la ventana ya tiene la X.
        JPanel pHeader = new JPanel(new BorderLayout());
        pHeader.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        String cliente = (venta.getClienteNombre() != null && !venta.getClienteNombre().isEmpty())
            ? venta.getClienteNombre() : "Consumidor Final";
        // El número de la venta ya está en el título de la ventana: acá no se repite.
        // Rótulos en negrita y datos en letra normal.
        // El estado va como badge (fondo suave de color), igual que en el Detalle de Compra.
        JPanel datos = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        datos.setOpaque(false);
        datos.add(new JLabel("<html>" + dato("Cliente", cliente) + "&nbsp;&nbsp;&nbsp;<b>Estado:</b></html>"));
        datos.add(Theme.badge(EstadoVenta.etiqueta(venta.getEstadoVenta())));
        pHeader.add(datos, BorderLayout.WEST);
        btnDevolver = new JButton("Devolver ítem seleccionado");
        Theme.primary(btnDevolver); // la acción de esta ventana, oscura como "Ver Ticket" o COBRAR
        btnDevolver.setEnabled(false); // se habilita al elegir un producto (ver actualizarBotonDevolver)
        if (EstadoVenta.ANULADA.equals(venta.getEstadoVenta())) {
            btnDevolver.setToolTipText("Esta venta ya está anulada.");
        } else if (esDeTurnoAnterior) {
            btnDevolver.setToolTipText("Es una venta de un turno anterior: la devuelve el encargado.");
        } else if (!puedeDevolver) {
            btnDevolver.setToolTipText("No tenés permiso para devolver ítems.");
        } else {
            btnDevolver.setToolTipText("Elegí un producto de la lista para devolverlo.");
        }
        btnDevolver.addActionListener(e -> devolverSeleccionado());
        pHeader.add(btnDevolver, BorderLayout.EAST);
        add(pHeader, BorderLayout.NORTH);

        // Tabla (columna ID oculta de la vista pero presente en el modelo).
        // El id del detalle no le sirve al usuario, pero hace falta para decirle al
        // service qué ítem se devuelve; por eso se saca de la vista y no del modelo.
        model = new DefaultTableModel(
            new String[]{"ID", "Producto", "Cantidad", "Devuelto", "Se puede devolver", "Precio Unit.", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        table = new JTable(model);
        table.getTableHeader().setBackground(Theme.COOL_CREAM); // títulos de columna en crema, como el carrito
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.removeColumn(table.getColumnModel().getColumn(0)); // oculta "ID" (sigue en el modelo)
        // Precio y subtotal como plata ("$500,00"); el modelo guarda el BigDecimal.
        DefaultTableCellRenderer moneda = new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
        // "Se puede devolver" (Cantidad − Devuelto) sale de la vista: es una cuenta que el usuario
        // hace de un vistazo. Sigue en el modelo: Devolver lo usa para no devolver de más.
        table.removeColumn(table.getColumn("Se puede devolver"));
        table.getColumn("Precio Unit.").setCellRenderer(moneda);
        table.getColumn("Subtotal").setCellRenderer(moneda);
        table.getColumn("Producto").setPreferredWidth(320); // el nombre entero
        // Devolver: con el botón (sobre el producto elegido) o con clic derecho en la fila.
        table.getSelectionModel().addListSelectionListener(e -> actualizarBotonDevolver());
        JPopupMenu menu = new JPopupMenu();
        JMenuItem itemDevolver = new JMenuItem("Devolver este ítem");
        itemDevolver.setEnabled(puedeDevolver);
        itemDevolver.addActionListener(e -> devolverSeleccionado());
        menu.add(itemDevolver);
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) { mostrarMenu(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { mostrarMenu(e); }
            private void mostrarMenu(java.awt.event.MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int fila = table.rowAtPoint(e.getPoint());
                if (fila < 0) return;
                table.setRowSelectionInterval(fila, fila);
                menu.show(table, e.getX(), e.getY());
            }
        });
        JPanel pProductos = new JPanel(new BorderLayout());
        pProductos.setBorder(BorderFactory.createTitledBorder("Productos"));
        pProductos.add(sinMarcaDeFoco(new JScrollPane(table)), BorderLayout.CENTER);

        // Pagos: cómo pagó el cliente (sirve, por ejemplo, para saber cómo devolverle la plata).
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tablePagos = new JTable(modelPagos);
        tablePagos.getColumnModel().getColumn(2).setCellRenderer(moneda);
        JPanel pPagos = new JPanel(new BorderLayout());
        pPagos.setBorder(BorderFactory.createTitledBorder("Pagos"));
        pPagos.add(sinMarcaDeFoco(new JScrollPane(tablePagos)), BorderLayout.CENTER);
        // Debajo de los pagos, dentro del mismo recuadro: el total a la derecha, como en el Detalle
        // de Compra. No lleva "Saldo pendiente": una venta se cobra completa (lo fiado es una forma
        // de pago y la deuda se sigue en la cuenta corriente del cliente), así que sería siempre cero.
        pPagos.add(CuadroDeTotales.linea("", Theme.TEXT_SECONDARY, "Total: " + Formato.moneda(venta.getTotalVenta())),
            BorderLayout.SOUTH);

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
