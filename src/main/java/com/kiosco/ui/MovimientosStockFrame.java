package com.kiosco.ui;

import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.model.Compra;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.ProductoService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el historial de stock: cada entrada y salida de cada producto.
//
// Solo para mirar.
// Ejemplo: "23/11 10:15 · Helado palito frutilla · Entrada · 24 · 6 → 30 · Compra #7 · admin".
// Sirve para entender por qué un producto tiene el stock que tiene.
// Filtros: fechas (por defecto, el último mes; se piden a la base), producto y tipo (sobre lo ya
// traído). Si el movimiento vino de una compra, "Ver Comprobante" (o doble clic) abre esa compra.
// Se ve con el permiso PRODUCTOS_STOCK.
//
// Mapa del archivo:
// - MovimientosStockFrame: Arma la pantalla y carga los movimientos del último mes.
// LÓGICA (lo que hace la pantalla):
// - cargarDatos: Trae de la base los movimientos entre las dos fechas (los dos días completos) y
//   llena la tabla.
// - actualizarBotonComprobante: "Ver Comprobante" se prende solo si la fila vino de una compra.
// - movimientoConReferencia: El movimiento de la fila elegida, o null si no hay ninguna.
// - movimientoSeleccionado: El movimiento elegido, solo si tiene una compra para abrir (COMPRA o
//   COMPRA_CANCELADA); si no, null.
// - abrirComprobante: Abre la compra de donde salió el movimiento (DetalleCompraDialog, la misma
//   ventana de Historial de Compras).
// - sinAcentos: El texto en minúscula y sin tildes, para que "cafe" encuentre "Café".
// - filtrar: Vuelve a llenar la tabla con lo ya traído, filtrando por producto (sin mayúsculas ni
//   tildes) y tipo.
// - origen: De dónde vino: "COMPRA #40" (el tipo y el número), o "-" si no tiene.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la pantalla de Movimientos de Stock.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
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
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class MovimientosStockFrame extends JInternalFrame {

    // Índices de las columnas de texto que muestran el contenido completo como tooltip.
    private static final int COL_PRODUCTO = 1;
    private static final int COL_MOTIVO   = 6;
    private static final int COL_USUARIO  = 7;
    private static final int COL_ORIGEN   = 8;

    // Service del que se leen los movimientos de stock del rango de fechas.
    private final ProductoService productoService;
    // Usuario logueado: el service lo usa para comprobar el permiso de ver movimientos.
    private final Usuario usuarioActual;
    // Service que busca la compra de origen cuando se abre un comprobante.
    private final CompraService compraService;

    // Texto a buscar dentro del nombre del producto (no distingue mayúsculas).
    private JTextField txtProducto;
    // Filtro por tipo: Todos, ENTRADA o SALIDA.
    private JComboBox<String> cmbTipo;
    // Rango de fechas de la consulta (ambos días inclusive).
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    // Abre la compra que originó el movimiento; solo se habilita en filas con comprobante.
    private JButton btnVerComprobante;

    private JTable tabla;
    private DefaultTableModel model;
    // Movimientos del rango consultado, antes de aplicar el filtro de producto y tipo.
    private List<MovimientoStock> movimientos;

    // Los movimientos que se están mostrando, en el mismo orden que las filas.
    //
    // La tabla guarda texto para leer; esta lista guarda el objeto, de donde sale la referencia al
    // comprobante. Así no hace falta parsear "COMPRA #40" desde la celda para saber a qué compra ir.
    private final List<MovimientoStock> filasVisibles = new ArrayList<>();

    // Formato de la columna Fecha.
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Arma la pantalla y carga los movimientos del último mes.
    public MovimientosStockFrame(Usuario usuarioActual) {
        super("Movimientos de Stock", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.productoService = new ProductoService();
        this.compraService = new CompraService();
        construirPantalla();
        setSize(1050, 680);
        cargarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Trae de la base los movimientos entre las dos fechas (los dos días completos) y llena la tabla.
    // Si falla, avisa.
    private void cargarDatos() {
        try {
            // Las fechas se piden a la base (no se trae todo); producto y tipo se filtran después.
            LocalDate desde = Theme.spinnerDate(spnDesde);
            LocalDate hasta = Theme.spinnerDate(spnHasta);
            movimientos = productoService.getMovimientosStock(usuarioActual, desde.atStartOfDay(), hasta.atTime(23, 59, 59));
            filtrar();
        } catch (Exception ex) {
            UiErrores.carga(this, "los movimientos de stock", ex);
        }
    }

    // "Ver Comprobante" se prende solo si la fila vino de una compra.
    private void actualizarBotonComprobante() {
        btnVerComprobante.setEnabled(movimientoSeleccionado() != null);
    }

    // El movimiento de la fila elegida, o null si no hay ninguna.
    private MovimientoStock movimientoConReferencia() {
        int row = tabla.getSelectedRow();
        if (row < 0) return null;
        int idx = tabla.convertRowIndexToModel(row);
        if (idx < 0 || idx >= filasVisibles.size()) return null;
        return filasVisibles.get(idx);
    }

    // El movimiento elegido, solo si tiene una compra para abrir (COMPRA o COMPRA_CANCELADA); si no, null.
    // Los ajustes a mano no tienen comprobante.
    private MovimientoStock movimientoSeleccionado() {
        MovimientoStock movimiento = movimientoConReferencia();
        if (movimiento == null) return null;
        boolean esCompra = ReferenciaTipo.COMPRA.equals(movimiento.getReferenciaTipo())
                        || ReferenciaTipo.COMPRA_CANCELADA.equals(movimiento.getReferenciaTipo());
        return (esCompra && movimiento.getReferenciaId() != null) ? movimiento : null;
    }

    // Abre la compra de donde salió el movimiento (DetalleCompraDialog, la misma ventana de
    // Historial de Compras). Si la compra ya no existe, avisa.
    private void abrirComprobante() {
        MovimientoStock movimiento = movimientoSeleccionado();
        if (movimiento == null) return;
        try {
            Compra compra = compraService.findById(movimiento.getReferenciaId());
            if (compra == null) {
                Avisos.advertencia(this, "La compra #" + movimiento.getReferenciaId() + " ya no existe.");
                return;
            }
            new DetalleCompraDialog(SwingUtilities.getWindowAncestor(this), compra).setVisible(true);
        } catch (Exception ex) {
            UiErrores.carga(this, "el comprobante de la compra", ex);
        }
    }

    // El texto en minúscula y sin tildes, para que "cafe" encuentre "Café".
    private static String sinAcentos(String texto) {
        return java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").toLowerCase();
    }

    // Vuelve a llenar la tabla con lo ya traído, filtrando por producto (sin mayúsculas ni tildes) y
    // tipo. No va a la base. Cada fila se guarda también en filasVisibles, para saber qué movimiento es.
    private void filtrar() {
        model.setRowCount(0);
        filasVisibles.clear();
        if (movimientos == null) return;

        String texto = sinAcentos(txtProducto.getText().trim());
        String tipoSel = (String) cmbTipo.getSelectedItem();

        for (MovimientoStock movimiento : movimientos) {
            String prodNom = (movimiento.getProducto() != null && movimiento.getProducto().getNombre() != null)
                ? movimiento.getProducto().getNombre() : "";
            if (!texto.isEmpty() && !sinAcentos(prodNom).contains(texto)) continue;

            if (tipoSel != null && !"Todos".equals(tipoSel) && !tipoSel.equals(movimiento.getTipoMovimiento())) continue;

            String usuario = (movimiento.getUsuario() != null && movimiento.getUsuario().getNombreCompleto() != null)
                ? movimiento.getUsuario().getNombreCompleto() : "-";

            model.addRow(new Object[]{
                movimiento.getFechaMovimiento() != null ? movimiento.getFechaMovimiento().format(DTF) : "",
                prodNom,
                movimiento.getTipoMovimiento(),
                movimiento.getCantidad(),
                movimiento.getStockAnterior(),
                movimiento.getStockNuevo(),
                movimiento.getMotivo() != null ? movimiento.getMotivo() : "",
                usuario,
                origen(movimiento)
            });
            filasVisibles.add(movimiento);
        }
        actualizarBotonComprobante();
    }

    // De dónde vino: "COMPRA #40" (el tipo y el número), o "-" si no tiene.
    private String origen(MovimientoStock movimiento) {
        String tipo = movimiento.getReferenciaTipo();
        if (tipo == null || tipo.isBlank()) return "-";
        return movimiento.getReferenciaId() != null ? tipo + " #" + movimiento.getReferenciaId() : tipo;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la pantalla de Movimientos de Stock.
    // Ejemplo de fila: 23/11/2026 18:40 · Coca 500 · Salida · 2 · 10 → 8 · "Venta V-00000124" · lucia
    // 1) Arriba, los filtros en una fila (producto, fechas, Buscar, Limpiar).
    // 2) La tabla: Tipo en color (Entrada verde, Salida rojo) y el texto entero al pasar el mouse.
    //    "Origen" se esconde porque repite el Motivo.
    // 3) Segundo renglón: el filtro Tipo y "Ver Comprobante" (solo se prende si el movimiento vino de
    //    una compra).
    // 4) Qué hace cada cosa: el producto filtra al escribir (sobre lo ya traído, sin ir a la base);
    //    Tipo y Buscar vuelven a buscar.
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // 1) Filtros.
        JPanel pFiltros = FilaDeControles.panel();

        txtProducto = new JTextField(20);
        cmbTipo = new JComboBox<>(new String[]{"Todos", TipoMovimientoStock.ENTRADA, TipoMovimientoStock.SALIDA});
        cmbTipo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                // "ENTRADA" -> "Entrada": el código queda en el combo, se muestra con mayúscula inicial.
                return super.getListCellRendererComponent(lista, Theme.textoDeEstado(String.valueOf(valor)), i, seleccionado, conFoco);
            }
        });
        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");

        pFiltros.add(new JLabel("Producto:"));
        pFiltros.add(txtProducto);
        pFiltros.add(new JLabel("Desde:"));
        pFiltros.add(spnDesde);
        pFiltros.add(new JLabel("Hasta:"));
        pFiltros.add(spnHasta);
        pFiltros.add(btnBuscar);
        pFiltros.add(btnLimpiar);

        // 2) Tabla.
        model = new DefaultTableModel(
            new String[]{"Fecha", "Producto", "Tipo", "Cantidad", "Stock Ant.", "Stock Nuevo", "Motivo", "Usuario", "Origen"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tabla = new JTable(model);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.getColumnModel().getColumn(2).setCellRenderer(new TipoRenderer()); // Tipo (verde/rojo)

        // Texto entero al pasar el mouse: un motivo largo ("AJUSTE MANUAL / EDICIÓN DE PRODUCTO") se corta.
        DefaultTableCellRenderer conTooltip = new TextoConTooltipRenderer();
        for (int columna : new int[]{COL_PRODUCTO, COL_MOTIVO, COL_USUARIO}) {
            tabla.getColumnModel().getColumn(columna).setCellRenderer(conTooltip);
        }
        // "Origen" repite el Motivo: se esconde y ese ancho va para Producto y Motivo.
        tabla.removeColumn(tabla.getColumnModel().getColumn(COL_ORIGEN));
        tabla.getColumnModel().getColumn(COL_PRODUCTO).setPreferredWidth(240);
        tabla.getColumnModel().getColumn(COL_MOTIVO).setPreferredWidth(240);

        add(Theme.tablaConEstadoVacio(tabla,
            "No hay movimientos de stock en este período",
            "Probá ajustar las fechas o el filtro de arriba"), BorderLayout.CENTER);

        btnVerComprobante = new JButton("Ver Comprobante");
        btnVerComprobante.setToolTipText("Abre la compra que originó este movimiento");
        btnVerComprobante.setEnabled(false);

        // 3) Tipo y Ver Comprobante.
        JPanel pAcciones = FilaDeControles.panel();
        pAcciones.add(new JLabel("Tipo:"));
        pAcciones.add(cmbTipo);
        pAcciones.add(Box.createHorizontalStrut(10));
        pAcciones.add(btnVerComprobante);

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(pFiltros, BorderLayout.NORTH);
        arriba.add(pAcciones, BorderLayout.CENTER);
        add(arriba, BorderLayout.NORTH);

        // 4) Qué hace cada cosa. "Ver Comprobante" solo con una fila que vino de una compra.
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotonComprobante());
        btnVerComprobante.addActionListener(e -> abrirComprobante());
        tabla.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent evt) {
                if (evt.getClickCount() == 2) abrirComprobante();
            }
        });

        cmbTipo.addActionListener(e -> cargarDatos()); // al cambiar Tipo, se vuelve a buscar
        // Producto: filtra al escribir, sobre lo ya traído (no va a la base).
        txtProducto.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { filtrar(); }
        });
        btnBuscar.addActionListener(e -> cargarDatos()); // re-consulta acotada por el rango de fechas
        btnLimpiar.addActionListener(e -> {
            txtProducto.setText("");
            cmbTipo.setSelectedIndex(0);
            spnDesde.setValue(Date.from(LocalDate.now().minusMonths(1).atStartOfDay(ZoneId.systemDefault()).toInstant()));
            spnHasta.setValue(new Date());
            cargarDatos();
        });
    }

    // Muestra el texto entero de la celda al pasar el mouse (es la única forma de leer una celda
    // cortada). Si la celda está vacía, no muestra nada.
    private class TextoConTooltipRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, value, sel, foc, row, col);
            String texto = value != null ? value.toString() : "";
            setToolTipText(texto.isBlank() || "-".equals(texto) ? null : texto);
            return componente;
        }
    }

    // Escribe el Tipo con mayúscula inicial y en color: "Entrada" verde, "Salida" rojo.
    private class TipoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel,
                boolean foc, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, value, sel, foc, row, col);
            setHorizontalAlignment(SwingConstants.CENTER);
            setText(Theme.textoDeEstado(String.valueOf(value))); // "ENTRADA" -> "Entrada"
            if (!sel) {
                String tipo = String.valueOf(value);
                if (TipoMovimientoStock.ENTRADA.equals(tipo)) componente.setForeground(Theme.TEXT_OK);
                else if (TipoMovimientoStock.SALIDA.equals(tipo)) componente.setForeground(Theme.TEXT_DANGER);
                else componente.setForeground(Theme.TEXT_PRIMARY);
            }
            return componente;
        }
    }
}
