package com.kiosco.ui;

import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Compra;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;

/**
 * Pantalla de historial de compras a proveedores (las compras de mercadería que hace
 * el kiosco). Es una ventana interna del escritorio de la aplicación.
 * - Lista las compras de un rango de fechas (por defecto, el último mes).
 * - Permite filtrar por texto (ID, proveedor, factura o estado) y por estado
 *   (Pagada / Pago parcial / Sin pagos / Cancelada).
 * - "Ver Detalle" (o doble clic en una fila) abre DetalleCompraDialog.
 * - "Anular Compra" cancela la compra y descuenta del stock lo que había ingresado.
 * Colabora con CompraService, que valida los permisos: el menú muestra esta
 * pantalla con COMPRAS_HISTORIAL, y anular exige además COMPRAS_ANULAR.
 * Cada compra tiene un solo Estado, con su color: Pagada (verde), Pago parcial (ámbar), Sin pagos
 * (rojo) y Cancelada (gris). Pago parcial y Sin pagos son las que aparecen en Cuentas a Pagar.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - HistorialComprasFrame: Construye la pantalla y carga las compras del período por defecto
 *   (último mes).
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta botones, el combo de estado y el doble clic en una fila (abre el
 *   detalle).
 * - actualizarBotones: Los botones que actúan sobre una fila solo se habilitan con una fila
 *   elegida.
 * - cargarDatos: Pide la carga de datos para más tarde, en el hilo de eventos de Swing (EDT, el
 *   hilo que dibuja la interfaz).
 * - buscarCompras: Consulta las compras del rango de fechas (en SQL) y luego filtra en memoria por
 *   texto (ID, proveedor, factura o estado) y por el estado elegido en el combo.
 * - limpiarFiltros: Restablece los filtros (texto vacío, último mes, estado "Todos") y recarga.
 * - anularSeleccionada: Anula la compra seleccionada y devuelve el stock que había ingresado.
 * - verDetalleSeleccionado: Abre el diálogo de detalle de la compra seleccionada (botón Ver
 *   Detalle o doble clic).
 * - mostrarEnTabla: Vuelca las compras en la tabla.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los filtros, los botones y la tabla (con colores según el estado de
 *   cada fila).
 * - crearControles: Búsqueda, rango de fechas, filtro de estado y botones.
 * - crearTabla: Tabla de compras: id oculto, estado como etiqueta y filas coloreadas por
 *   FilaCompraRenderer.
 * - colorDeEstado: Color del estado de pago de una compra (único lugar): lo usan esta tabla y el
 *   historial de un proveedor.
 * - ubicarComponentes: Arma la pantalla: arriba los filtros y, debajo, la barra con las acciones
 *   sobre la compra elegida; el resto es la tabla.
 */
public class HistorialComprasFrame extends JInternalFrame {

    /** Usuario logueado; el service valida sus permisos en cada operación. */
    private final Usuario usuarioActual;
    /** Service de compras: consulta, resume saldos y anula compras. */
    private final CompraService compraService;

    /** Texto libre para buscar por ID, proveedor, factura o estado. */
    private JTextField txtBusquedaGeneral;
    /** Fecha inicial y final del rango consultado (selectores de fecha). */
    private JSpinner txtDesde;
    private JSpinner txtHasta;

    private JButton btnBuscar;
    private JButton btnAnular;
    private JButton btnLimpiar;
    private JButton btnVerDetalle;
    /** Filtro por estado logístico o de pago. */
    private JComboBox<String> cmbEstadoFiltro;
    // Columnas del modelo que pinta el renderer (la 0 es el id oculto).
    private static final int COL_SALDO = 6;
    private static final int COL_ESTADO = 7;
    /** Tabla visual de compras; sus datos viven en tableModel. */
    private JTable tbl;
    /** Datos de la tabla, uno por compra mostrada. La columna ID (0) está oculta pero se usa para identificar la selección. */
    private DefaultTableModel tableModel;

