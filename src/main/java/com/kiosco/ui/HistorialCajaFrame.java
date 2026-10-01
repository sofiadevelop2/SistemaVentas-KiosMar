package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;

import com.kiosco.model.CajaTurno;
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

public class HistorialCajaFrame extends JInternalFrame {

    // Índices de columna. Estaban escritos como números sueltos repartidos por
    // setupTable(); con el modelo tipado y el orden por columna hacen falta en
    // varios lugares a la vez y un número mal puesto tipa mal una columna entera.
    private static final int COL_ID          = 0;
    private static final int COL_OPERADOR    = 1;
    private static final int COL_APERTURA    = 2;
    private static final int COL_CIERRE      = 3;
    private static final int COL_MONTO_AP    = 4;
    private static final int COL_VENTAS      = 5;
    private static final int COL_RETIROS     = 6;
    private static final int COL_ESPERADO    = 7;
    private static final int COL_MONTO_CIE   = 8;
    private static final int COL_DIFERENCIA  = 9;
    private static final int COL_ESTADO      = 10;

    private final CajaService cajaService;

    private JTable tblHistorial;
    private DefaultTableModel tableModel;
    private TableRowSorter<DefaultTableModel> sorter;
    private JScrollPane scrollPane;
    private JButton btnVerDetalles;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    private JCheckBox chkSoloConDiferencia;
    /** Renglón de contexto: cuántos turnos y cuánto se vendió. */
    private JLabel lblResumenGeneral;
    /** Renglón de alerta: el arqueo. Es lo único que puede requerir una acción. */
    private JLabel lblTotalTurnos;

    public HistorialCajaFrame() {
        super("Historial de Caja", true, true, true, true);
        this.cajaService = new CajaService();

        initializeComponents();
        setupLayout();
        setupEvents();
        setupWindow();

        // Con el rango que muestran los spinners, NO con cargarHistorial() a secas.
        // Esa versión trae el historial entero, así que la pantalla abría diciendo
        // "Desde 26/07 Hasta 26/08" arriba y listando turnos de junio abajo, con el
        // total sin filtrar. Un filtro que se muestra pero no se aplica es peor que
        // no tener filtro: hace desconfiar de lo que la tabla dice.
        handleBuscar();
    }

    private void initializeComponents() {
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            /**
             * El modelo guarda VALORES, no texto: BigDecimal para la plata y
             * LocalDateTime para las fechas. Los renderers formatean al dibujar.
             *
             * No es cosmético, es lo que hace posible ordenar. Una columna de
             * String se ordena alfabéticamente, y ahí "$9,00" va después de
             * "$10,00" y "01/12/2025" antes que "05/03/2026". Con el tipo puesto,
             * el sorter compara BigDecimal contra BigDecimal.
             *
             * Además elimina la vuelta de parsear texto propio: el renderer de
             * Diferencia reconstruía el número con
             * {@code replace("$","").replace(",","")}, que en formato argentino
             * rompe de un millón para arriba y pintaba la celda de negro — las
             * diferencias más grandes eran las únicas sin color.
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
        scrollPane = new JScrollPane(tblHistorial);
        scrollPane.setPreferredSize(new Dimension(900, 400));

        setupTable();
        setupOrdenamiento();

        // Por defecto, el último mes: es lo que uno viene a mirar. El historial
        // completo sigue a un clic (Limpiar).
        spnDesde = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now().minusMonths(1));
        spnHasta = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now());

        chkSoloConDiferencia = new JCheckBox("Solo con diferencia");
        chkSoloConDiferencia.setToolTipText(
            "Deja solo los turnos cerrados cuyo arqueo no dio exacto");

        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        btnVerDetalles = new JButton("Ver Detalles");

        // Dos renglónes en vez de uno: el conteo de turnos y las diferencias de
        // arqueo iban en la misma línea, con el mismo peso y separados por barras.
        // Lo único que se viene a mirar acá es si algo no cuadró, y quedaba al
        // final, indistinguible del resto.
        lblResumenGeneral = new JLabel("Total de turnos: 0");
        lblResumenGeneral.setFont(new java.awt.Font("Arial", java.awt.Font.PLAIN, 12));
        lblResumenGeneral.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);

        lblTotalTurnos = new JLabel("Sin diferencias de arqueo");
        lblTotalTurnos.setFont(new java.awt.Font("Arial", java.awt.Font.BOLD, 13));
        lblTotalTurnos.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);
    }

    /**
     * Ordenar por cualquier columna, con la Diferencia como caso principal.
     *
     * Hasta ahora el turno con la peor diferencia estaba enterrado en el medio
     * entre turnos en cero; poder ordenar por esa columna es lo que convierte la
     * pantalla de log en herramienta de control.
     */
    private void setupOrdenamiento() {
        // Ordenar por una columna de plata es "mostrame primero lo más grande",
        // así que el PRIMER clic en esas columnas ordena descendente. Con el
        // comportamiento por defecto (ascendente) el primer clic en Diferencia
        // muestra los turnos más exactos arriba, que es lo contrario de para qué
        // uno hace clic ahí.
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

        // Los nulos son "lo más chico": en descendente quedan al fondo, que es
        // donde tiene que estar un turno abierto cuando uno busca la peor
        // diferencia. Sin comparador propio, el orden natural de Swing llama a
        // compareTo sobre el valor y revienta con NullPointerException apenas se
        // hace clic en el encabezado de una columna con turnos abiertos.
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

    private static boolean esColumnaDePlata(int col) {
        return col == COL_MONTO_AP || col == COL_VENTAS || col == COL_RETIROS
            || col == COL_ESPERADO || col == COL_MONTO_CIE || col == COL_DIFERENCIA;
    }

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
        panelResumen.add(lblTotalTurnos);

        JPanel panelSuperior = new JPanel(new BorderLayout());
        panelSuperior.add(panelFiltros, BorderLayout.NORTH);
        panelSuperior.add(panelResumen, BorderLayout.SOUTH);

        JPanel panelCentral = new JPanel(new BorderLayout());
        panelCentral.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));
        panelCentral.add(scrollPane, BorderLayout.CENTER);

