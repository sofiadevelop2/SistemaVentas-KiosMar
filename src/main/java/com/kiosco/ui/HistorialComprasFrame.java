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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El historial de compras a proveedores, con filtros, detalle y anular.
// Ejemplo: del 1/11 al 23/11 → "10/11 · Distribuidora Norte · A-0001-123 · $36.000 · debe $26.000 · Pago parcial".
// Cada compra tiene un solo Estado con su color: Pagada (verde), Pago parcial (ámbar), Sin pagos
// (rojo) y Cancelada (gris). Pago parcial y Sin pagos son las que aparecen en Cuentas a Pagar.
// Se ve con COMPRAS_HISTORIAL; anular pide además COMPRAS_ANULAR.
//
// Mapa del archivo:
// - HistorialComprasFrame: Arma la pantalla y carga las compras del último mes.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Conecta los botones, el filtro de estado y el doble clic (abre el detalle).
// - actualizarBotones: Los botones de una compra se prenden solo con una fila elegida.
// - cargarDatos: Carga las compras un instante después, así la ventana aparece primero y la
//   consulta corre después, sin trabar la apertura.
// - buscarCompras: Botón "Buscar".
// - limpiarFiltros: Vuelve los filtros a como arrancan (sin texto, último mes, "Todos") y recarga.
// - anularSeleccionada: Botón "Anular Compra": para deshacer una compra mal cargada.
// - verDetalleSeleccionado: "Ver Detalle" (o doble clic): abre el detalle de la compra elegida.
// - mostrarEnTabla: Pone las compras en la tabla.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los filtros, los botones y la tabla (con colores según el estado de
//   cada fila).
// - crearControles: Búsqueda, rango de fechas, filtro de estado y botones.
// - crearTabla: Tabla de compras: id oculto, estado como etiqueta y filas coloreadas por
//   FilaCompraRenderer.
// - colorDeEstado: El color del estado de pago de una compra: Pagada en verde, Pago parcial en
//   ámbar, Sin pagos en rojo y Cancelada en gris.
// - ubicarComponentes: Acomoda la pantalla:
//
// Quién lo usa: se abre desde el menú de MainWindow (ver Modulo) y desde ProveedorHistorialDialog.
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class HistorialComprasFrame extends JInternalFrame {

    // Usuario logueado; el service valida sus permisos en cada operación.
    private final Usuario usuarioActual;
    // Service de compras: consulta, resume saldos y anula compras.
    private final CompraService compraService;

    // Texto libre para buscar por ID, proveedor, factura o estado.
    private JTextField txtBusquedaGeneral;
    // Fecha inicial y final del rango consultado (selectores de fecha).
    private JSpinner txtDesde;
    private JSpinner txtHasta;

    private JButton btnBuscar;
    private JButton btnAnular;
    private JButton btnLimpiar;
    private JButton btnVerDetalle;
    // Filtro por estado logístico o de pago.
    private JComboBox<String> cmbEstadoFiltro;
    // Columnas del modelo que pinta el renderer (la 0 es el id oculto).
    private static final int COL_SALDO = 6;
    private static final int COL_ESTADO = 7;
    // Tabla visual de compras; sus datos viven en tableModel.
    private JTable tbl;
    // Datos de la tabla, uno por compra mostrada. La columna ID (0) está oculta pero se usa para identificar la selección.
    private DefaultTableModel tableModel;

    // Compras actualmente mostradas en la tabla (ya filtradas); "Ver Detalle" y "Anular" buscan sobre esta lista.
    private List<Compra> compras;

    // Formato de fecha dd/MM/yyyy para la columna Fecha.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Arma la pantalla y carga las compras del último mes.
    public HistorialComprasFrame(Usuario usuarioActual) {
        super("Historial de Compras", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.compras = new ArrayList<>();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        cargarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Conecta los botones, el filtro de estado y el doble clic (abre el detalle).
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

    // Los botones de una compra se prenden solo con una fila elegida.
    private void actualizarBotones() {
        boolean haySeleccion = tbl.getSelectedRow() >= 0;
        btnVerDetalle.setEnabled(haySeleccion);
        btnAnular.setEnabled(haySeleccion);
    }

    // Carga las compras un instante después, así la ventana aparece primero y la consulta corre
    // después, sin trabar la apertura.
    private void cargarDatos() {
        SwingUtilities.invokeLater(() -> buscarCompras(null));
    }

    // Botón "Buscar".
    // 1) Pide a la base las compras entre las dos fechas (los dos días completos).
    // 2) Filtra en memoria por el texto (id, proveedor, factura o estado, sin mayúsculas) y por el estado.
    // 3) Las muestra.
    // Sin permiso, el service no deja y se avisa.
    private void buscarCompras(ActionEvent e) {
        try {
            LocalDate desde = Theme.spinnerDate(txtDesde);
            LocalDate hasta = Theme.spinnerDate(txtHasta);
            // 1) Las fechas se piden a la base; texto y estado se filtran después.
            List<Compra> todas = compraService.findByFecha(desde.atStartOfDay(), hasta.atTime(23, 59, 59), usuarioActual);
            // 2) Filtrar.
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
    
    // Vuelve los filtros a como arrancan (sin texto, último mes, "Todos") y recarga.
    private void limpiarFiltros(ActionEvent e) {
        txtBusquedaGeneral.setText("");
        txtDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        txtHasta.setValue(new Date());
        cmbEstadoFiltro.setSelectedIndex(0); // Todos
        cargarDatos();
    }
    
    // Botón "Anular Compra": para deshacer una compra mal cargada. No se borra: queda CANCELADA.
    // 1) La compra elegida.
    // 2) Pregunta, diciendo qué pasa con el stock. Los botones dicen lo que hacen y el cursor
    //    arranca en "Volver" (lo que no cambia nada).
    // 3) CompraService.cancelarCompra: saca del stock lo que había entrado y deja Logs.
    // 4) Si ya se le había pagado algo, avisa cuánto tiene que devolver el proveedor. Recarga.
    // Si no se puede (ya cancelada, o ya se vendió parte), el motivo se muestra como aviso.
    private void anularSeleccionada(ActionEvent e) {
        int row = tbl.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una compra para anular.");
            return;
        }

        // 1) La compra elegida (el id está en la columna escondida).
        Integer id = (Integer) tbl.getValueAt(row, 0);
        Compra compra = compras.stream()
                .filter(cadaCompra -> cadaCompra.getId().equals(id))
                .findFirst().orElse(null);
        if (compra == null) return;

        String proveedor = compra.getProveedor() != null
            ? compra.getProveedor().getNombre() : "sin proveedor";
        // Solo una RECIBIDA metió mercadería: solo en ese caso anular saca stock.
        boolean devuelveStock = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());

        // 2) Preguntar. Los botones dicen lo que hacen y el cursor arranca en "Volver".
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

    // "Ver Detalle" (o doble clic): abre el detalle de la compra elegida. Sin fila elegida, avisa.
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

    // Pone las compras en la tabla.
    private void mostrarEnTabla(List<Compra> list) {
        tableModel.setRowCount(0);

        for (Compra compra : list) {
            tableModel.addRow(new Object[]{
                compra.getId(),
                compra.getFechaCompra() != null ? compra.getFechaCompra().format(DF) : "",
                compra.getNombreProveedor(),
                compra.getNumeroFactura(),
                // El nombre para la pantalla ("Transferencia / QR"), no el código guardado.
                compra.getFormaPago() != null ? FormaPago.etiqueta(compra.getFormaPago()) : "",
                compra.getTotalCompra(),
                compra.getSaldoPendienteOCero(),
                compra.getEstadoPago()
            });
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Crea los filtros, los botones y la tabla (con colores según el estado de cada fila).
    // La tabla no es editable: el historial solo se consulta.
    private void construirPantalla() {
        crearControles();
        crearTabla();
    }

    // Búsqueda, rango de fechas, filtro de estado y botones.
    private void crearControles() {
        txtBusquedaGeneral = new JTextField(20); // mismo ancho que en los demás listados
        txtBusquedaGeneral.setToolTipText("Buscar por ID, Proveedor, Factura, etc.");

        txtDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        txtHasta = Theme.dateSpinner(LocalDate.now());

        btnBuscar = new JButton("Buscar");
        btnAnular = new JButton("Anular Compra");
        Theme.destructive(btnAnular); // no se deshace: mismo estilo que Eliminar
        btnAnular.setToolTipText("Revierte el stock que ingresó con esta compra");
        // Anular una compra es solo del Administrador: sin el permiso, el botón no aparece.
        btnAnular.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.COMPRAS_ANULAR));
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalle = new JButton("Ver Detalle");
        // Un solo estado por compra (Compra.getEstadoPago): si se le debe algo al proveedor o si
        // se anuló. "Recibida" no se muestra: toda compra se registra recibida, no distingue nada.
        cmbEstadoFiltro = new JComboBox<>(new String[]{
            "Todos", Compra.PAGO_PAGADA, Compra.PAGO_PARCIAL, Compra.PAGO_SIN_PAGOS, Compra.PAGO_CANCELADA});
    }

    // Tabla de compras: id oculto, estado como etiqueta y filas coloreadas por FilaCompraRenderer.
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

    // El color del estado de pago de una compra: Pagada en verde, Pago parcial en ámbar, Sin pagos en
    // rojo y Cancelada en gris. Está en un solo lugar: lo usan esta tabla y el historial de un proveedor.
    static Color colorDeEstado(String estado) {
        switch (estado) {
            case Compra.PAGO_PAGADA:    return Theme.TEXT_OK;
            case Compra.PAGO_PARCIAL:   return Theme.BADGE_WARNING_TEXT;
            case Compra.PAGO_SIN_PAGOS: return Theme.TEXT_DANGER;
            default:                    return Theme.TEXT_INACTIVE; // Cancelada
        }
    }

    // Acomoda la pantalla:
    // Ejemplo:
    //   Buscar: [____] Desde: [..] Hasta: [..] [Buscar] [Limpiar]
    //   Estado: [Todos ▼]   [Ver Detalle] [Anular]
    //   (tabla)
    // 1) Primer renglón: búsqueda y fechas.
    // 2) Segundo renglón: el filtro Estado y los botones de la compra elegida.
    // 3) El resto, la tabla (con "No hay compras en este período" si queda vacía).
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // 1) Búsqueda y fechas.
        JPanel pFiltros = FilaDeControles.panel();
        pFiltros.add(new JLabel("Buscar:"));
        pFiltros.add(txtBusquedaGeneral);
        pFiltros.add(new JLabel("Desde:"));
        pFiltros.add(txtDesde);
        pFiltros.add(new JLabel("Hasta:"));
        pFiltros.add(txtHasta);
        pFiltros.add(btnBuscar);
        pFiltros.add(btnLimpiar);

        // 2) Estado y botones.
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
        // 3) La tabla.
        add(Theme.tablaConEstadoVacio(tbl,
            "No hay compras en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);
    }

    // Cómo se ve cada celda de la tabla (las filas, todas en blanco).
    // 1) La plata con formato y a la derecha ("$236.257,00", no "236257.00").
    // 2) Colores de la letra: una compra cancelada, toda gris (ya no cuenta); el Estado, con su color;
    //    el saldo pendiente, en rojo si se debe algo.
    // Ejemplo: una compra con Saldo $30.000 → "$30.000,00" en rojo y "Pago parcial" en ámbar.
    // La fila elegida no se pinta, para que se vea la selección.
    private class FilaCompraRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
            Component componente = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
            // 1) Plata con formato.
            if (value instanceof BigDecimal) {
                setText(Formato.moneda((BigDecimal) value));
                setHorizontalAlignment(SwingConstants.RIGHT);
            } else {
                setHorizontalAlignment(SwingConstants.LEFT);
            }
            // 2) Colores (se lee la fila real, por si la tabla se reordenó).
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