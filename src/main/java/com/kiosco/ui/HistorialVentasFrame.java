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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el historial de ventas: buscar, ver ticket, ver detalle (y devolver) y anular.
//
// Ejemplo: del 1/11 al 23/11, buscar "ana" → "V-00000124 · 23/11 18:30 · Ana Pérez · $3.000 · Mixto · rocio".
// - Las fechas se piden a la base; el texto filtra al escribir, sobre lo ya traído.
// - Los botones de una venta se prenden solo con una fila elegida; el permiso se revisa al
//   apretar y también en el service.
// - "Anular" solo aparece para quien tiene VENTAS_ANULAR.
// Se abre con el permiso VENTAS_HISTORIAL.
//
// Mapa del archivo:
// - HistorialVentasFrame: Arma la pantalla (partes, lugar, botones y ventana) y carga las ventas
//   del último mes.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Conecta los botones.
// - verTicketSeleccionado: "Ver Ticket": muestra el ticket de la venta elegida.
// - verDetalleSeleccionado: "Ver Detalle / Devolver": abre el detalle de la venta elegida.
// - cargarDatos: Carga las ventas de las fechas elegidas.
// - formaPagoParaMostrar: El texto de la columna "Pago": la forma si hay una sola ("Efectivo"),
//   "Mixto" si hubo varias, "-" si no hay pagos.
// - ventaConId: La venta de la tabla con ese id, o null si ya no está.
// - filtrarEnMemoria: Aplica el texto del buscador sobre lo ya traído, sin ir a la base.
// - mostrarEnTabla: Pone las ventas en la tabla, con su forma de pago.
// - buscarVentas: Botón "Buscar".
// - filtrar: Filtra por texto (sin mayúsculas) en lo que se ve: número, cliente, total, estado,
//   forma de pago (también "Mixto") y usuario.
// - limpiarFiltros: Borra el texto, vuelve al último mes y recarga.
// - anularSeleccionada: Botón "Anular".
// DISEÑO (cómo se ve):
// - construirPantalla: Crea las piezas de la pantalla.
// - ubicarComponentes: Acomoda la pantalla:
// - configurarVentana: Título, tamaño (1050 × 650) y botones de la ventana (cerrar, agrandar,
//   minimizar); al final carga las ventas.
// - ocultarColumna: Esconde una columna (ancho 0) sin sacarla: el dato sigue ahí.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - segundo plano: buscar en la base sin que la pantalla se congele.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class HistorialVentasFrame extends JInternalFrame {

    // Usuario logueado; sus permisos habilitan o no las acciones.
    private final Usuario usuarioActual;
    // Service de usuarios, usado para consultar permisos.
    private final UsuarioService usuarioService;
    // Service de ventas: consulta, anulación, devoluciones y texto del ticket.
    private final VentaService ventaService;

    // Texto libre: se busca en número, cliente, total, estado, forma de pago y usuario.
    private JTextField txtBusquedaGeneral;
    // Fecha inicial y final del rango consultado (selectores de fecha).
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JButton btnBuscar;
    // Si el usuario tiene DEVOLVER_VENTAS (habilita "Ver Detalle / Devolver" junto con la fila elegida).
    private boolean puedeDevolver;
    // Barra de acciones de arriba de la tabla (Ver Ticket, Ver Detalle, Anular).
    private final BarraResumen barraResumen = new BarraResumen();
    private JButton btnLimpiar;
    private JButton btnAnular;
    private JButton btnDetalle;
    private JButton btnTicket;
    // Tabla visual de ventas; sus datos viven en modelVentas.
    private JTable tblVentas;
    // Datos de la tabla; la columna ID (0) está oculta pero se usa para identificar la venta elegida.
    private DefaultTableModel modelVentas;

    // Las ventas que muestra la tabla, tal como las trajo la búsqueda.
    private List<Venta> ventasMostradas = new ArrayList<>();
    // Lo traído por fecha (sin el filtro de texto), para filtrar al tipear sin reconsultar la base.
    private List<Venta> ventasDelRango = new ArrayList<>();
    private Map<Integer, List<VentaPago>> pagosDelRango = new HashMap<>();

    // Arma la pantalla (partes, lugar, botones y ventana) y carga las ventas del último mes.
    public HistorialVentasFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.usuarioService = new UsuarioService();
        this.ventaService = new VentaService();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana(); // dispara la carga inicial de datos
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Conecta los botones. Al escribir en el buscador se filtra lo ya traído (espera 200 ms después
    // de la última tecla, sin ir a la base).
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

    // "Ver Ticket": muestra el ticket de la venta elegida. El texto lo arma VentaService; esta
    // pantalla solo lo muestra. Si falla, avisa.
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

    // "Ver Detalle / Devolver": abre el detalle de la venta elegida. Al cerrarlo recarga la lista
    // (una devolución cambia el total).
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

    // Carga las ventas de las fechas elegidas.
    private void cargarDatos() {
        buscarVentas(); // carga acotada por el rango de fechas por defecto
    }

    // El texto de la columna "Pago": la forma si hay una sola ("Efectivo"), "Mixto" si hubo varias,
    // "-" si no hay pagos.
    static String formaPagoParaMostrar(List<VentaPago> pagos) {
        if (pagos == null || pagos.isEmpty()) return "-";
        Set<String> formas = new LinkedHashSet<>();
        for (VentaPago pago : pagos) if (pago.getFormaPago() != null) formas.add(pago.getFormaPago());
        if (formas.isEmpty()) return "-";
        // Texto para el usuario ("Fiado", no el código CUENTA_CORRIENTE que se guarda).
        return formas.size() > 1 ? FormaPago.etiqueta(FormaPago.MIXTO) : FormaPago.etiqueta(formas.iterator().next());
    }

    // La venta de la tabla con ese id, o null si ya no está.
    private Venta ventaConId(Integer id) {
        for (Venta venta : ventasMostradas) {
            if (venta != null && id.equals(venta.getId())) return venta;
        }
        return null;
    }

    // Aplica el texto del buscador sobre lo ya traído, sin ir a la base.
    private void filtrarEnMemoria() {
        String busqueda = txtBusquedaGeneral.getText().trim().toLowerCase();
        mostrarEnTabla(filtrar(ventasDelRango, pagosDelRango, busqueda), pagosDelRango);
    }

    // Pone las ventas en la tabla, con su forma de pago. Si falta un dato, un valor por defecto:
    // sin fecha → "Sin Fecha"; sin usuario → "Desconocido"; sin cliente → "Consumidor Final".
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
                EstadoVenta.etiqueta(venta.getEstadoVenta(), venta.getTotalVenta()), // "Vigente" / "Anulada" / "Devuelta"
                formaPagoParaMostrar(pagosPorVenta.get(venta.getId())),
                usuarioStr
            });
        }
    }

    // Botón "Buscar".
    // 1) Lee las fechas y el texto en la pantalla.
    // 2) En otro hilo (TareaEnSegundoPlano), así la ventana no se traba con un año de ventas: pide
    //    las ventas de esas fechas a la base y sus pagos (el texto busca también por forma de pago).
    // 3) Filtra por el texto y muestra.
    // Sin permiso, el service no deja y se avisa.
    private void buscarVentas() {
        // 1) Las fechas se piden a la base; el texto se filtra después.
        LocalDate desde = Theme.spinnerDate(spnDesde);
        LocalDate hasta = Theme.spinnerDate(spnHasta);
        TareaEnSegundoPlano.ejecutar(this, "el historial de ventas",
            () -> {
                // 2) Las ventas y sus pagos.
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

    // Filtra por texto (sin mayúsculas) en lo que se ve: número, cliente, total, estado, forma de
    // pago (también "Mixto") y usuario. Ejemplo: "fiado" → las ventas con algún pago fiado.
    // No busca por el id interno (no se ve, y "5" traería ventas sin relación aparente).
    static List<Venta> filtrar(List<Venta> todas, Map<Integer, List<VentaPago>> pagos, String busquedaLower) {
        if (busquedaLower.isEmpty()) return todas;
        List<Venta> filtradas = new ArrayList<>();
        for (Venta venta : todas) {
            String pago = formaPagoParaMostrar(pagos.get(venta.getId())).toLowerCase();
            if ((venta.getNumeroVenta() != null && venta.getNumeroVenta().toLowerCase().contains(busquedaLower)) ||
                (venta.getClienteNombre() != null && venta.getClienteNombre().toLowerCase().contains(busquedaLower)) ||
                (venta.getTotalVenta() != null && Formato.moneda(venta.getTotalVenta()).contains(busquedaLower)) ||
                EstadoVenta.etiqueta(venta.getEstadoVenta(), venta.getTotalVenta()).toLowerCase().contains(busquedaLower) ||
                pago.contains(busquedaLower) ||
                (venta.getUsuario() != null && venta.getUsuario().getNombreCompleto().toLowerCase().contains(busquedaLower))) {
                filtradas.add(venta);
            }
        }
        return filtradas;
    }

    // Borra el texto, vuelve al último mes y recarga.
    private void limpiarFiltros() {
        txtBusquedaGeneral.setText("");
        spnDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new Date());

        cargarDatos();
    }

    // Botón "Anular".
    // Ejemplo: motivo "se equivocó de producto" → "Se anuló: salen $1.000 de la caja y Ana debe $2.000 menos."
    // 1) Permiso VENTAS_ANULAR y una venta elegida.
    // 2) Si ya está anulada, avisa.
    // 3) Pide el motivo (si cancela, no hace nada).
    // 4) Pide confirmación.
    // 5) VentaService.anularVenta: vuelve el stock y la plata, y deja Logs.
    // 6) Recarga y muestra qué pasó con la plata.
    // El service solo deja anular ventas del turno abierto y sin devoluciones; si no, muestra el motivo.
    private void anularSeleccionada() {
        // 1) Permiso y venta elegida.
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

        // 2) ¿Ya anulada?
        if (EstadoVenta.etiqueta(EstadoVenta.ANULADA).equals(estado)) { // la tabla muestra la etiqueta
            Avisos.advertencia(this, "La venta ya está anulada.");
            return;
        }

        // 3) El motivo.
        String motivo = JOptionPane.showInputDialog(this, "Motivo de anulación:", "Anular venta", JOptionPane.QUESTION_MESSAGE);
        if (motivo == null) {
            return;
        }

        int option = JOptionPane.showConfirmDialog(this, "¿Confirmar anulación de la venta #" + ventaId + "?", "Confirmar", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        // 4) ¿Seguro?
        if (option != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            // 5) Anular (el service deja Logs). El resumen dice qué sale de la caja y qué baja de la deuda.
            String resumen = ventaService.anularVenta(ventaId, usuarioActual, motivo);
            buscarVentas();
            Avisos.exito(this, resumen);
        } catch (Exception ex) {
            UiErrores.operacion(this, "anular la venta", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Crea las piezas de la pantalla.
    // 1) Filtros: "Buscar" (por número, cliente, total, estado, forma de pago o usuario; la ayuda
    //    aparece al pasar el mouse) y las fechas, de hace un mes a hoy.
    //    Ejemplo: Desde 23/10/2026 Hasta 23/11/2026.
    // 2) Botones: Buscar, Limpiar, "Ver Ticket", "Ver Detalle / Devolver" y "Anular" (rojo, porque no
    //    se deshace). Los de fila arrancan grises: todavía no hay una venta elegida.
    // 3) La tabla: ID (escondido), Número, Fecha, Cliente, Total, Estado, Pago y Usuario. Nadie escribe
    //    en ella, se elige una fila por vez y Estado sale en color ("Anulada" en rojo).
    private void construirPantalla() {
        // 1) Filtros.
        txtBusquedaGeneral = new JTextField(20); // mismo ancho que en los demás listados
        txtBusquedaGeneral.setToolTipText("Busca por número, cliente, total, estado, forma de pago o usuario");

        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());

        // 2) Botones.
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnAnular = new JButton("Anular");
        btnAnular.setEnabled(false); // se habilita al seleccionar una venta
        // Anular no se deshace: mismo estilo que "Eliminar" en las demás pantallas.
        Theme.destructive(btnAnular);
        btnDetalle = new JButton("Ver Detalle / Devolver");
        btnTicket = new JButton("Ver Ticket");
        btnTicket.setEnabled(false);

        // 3) La tabla.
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

    // Acomoda la pantalla:
    // Ejemplo:
    //   Buscar: [____] Desde: [..] Hasta: [..] [Buscar] [Limpiar]
    //   [Ver Ticket] [Ver Detalle / Devolver] [Anular]        1019 ventas · Facturado $4.659.700,00
    //   (tabla)
    // 1) Arriba, la fila de filtros.
    // 2) Debajo, los botones de la venta elegida y el resumen. "Anular" solo aparece si el usuario
    //    tiene permiso; "Devolver" pide además DEVOLVER_VENTAS.
    // 3) El resto, la tabla (con "No hay ventas en este período" si queda vacía).
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // 1) Filtros.
        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBusquedaGeneral);
        filtros.add(new JLabel("Desde:"));
        filtros.add(spnDesde);
        filtros.add(new JLabel("Hasta:"));
        filtros.add(spnHasta);
        filtros.add(btnBuscar);
        filtros.add(btnLimpiar);

        // 2) Botones de la venta elegida y resumen. Devolver pide DEVOLVER_VENTAS (se consulta una vez).
        puedeDevolver = usuarioService.tienePermiso(usuarioActual, Permisos.DEVOLVER_VENTAS);
        // Anular: el botón solo aparece para quien puede usarlo.
        btnAnular.setVisible(usuarioService.tienePermiso(usuarioActual, Permisos.VENTAS_ANULAR));
        btnDetalle.setEnabled(false); // como los demás botones de fila: gris hasta elegir una venta
        barraResumen.agregarAccion(btnTicket);
        barraResumen.agregarAccion(btnDetalle);
        barraResumen.agregarAccion(btnAnular);

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(filtros, BorderLayout.NORTH);
        arriba.add(barraResumen, BorderLayout.CENTER);

        add(arriba, BorderLayout.NORTH);
        // 3) La tabla.
        add(Theme.tablaConEstadoVacio(tblVentas,
            "No hay ventas en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);
    }

    // Título, tamaño (1050 × 650) y botones de la ventana (cerrar, agrandar, minimizar); al final carga las ventas.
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

    // Esconde una columna (ancho 0) sin sacarla: el dato sigue ahí. Ejemplo: el ID de la venta.
    private void ocultarColumna(JTable tabla, int col) {
        TableColumn columna = tabla.getColumnModel().getColumn(col);
        columna.setMinWidth(0); columna.setMaxWidth(0); columna.setPreferredWidth(0); columna.setWidth(0);
    }

    // Lo que trae la búsqueda en segundo plano: las ventas a mostrar y sus pagos.
    private static final class ResultadoBusqueda {
        final List<Venta> ventas;
        final Map<Integer, List<VentaPago>> pagos;
        ResultadoBusqueda(List<Venta> ventas, Map<Integer, List<VentaPago>> pagos) {
            this.ventas = ventas;
            this.pagos = pagos;
        }
    }
}
