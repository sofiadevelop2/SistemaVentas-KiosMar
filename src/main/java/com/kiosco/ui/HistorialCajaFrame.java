package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;

import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JInternalFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * Pantalla de historial de caja. Un "turno" es el período entre que se abre la caja y se
 * cierra. Cada fila de la tabla es un turno, con: operador, fechas de apertura y cierre,
 * monto de apertura, ventas en efectivo, retiros, monto esperado, monto contado al cierre
 * y la diferencia de arqueo.
 * <ul>
 *   <li>Arqueo: control de que el efectivo contado en el cajón coincida con el esperado
 *       (apertura + ventas en efectivo + ingresos - egresos). Diferencia = contado - esperado:
 *       positiva es sobrante y negativa es faltante.</li>
 *   <li>Se consulta por rango de fechas de apertura (por defecto, el último mes). "Limpiar"
 *       amplía el rango hasta el primer turno registrado.</li>
 *   <li>"Solo con diferencia" deja en la tabla solo los turnos cerrados con arqueo no exacto.</li>
 *   <li>Se puede ordenar por cualquier columna; en los importes el primer clic ordena de mayor a menor.</li>
 *   <li>"Ver Detalles" (o doble clic) muestra el resumen del turno en {@code ResumenTurnoPanel}.</li>
 * </ul>
 * Se abre desde el menú con el permiso {@code CAJA_REPORTES}, que también exige
 * {@code CajaService} al consultar. Es de solo lectura: no abre ni cierra turnos.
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
    private static final int COL_RETIROS     = 6;
    private static final int COL_ESPERADO    = 7;
    private static final int COL_MONTO_CIE   = 8;
    private static final int COL_DIFERENCIA  = 9;
    private static final int COL_ESTADO      = 10;

    /** Service de caja: turnos, resúmenes y diferencias de arqueo. */
    private final CajaService cajaService;
    /** Usuario logueado; el service valida sus permisos al consultar el historial. */
    private final Usuario usuarioActual;

    /** Tabla visual de turnos; sus datos viven en {@code tableModel}. */
    private JTable tblHistorial;
    /** Datos de la tabla: guarda valores (BigDecimal, LocalDateTime) y no texto ya formateado. */
    private DefaultTableModel tableModel;
    /** Ordena filas y aplica el filtro "solo con diferencia" sin tocar el modelo. */
    private TableRowSorter<DefaultTableModel> sorter;
    private javax.swing.JComponent scrollPane;
    private JButton btnVerDetalles;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    /** Selectores de fecha del rango de búsqueda. */
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    /** Filtro en memoria: deja solo los turnos cerrados con diferencia de arqueo distinta de cero. */
    private JCheckBox chkSoloConDiferencia;
    /** Renglón de contexto: cantidad de turnos y total vendido. */
    private JLabel lblResumenGeneral;
    /** Renglón de alerta sobre el arqueo (turnos con diferencia); se pinta en rojo solo si hay algo que revisar. */
    private JLabel lblTotalTurnos;

    /**
     * Construye la pantalla y carga el rango por defecto (último mes).
     *
     * @param usuarioActual usuario logueado; el service valida con él el permiso de caja
     */
    public HistorialCajaFrame(Usuario usuarioActual) {
        super("Historial de Caja", true, true, true, true);
        this.cajaService = new CajaService();
        this.usuarioActual = usuarioActual;

        // Se arma en pasos: componentes, distribución, eventos y ventana.
        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();

        // La carga inicial usa el rango que muestran los spinners, para que el
        // filtro visible siempre coincida con lo que lista la tabla.
        handleBuscar();
    }

    /**
     * Crea el modelo de la tabla (de solo lectura y con el tipo de dato de cada columna),
     * la tabla con su ordenamiento, los selectores de fecha, el filtro y los botones.
     */
    private void initializeComponents() {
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
                    case COL_RETIROS:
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
            "Total Ventas", "Total Retiros", "Monto Esperado", "Monto Cierre", "Diferencia", "Estado"};

        for (String columnName : columnNames) {
            tableModel.addColumn(columnName);
        }

        tblHistorial = new JTable(tableModel);
        scrollPane = com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(tblHistorial,
            "No hay turnos de caja para mostrar",
            "Probá ampliar el rango de fechas");
        scrollPane.setPreferredSize(new Dimension(900, 400));

        setupTable();
        setupOrdenamiento();

        // Por defecto se muestra el último mes; el historial completo se obtiene con "Limpiar".
        spnDesde = com.kiosco.ui.soporte.Theme.dateSpinner(java.time.LocalDate.now().minusMonths(1));
        spnHasta = com.kiosco.ui.soporte.Theme.dateSpinner(java.time.LocalDate.now());

        chkSoloConDiferencia = new JCheckBox("Solo con diferencia");
        chkSoloConDiferencia.setToolTipText(
            "Deja solo los turnos cerrados cuyo arqueo no dio exacto");

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalles = new JButton("Ver Detalles");

        // Dos renglones: uno de contexto (turnos y ventas) y otro, en negrita, con
        // las diferencias de arqueo, que es lo que puede requerir una acción.
        lblResumenGeneral = new JLabel("Total de turnos: 0");
        lblResumenGeneral.setFont(com.kiosco.ui.soporte.Theme.FONT_BASE);
        lblResumenGeneral.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);

        lblTotalTurnos = new JLabel("Sin diferencias de arqueo");
        lblTotalTurnos.setFont(com.kiosco.ui.soporte.Theme.FONT_HEADER);
        lblTotalTurnos.setForeground(com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);
    }

    /**
     * Habilita ordenar por cualquier columna, con la Diferencia como caso principal:
     * ordenar por ella permite encontrar enseguida el turno con el peor arqueo.
     */
    private void setupOrdenamiento() {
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
        Comparator<BigDecimal> plataConNulos = (a, b) -> {
            if (a == null && b == null) return 0;
            if (a == null) return -1;
            if (b == null) return 1;
            return a.compareTo(b);
        };
        Comparator<LocalDateTime> fechaConNulos = (a, b) -> {
            if (a == null && b == null) return 0;
            if (a == null) return -1;
            if (b == null) return 1;
            return a.compareTo(b);
        };

        for (int col : new int[]{COL_MONTO_AP, COL_VENTAS, COL_RETIROS,
                                 COL_ESPERADO, COL_MONTO_CIE, COL_DIFERENCIA}) {
            sorter.setComparator(col, plataConNulos);
        }
        sorter.setComparator(COL_APERTURA, fechaConNulos);
        sorter.setComparator(COL_CIERRE, fechaConNulos);

        tblHistorial.setRowSorter(sorter);
    }

    /** Indica si la columna es un importe (monto) y no un dato de texto o fecha; define cuáles ordenan primero de mayor a menor. */
    private static boolean esColumnaDePlata(int col) {
        return col == COL_MONTO_AP || col == COL_VENTAS || col == COL_RETIROS
            || col == COL_ESPERADO || col == COL_MONTO_CIE || col == COL_DIFERENCIA;
    }

    /**
     * Define anchos de columna, asigna renderers por tipo de dato y oculta la columna ID.
     * Un renderer es el objeto que dibuja cada celda: acá dan formato de moneda, de fecha,
     * color a la diferencia y etiqueta de color al estado.
     */
    private void setupTable() {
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

        for (int col : new int[]{COL_MONTO_AP, COL_VENTAS, COL_RETIROS,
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
    }

    /** Ubica filtros y botones arriba, el resumen de turnos debajo y la tabla en el centro. */
    private void setupLayout() {
        setLayout(new BorderLayout());

        JPanel panelFiltros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        panelFiltros.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));
        panelFiltros.add(new JLabel("Desde:"));
        panelFiltros.add(spnDesde);
        panelFiltros.add(new JLabel("Hasta:"));
        panelFiltros.add(spnHasta);
        panelFiltros.add(btnBuscar);
        panelFiltros.add(btnLimpiar);
        panelFiltros.add(javax.swing.Box.createHorizontalStrut(16));
        panelFiltros.add(chkSoloConDiferencia);
        panelFiltros.add(javax.swing.Box.createHorizontalStrut(16));
        panelFiltros.add(btnVerDetalles);

        JPanel panelResumen = new JPanel();
        panelResumen.setLayout(new javax.swing.BoxLayout(panelResumen, javax.swing.BoxLayout.Y_AXIS));
        panelResumen.setBorder(BorderFactory.createEmptyBorder(0, 10, 5, 10));
        lblResumenGeneral.setAlignmentX(Component.LEFT_ALIGNMENT);
        lblTotalTurnos.setAlignmentX(Component.LEFT_ALIGNMENT);
        panelResumen.add(lblResumenGeneral);
        // Pequeña separación vertical (3 px) para que los dos renglones del resumen
        // se lean como líneas relacionadas y no superpuestas.
        panelResumen.add(javax.swing.Box.createVerticalStrut(3));
        panelResumen.add(lblTotalTurnos);

        JPanel panelSuperior = new JPanel(new BorderLayout());
        panelSuperior.add(panelFiltros, BorderLayout.NORTH);
        panelSuperior.add(panelResumen, BorderLayout.SOUTH);

        JPanel panelCentral = new JPanel(new BorderLayout());
        panelCentral.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));
        panelCentral.add(scrollPane, BorderLayout.CENTER);

        // No hay franja de botones abajo: "Ver Detalles" está junto a los filtros.
        // El margen inferior lo aporta panelCentral.
        add(panelSuperior, BorderLayout.NORTH);
        add(panelCentral, BorderLayout.CENTER);
    }

    /** Conecta botones, el filtro de diferencia y el doble clic en una fila (abre el detalle del turno). */
    private void setupEvents() {
        btnVerDetalles.addActionListener(this::handleVerDetalles);
        btnBuscar.addActionListener(e -> handleBuscar());
        btnLimpiar.addActionListener(e -> handleLimpiar());
        chkSoloConDiferencia.addActionListener(e -> aplicarFiltroDiferencia());

        tblHistorial.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    handleVerDetalles(null);
                }
            }
        });
    }

    /** Configura el tamaño y las opciones de la ventana interna. */
    private void setupWindow() {
        setSize(950, 650);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
        setLocation(0, 0);
        putClientProperty("kiosco.modulo", "Historial de Caja");
    }

    /**
     * Carga la tabla con los turnos del rango de fechas indicado y actualiza los
     * renglones de resumen. Todas las cargas pasan por acá con un rango explícito,
     * de modo que los spinners y la tabla nunca muestran rangos distintos.
     * <p>Pasos: 1) pedir los turnos al service (valida permiso y que el rango no esté
     * invertido), 2) por cada turno calcular ventas, retiros, esperado y diferencia,
     * 3) agregar la fila, 4) armar los dos renglones de resumen (turnos y ventas /
     * diferencias de arqueo). Un rango invertido se informa como advertencia.</p>
     */
    private void cargarHistorial(java.time.LocalDate desde, java.time.LocalDate hasta) {
        // Consulta y cálculo por turno en segundo plano (con un año son cientos de turnos y
        // cada uno se resume con varias consultas): la ventana sigue respondiendo.
        com.kiosco.ui.soporte.TareaEnSegundoPlano.ejecutar(this,
            () -> armarHistorial(desde, hasta),
            this::mostrarHistorial,
            ex -> {
                if (ex instanceof IllegalArgumentException)
                    // Rango invertido: es una corrección del usuario, no una falla.
                    com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
                else if (ex instanceof com.kiosco.constants.SinPermisoException)
                    com.kiosco.ui.soporte.UiErrores.sinPermiso(this, (com.kiosco.constants.SinPermisoException) ex);
                else
                    com.kiosco.ui.soporte.UiErrores.carga(this, "el historial de caja", ex);
            });
    }

    /** Filas y totales del historial, calculados fuera de la pantalla. */
    private static final class Historial {
        final List<Object[]> filas = new java.util.ArrayList<>();
        int totalTurnos;
        int turnosCerrados;
        BigDecimal totalVentas = BigDecimal.ZERO;
        CajaService.ResumenDiferencias dif;
    }

    /** Lee los turnos del rango y arma cada fila (sin tocar componentes: corre en segundo plano). */
    private Historial armarHistorial(java.time.LocalDate desde, java.time.LocalDate hasta) throws SQLException {
        Historial h = new Historial();
        // 1) Consulta (con validación de permiso y de fechas en el service).
        List<CajaTurno> turnos = cajaService.getHistorialTurnos(desde, hasta, usuarioActual);
        h.totalTurnos = turnos.size();

        // 2) Una fila por turno.
        for (CajaTurno turno : turnos) {
            // Un turno ABIERTO todavía no tiene escritos monto_ventas ni
            // monto_retiros: esas columnas se completan recién al cerrar. Para el
            // turno abierto se calcula en vivo, con la misma fuente que usa el
            // cierre; para los cerrados se leen las columnas, que son el valor
            // congelado.
            boolean abierto = !EstadoCaja.CERRADO.equals(turno.getEstado());

            // resumirTurno calcula ventas en efectivo, egresos, esperado y
            // diferencia en una sola pasada por turno.
            CajaService.ResumenTurno res = cajaService.resumirTurno(turno);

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
                turno.getUsuario() != null ? turno.getUsuario().getNombreCompleto() : "N/A",
                turno.getFechaApertura(),
                turno.getFechaCierre(),                       // null si sigue abierto
                turno.getMontoApertura(),
                ventas,
                retiros,
                res.esperado,
                abierto ? null : turno.getMontoCierre(),      // null: todavía no se contó
                res.diferencia,                               // null si no hay arqueo
                turno.getEstado()
            });

            if (!abierto) {
                h.turnosCerrados++;
                h.totalVentas = h.totalVentas.add(turno.getMontoVentas());
            }
        }
        // Se informa cuántos turnos no cerraron exactos y cuál fue el peor, en
        // vez de la suma de las diferencias (ver CajaService.ResumenDiferencias).
        h.dif = cajaService.resumirDiferencias(turnos);
        return h;
    }

    /** Vuelca el historial en la tabla y arma los dos renglones de resumen (en la pantalla). */
    private void mostrarHistorial(Historial h) {
        tableModel.setRowCount(0);
        for (Object[] fila : h.filas) tableModel.addRow(fila);

        // "Ventas totales" suma solo turnos cerrados y solo ventas en efectivo.
        String textoDif;
        if (!h.dif.hayDiferencias()) {
            textoDif = "Sin diferencias de arqueo";
        } else {
            textoDif = h.dif.conDiferencia + (h.dif.conDiferencia == 1
                    ? " turno con diferencia" : " turnos con diferencia")
                + "   ·   la mayor: " + com.kiosco.util.Formato.moneda(h.dif.peorDiferencia)
                + " (turno " + h.dif.peorTurnoId + ")";
        }

        lblResumenGeneral.setText(
            "Total de turnos: " + h.totalTurnos + " (" + h.turnosCerrados + " cerrados)"
          + "   ·   Ventas totales: " + com.kiosco.util.Formato.moneda(h.totalVentas));

        // El rojo (color de peligro del Theme) aparece solo cuando hay algo que
        // revisar; sin diferencias el renglón queda en gris, como el de arriba.
        lblTotalTurnos.setText(textoDif);
        lblTotalTurnos.setForeground(h.dif.hayDiferencias()
            ? com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT
            : com.kiosco.ui.soporte.Theme.TEXT_SECONDARY);
    }

    /** Busca los turnos con el rango de fechas que muestran los selectores de fecha. */
    private void handleBuscar() {
        cargarHistorial(com.kiosco.ui.soporte.Theme.spinnerDate(spnDesde),
                        com.kiosco.ui.soporte.Theme.spinnerDate(spnHasta));
    }

    /**
     * "Limpiar": muestra todo el historial y deja los spinners acordes al rango.
     *
     * El "Desde" se fija en la fecha del turno más viejo, para que el rango
     * visible coincida siempre con lo que trae la tabla.
     */
    private void handleLimpiar() {
        try {
            ponerFecha(spnDesde, cajaService.fechaPrimerTurno());
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "la fecha del primer turno", ex);
            return;
        }
        ponerFecha(spnHasta, java.time.LocalDate.now());
        chkSoloConDiferencia.setSelected(false);
        aplicarFiltroDiferencia();
        tblHistorial.getRowSorter().setSortKeys(null);   // vuelve al orden de la consulta
        handleBuscar();                                  // el rango que quedó a la vista
    }

    /** Asigna una fecha (LocalDate) a un selector de fecha (spinner), usando la zona horaria del sistema. */
    private void ponerFecha(JSpinner spinner, java.time.LocalDate fecha) {
        spinner.setValue(java.util.Date.from(
            fecha.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
    }

    /**
     * "Solo con diferencia" filtra en memoria, sin volver a consultar la base:
     * es un tilde que se prende y apaga sobre la misma tabla. El rango de fechas
     * sí consulta, porque cambia qué filas existen.
     */
    private void aplicarFiltroDiferencia() {
        if (!chkSoloConDiferencia.isSelected()) {
            sorter.setRowFilter(null);
            return;
        }
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                Object v = entry.getModel().getValueAt(entry.getIdentifier(), COL_DIFERENCIA);
                // null = turno abierto, sin arqueo todavía: no es "sin diferencia",
                // es que no hay diferencia que mostrar. Queda afuera del filtro.
                return v instanceof BigDecimal && ((BigDecimal) v).signum() != 0;
            }
        });
    }

    /**
     * Abre el detalle del turno seleccionado (también se invoca con doble clic en la fila,
     * caso en que recibe {@code null}). Busca el turno completo por id en la base y, si no
     * existe, avisa. El id se toma de la columna oculta convirtiendo la fila de la vista a la
     * del modelo, porque el usuario puede haber reordenado la tabla.
     */
    private void handleVerDetalles(ActionEvent e) {
        int selectedRow = tblHistorial.getSelectedRow();
        if (selectedRow < 0) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione un turno para ver detalles");
            return;
        }

        int modelRow = tblHistorial.convertRowIndexToModel(selectedRow);
        Integer turnoId = (Integer) tableModel.getValueAt(modelRow, 0);

        try {
            CajaTurno turno = cajaService.findById(turnoId);
            if (turno != null) {
                mostrarDetallesTurno(turno);
            } else {
                com.kiosco.ui.soporte.Avisos.error(this, "No se encontró el turno seleccionado");
            }
        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los detalles del turno", ex);
        }
    }

    /**
     * Muestra el detalle de un turno con el mismo componente (ResumenTurnoPanel)
     * que usa el cierre de caja, más las observaciones si las tiene.
     * Reutilizar el panel evita que el detalle y el cierre muestren cifras distintas.
     * Las observaciones suelen traer, p. ej., la diferencia que dejó escrita el cierre.
     */
    private void mostrarDetallesTurno(CajaTurno turno) throws SQLException {
        JPanel contenido = new JPanel(new BorderLayout(0, 8));
        contenido.add(new ResumenTurnoPanel(turno, cajaService.resumirTurno(turno), null),
            BorderLayout.CENTER);

        String obs = turno.getObservaciones();
        if (obs != null && !obs.trim().isEmpty()) {
            javax.swing.JTextArea txt = new javax.swing.JTextArea(obs.trim(), 3, 30);
            txt.setEditable(false);
            txt.setLineWrap(true);
            txt.setWrapStyleWord(true);
            txt.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Observaciones"),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
            txt.setBackground(contenido.getBackground());
            contenido.add(txt, BorderLayout.SOUTH);
        }

        JOptionPane.showMessageDialog(this, contenido,
            "Turno #" + turno.getId() + " — " + turno.getEstado(),
            JOptionPane.PLAIN_MESSAGE);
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
                    if (!isSelected) label.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                } else if (value instanceof BigDecimal) {
                    label.setText(com.kiosco.util.Formato.moneda((BigDecimal) value));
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
                    if (!isSelected) label.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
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
                    if (!isSelected) label.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                } else {
                    BigDecimal diferencia = (BigDecimal) value;
                    label.setText(com.kiosco.util.Formato.moneda(diferencia));
                    if (!isSelected) {
                        int signo = diferencia.signum();
                        label.setForeground(signo > 0 ? new java.awt.Color(0, 128, 0)
                                          : signo < 0 ? new java.awt.Color(200, 0, 0)
                                                      : java.awt.Color.BLACK);
                    }
                }
            }

            return component;
        }
    }

    /**
     * Pinta el estado del turno como etiqueta de color: ABIERTO en el color de activo,
     * CERRADO en neutro, cualquier otro valor en blanco y negro.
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
                    label.setText(EstadoCaja.ABIERTO);
                    label.setBackground(com.kiosco.ui.soporte.Theme.BADGE_ACTIVE_BG);
                    label.setForeground(com.kiosco.ui.soporte.Theme.BADGE_ACTIVE_TEXT);
                } else if (EstadoCaja.CERRADO.equals(estado)) {
                    // CERRADO es el estado normal de un turno terminado, no un problema:
                    // por eso usa un color neutro. La diferencia de caja ya tiene su
                    // propio color en la columna "Diferencia".
                    label.setText(EstadoCaja.CERRADO);
                    label.setBackground(com.kiosco.ui.soporte.Theme.BADGE_NEUTRAL_BG);
                    label.setForeground(com.kiosco.ui.soporte.Theme.BADGE_NEUTRAL_TEXT);
                } else {
                    label.setBackground(java.awt.Color.WHITE);
                    label.setForeground(java.awt.Color.BLACK);
                }

                label.setOpaque(true);
            }

            return component;
        }
    }
}