        // Sin franja de botones abajo: "Cerrar" no tenía sentido en una pantalla
        // que el menú reemplaza entera, y "Ver Detalles" se mudó arriba, al lado
        // del filtro. El margen inferior ya lo pone panelCentral.
        add(panelSuperior, BorderLayout.NORTH);
        add(panelCentral, BorderLayout.CENTER);
    }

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
     * Carga la tabla con un rango de fechas.
     *
     * Se sacó la variante sin argumentos que traía TODO el historial: era la que
     * usaban la carga inicial y el botón Limpiar, y por eso la pantalla mostraba
     * un rango en los spinners y otro en la tabla. Ahora todo pasa por acá con
     * un rango explícito, así no queda ningún camino que ignore el filtro.
     */
    private void cargarHistorial(java.time.LocalDate desde, java.time.LocalDate hasta) {
        try {
            List<CajaTurno> turnos = cajaService.getHistorialTurnos(desde, hasta);

            tableModel.setRowCount(0);

            int totalTurnos = turnos.size();
            int turnosCerrados = 0;
            BigDecimal totalVentas = BigDecimal.ZERO;

            for (CajaTurno turno : turnos) {
                // Un turno ABIERTO todavía no tiene escritas monto_ventas/monto_retiros:
                // esas columnas se llenan recién al cerrar. Antes las mantenía un trigger
                // (con otra definición: contaba los INGRESO como ventas y dejaba los
                // PAGO_PROVEEDOR fuera de retiros), y ese trigger fue eliminado. Para el
                // turno abierto se calcula en vivo, con la misma fuente que usa el cierre;
                // para los cerrados se leen las columnas, que son el valor congelado y
                // correcto. Como mucho hay UN turno abierto, así que son 3 queries extra
                // en toda la tabla, no una por fila.
                boolean abierto = !EstadoCaja.CERRADO.equals(turno.getEstado());

                // Una sola pasada por turno. Antes esto llamaba a
                // calcularVentasEfectivo, calcularEgresos, calcularEfectivoEsperado
                // y calcularDiferencia por separado, y el esperado terminaba
                // calculándose dos veces por fila.
                CajaService.ResumenTurno res = cajaService.resumirTurno(turno);

                BigDecimal ventas   = abierto ? res.ventasEfectivo : turno.getMontoVentas();
                BigDecimal retiros  = abierto ? res.egresos        : turno.getMontoRetiros();

                // Esperado y Diferencia salen SIEMPRE del service, también con el turno
                // cerrado. getMontoEsperado() de la entidad hace apertura + monto_ventas −
                // monto_retiros, y monto_ventas solo cuenta VENTA_EFECTIVO: los INGRESO
                // manuales quedan afuera del esperado aunque sí sean plata en el cajón.
                // Eso hacía aparecer un sobrante inexistente en la columna Diferencia,
                // que además contradecía la diferencia real que cerrarCaja deja escrita en
                // observaciones. Medido: turno con caja exacta mostraba Diferencia $500.
                Object[] row = {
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
                };
                tableModel.addRow(row);

                if (!abierto) {
                    turnosCerrados++;
                    totalVentas = totalVentas.add(turno.getMontoVentas());
                }
            }

            // Cuántos turnos no cerraron exactos y cuál fue el peor, en vez de la
            // suma de las diferencias: ver CajaService.ResumenDiferencias.
            CajaService.ResumenDiferencias dif = cajaService.resumirDiferencias(turnos);

            String textoDif;
            if (!dif.hayDiferencias()) {
                textoDif = "Sin diferencias de arqueo";
            } else {
                textoDif = dif.conDiferencia + (dif.conDiferencia == 1
                        ? " turno con diferencia" : " turnos con diferencia")
                    + "   ·   la mayor: " + com.kiosco.util.Formato.moneda(dif.peorDiferencia)
                    + " (turno " + dif.peorTurnoId + ")";
            }

            lblResumenGeneral.setText(
                "Total de turnos: " + totalTurnos + " (" + turnosCerrados + " cerrados)"
              + "   ·   Ventas totales: " + com.kiosco.util.Formato.moneda(totalVentas));

            // El rojo aparece solo cuando hay algo que revisar; sin diferencias el
            // renglón queda del mismo gris que el de arriba y no pide atención.
            lblTotalTurnos.setText(textoDif);
            lblTotalTurnos.setForeground(dif.hayDiferencias()
                ? new java.awt.Color(200, 0, 0)
                : com.kiosco.util.Theme.TEXT_SECONDARY);

        } catch (IllegalArgumentException ex) {
            // Rango invertido: es una corrección del usuario, no una falla.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "Fechas", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "el historial de caja", ex);
        }
    }

    private void handleBuscar() {
        cargarHistorial(com.kiosco.util.Theme.spinnerDate(spnDesde),
                        com.kiosco.util.Theme.spinnerDate(spnHasta));
    }

    /**
     * "Limpiar" = ver todo el historial, y que los spinners lo digan.
     *
     * El "Desde" se pone en la fecha del turno más viejo en vez de dejarlo donde
     * estaba: si mostrara un mes y la tabla trajera cinco años, sería el mismo
     * desajuste que tenía la carga inicial, sólo que a un clic de distancia.
     */
    private void handleLimpiar() {
        try {
            ponerFecha(spnDesde, cajaService.fechaPrimerTurno());
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "la fecha del primer turno", ex);
            return;
        }
        ponerFecha(spnHasta, java.time.LocalDate.now());
        chkSoloConDiferencia.setSelected(false);
        aplicarFiltroDiferencia();
        tblHistorial.getRowSorter().setSortKeys(null);   // vuelve al orden de la consulta
        handleBuscar();                                  // el rango que quedó a la vista
    }

    private void ponerFecha(JSpinner spinner, java.time.LocalDate fecha) {
        spinner.setValue(java.util.Date.from(
            fecha.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
    }

    /**
     * "Solo con diferencia" filtra en memoria, no vuelve a consultar.
     *
     * Es un tilde que se prende y se apaga mientras se mira la misma tabla; ir a
     * la base en cada clic haría que parpadee sin ganar nada. El rango de fechas
     * sí consulta, porque ahí lo que cambia es qué filas existen.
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

    private void handleVerDetalles(ActionEvent e) {
        int selectedRow = tblHistorial.getSelectedRow();
        if (selectedRow < 0) {
            JOptionPane.showMessageDialog(this,
                "Seleccione un turno para ver detalles",
                "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int modelRow = tblHistorial.convertRowIndexToModel(selectedRow);
        Integer turnoId = (Integer) tableModel.getValueAt(modelRow, 0);

        try {
            CajaTurno turno = cajaService.findById(turnoId);
            if (turno != null) {
                mostrarDetallesTurno(turno);
            } else {
                JOptionPane.showMessageDialog(this,
                    "No se encontró el turno seleccionado",
                    "Error", JOptionPane.ERROR_MESSAGE);
            }
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los detalles del turno", ex);
        }
    }

    /**
     * El detalle de un turno, con el MISMO componente que usa el cierre de caja.
     *
     * Antes esto armaba un StringBuilder con \n y lo mandaba a un
     * showMessageDialog: las mismas cinco cifras que calcula el diálogo de
     * cierre, escritas de nuevo acá, y encima en un bloque de texto donde cada
     * importe arrancaba donde terminaba su etiqueta.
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

    /** Formatea la plata del modelo. Un null es "En curso", no $0,00. */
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
                    // Monto Cierre de un turno abierto: la plata todavía no se contó.
                    // Formato.moneda(null) daría "$0,00", que afirma algo falso.
                    label.setText("En curso");
                    if (!isSelected) label.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
                } else if (value instanceof BigDecimal) {
                    label.setText(com.kiosco.util.Formato.moneda((BigDecimal) value));
                }
            }

            return component;
        }
    }

    /** Fechas del modelo (LocalDateTime). Un null en Fecha Cierre es "Abierto". */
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
                    if (!isSelected) label.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
                } else if (value instanceof LocalDateTime) {
                    label.setText(((LocalDateTime) value).format(fmt));
                }
            }

            return component;
        }
    }

    /**
     * Formatea y colorea la diferencia a partir del BigDecimal del modelo.
     *
     * No parsea texto. La versión anterior guardaba el importe ya formateado y lo
     * volvía a convertir a número con {@code replace("$","").replace(",","")},
     * que en formato argentino ($1.234,50) produce basura: con un separador de
     * miles el número queda deformado pero el signo sobrevive y el color salía
     * bien de casualidad; con dos o más —de un millón para arriba— el parseo
     * lanza y la celda quedaba negra. Las dos peores diferencias del historial
     * eran justo las dos que se mostraban sin color.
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
                    // ni un faltante — no hay número que mostrar.
                    label.setText("En curso");
                    if (!isSelected) label.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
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
                    label.setBackground(new java.awt.Color(200, 255, 200));
                    label.setForeground(java.awt.Color.BLACK);
                } else if (EstadoCaja.CERRADO.equals(estado)) {
                    label.setText(EstadoCaja.CERRADO);
                    label.setBackground(new java.awt.Color(255, 200, 200));
                    label.setForeground(java.awt.Color.BLACK);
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
