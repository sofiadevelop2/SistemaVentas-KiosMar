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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el detalle de una venta y deja devolver productos.
//
// La ventana con el detalle de una venta: cabecera, productos, pagos y el total. Desde acá se
// devuelven productos.
// Ejemplo: Venta V-00000124 → 2 Helados palito frutilla, pagos EFECTIVO $1.000 y FIADO $2.000 →
// se elige el helado → "Devolver ítem" → cantidad 1 → "Se devolvieron $1.500: ...".
// Se abre desde Historial de Ventas. "Devolver ítem" se habilita solo si:
// - el usuario tiene DEVOLVER_VENTAS,
// - la venta no está anulada (ya devolvió todo),
// - y la venta es del turno abierto (si es de un turno cerrado, solo quien puede anular).
// La devolución la hace VentaService.devolverItem, que vuelve a revisar todo y guarda junto.
//
// Mapa del archivo:
// - DetalleVentaDialog: Arma la ventana (quien la crea llama después a setVisible(true)).
// LÓGICA (lo que hace la pantalla):
// - cargarPagos: Trae los pagos de la venta (forma, monto, fecha, referencia) a la tabla Pagos.
// - cargarDetalles: Trae los productos de la venta, con cuántos se devolvieron y cuántos se pueden
//   devolver.
// - actualizarBotonDevolver: "Devolver ítem" se prende solo con un producto elegido (y si se puede
//   devolver).
// - devolverSeleccionado: Botón "Devolver ítem".
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana del detalle (igual que el Detalle de Compra).
// - dato: "Rótulo: valor", con el rótulo en negrita.
// - sinMarcaDeFoco: Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al
//   abrir sale con borde oscuro, como si estuviera elegida.
//
// Quién lo usa: HistorialVentasFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class DetalleVentaDialog extends JDialog {

    // Venta cuyo detalle se muestra.
    private final Venta venta;
    // Usuario logueado; se registra como autor de la devolución.
    private final Usuario usuarioActual;
    // Service que lee los ítems y registra las devoluciones; se recibe ya creado para compartirlo con la pantalla que abre el diálogo.
    private final VentaService ventaService;
    // Indica si se habilita la devolución: usuario con permiso y venta no anulada.
    private final boolean puedeDevolver;
    // Venta de un turno ya cerrado y el usuario no puede anular: no la puede devolver.
    private final boolean esDeTurnoAnterior;
    // "Devolver ítem seleccionado": gris hasta que se elige un producto.
    private JButton btnDevolver;

    // Tabla visual de ítems; sus datos viven en model.
    private JTable table;
    // Datos de la tabla; la columna 0 (id del detalle) está oculta en la vista.
    private DefaultTableModel model;
    // Tabla de pagos de la venta (cómo pagó el cliente).
    private JTable tablePagos;
    private DefaultTableModel modelPagos;
    // Fecha y hora de cada pago.
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Arma la ventana (quien la crea llama después a setVisible(true)).
    // 1) Decide si se puede devolver (permiso, no anulada, turno).
    // 2) Arma la pantalla, carga los productos y los pagos.
    public DetalleVentaDialog(Frame parent, Venta venta, Usuario usuarioActual, VentaService ventaService) {
        super(parent, "Detalle de Venta " + venta.getNumeroVenta(), ModalityType.APPLICATION_MODAL);
        this.venta = venta;
        this.usuarioActual = usuarioActual;
        this.ventaService = ventaService;
        // 1) ¿Se puede devolver? Una anulada ya devolvió stock y plata: devolver otra vez duplicaría.
        //    (El service lo revisa igual; acá solo se apaga el botón.)
        boolean estaAnulada = EstadoVenta.ANULADA.equals(venta.getEstadoVenta());
        UsuarioService permisos = new UsuarioService();
        // De un turno ya cerrado: solo la devuelve quien puede anular (para la vendedora el botón
        // queda apagado y dice por qué).
        this.esDeTurnoAnterior = venta.getCajaTurno() != null
            && !EstadoCaja.ABIERTO.equals(venta.getCajaTurno().getEstado())
            && !permisos.tienePermiso(usuarioActual, Permisos.VENTAS_ANULAR);
        this.puedeDevolver = !estaAnulada && !esDeTurnoAnterior &&
            permisos.tienePermiso(usuarioActual, Permisos.DEVOLVER_VENTAS);

        // 2) Pantalla, productos y pagos.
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

    // Trae los pagos de la venta (forma, monto, fecha, referencia) a la tabla Pagos.
    // Si ningún pago tiene referencia, esconde esa columna.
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

    // Trae los productos de la venta, con cuántos se devolvieron y cuántos se pueden devolver.
    // Se vuelve a llamar después de cada devolución, así se actualiza la tabla.
    private void cargarDetalles() {
        try {
            model.setRowCount(0);
            List<VentaDetalle> detalles = ventaService.getDetallesDeVenta(venta.getId());
            for (VentaDetalle detalle : detalles) {
                // Si nunca se devolvió nada, viene vacío: se muestra 0.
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

    // "Devolver ítem" se prende solo con un producto elegido (y si se puede devolver).
    private void actualizarBotonDevolver() {
        btnDevolver.setEnabled(puedeDevolver && table.getSelectedRow() >= 0);
    }

    // Botón "Devolver ítem".
    // Ejemplo: vendidos 2, ya devuelto 1 → se puede devolver hasta 1; si escribe 2 → aviso.
    // 1) Tiene que haber un producto elegido con unidades para devolver.
    // 2) Pide la cantidad (entre 1 y las que quedan).
    // 3) VentaService.devolverItem: vuelve el stock, recalcula el total y devuelve la plata (primero
    //    baja lo fiado; el resto sale de la caja, que tiene que estar abierta).
    // 4) Muestra cuánta plata se devolvió y cómo, y recarga la tabla.
    // Si el service no deja (permiso, caja cerrada...), muestra el motivo y no cambia nada.
    private void devolverSeleccionado() {
        if (!puedeDevolver) {
            Avisos.advertencia(this, "No tenés permiso para devolver ítems.");
            return;
        }
        // 1) El producto elegido (su id está en una columna escondida).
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

        // 2) La cantidad (se revisa acá para dar un mensaje claro; el service revisa de nuevo).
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
            // 4) Cuánto sale de la caja y cuánto hay que devolver por transferencia.
            Avisos.info(this, resumen);
            cargarDetalles();
        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar la devolucion", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la ventana del detalle (igual que el Detalle de Compra).
    // Ejemplo:
    //   Cliente: Ana Pérez   Estado: Activa                              [Devolver ítem]
    //   Productos: 2 × Helado palito frutilla  $1.500,00  $3.000,00
    //   Pagos: Efectivo $1.000,00 · Fiado $2.000,00                         Total: $3.000,00
    // 1) Arriba: los datos de la venta y "Devolver ítem" (gris si no se puede, con el motivo al pasar
    //    el mouse). No hay "Cerrar": la ventana tiene la X.
    // 2) Los productos (el ID va escondido: hace falta para saber qué se devuelve).
    // 3) Los pagos (sirven para saber cómo devolver la plata) y el total. No hay "Saldo pendiente": una
    //    venta se cobra completa (lo fiado se sigue en la cuenta del cliente).
    private void construirPantalla() {
        setLayout(new BorderLayout(5, 5));

        // 1) Datos a la izquierda y "Devolver ítem" a la derecha.
        JPanel pHeader = new JPanel(new BorderLayout());
        pHeader.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        String cliente = (venta.getClienteNombre() != null && !venta.getClienteNombre().isEmpty())
            ? venta.getClienteNombre() : "Consumidor Final";
        // El número ya está en el título de la ventana. Rótulos en negrita y el estado en color.
        JPanel datos = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        datos.setOpaque(false);
        datos.add(new JLabel("<html>" + dato("Cliente", cliente) + "&nbsp;&nbsp;&nbsp;<b>Estado:</b></html>"));
        datos.add(Theme.badge(EstadoVenta.etiqueta(venta.getEstadoVenta(), venta.getTotalVenta())));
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

        // 2) Productos. El ID se esconde (no se borra): hace falta para saber qué se devuelve.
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
        // "Se puede devolver" se esconde (se ve de un vistazo: Cantidad − Devuelto); Devolver lo usa.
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

        // 3) Pagos.
        modelPagos = new DefaultTableModel(new String[]{"Fecha", "Forma", "Monto", "Referencia"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tablePagos = new JTable(modelPagos);
        tablePagos.getColumnModel().getColumn(2).setCellRenderer(moneda);
        JPanel pPagos = new JPanel(new BorderLayout());
        pPagos.setBorder(BorderFactory.createTitledBorder("Pagos"));
        pPagos.add(sinMarcaDeFoco(new JScrollPane(tablePagos)), BorderLayout.CENTER);
        // ...y el total, abajo a la derecha (sin saldo pendiente: daría siempre cero).
        pPagos.add(CuadroDeTotales.linea("", Theme.TEXT_SECONDARY, "Total: " + Formato.moneda(venta.getTotalVenta())),
            BorderLayout.SOUTH);

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        centro.add(pProductos, BorderLayout.CENTER);
        centro.add(pPagos, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);

    }

    // "Rótulo: valor", con el rótulo en negrita. Ejemplo: dato("Cliente", "Ana Pérez") → "<b>Cliente:</b> Ana Pérez".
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