    /** Compras actualmente mostradas en la tabla (ya filtradas); "Ver Detalle" y "Anular" buscan sobre esta lista. */
    private List<Compra> compras;

    /** Formato de fecha dd/MM/yyyy para la columna Fecha. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Construye la pantalla y carga las compras del período por defecto (último mes).
     *
     * @param usuarioActual usuario logueado; el service lo usa para validar permisos
     */
    public HistorialComprasFrame(Usuario usuarioActual) {
        super("Historial de Compras", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.compras = new ArrayList<>();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        // Carga inicial de datos.
        cargarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Conecta botones, el combo de estado y el doble clic en una fila (abre el detalle). */
    private void conectarEventos() {
        btnBuscar.addActionListener(this::buscarCompras);
        btnLimpiar.addActionListener(this::limpiarFiltros);
        btnVerDetalle.addActionListener(this::verDetalleSeleccionado);
        btnAnular.addActionListener(this::anularSeleccionada);
        cmbEstadoFiltro.addActionListener(this::buscarCompras);
        
        // Doble clic en la tabla abre el detalle.
        tbl.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) verDetalleSeleccionado(null);
            }
        });

        // Ver Detalle y Anular Compra actúan sobre la compra elegida: grises hasta que haya una.
        tbl.getSelectionModel().addListSelectionListener(e -> actualizarBotones());
        actualizarBotones();
    }

    /** Los botones que actúan sobre una fila solo se habilitan con una fila elegida. */
    private void actualizarBotones() {
        boolean haySeleccion = tbl.getSelectedRow() >= 0;
        btnVerDetalle.setEnabled(haySeleccion);
        btnAnular.setEnabled(haySeleccion);
    }

/**
 * Pide la carga de datos para más tarde, en el hilo de eventos de Swing (EDT,
 * el hilo que dibuja la interfaz). Así la ventana se muestra primero y la consulta
 * corre después, sin trabar la apertura.
 */
