package com.kiosco.ui;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaPago;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.BarraResumen;
import com.kiosco.ui.soporte.FilaDeControles;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import com.kiosco.ui.soporte.TareaEnSegundoPlano;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Frame;
import java.awt.Window;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;

/**
 * Pantalla de historial de ventas. Es una ventana interna del escritorio de la aplicación
 * que se abre desde el menú con el permiso VENTAS_HISTORIAL.
 * - Lista las ventas de un rango de fechas (por defecto, el último mes) y
 *   permite buscar por texto en varias columnas.
 * - "Anular" (permiso VENTAS_ANULAR): pide motivo y confirmación, anula la
 *   venta y deja constancia en la auditoría.
 * - "Ver Detalle / Devolver" (permiso DEVOLVER_VENTAS): abre
 *   DetalleVentaDialog, donde se devuelven ítems.
 * - "Ver Ticket": muestra el comprobante de la venta en texto.
 * Colabora con VentaService (consulta, anulación con su registro en la auditoría, y
 * ticket) y UsuarioService (permisos). Los botones sobre una
 * fila se habilitan solo cuando hay una venta seleccionada; el permiso se vuelve a
 * verificar al apretar el botón y también lo exige el service.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - HistorialVentasFrame: Construye la pantalla y carga las ventas del período por defecto (último
 *   mes).
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta los botones y habilita Anular y Ver Ticket solo cuando hay una venta
 *   seleccionada.
 * - verTicketSeleccionado: Muestra el ticket (comprobante en texto) de la venta seleccionada en
 *   una vista previa.
 * - verDetalleSeleccionado: Abre el diálogo de detalle y devolución de la venta seleccionada
 *   (requiere el permiso DEVOLVER_VENTAS).
 * - cargarDatos: Carga las ventas del rango de fechas que muestran los selectores de fecha, sin
 *   filtro de texto previo.
 * - formaPagoParaMostrar: Texto de la columna "Pago": la forma de pago si es una sola; "Mixto" si
 *   la venta se pagó con más de una (por ejemplo efectivo y transferencia), igual que en Historial
 *   de Compras; "-" si no hay pagos.
 * - ventaConId: La venta mostrada con ese id, o null si ya no está en la tabla.
 * - filtrarEnMemoria: Aplica el texto de búsqueda sobre lo ya traído por fecha, sin tocar la base
 *   (búsqueda instantánea).
 * - mostrarEnTabla: Vuelca en la tabla las ventas, con sus pagos.
 * - buscarVentas: Consulta las ventas del rango de fechas (en SQL) y luego filtra en memoria por
 *   el texto de búsqueda general (número, cliente, total, estado, forma de pago o usuario).
 * - filtrar: Filtra por texto (sin distinguir mayúsculas) en lo que se ve en la tabla: número,
 *   cliente, total, estado, forma de pago (incluido "Mixto") y usuario.
 * - limpiarFiltros: Borra el texto de búsqueda, restablece el rango (último mes) y recarga.
 * - anularSeleccionada: Anula la venta seleccionada (requiere el permiso VENTAS_ANULAR).
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea filtros, botones y la tabla.
 * - ubicarComponentes: Arma la pantalla: arriba los filtros y, debajo, la barra con las acciones
 *   sobre la venta elegida seguidas del resumen; el resto es la tabla.
 * - configurarVentana: Configura título, tamaño y opciones de la ventana interna, y dispara la
 *   carga inicial.
 * - ocultarColumna: Oculta una columna del JTable manteniéndola accesible en el modelo.
 */
public class HistorialVentasFrame extends JInternalFrame {

    /** Usuario logueado; sus permisos habilitan o no las acciones. */
    private final Usuario usuarioActual;
    /** Service de usuarios, usado para consultar permisos. */
    private final UsuarioService usuarioService;
    /** Service de ventas: consulta, anulación, devoluciones y texto del ticket. */
    private final VentaService ventaService;

    /** Texto libre: se busca en número, cliente, total, estado, forma de pago y usuario. */
    private JTextField txtBusquedaGeneral;
    /** Fecha inicial y final del rango consultado (selectores de fecha). */
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JButton btnBuscar;
    /** Si el usuario tiene DEVOLVER_VENTAS (habilita "Ver Detalle / Devolver" junto con la fila elegida). */
    private boolean puedeDevolver;
    /** Barra de acciones de arriba de la tabla (Ver Ticket, Ver Detalle, Anular). */
    private final BarraResumen barraResumen = new BarraResumen();
    private JButton btnLimpiar;
    private JButton btnAnular;
    private JButton btnDetalle;
    private JButton btnTicket;
    /** Tabla visual de ventas; sus datos viven en modelVentas. */
    private JTable tblVentas;
    /** Datos de la tabla; la columna ID (0) está oculta pero se usa para identificar la venta elegida. */
    private DefaultTableModel modelVentas;

