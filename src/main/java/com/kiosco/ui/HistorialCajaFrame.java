package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.TareaEnSegundoPlano;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * Pantalla de historial de caja. Un "turno" es el período entre que se abre la caja y se
 * cierra. Cada fila de la tabla es un turno, con: operador, fechas de apertura y cierre,
 * la diferencia de arqueo y el estado, igual que Historial de Ventas (lo justo para encontrarlo).
 * El resto de la cuenta (apertura, ventas, ingresos, egresos, esperado y contado) se ve en el
 * detalle, para no repetir los mismos números en las dos pantallas.
 * - Arqueo: control de que el efectivo contado en el cajón coincida con el esperado
 *   (apertura + ventas en efectivo + ingresos - egresos). Diferencia = contado - esperado:
 *   positiva es sobrante y negativa es faltante.
 * - Se consulta por rango de fechas de apertura (por defecto, el último mes). "Limpiar"
 *   amplía el rango hasta el primer turno registrado.
 * - "Solo con diferencia" deja en la tabla solo los turnos cerrados con arqueo no exacto.
 * - Se puede ordenar por cualquier columna; en los importes el primer clic ordena de mayor a menor.
 * - "Ver Detalles" (en la fila de filtros, o doble clic) abre DetalleTurnoDialog: los
 *   movimientos del turno y su resumen.
 * Se abre desde el menú con el permiso CAJA_REPORTES, que también exige
 * CajaService al consultar. Es de solo lectura: no abre ni cierra turnos.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - HistorialCajaFrame: Construye la pantalla y carga el rango por defecto (último mes).
 * LÓGICA (lo que hace la pantalla):
 * - esColumnaDePlata: Indica si la columna es un importe (monto) y no un dato de texto o fecha;
 *   define cuáles ordenan primero de mayor a menor.
 * - conectarEventos: Conecta botones, el filtro de diferencia y el doble clic en una fila (abre el
 *   detalle del turno).
 * - actualizarBotones: Los botones que actúan sobre una fila solo se habilitan con una fila
 *   elegida.
 * - cargarHistorial: Carga la tabla con los turnos del rango de fechas indicado.
 * - mostrarHistorial: Vuelca el historial en la tabla.
 * - buscarTurnos: Busca los turnos con el rango de fechas que muestran los selectores de fecha.
 * - limpiarFiltros: "Limpiar": muestra todo el historial y deja los spinners acordes al rango.
 * - ponerFecha: Asigna una fecha (LocalDate) a un selector de fecha (spinner), usando la zona
 *   horaria del sistema.
 * - aplicarFiltroDiferencia: "Solo con diferencia" filtra en memoria, sin volver a consultar la
 *   base: es un tilde que se prende y apaga sobre la misma tabla.
 * - verDetalleSeleccionado: Abre el detalle del turno seleccionado (también se invoca con doble
 *   clic en la fila, caso en que recibe null).
 * - mostrarDetallesTurno: Abre el detalle del turno (DetalleTurnoDialog), armado igual que los
 *   detalles de venta, compra y proveedor: datos arriba, movimientos del turno y el resumen con la
 *   diferencia y el efectivo esperado.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea el modelo de la tabla (de solo lectura y con el tipo de dato de cada
 *   columna), la tabla con su ordenamiento, los selectores de fecha, el filtro y los botones.
 * - configurarOrdenamiento: Habilita ordenar por cualquier columna, con la Diferencia como caso
 *   principal: ordenar por ella permite encontrar enseguida el turno con el peor arqueo.
 * - configurarTabla: Define anchos de columna, asigna renderers por tipo de dato y oculta la
 *   columna ID.
 * - ubicarComponentes: Dos renglones: filtros (fechas, Buscar, Limpiar) arriba y acciones ("Solo
 *   con diferencia", "Ver Detalles") abajo, como Historial de Ventas; el resto es la tabla.
 * - configurarVentana: Configura el tamaño y las opciones de la ventana interna.
 * - armarHistorial: Lee los turnos del rango y arma cada fila (sin tocar componentes: corre en
 *   segundo plano).
 */
public class HistorialCajaFrame extends JInternalFrame {

    // Índices de columna del modelo. Se usan en varios lugares a la vez (tipos,
    // orden, renderers), por lo que se centralizan en constantes.
    // La columna 1 es el Operador (texto) y no necesita constante propia.
    private static final int COL_ID          = 0;
    private static final int COL_APERTURA    = 2;
    private static final int COL_CIERRE      = 3;
    private static final int COL_MONTO_AP    = 4;
    private static final int COL_VENTAS      = 5;
    private static final int COL_INGRESOS    = 6;   // ingresos manuales (plata que se puso sin ser venta)
    private static final int COL_EGRESOS     = 7;   // retiros, egresos manuales y pagos a proveedor
    private static final int COL_ESPERADO    = 8;
    private static final int COL_MONTO_CIE   = 9;
    private static final int COL_DIFERENCIA  = 10;
    private static final int COL_ESTADO      = 11;

    /** Service de caja: turnos, resúmenes y diferencias de arqueo. */
    private final CajaService cajaService;
    /** Usuario logueado; el service valida sus permisos al consultar el historial. */
    private final Usuario usuarioActual;

    /** Tabla visual de turnos; sus datos viven en tableModel. */
    private JTable tblHistorial;
    /** Datos de la tabla: guarda valores (BigDecimal, LocalDateTime) y no texto ya formateado. */
    private DefaultTableModel tableModel;
    /** Ordena filas y aplica el filtro "solo con diferencia" sin tocar el modelo. */
    private TableRowSorter<DefaultTableModel> sorter;
    private JComponent scrollPane;
    private JButton btnVerDetalles;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    /** Selectores de fecha del rango de búsqueda. */
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    /** Filtro en memoria: deja solo los turnos cerrados con diferencia de arqueo distinta de cero. */
    private JCheckBox chkSoloConDiferencia;

    /**
     * Construye la pantalla y carga el rango por defecto (último mes).
     * 1) Ventana interna (con cerrar, agrandar y minimizar), service y usuario.
     * 2) Armar la pantalla en cuatro pasos.
     * 3) Cargar los turnos del rango que muestran los selectores de fecha.
     *
     * @param usuarioActual usuario logueado; el service valida con él el permiso de caja
     */
    public HistorialCajaFrame(Usuario usuarioActual) {
        // 1) Ventana, service y usuario.
        super("Historial de Caja", true, true, true, true);
        this.cajaService = new CajaService();
        this.usuarioActual = usuarioActual;

        // 2) Armar: componentes, distribución, eventos y ventana.
        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();

        // 3) Carga inicial. Usa el rango que muestran los spinners, para que el
        // filtro visible siempre coincida con lo que lista la tabla.
        buscarTurnos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Indica si la columna es un importe (monto) y no un dato de texto o fecha; define cuáles ordenan primero de mayor a menor. */
    private static boolean esColumnaDePlata(int col) {
        return col == COL_MONTO_AP || col == COL_VENTAS || col == COL_INGRESOS || col == COL_EGRESOS
            || col == COL_ESPERADO || col == COL_MONTO_CIE || col == COL_DIFERENCIA;
    }

    /**
     * Conecta los eventos.
     * 1) Botones: Ver Detalles, Buscar, Limpiar y el tilde "Solo con diferencia".
     * 2) Doble clic en una fila: abre el detalle del turno.
     * 3) Ver Detalles se habilita solo con una fila elegida.
     */
    private void conectarEventos() {
        // 1) Botones y tilde.
        btnVerDetalles.addActionListener(this::verDetalleSeleccionado);
        btnBuscar.addActionListener(e -> buscarTurnos());
        btnLimpiar.addActionListener(e -> limpiarFiltros());
        chkSoloConDiferencia.addActionListener(e -> aplicarFiltroDiferencia());

        // 2) Doble clic: detalle.
        tblHistorial.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    verDetalleSeleccionado(null);
                }
            }
        });

        // 3) Ver Detalles actúa sobre el turno elegido: gris hasta que haya uno.
        tblHistorial.getSelectionModel().addListSelectionListener(e -> actualizarBotones());
        actualizarBotones();
    }

    /** Los botones que actúan sobre una fila solo se habilitan con una fila elegida. */
    private void actualizarBotones() {
        btnVerDetalles.setEnabled(tblHistorial.getSelectedRow() >= 0);
    }

    /**
     * Carga la tabla con los turnos del rango de fechas indicado. Todas las cargas pasan por acá con un rango explícito,
     * de modo que los spinners y la tabla nunca muestran rangos distintos.
     *
     * Todo corre en segundo plano (TareaEnSegundoPlano), para que la ventana no se congele:
     * 1) armarHistorial pide los turnos al service (valida permiso y que el rango no esté
     *    invertido) y calcula por turno ventas, retiros, esperado y diferencia.
     * 2) mostrarHistorial vuelca las filas en la tabla.
     * Si falla: un rango invertido se avisa como advertencia, la falta de permiso como tal y
     * cualquier otra cosa como error de carga.
     */
    private void cargarHistorial(LocalDate desde, LocalDate hasta) {
        // 1) Consulta y cálculo (armarHistorial) y 2) volcado en la tabla (mostrarHistorial), en segundo plano (con un año son cientos de turnos y
        // cada uno se resume con varias consultas): la ventana sigue respondiendo.
        TareaEnSegundoPlano.ejecutar(this,
            () -> armarHistorial(desde, hasta),
            this::mostrarHistorial,
            ex -> {
                // Si falla: según el error.
                if (ex instanceof IllegalArgumentException)
                    // Rango invertido: es una corrección del usuario, no una falla.
                    Avisos.advertencia(this, ex.getMessage());
                else if (ex instanceof SinPermisoException)
                    UiErrores.sinPermiso(this, (SinPermisoException) ex);
                else
                    UiErrores.carga(this, "el historial de caja", ex);
            });
    }

    /** Vuelca el historial en la tabla. */
    private void mostrarHistorial(Historial h) {
        tableModel.setRowCount(0);
        for (Object[] fila : h.filas) tableModel.addRow(fila);
    }

    /** Busca los turnos con el rango de fechas que muestran los selectores de fecha. */
    private void buscarTurnos() {
        cargarHistorial(Theme.spinnerDate(spnDesde),
                        Theme.spinnerDate(spnHasta));
    }

    /**
     * "Limpiar": muestra todo el historial y deja los spinners acordes al rango.
     *
     * El "Desde" se fija en la fecha del turno más viejo, para que el rango
     * visible coincida siempre con lo que trae la tabla.
     * 1) "Desde" = fecha del primer turno; "Hasta" = hoy.
     * 2) Apagar "Solo con diferencia" y volver al orden de la consulta.
     * 3) Buscar con ese rango.
     */
    private void limpiarFiltros() {
        // 1) Rango completo.
        try {
            ponerFecha(spnDesde, cajaService.fechaPrimerTurno());
        } catch (SQLException ex) {
            UiErrores.carga(this, "la fecha del primer turno", ex);
            return;
        }
        ponerFecha(spnHasta, LocalDate.now());
        // 2) Sin filtro de diferencia y con el orden original.
        chkSoloConDiferencia.setSelected(false);
        aplicarFiltroDiferencia();
        tblHistorial.getRowSorter().setSortKeys(null);   // vuelve al orden de la consulta
        // 3) Buscar con el rango que quedó a la vista.
        buscarTurnos();
    }

    /** Asigna una fecha (LocalDate) a un selector de fecha (spinner), usando la zona horaria del sistema. */
    private void ponerFecha(JSpinner spinner, LocalDate fecha) {
        spinner.setValue(Date.from(
            fecha.atStartOfDay(ZoneId.systemDefault()).toInstant()));
    }

    /**
     * "Solo con diferencia" filtra en memoria, sin volver a consultar la base:
     * es un tilde que se prende y apaga sobre la misma tabla. El rango de fechas
     * sí consulta, porque cambia qué filas existen.
     * 1) Tilde apagado: sin filtro, se ven todos.
     * 2) Tilde prendido: solo los turnos cerrados con diferencia distinta de cero.
     */
    private void aplicarFiltroDiferencia() {
        // 1) Apagado: todos.
        if (!chkSoloConDiferencia.isSelected()) {
            sorter.setRowFilter(null);
            return;
        }
        // 2) Prendido: solo con diferencia.
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                Object valor = entry.getModel().getValueAt(entry.getIdentifier(), COL_DIFERENCIA);
                // null = turno abierto, sin arqueo todavía: no es "sin diferencia",
                // es que no hay diferencia que mostrar. Queda afuera del filtro.
                return valor instanceof BigDecimal && ((BigDecimal) valor).signum() != 0;
            }
        });
    }

    /**
     * Abre el detalle del turno seleccionado (también se invoca con doble clic en la fila,
     * caso en que recibe null).
     * 1) Que haya una fila elegida; si no, avisar.
     * 2) Tomar el id de la columna oculta, pasando la fila de la vista a la del modelo (el
     *    usuario puede haber reordenado la tabla).
     * 3) Leer el turno completo de la base y abrir su detalle; si no existe, avisar.
     */
    private void verDetalleSeleccionado(ActionEvent e) {
        // 1) Fila elegida.
        int selectedRow = tblHistorial.getSelectedRow();
        if (selectedRow < 0) {
            Avisos.advertencia(this, "Seleccione un turno para ver detalles");
            return;
        }

        // 2) Id de la columna oculta (fila de la vista → fila del modelo).
        int modelRow = tblHistorial.convertRowIndexToModel(selectedRow);
        Integer turnoId = (Integer) tableModel.getValueAt(modelRow, 0);

        // 3) Leer el turno y abrir el detalle.
        try {
            CajaTurno turno = cajaService.findById(turnoId);
            if (turno != null) {
                mostrarDetallesTurno(turno);
            } else {
                Avisos.error(this, "No se encontró el turno seleccionado");
            }
        } catch (SQLException ex) {
            UiErrores.carga(this, "los detalles del turno", ex);
        }
    }

    /**
     * Abre el detalle del turno (DetalleTurnoDialog), armado igual que los detalles de
     * venta, compra y proveedor: datos arriba, movimientos del turno y el resumen con la diferencia
     * y el efectivo esperado. Las cifras salen de CajaService, las mismas que el cierre.
     */
    private void mostrarDetallesTurno(CajaTurno turno) {
        new DetalleTurnoDialog(SwingUtilities.getWindowAncestor(this), turno, cajaService).setVisible(true);
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Crea el modelo de la tabla (de solo lectura y con el tipo de dato de cada columna),
     * la tabla con su ordenamiento, los selectores de fecha, el filtro y los botones.
     */
    private void construirPantalla() {
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            /**
             * El modelo guarda VALORES, no texto: BigDecimal para los importes y
             * LocalDateTime para las fechas. Los renderers los formatean al dibujar.
             *
             * Es lo que permite ordenar correctamente: una columna de texto se ordena
             * alfabéticamente ("$9,00" después de "$10,00"), mientras que con el tipo
             * declarado el ordenador compara números con números y fechas con fechas.
             * Además evita tener que volver a convertir texto formateado en número.
             */
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                switch (columnIndex) {
                    case COL_ID:
                        return Integer.class;
                    case COL_APERTURA:
                    case COL_CIERRE:
                        return LocalDateTime.class;
                    case COL_MONTO_AP:
                    case COL_VENTAS:
                    case COL_INGRESOS:
                    case COL_EGRESOS:
                    case COL_ESPERADO:
                    case COL_MONTO_CIE:
                    case COL_DIFERENCIA:
                        return BigDecimal.class;
                    default:
                        return String.class;
                }
            }
        };

        String[] columnNames = {"ID", "Operador", "Fecha Apertura", "Fecha Cierre", "Monto Apertura",
            "Total Ventas", "Ingresos", "Egresos", "Monto Esperado", "Monto Cierre", "Diferencia", "Estado"};

        for (String columnName : columnNames) {
            tableModel.addColumn(columnName);
        }

        tblHistorial = new JTable(tableModel);
        scrollPane = Theme.tablaConEstadoVacio(tblHistorial,
            "No hay turnos de caja para mostrar",
            "Probá ampliar el rango de fechas");
        scrollPane.setPreferredSize(new Dimension(900, 400));

        configurarTabla();
        configurarOrdenamiento();

        // Por defecto se muestra el último mes; el historial completo se obtiene con "Limpiar".
        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());

        chkSoloConDiferencia = new JCheckBox("Solo con diferencia");
        chkSoloConDiferencia.setToolTipText(
            "Deja solo los turnos cerrados cuyo arqueo no dio exacto");

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalles = new JButton("Ver Detalles");
    }

    /**
     * Habilita ordenar por cualquier columna, con la Diferencia como caso principal:
     * ordenar por ella permite encontrar enseguida el turno con el peor arqueo.
     */
    private void configurarOrdenamiento() {
        // En las columnas de importes el PRIMER clic ordena de mayor a menor, porque
        // lo habitual es buscar primero los valores más grandes (por ejemplo, la
        // mayor diferencia).
        sorter = new TableRowSorter<DefaultTableModel>(tableModel) {
            @Override
            public void toggleSortOrder(int column) {
                if (esColumnaDePlata(column)) {
                    List<? extends SortKey> claves = getSortKeys();
                    boolean yaEstabaDesc = !claves.isEmpty()
                        && claves.get(0).getColumn() == column
                        && claves.get(0).getSortOrder() == SortOrder.DESCENDING;
                    setSortKeys(List.of(new SortKey(column,
                        yaEstabaDesc ? SortOrder.ASCENDING : SortOrder.DESCENDING)));
                } else {
                    super.toggleSortOrder(column);
                }
            }
        };

        // Los nulos se consideran "lo más chico": en orden descendente quedan al
        // fondo, que es donde corresponde un turno abierto. Sin comparador propio,
        // el orden natural de Swing fallaría con NullPointerException en columnas
        // con turnos abiertos (cierre, monto de cierre, diferencia).
        Comparator<BigDecimal> plataConNulos = (primero, segundo) -> {
            if (primero == null && segundo == null) return 0;
            if (primero == null) return -1;
            if (segundo == null) return 1;
            return primero.compareTo(segundo);
        };
        Comparator<LocalDateTime> fechaConNulos = (primero, segundo) -> {
            if (primero == null && segundo == null) return 0;
            if (primero == null) return -1;
            if (segundo == null) return 1;
            return primero.compareTo(segundo);
        };

        for (int col : new int[]{COL_MONTO_AP, COL_VENTAS, COL_INGRESOS, COL_EGRESOS,
                                 COL_ESPERADO, COL_MONTO_CIE, COL_DIFERENCIA}) {
            sorter.setComparator(col, plataConNulos);
        }
        sorter.setComparator(COL_APERTURA, fechaConNulos);
        sorter.setComparator(COL_CIERRE, fechaConNulos);

        tblHistorial.setRowSorter(sorter);
    }

    /**
     * Define anchos de columna, asigna renderers por tipo de dato y oculta la columna ID.
     * Un renderer es el objeto que dibuja cada celda: acá dan formato de moneda, de fecha,
     * color a la diferencia y etiqueta de color al estado.
     */
    private void configurarTabla() {
        tblHistorial.getColumnModel().getColumn(0).setPreferredWidth(50);
        tblHistorial.getColumnModel().getColumn(1).setPreferredWidth(150);
        tblHistorial.getColumnModel().getColumn(2).setPreferredWidth(150);
        tblHistorial.getColumnModel().getColumn(3).setPreferredWidth(150);
        tblHistorial.getColumnModel().getColumn(4).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(5).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(6).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(7).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(8).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(9).setPreferredWidth(100);
        tblHistorial.getColumnModel().getColumn(10).setPreferredWidth(80);

        for (int col : new int[]{COL_MONTO_AP, COL_VENTAS, COL_INGRESOS, COL_EGRESOS,
                                 COL_ESPERADO, COL_MONTO_CIE}) {
            tblHistorial.getColumnModel().getColumn(col).setCellRenderer(new MontoCellRenderer());
        }
        tblHistorial.getColumnModel().getColumn(COL_APERTURA).setCellRenderer(new FechaCellRenderer());
        tblHistorial.getColumnModel().getColumn(COL_CIERRE).setCellRenderer(new FechaCellRenderer());
        tblHistorial.getColumnModel().getColumn(COL_DIFERENCIA).setCellRenderer(new DiferenciaCellRenderer());
        tblHistorial.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(new EstadoCellRenderer());

        tblHistorial.getColumnModel().getColumn(0).setMinWidth(0);
        tblHistorial.getColumnModel().getColumn(0).setMaxWidth(0);
        tblHistorial.getColumnModel().getColumn(0).setPreferredWidth(0);

        // La lista sirve para encontrar el turno: solo Diferencia (como el Total en Ventas) y Estado.
        // Apertura, ventas, ingresos, egresos, esperado y contado se sacan de la vista (siguen en el
        // modelo) porque están en el detalle, para no repetir los mismos números en las dos pantallas.
        // Se quitan de atrás para adelante, así cada removeColumn no corre los índices de los de antes.
        for (int col : new int[]{COL_MONTO_CIE, COL_ESPERADO, COL_EGRESOS, COL_INGRESOS, COL_VENTAS, COL_MONTO_AP}) {
            tblHistorial.removeColumn(tblHistorial.getColumnModel().getColumn(col));
        }
    }

    /**
     * Dos renglones: filtros (fechas, Buscar, Limpiar) arriba y acciones ("Solo con diferencia",
     * "Ver Detalles") abajo, como Historial de Ventas; el resto es la tabla.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // Dos renglones, como Historial de Ventas: arriba los filtros; abajo "Solo con diferencia" y
        // "Ver Detalles". Y un respiro antes de la tabla, para que no quede amontonado.
        JPanel panelFiltros = FilaDeControles.panel();
        panelFiltros.add(new JLabel("Desde:"));
        panelFiltros.add(spnDesde);
        panelFiltros.add(new JLabel("Hasta:"));
        panelFiltros.add(spnHasta);
        panelFiltros.add(btnBuscar);
        panelFiltros.add(btnLimpiar);

        JPanel panelAcciones = FilaDeControles.panel();
        panelAcciones.add(chkSoloConDiferencia);
        panelAcciones.add(Box.createHorizontalStrut(10));
        panelAcciones.add(btnVerDetalles);
        panelAcciones.setBorder(BorderFactory.createEmptyBorder(0, 6, 10, 0));

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(panelFiltros, BorderLayout.NORTH);
        arriba.add(panelAcciones, BorderLayout.CENTER);

        add(arriba, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
    }

    /** Configura el tamaño y las opciones de la ventana interna. */
    private void configurarVentana() {
        setSize(950, 650);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
        setLocation(0, 0);
        putClientProperty("kiosco.modulo", "Historial de Caja");
    }

    /** Lee los turnos del rango y arma cada fila (sin tocar componentes: corre en segundo plano). */
    private Historial armarHistorial(LocalDate desde, LocalDate hasta) throws SQLException {
        Historial h = new Historial();
        // 1) Consulta (con validación de permiso y de fechas en el service).
        List<CajaTurno> turnos = cajaService.getHistorialTurnos(desde, hasta, usuarioActual);
        // Los totales de todos los turnos salen de una sola consulta agrupada.
        java.util.Map<Integer, CajaService.ResumenTurno> resumenes = cajaService.resumirTurnos(turnos);

        // 2) Una fila por turno.
        for (CajaTurno turno : turnos) {
            // Un turno ABIERTO todavía no tiene escritos monto_ventas ni
            // monto_retiros: esas columnas se completan recién al cerrar. Para el
            // turno abierto se calcula en vivo, con la misma fuente que usa el
            // cierre; para los cerrados se leen las columnas, que son el valor
            // congelado.
            boolean abierto = !EstadoCaja.CERRADO.equals(turno.getEstado());

            CajaService.ResumenTurno res = resumenes.get(turno.getId());

            BigDecimal ventas   = abierto ? res.ventasEfectivo : turno.getMontoVentas();
            BigDecimal retiros  = abierto ? res.egresos        : turno.getMontoRetiros();

            // Esperado y Diferencia salen SIEMPRE del service, también con el turno
            // cerrado. getMontoEsperado() de la entidad calcula apertura + monto_ventas
            // - monto_retiros, y monto_ventas solo cuenta VENTA_EFECTIVO: los INGRESO
            // manuales quedan afuera aunque sí sean dinero en el cajón. Usar la
            // entidad mostraría una diferencia inexistente y distinta de la que
            // cerrarCaja deja escrita en observaciones.
            h.filas.add(new Object[]{
                turno.getId(),
                turno.getUsuario().getNombreCompleto(),
                turno.getFechaApertura(),
                turno.getFechaCierre(),                       // null si sigue abierto
                turno.getMontoApertura(),
                ventas,
                res.ingresosManuales,                         // sin columna propia en la base: siempre del service
                retiros,
                res.esperado,
                abierto ? null : turno.getMontoCierre(),      // null: todavía no se contó
                res.diferencia,                               // null si no hay arqueo
                turno.getEstado()
            });
        }
        return h;
    }

    /** Filas y totales del historial, calculados fuera de la pantalla. */
    private static final class Historial {
        final List<Object[]> filas = new ArrayList<>();
    }

    /**
     * Dibuja los importes del modelo con formato de moneda, alineados a la derecha.
     * Un null (p. ej. monto de cierre de un turno abierto) se muestra como "En curso".
     */
    private class MontoCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
            boolean isSelected, boolean hasFocus, int row, int column) {

            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (component instanceof JLabel) {
                JLabel label = (JLabel) component;
                label.setHorizontalAlignment(SwingConstants.RIGHT);
                if (value == null) {
                    // Monto de cierre de un turno abierto: el dinero todavía no se contó.
                    // Formato.moneda(null) daría "$0,00", que afirmaría algo falso.
                    label.setText("En curso");
                    if (!isSelected) label.setForeground(Theme.TEXT_INACTIVE);
                } else if (value instanceof BigDecimal) {
                    label.setText(Formato.moneda((BigDecimal) value));
                }
            }

            return component;
        }
    }

    /** Dibuja las fechas del modelo (LocalDateTime) como dd/MM/yyyy HH:mm. Un null en Fecha Cierre se muestra como "Abierto". */
    private class FechaCellRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
            boolean isSelected, boolean hasFocus, int row, int column) {

            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (component instanceof JLabel) {
                JLabel label = (JLabel) component;
                if (value == null) {
                    label.setText("Abierto");
                    if (!isSelected) label.setForeground(Theme.TEXT_INACTIVE);
                } else if (value instanceof LocalDateTime) {
                    label.setText(((LocalDateTime) value).format(fmt));
                }
            }

            return component;
        }
    }

    /**
     * Formatea y colorea la diferencia de arqueo a partir del BigDecimal del modelo
     * (verde: sobrante, rojo: faltante, negro: exacto). Trabaja con el número
     * directamente y no con texto formateado, porque el formato argentino
     * ($1.234,50) no se puede volver a convertir a número de forma confiable.
     */
    private class DiferenciaCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
            boolean isSelected, boolean hasFocus, int row, int column) {

            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (component instanceof JLabel) {
                JLabel label = (JLabel) component;
                label.setHorizontalAlignment(SwingConstants.RIGHT);

                if (value == null) {
                    // Turno abierto: el arqueo todavía no se hizo. No es un cero
                    // ni un faltante, simplemente no hay número que mostrar.
                    label.setText("En curso");
                    if (!isSelected) label.setForeground(Theme.TEXT_INACTIVE);
                } else {
                    BigDecimal diferencia = (BigDecimal) value;
                    label.setText(Formato.moneda(diferencia));
                    if (!isSelected) {
                        int signo = diferencia.signum();
                        label.setForeground(signo > 0 ? new Color(0, 128, 0)
                                          : signo < 0 ? new Color(200, 0, 0)
                                                      : Theme.TEXT_PRIMARY);
                    }
                }
            }

            return component;
        }
    }

    /**
     * Escribe el estado del turno en letras de color, sin fondo: "Abierto" en verde y "Cerrado"
     * en gris; cualquier otro valor en el color común. Una fila seleccionada deja el color de
     * selección.
     */
    private class EstadoCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
            boolean isSelected, boolean hasFocus, int row, int column) {

            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (component instanceof JLabel) {
                JLabel label = (JLabel) component;
                label.setHorizontalAlignment(SwingConstants.CENTER);

                String estado = (String) value;
                if (EstadoCaja.ABIERTO.equals(estado)) {
                    label.setText(Theme.textoDeEstado(EstadoCaja.ABIERTO)); // "Abierto"
                    if (!isSelected) label.setForeground(Theme.BADGE_ACTIVE_TEXT);
                } else if (EstadoCaja.CERRADO.equals(estado)) {
                    // CERRADO es el estado normal de un turno terminado, no un problema:
                    // por eso usa un color neutro. La diferencia de caja ya tiene su
                    // propio color en la columna "Diferencia".
                    label.setText(Theme.textoDeEstado(EstadoCaja.CERRADO)); // "Cerrado"
                    if (!isSelected) label.setForeground(Theme.BADGE_NEUTRAL_TEXT);
                } else if (!isSelected) {
                    label.setForeground(Theme.TEXT_PRIMARY);
                }
            }

            return component;
        }
    }
}