private void cargarDatos() {
    // Consulta acotada por el rango de fechas de los selectores (en SQL, no trae todo).
    SwingUtilities.invokeLater(() -> buscarCompras(null));
}

    /**
     * Consulta las compras del rango de fechas (en SQL) y luego filtra en memoria
     * por texto (ID, proveedor, factura o estado) y por el estado elegido en el combo.
     * - El rango va desde las 00:00 de la fecha inicial hasta las 23:59:59 de la final,
     *   para incluir todo el último día.
     * - El texto no distingue mayúsculas de minúsculas.
     * - El estado elegido coincide si es el estado logístico o el de pago de la compra.
     * - Sin permiso de historial, el service rechaza la consulta y se avisa al usuario.
     * El resultado queda en compras y se vuelca a la tabla con mostrarEnTabla.
     */
    private void buscarCompras(ActionEvent e) {
        try {
            LocalDate desde = Theme.spinnerDate(txtDesde);
            LocalDate hasta = Theme.spinnerDate(txtHasta);
            // El rango de fechas se acota en SQL (no se trae todo a memoria); texto y estado se filtran después.
            List<Compra> todas = compraService.findByFecha(desde.atStartOfDay(), hasta.atTime(23, 59, 59), usuarioActual);
            // Resultado del filtrado en memoria.
            List<Compra> filtradas = new ArrayList<>();

            String texto = txtBusquedaGeneral.getText().trim().toLowerCase();

            for (Compra compra : todas) {
                // Filtro por texto.
                boolean coincideTexto = texto.isEmpty() ||
                    String.valueOf(compra.getId()).contains(texto) ||
                    (compra.getProveedor() != null && compra.getProveedor().getNombre().toLowerCase().contains(texto)) ||
                    (compra.getNumeroFactura() != null && compra.getNumeroFactura().toLowerCase().contains(texto)) ||
                    compra.getEstadoPago().toLowerCase().contains(texto);

                // Filtro por estado (combo).
                String estadoSel = (String) cmbEstadoFiltro.getSelectedItem();
                boolean coincideEstado = estadoSel == null || "Todos".equals(estadoSel)
                    || estadoSel.equalsIgnoreCase(compra.getEstadoPago());

                if (coincideTexto && coincideEstado) {
                    filtradas.add(compra);
                }
            }
            compras = filtradas; // "Ver Detalle" y "Anular" buscan sobre lo mostrado
            mostrarEnTabla(filtradas);

        } catch (SQLException ex) {
            UiErrores.carga(this, "el historial de compras", ex);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        }
    }
    
    /** Restablece los filtros (texto vacío, último mes, estado "Todos") y recarga. */
    private void limpiarFiltros(ActionEvent e) {
        txtBusquedaGeneral.setText("");
        txtDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        txtHasta.setValue(new Date());
        cmbEstadoFiltro.setSelectedIndex(0); // Todos
        cargarDatos();
    }
    
    /**
     * Anula la compra seleccionada y devuelve el stock que había ingresado.
     *
     * Permite deshacer una compra mal cargada. El service revierte el stock, exige
     * el permiso COMPRAS_ANULAR y deja constancia en la auditoría. La compra no se
     * borra: queda con estado CANCELADA para conservar el rastro.
     *
     * Pasos: 1) tomar la compra elegida en la tabla, 2) pedir confirmación explicando
     * el efecto sobre el stock, 3) llamar a CompraService.cancelarCompra,
     * 4) recargar la lista. El service rechaza anular una compra ya cancelada o ya pagada;
     * esos casos se muestran como advertencia, no como falla del sistema.
     */
    private void anularSeleccionada(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una compra para anular.");
            return;
        }

        // El id sale de la columna oculta; con él se busca la compra completa en la lista cargada.
        Integer id = (Integer) tbl.getValueAt(row, 0);
        Compra compra = compras.stream()
                .filter(cadaCompra -> cadaCompra.getId().equals(id))
                .findFirst().orElse(null);
        if (compra == null) return;

        String proveedor = compra.getProveedor() != null
            ? compra.getProveedor().getNombre() : "sin proveedor";
        // Solo una compra RECIBIDA ingresó mercadería; solo en ese caso anular descuenta stock.
        boolean devuelveStock = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());

        // Los botones nombran su acción (no Sí/No) y el foco inicial queda en
        // "Volver", la opción que no modifica nada.
        String mensaje =
            "<html><body style='width:340px'>"
          + "Vas a anular la compra <b>#" + compra.getId() + "</b> a <b>" + proveedor + "</b>"
          + (compra.getNumeroFactura() != null && !compra.getNumeroFactura().isBlank()
                ? ", factura " + compra.getNumeroFactura() : "")
          + ".<br><br>"
          + (devuelveStock
                ? "<b><font color='#B91C1C'>Se va a descontar del stock la mercadería que "
                  + "ingresó con esta compra.</font></b><br><br>"
                : "Esta compra no ingresó stock, así que el inventario no cambia.<br><br>")
          + "La compra queda registrada como CANCELADA: no se borra, para no perder "
          + "el rastro."
          + "</body></html>";

        Object[] opciones = { "Volver", "Anular compra" };
        int respuesta = JOptionPane.showOptionDialog(this, mensaje, "Anular compra",
            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
            null, opciones, opciones[0]);
        if (respuesta != 1) return;   // cerrar con X o Escape (-1) también cae acá

        try {
            BigDecimal pagado = compraService.cancelarCompra(id, usuarioActual);
            String aviso = pagado.signum() > 0
                ? "\n\nYa se le habían pagado " + Formato.moneda(pagado)
                  + " al proveedor. El sistema NO los devuelve a la caja: cuando el proveedor "
                  + "los reintegre (efectivo, transferencia o saldo a favor), registralo como "
                  + "Ingreso en Control de Caja."
                : "";
            Avisos.info(this, (devuelveStock
                    ? "Compra anulada. El stock fue devuelto."
                    : "Compra anulada.") + aviso);
            buscarCompras(null);
        } catch (Exception ex) {
            UiErrores.operacion(this, "anular la compra", ex);
        }
    }

    /**
     * Abre el diálogo de detalle de la compra seleccionada (botón Ver Detalle o doble
     * clic). Si no hay fila elegida, avisa. Recibe null cuando lo invoca el doble clic.
     */
    private void verDetalleSeleccionado(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una compra para ver el detalle.");
            return;
        }
        
        Integer id = (Integer) tbl.getValueAt(row, 0);
        // Se busca la compra completa en la lista cargada.
        Compra compraSeleccionada = compras.stream()
                .filter(compra -> compra.getId().equals(id))
                .findFirst()
                .orElse(null);
        
        if (compraSeleccionada != null) {
            // Se abre el diálogo de detalle.
            Window parent = SwingUtilities.getWindowAncestor(this);
            DetalleCompraDialog dialog = new DetalleCompraDialog(parent, compraSeleccionada);
            dialog.setVisible(true);
        }
    }

    /**
     * Vuelca las compras en la tabla.
     */
    private void mostrarEnTabla(List<Compra> list) {
        tableModel.setRowCount(0);

        for (Compra compra : list) {
            tableModel.addRow(new Object[]{
                compra.getId(),
                compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "",
                compra.getNombreProveedor(),
                compra.getNumeroFactura(),
                // Texto para el usuario ("Transferencia / QR"), no el código guardado.
                compra.getFormaPago() != null ? FormaPago.etiqueta(compra.getFormaPago()) : "",
                compra.getTotalCompra(),
                compra.getSaldoPendienteOCero(),
                compra.getEstadoPago()
            });
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Crea los filtros, los botones y la tabla (con colores según el estado de cada fila).
     * La tabla no es editable: el historial solo se consulta.
     */
    private void construirPantalla() {
        crearControles();
        crearTabla();
    }

    /** Búsqueda, rango de fechas, filtro de estado y botones. */
    private void crearControles() {
        txtBusquedaGeneral = new JTextField(20); // mismo ancho que en los demás listados
        txtBusquedaGeneral.setToolTipText("Buscar por ID, Proveedor, Factura, etc.");

        txtDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        txtHasta = Theme.dateSpinner(LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnAnular = new JButton("Anular Compra");
        Theme.destructive(btnAnular); // no se deshace: mismo estilo que Eliminar
        btnAnular.setToolTipText("Revierte el stock que ingresó con esta compra");
        // Anular una compra es solo del Administrador: sin el permiso, el botón no aparece (R2-06).
        btnAnular.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.COMPRAS_ANULAR));
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalle = new JButton("Ver Detalle");
        // Un solo estado por compra (Compra.getEstadoPago): si se le debe algo al proveedor o si
        // se anuló. "Recibida" no se muestra: toda compra se registra recibida, no distingue nada.
        cmbEstadoFiltro = new JComboBox<>(new String[]{
            "Todos", Compra.PAGO_PAGADA, Compra.PAGO_PARCIAL, Compra.PAGO_SIN_PAGOS, Compra.PAGO_CANCELADA});
    }

    /** Tabla de compras: id oculto, estado como etiqueta y filas coloreadas por FilaCompraRenderer. */
    private void crearTabla() {
        // Configuración de la tabla.
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tableModel.addColumn("ID");
        tableModel.addColumn("Fecha");
        tableModel.addColumn("Proveedor");
        tableModel.addColumn("Factura");
        tableModel.addColumn("Forma Pago");
        tableModel.addColumn("Total");
        tableModel.addColumn("Saldo Pend.");
        tableModel.addColumn("Estado");   // Pagada / Pago parcial / Sin pagos / Cancelada

        tbl = new JTable(tableModel);
        tbl.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // Oculta la columna ID (sigue accesible en el modelo).
        TableColumn colIdCompra = tbl.getColumnModel().getColumn(0);
        colIdCompra.setMinWidth(0); colIdCompra.setMaxWidth(0); colIdCompra.setPreferredWidth(0); colIdCompra.setWidth(0);
        tbl.setDefaultRenderer(Object.class, new FilaCompraRenderer());
    }

    /**
     * Color del estado de pago de una compra (único lugar): lo usan esta tabla y el historial
     * de un proveedor.
     */
    static Color colorDeEstado(String estado) {
        switch (estado) {
            case Compra.PAGO_PAGADA:    return Theme.TEXT_OK;
            case Compra.PAGO_PARCIAL:   return Theme.BADGE_WARNING_TEXT;
            case Compra.PAGO_SIN_PAGOS: return Theme.TEXT_DANGER;
            default:                    return Theme.TEXT_INACTIVE; // Cancelada
        }
    }

    /**
     * Arma la pantalla: arriba los filtros y, debajo, la barra con las acciones sobre la compra
     * elegida; el resto es la tabla.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // Fechas, estado y Buscar/Limpiar aplican todo junto.
        JPanel pFiltros = FilaDeControles.panel();
        pFiltros.add(new JLabel("Buscar:"));
        pFiltros.add(txtBusquedaGeneral);
        pFiltros.add(new JLabel("Desde:"));
        pFiltros.add(txtDesde);
        pFiltros.add(new JLabel("Hasta:"));
        pFiltros.add(txtHasta);
        pFiltros.add(btnBuscar);
        pFiltros.add(btnLimpiar);

        // Segundo renglón: el filtro Estado (que filtra esta tabla) seguido de Ver Detalle y Anular.
        JPanel pAcciones = FilaDeControles.panel();
        pAcciones.add(new JLabel("Estado:"));
        pAcciones.add(cmbEstadoFiltro);
        pAcciones.add(Box.createHorizontalStrut(10));
        pAcciones.add(btnVerDetalle);
        pAcciones.add(btnAnular);

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(pFiltros, BorderLayout.NORTH);
        arriba.add(pAcciones, BorderLayout.CENTER);

        add(arriba, BorderLayout.NORTH);
        add(Theme.tablaConEstadoVacio(tbl,
            "No hay compras en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);
    }

    /**
     * Renderer de filas (el "pintor" de cada celda). Todas las filas en blanco: lo que distingue
     * a cada compra es su Estado, con su color (verde, ámbar, rojo o gris). El saldo
     * pendiente mayor a cero va en rojo. Una cancelada va toda en gris: ya no cuenta.
     * No pinta las filas seleccionadas, para no tapar el color de selección.
     * convertRowIndexToModel traduce la fila de la vista a la del modelo (por si se reordena).
     */
    private class FilaCompraRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
            Component componente = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
            // Importes como moneda y a la derecha ("$236.257,00", no "236257.00").
            if (value instanceof BigDecimal) {
                setText(Formato.moneda((BigDecimal) value));
                setHorizontalAlignment(SwingConstants.RIGHT);
            } else {
                setHorizontalAlignment(SwingConstants.LEFT);
            }
            int filaModelo = table.convertRowIndexToModel(row);
            String estado = String.valueOf(tableModel.getValueAt(filaModelo, COL_ESTADO));
            int colModelo = table.convertColumnIndexToModel(col);
            if (!isSel) {
                componente.setBackground(Theme.ROW_BACKGROUND);
                if (Compra.PAGO_CANCELADA.equals(estado)) {
                    componente.setForeground(Theme.TEXT_INACTIVE);
                } else if (colModelo == COL_ESTADO) {
                    componente.setForeground(colorDeEstado(estado));
                } else if (colModelo == COL_SALDO && value instanceof BigDecimal
                        && ((BigDecimal) value).signum() > 0) {
                    componente.setForeground(Theme.TEXT_DANGER);
                } else {
                    componente.setForeground(Theme.TEXT_PRIMARY);
                }
            }
            return componente;
        }
    }
}