    /** Las ventas que muestra la tabla, tal como las trajo la búsqueda. */
    private List<Venta> ventasMostradas = new ArrayList<>();
    // Lo traído por fecha (sin el filtro de texto), para filtrar al tipear sin reconsultar la base.
    private List<Venta> ventasDelRango = new ArrayList<>();
    private Map<Integer, List<VentaPago>> pagosDelRango = new HashMap<>();

    /**
     * Construye la pantalla y carga las ventas del período por defecto (último mes).
     *
     * @param usuarioActual usuario logueado; define qué acciones puede hacer y se pasa a los services
     */
    public HistorialVentasFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.usuarioService = new UsuarioService();
        this.ventaService = new VentaService();

        // Se arma en pasos: componentes, distribución, eventos y ventana; al final se cargan los datos.
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana(); // dispara la carga inicial de datos
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Conecta los botones y habilita Anular y Ver Ticket solo cuando hay una venta seleccionada. */
    private void conectarEventos() {
        btnBuscar.addActionListener(e -> buscarVentas());
        btnLimpiar.addActionListener(e -> limpiarFiltros());
        // Búsqueda instantánea: al escribir se filtra lo ya traído (sin reconsultar la base en cada tecla).
        javax.swing.Timer debounce = new javax.swing.Timer(200, e -> filtrarEnMemoria());
        debounce.setRepeats(false);
        txtBusquedaGeneral.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });
        btnAnular.addActionListener(e -> anularSeleccionada());
        btnDetalle.addActionListener(e -> verDetalleSeleccionado());
        btnTicket.addActionListener(e -> verTicketSeleccionado());
        tblVentas.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boolean haySeleccion = tblVentas.getSelectedRow() >= 0;
                btnAnular.setEnabled(haySeleccion);
                btnTicket.setEnabled(haySeleccion);
                btnDetalle.setEnabled(haySeleccion && puedeDevolver);
            }
        });
    }

    /**
     * Muestra el ticket (comprobante en texto) de la venta seleccionada en una vista previa.
     * El texto lo arma VentaService leyendo la venta, sus ítems y sus pagos de la
     * base; esta pantalla solo lo muestra. Si falla la lectura, informa el error.
     */
    private void verTicketSeleccionado() {
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una venta");
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);

        try {
            // El service devuelve el texto del ticket; abrir la ventana es tarea de la UI.
            String textoTicket = ventaService.generarTextoTicket(ventaId, usuarioActual);
            TicketPreviewDialog.mostrar(textoTicket);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            UiErrores.operacion(this, "generar el ticket", ex);
        }
    }

    /**
     * Abre el diálogo de detalle y devolución de la venta seleccionada (requiere el
     * permiso DEVOLVER_VENTAS). Al cerrarse el diálogo recarga la lista, porque
     * una devolución cambia el total de la venta.
     */
    private void verDetalleSeleccionado() {
        if (!usuarioService.tienePermiso(usuarioActual, Permisos.DEVOLVER_VENTAS)) {
            Avisos.advertencia(this, "No tiene permiso para ver el detalle y devolver ítems.");
            return;
        }
        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una venta");
            return;
        }
        int modelRow = tblVentas.convertRowIndexToModel(row);

        // La venta elegida, de las que ya trajo la búsqueda (el detalle lo carga el service).
        Venta venta = ventaConId((Integer) modelVentas.getValueAt(modelRow, 0));
        if (venta == null) return;

        Window w = SwingUtilities.getWindowAncestor(this);
        Frame owner = (w instanceof Frame) ? (Frame) w : null;
        DetalleVentaDialog dialog = new DetalleVentaDialog(owner, venta, usuarioActual, ventaService);
        dialog.setVisible(true);

        // Se refresca por si hubo devoluciones (cambian el total de la venta).
        buscarVentas();
    }

    /** Carga las ventas del rango de fechas que muestran los selectores de fecha, sin filtro de texto previo. */
    private void cargarDatos() {
        buscarVentas(); // carga acotada por el rango de fechas por defecto
    }

    /**
     * Texto de la columna "Pago": la forma de pago si es una sola; "Mixto" si la venta se pagó
     * con más de una (por ejemplo efectivo y transferencia), igual que en Historial de Compras;
     * "-" si no hay pagos. El detalle de cada forma está en el ticket.
     */
    static String formaPagoParaMostrar(List<VentaPago> pagos) {
        if (pagos == null || pagos.isEmpty()) return "-";
        Set<String> formas = new LinkedHashSet<>();
        for (VentaPago pago : pagos) if (pago.getFormaPago() != null) formas.add(pago.getFormaPago());
        if (formas.isEmpty()) return "-";
        // Texto para el usuario ("Fiado", no el código CUENTA_CORRIENTE que se guarda).
        return formas.size() > 1 ? FormaPago.etiqueta(FormaPago.MIXTO) : FormaPago.etiqueta(formas.iterator().next());
    }

    /** La venta mostrada con ese id, o null si ya no está en la tabla. */
    private Venta ventaConId(Integer id) {
        for (Venta venta : ventasMostradas) {
            if (venta != null && id.equals(venta.getId())) return venta;
        }
        return null;
    }

    /**
     * Vuelca las ventas en la tabla. Los pagos llegan ya leídos (una consulta por lote, en
     * segundo plano) para mostrar la forma de pago principal.
     */
    /** Aplica el texto de búsqueda sobre lo ya traído por fecha, sin tocar la base (búsqueda instantánea). */
    private void filtrarEnMemoria() {
        String busqueda = txtBusquedaGeneral.getText().trim().toLowerCase();
        mostrarEnTabla(filtrar(ventasDelRango, pagosDelRango, busqueda), pagosDelRango);
    }

    /** Vuelca en la tabla las ventas, con sus pagos. */
    private void mostrarEnTabla(List<Venta> ventas,
                             Map<Integer, List<VentaPago>> pagosPorVenta) {
        ventasMostradas = ventas;
        modelVentas.setRowCount(0);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        // Cada dato se valida contra nulos para mostrar un valor por defecto en vez de fallar.
        for (Venta venta : ventas) {
            if (venta == null) continue; // se omiten ventas nulas

            // Fecha
            String fechaStr = (venta.getFechaVenta() != null) ? venta.getFechaVenta().format(fmt) : "Sin Fecha";
            
            // Usuario (puede ser null si se borró el usuario)
            String usuarioStr = "Desconocido";
            if (venta.getUsuario() != null && venta.getUsuario().getNombreCompleto() != null) {
                usuarioStr = venta.getUsuario().getNombreCompleto();
            }

            // Cliente (sin nombre se muestra como Consumidor Final)
            String clienteStr = "Consumidor Final";
            if (venta.getClienteNombre() != null) {
                clienteStr = venta.getClienteNombre();
            }

            // Total
            String totalStr = Formato.moneda(venta.getTotalVenta());

            modelVentas.addRow(new Object[]{
                venta.getId(),
                venta.getNumeroVenta() != null ? venta.getNumeroVenta() : "-",
                fechaStr,
                clienteStr,
                totalStr,
                EstadoVenta.etiqueta(venta.getEstadoVenta()), // "Vigente" / "Anulada"
                formaPagoParaMostrar(pagosPorVenta.get(venta.getId())),
                usuarioStr
            });
        }
    }

    /**
     * Consulta las ventas del rango de fechas (en SQL) y luego filtra en memoria por
     * el texto de búsqueda general (número, cliente, total, estado, forma de pago o usuario).
     * El texto no distingue mayúsculas de minúsculas. Si el usuario no tiene permiso de
     * historial, el service rechaza la consulta y se muestra el aviso correspondiente.
     *
     * La consulta, el filtrado y la lectura de pagos corren en segundo plano
     * (com.kiosco.ui.soporte.TareaEnSegundoPlano): con un año de ventas la ventana sigue
     * respondiendo. Los filtros se leen antes, en la pantalla.
     */
    private void buscarVentas() {
        // El rango de fechas se acota en SQL (no se trae todo a memoria); el texto se filtra después.
        LocalDate desde = Theme.spinnerDate(spnDesde);
        LocalDate hasta = Theme.spinnerDate(spnHasta);
        TareaEnSegundoPlano.ejecutar(this, "el historial de ventas",
            () -> {
                // Primero los pagos de todas las ventas del rango: el texto también busca por forma de pago.
                List<Venta> delRango = ventaService.findByFecha(desde, hasta, usuarioActual);
                Map<Integer, List<VentaPago>> pagos;
                try {
                    pagos = ventaService.pagosPorVentas(delRango.stream()
                        .filter(Objects::nonNull).map(Venta::getId)
                        .filter(Objects::nonNull).collect(Collectors.toList()), usuarioActual);
                } catch (Exception e) {
                    pagos = new HashMap<>(); // la columna "Pago" muestra "-" y el resto se arma igual
                }
                return new ResultadoBusqueda(delRango, pagos); // sin filtrar: el texto se aplica en memoria
            },
            resultado -> {
                ventasDelRango = resultado.ventas;
                pagosDelRango = resultado.pagos;
                filtrarEnMemoria(); // aplica el texto actual sobre lo traído
            });
    }

    /**
     * Filtra por texto (sin distinguir mayúsculas) en lo que se ve en la tabla: número, cliente,
     * total, estado, forma de pago (incluido "Mixto") y usuario. No busca por el id interno, que no
     * se muestra: con él, escribir "5" traía ventas sin relación aparente.
     */
    static List<Venta> filtrar(List<Venta> todas, Map<Integer, List<VentaPago>> pagos, String busquedaLower) {
        if (busquedaLower.isEmpty()) return todas;
        List<Venta> filtradas = new ArrayList<>();
        for (Venta venta : todas) {
            String pago = formaPagoParaMostrar(pagos.get(venta.getId())).toLowerCase();
            if ((venta.getNumeroVenta() != null && venta.getNumeroVenta().toLowerCase().contains(busquedaLower)) ||
                (venta.getClienteNombre() != null && venta.getClienteNombre().toLowerCase().contains(busquedaLower)) ||
                (venta.getTotalVenta() != null && Formato.moneda(venta.getTotalVenta()).contains(busquedaLower)) ||
                EstadoVenta.etiqueta(venta.getEstadoVenta()).toLowerCase().contains(busquedaLower) ||
                pago.contains(busquedaLower) ||
                (venta.getUsuario() != null && venta.getUsuario().getNombreCompleto().toLowerCase().contains(busquedaLower))) {
                filtradas.add(venta);
            }
        }
        return filtradas;
    }

    /** Borra el texto de búsqueda, restablece el rango (último mes) y recarga. */
    private void limpiarFiltros() {
        txtBusquedaGeneral.setText("");
        spnDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new Date());

        cargarDatos();
    }

    /**
     * Anula la venta seleccionada (requiere el permiso VENTAS_ANULAR).
     *
     * Pasos: 1) verificar permiso y selección, 2) rechazar si ya está anulada,
     * 3) pedir el motivo, 4) pedir confirmación, 5) llamar a VentaService.anularVenta,
     * que también deja la anulación en la auditoría (en la misma transacción), y 6) recargar
     * la lista.
     * El service es quien aplica las reglas de fondo: repone el stock, revierte el dinero
     * (caja o deuda del cliente) y solo permite anular ventas de un turno de caja abierto
     * y sin ítems devueltos. Si alguna regla falla, se muestra el motivo y la venta queda igual.
     */
    private void anularSeleccionada() {
        if (!usuarioService.tienePermiso(usuarioActual, Permisos.VENTAS_ANULAR)) {
            Avisos.advertencia(this, "No tiene permiso para anular ventas.");
            return;
        }

        int row = tblVentas.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una venta");
            return;
        }

        int modelRow = tblVentas.convertRowIndexToModel(row);
        Integer ventaId = (Integer) modelVentas.getValueAt(modelRow, 0);
        String estado = (String) modelVentas.getValueAt(modelRow, 5);

        if (EstadoVenta.etiqueta(EstadoVenta.ANULADA).equals(estado)) { // la tabla muestra la etiqueta
            Avisos.advertencia(this, "La venta ya está anulada.");
            return;
        }

        String motivo = JOptionPane.showInputDialog(this, "Motivo de anulación:", "Anular venta", JOptionPane.QUESTION_MESSAGE);
        if (motivo == null) {
            return;
        }

        int option = JOptionPane.showConfirmDialog(this, "¿Confirmar anulación de la venta #" + ventaId + "?", "Confirmar", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (option != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            // anularVenta deja la constancia en la auditoría (la regla vive en el service).
            // El resumen dice qué pasó con la plata (qué sale de la caja, qué baja de la deuda).
            String resumen = ventaService.anularVenta(ventaId, usuarioActual, motivo);
            buscarVentas();
            Avisos.exito(this, resumen);
        } catch (Exception ex) {
            UiErrores.operacion(this, "anular la venta", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Crea filtros, botones y la tabla. Anular y Ver Ticket arrancan deshabilitados
     * porque actúan sobre una fila y todavía no hay ninguna elegida. La tabla es de
     * solo lectura, de selección única, con el ID oculto y la columna Estado dibujada como etiqueta de color.
     */
    private void construirPantalla() {
        txtBusquedaGeneral = new JTextField(20); // mismo ancho que en los demás listados
        txtBusquedaGeneral.setToolTipText("Busca por número, cliente, total, estado, forma de pago o usuario");
        // Texto gris dentro del campo vacío (FlatLaf): dice por qué se puede buscar.

        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnAnular = new JButton("Anular");
        btnAnular.setEnabled(false); // se habilita al seleccionar una venta
        // Anular no se deshace: mismo estilo que "Eliminar" en las demás pantallas.
        Theme.destructive(btnAnular);
        btnDetalle = new JButton("Ver Detalle / Devolver");
        btnTicket = new JButton("Ver Ticket");
        btnTicket.setEnabled(false);

        modelVentas = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        modelVentas.addColumn("ID");
        modelVentas.addColumn("Número");
        modelVentas.addColumn("Fecha");
        modelVentas.addColumn("Cliente");
        modelVentas.addColumn("Total");
        modelVentas.addColumn("Estado");
        modelVentas.addColumn("Pago");
        modelVentas.addColumn("Usuario");

        tblVentas = new JTable(modelVentas);
        tblVentas.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ocultarColumna(tblVentas, 0); // oculta el ID (sigue accesible en el modelo)
        tblVentas.getColumnModel().getColumn(5).setCellRenderer(Theme.badgeRenderer()); // Estado

    }

    /**
     * Arma la pantalla: arriba los filtros y, debajo, la barra con las acciones sobre la venta
     * elegida seguidas del resumen; el resto es la tabla.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBusquedaGeneral);
        filtros.add(new JLabel("Desde:"));
        filtros.add(spnDesde);
        filtros.add(new JLabel("Hasta:"));
        filtros.add(spnHasta);
        filtros.add(btnBuscar);
        filtros.add(btnLimpiar);

        // "Ver Detalle / Devolver" pide además el permiso DEVOLVER_VENTAS (se consulta una vez).
        puedeDevolver = usuarioService.tienePermiso(usuarioActual, Permisos.DEVOLVER_VENTAS);
        // Anular: el botón solo aparece para quien puede usarlo (diagnóstico R2-06).
        btnAnular.setVisible(usuarioService.tienePermiso(usuarioActual, Permisos.VENTAS_ANULAR));
        btnDetalle.setEnabled(false); // como los demás botones de fila: gris hasta elegir una venta
        barraResumen.agregarAccion(btnTicket);
        barraResumen.agregarAccion(btnDetalle);
        barraResumen.agregarAccion(btnAnular);

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(filtros, BorderLayout.NORTH);
        arriba.add(barraResumen, BorderLayout.CENTER);

        add(arriba, BorderLayout.NORTH);
        add(Theme.tablaConEstadoVacio(tblVentas,
            "No hay ventas en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);
    }

    /** Configura título, tamaño y opciones de la ventana interna, y dispara la carga inicial. */
    private void configurarVentana() {
        setTitle("Historial de Ventas");
        setSize(1050, 650);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);

        // Carga inicial de ventas.
        cargarDatos();
    }

    /** Oculta una columna del JTable manteniéndola accesible en el modelo. */
    private void ocultarColumna(JTable tabla, int col) {
        TableColumn columna = tabla.getColumnModel().getColumn(col);
        columna.setMinWidth(0); columna.setMaxWidth(0); columna.setPreferredWidth(0); columna.setWidth(0);
    }

    /** Lo que trae la búsqueda en segundo plano: las ventas a mostrar y sus pagos. */
    private static final class ResultadoBusqueda {
        final List<Venta> ventas;
        final Map<Integer, List<VentaPago>> pagos;
        ResultadoBusqueda(List<Venta> ventas, Map<Integer, List<VentaPago>> pagos) {
            this.ventas = ventas;
            this.pagos = pagos;
        }
    }
}
