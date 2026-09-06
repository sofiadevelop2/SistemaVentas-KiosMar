package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.UsuarioService;

public class LogsActividadFrame extends JInternalFrame {

    private static final int COL_ID       = 0;
    private static final int COL_DETALLES = 4;
    private static final int COL_FECHA    = 6;
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(LogsActividadFrame.class);
    
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;
    private final Usuario usuarioActual;
    
    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JComboBox<String> cmbAccionFiltro;
    private JComboBox<Usuario> cmbUsuarioFiltro;
    private javax.swing.JSpinner spnDesde;
    private javax.swing.JSpinner spnHasta;
    private JLabel lblTotalRegistros;
    /** Aviso de resultado truncado; vacío cuando no se llegó al tope. */
    private JLabel lblTruncado;
    
  public LogsActividadFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        
        initComponents();
        cargarDatos();
        actualizarBotones();
    }
    
    private void initComponents() {
        setTitle("Logs de Actividad");
        setSize(1200, 700);
        setClosable(false);
        setMaximizable(false);
        setIconifiable(false);
        setResizable(false);
        setLocation(0, 0);
        
        JPanel panelPrincipal = new JPanel(new BorderLayout());
        
        // Panel superior de búsqueda y filtros
        JPanel panelSuperior = new JPanel(new BorderLayout());
        
        // Panel de búsqueda
        JPanel panelBusqueda = new JPanel(new FlowLayout());
        txtBuscar = new JTextField(20);
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        
        panelBusqueda.add(new JLabel("Buscar:"));
        panelBusqueda.add(txtBuscar);
        panelBusqueda.add(btnBuscar);
        panelBusqueda.add(btnLimpiar);
        
        // Panel de filtros
        JPanel panelFiltros = new JPanel(new FlowLayout());
        
        // Filtro por acción
        panelFiltros.add(new JLabel("Acción:"));
        cmbAccionFiltro = new JComboBox<>();
        cmbAccionFiltro.addItem(null); // Todas
        // Poblar dinámicamente con los valores reales de la columna 'accion' (ya VARCHAR(50)).
        try {
            for (String accion : auditoriaService.getAccionesDistintas()) {
                cmbAccionFiltro.addItem(accion);
            }
        } catch (SQLException ex) {
            log.warn("No se pudo poblar el filtro de acciones: {}", ex.getMessage(), ex);
            // Si falla la carga, el combo queda solo con "Todas" (null) — no rompe el arranque del frame.
        }
        // Muestra etiquetas amigables (Alta/Modificación/Baja) sin cambiar el valor real que se filtra.
        cmbAccionFiltro.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i, boolean s, boolean f) {
                Component c = super.getListCellRendererComponent(l, v, i, s, f);
                setText(v == null ? "Todas" : accionAmigable(v.toString()));
                return c;
            }
        });
        
        // Filtro por usuario
        panelFiltros.add(new JLabel("Usuario:"));
        cmbUsuarioFiltro = new JComboBox<>();
        cmbUsuarioFiltro.addItem(null); // Todos
        try {
            List<Usuario> usuarios = usuarioService.findAll();
            for (Usuario usuario : usuarios) {
                cmbUsuarioFiltro.addItem(usuario);
            }
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los usuarios del filtro", ex);
        }
        
        panelFiltros.add(cmbAccionFiltro);
        panelFiltros.add(cmbUsuarioFiltro);

        // Rango de fechas — mismos helpers y mismo default de 6 meses que
        // HistorialVentasFrame y MovimientosStockFrame, para no introducir un tercer
        // criterio distinto. Antes esta pantalla no tenía filtro de fecha y traía la
        // tabla de auditoría entera.
        spnDesde = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now().minusMonths(6));
        spnHasta = com.kiosco.util.Theme.dateSpinner(java.time.LocalDate.now());
        panelFiltros.add(new JLabel("Desde:"));
        panelFiltros.add(spnDesde);
        panelFiltros.add(new JLabel("Hasta:"));
        panelFiltros.add(spnHasta);
        
        panelSuperior.add(panelBusqueda, BorderLayout.NORTH);
        panelSuperior.add(panelFiltros, BorderLayout.CENTER);
        
        // Panel inferior con totales
        JPanel panelInferior = new JPanel(new FlowLayout(FlowLayout.LEFT));
        lblTotalRegistros = new JLabel("Registros mostrados: 0");
        lblTotalRegistros.setFont(new Font("Arial", Font.BOLD, 14));
        panelInferior.add(lblTotalRegistros);

        lblTruncado = new JLabel("");
        lblTruncado.setForeground(new Color(0xB8, 0x6A, 0x00));
        panelInferior.add(lblTruncado);
        
        // Tabla
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            /**
             * La Fecha va como LocalDateTime, no como texto.
             *
             * Con "dd/MM/yyyy HH:mm:ss" en el modelo, ordenar por fecha ordenaba
             * alfabéticamente: todos los días 01 juntos, de cualquier mes y año.
             * En la tabla más larga del sistema, y la que se mira justamente para
             * seguir una secuencia de acciones.
             */
            @Override
            public Class<?> getColumnClass(int c) {
                if (c == COL_ID) return Integer.class;
                if (c == COL_FECHA) return java.time.LocalDateTime.class;
                return String.class;
            }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        
        // Columnas
        tableModel.addColumn("ID");
        tableModel.addColumn("Usuario");
        tableModel.addColumn("Acción");
        tableModel.addColumn("Tabla");
        tableModel.addColumn("Detalles");
        tableModel.addColumn("IP");
        tableModel.addColumn("Fecha");

        // FIX 3: ocultar columna ID (sigue accesible en el modelo)
        javax.swing.table.TableColumn colIdLog = table.getColumnModel().getColumn(0);
        colIdLog.setMinWidth(0); colIdLog.setMaxWidth(0); colIdLog.setPreferredWidth(0); colIdLog.setWidth(0);
        javax.swing.table.TableColumn colIpLog = table.getColumnModel().getColumn(5); // IP: no aporta al usuario
        colIpLog.setMinWidth(0); colIpLog.setMaxWidth(0); colIpLog.setPreferredWidth(0); colIpLog.setWidth(0);

        // Render personalizado para acciones
        table.getColumnModel().getColumn(2).setCellRenderer(new AccionCellRenderer());
        table.getColumnModel().getColumn(COL_FECHA).setCellRenderer(new FechaLogRenderer());
        table.getColumnModel().getColumn(COL_DETALLES).setCellRenderer(new DetalleConTooltipRenderer());

        // Orden por columna. Es la tabla más larga del sistema (248 filas hoy) y
        // era la única sin ninguna forma de ordenar: para encontrar la última
        // acción de un usuario había que recorrerla a ojo.
        //
        // Con la Fecha como LocalDateTime en el modelo —no como texto— ordenar por
        // fecha da orden cronológico. Como texto "dd/MM/yyyy HH:mm:ss" ordenaba
        // alfabéticamente: todos los días 01 juntos, de cualquier mes y año.
        javax.swing.table.TableRowSorter<javax.swing.table.DefaultTableModel> sorter =
            new javax.swing.table.TableRowSorter<>(tableModel);
        sorter.setComparator(COL_FECHA, (java.util.Comparator<java.time.LocalDateTime>) (x, y) -> {
            if (x == null && y == null) return 0;
            if (x == null) return -1;
            if (y == null) return 1;
            return x.compareTo(y);
        });
        // La más reciente arriba: es el orden con el que uno entra a un log.
        sorter.setSortKeys(java.util.Collections.singletonList(
            new javax.swing.RowSorter.SortKey(COL_FECHA, javax.swing.SortOrder.DESCENDING)));
        table.setRowSorter(sorter);
        
        // Scroll para la tabla
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(1150, 450));
        
        // Agregar componentes al frame
        panelPrincipal.add(panelSuperior, BorderLayout.NORTH);
        panelPrincipal.add(scrollPane, BorderLayout.CENTER);
        panelPrincipal.add(panelInferior, BorderLayout.SOUTH);
        
        add(panelPrincipal);
        
        // Eventos
        btnBuscar.addActionListener(this::btnBuscarActionPerformed);
        btnLimpiar.addActionListener(this::btnLimpiarActionPerformed);
        cmbAccionFiltro.addActionListener(this::cmbAccionFiltroActionPerformed);
        cmbUsuarioFiltro.addActionListener(this::cmbUsuarioFiltroActionPerformed);
        
        // Enter para buscar
        txtBuscar.addActionListener(this::btnBuscarActionPerformed);
    }
    
    private void cargarDatos() {
        cargarDatos(txtBuscar.getText());
    }
    
    private void cargarDatos(String filtro) {
        try {
            tableModel.setRowCount(0);

            String accionFiltro = (String) cmbAccionFiltro.getSelectedItem();
            Usuario usuarioFiltro = (Usuario) cmbUsuarioFiltro.getSelectedItem();
            String texto = (filtro != null) ? filtro.trim().toLowerCase() : "";

            java.time.LocalDate desde = com.kiosco.util.Theme.spinnerDate(spnDesde);
            java.time.LocalDate hasta = com.kiosco.util.Theme.spinnerDate(spnHasta);

            // Acción y usuario van a la QUERY, no al bucle: si se filtraran acá, después
            // del tope de filas, "buscar por acción" pasaría a significar en silencio
            // "buscar entre los últimos MAX_LOGS" en vez de "en todo el rango". El texto
            // libre sí se filtra en memoria: no es indexable de forma simple.
            List<Auditoria> auditorias = auditoriaService.buscar(
                desde, hasta, accionFiltro,
                usuarioFiltro != null ? usuarioFiltro.getId() : null);

            boolean truncado = auditorias.size() >= AuditoriaService.MAX_LOGS;

            for (Auditoria auditoria : auditorias) {
                String nombreUsuario = (auditoria.getUsuario() != null)
                    ? auditoria.getUsuario().getNombreCompleto() : "(desconocido)";

                // Búsqueda de texto libre en cualquier campo (detalle, tabla, acción, usuario, IP)
                if (!texto.isEmpty()) {
                    boolean match =
                        contiene(auditoria.getValoresNuevos(), texto) ||
                        contiene(auditoria.getTablaAfectada(), texto) ||
                        contiene(auditoria.getAccion(), texto) ||
                        contiene(nombreUsuario, texto) ||
                        contiene(auditoria.getIpAddress(), texto);
                    if (!match) continue;
                }


                Object[] row = {
                    auditoria.getId(),
                    nombreUsuario,
                    auditoria.getAccion(),
                    auditoria.getTablaAfectada(),
                    auditoria.getValoresNuevos(),
                    auditoria.getIpAddress(),
                    auditoria.getFechaAccion()   // LocalDateTime: lo formatea el renderer
                };
                tableModel.addRow(row);
            }

            lblTotalRegistros.setText("Registros mostrados: " + tableModel.getRowCount());
            // El tope no es paginación: si el rango tiene más, se avisa y el usuario lo achica.
            lblTruncado.setText(truncado
                ? "   " + com.kiosco.util.Theme.AVISO + " Mostrando los " + AuditoriaService.MAX_LOGS + " más recientes del rango; "
                  + "puede haber más. Achicá el rango de fechas para verlos."
                : "");

        } catch (IllegalArgumentException ex) {
            // Rango inválido ('hasta' anterior a 'desde'): es un error del usuario, no del sistema.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los logs de actividad", ex);
        }
    }

    /** Contención de texto null-safe e insensible a mayúsculas. */
    private static boolean contiene(String campo, String textoLower) {
        return campo != null && campo.toLowerCase().contains(textoLower);
    }
    
    private void actualizarBotones() {
        // Los botones siempre están habilitados
        btnBuscar.setEnabled(true);
        btnLimpiar.setEnabled(true);
    }
    
    private void btnBuscarActionPerformed(ActionEvent e) {
        cargarDatos();
    }
    
    private void btnLimpiarActionPerformed(ActionEvent e) {
        txtBuscar.setText("");
        cmbAccionFiltro.setSelectedItem(null);
        cmbUsuarioFiltro.setSelectedItem(null);
        // Vuelve al rango por defecto (6 meses), igual que HistorialVentasFrame.
        spnDesde.setValue(java.util.Date.from(java.time.LocalDate.now().minusMonths(6)
            .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new java.util.Date());
        cargarDatos();
    }
    
    private void cmbAccionFiltroActionPerformed(ActionEvent e) {
        cargarDatos();
    }
    
    private void cmbUsuarioFiltroActionPerformed(ActionEvent e) {
        cargarDatos();
    }
    
    /** INSERT/UPDATE/DELETE → Alta/Modificación/Baja; el resto queda igual. */
    private static String accionAmigable(String raw) {
        if (raw == null) return "";
        switch (raw) {
            case "INSERT": return "Alta";
            case "UPDATE": return "Modificación";
            case "DELETE": return "Baja";
            default: return raw;
        }
    }

    // Renderer personalizado para mostrar colores según acción
    /** La fecha del modelo (LocalDateTime) con el formato de siempre. */
    private class FechaLogRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        @Override
        public java.awt.Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            java.awt.Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setText(v instanceof java.time.LocalDateTime ? ((java.time.LocalDateTime) v).format(fmt) : "");
            return comp;
        }
    }

    /**
     * El detalle completo al pasar el mouse.
     *
     * Es la columna que lleva el texto largo de cada accion (montos, ids, motivos)
     * y la que siempre se corta. Mismo criterio que en Movimientos de Stock.
     */
    private class DetalleConTooltipRenderer extends DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            java.awt.Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            String txt = v != null ? v.toString() : "";
            setToolTipText(txt.isBlank() ? null : txt);
            return comp;
        }
    }

    private class AccionCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, 
                boolean isSelected, boolean hasFocus, int row, int column) {
            
            Component component = super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);

            if (value instanceof String) setText(accionAmigable((String) value));

            if (!isSelected && value instanceof String) {
                String accion = (String) value;
                switch (accion) {
                    case "INSERT":
                        component.setBackground(new Color(200, 200, 255)); // Azul claro (alta)
                        break;
                    case "LOGIN":
                        component.setBackground(new Color(200, 255, 200)); // Verde claro
                        break;
                    case "LOGOUT":
                        component.setBackground(new Color(255, 255, 200)); // Amarillo claro
                        break;
                    case "CREATE":
                        component.setBackground(new Color(200, 200, 255)); // Azul claro
                        break;
                    case "UPDATE":
                        component.setBackground(new Color(255, 230, 200)); // Naranja claro
                        break;
                    case "DELETE":
                        component.setBackground(new Color(255, 200, 200)); // Rojo claro
                        break;
                    case "PASSWORD_RESET":
                        component.setBackground(new Color(255, 200, 255)); // Morado claro
                        break;
                    case "CAJA_OPEN":
                        component.setBackground(new Color(200, 255, 230)); // Verde agua
                        break;
                    case "CAJA_CLOSE":
                        component.setBackground(new Color(255, 200, 150)); // Naranja
                        break;
                    case "VENTA":
                        component.setBackground(new Color(230, 255, 200)); // Verde lima
                        break;
                    default:
                        component.setBackground(table.getBackground());
                }
                setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
            } else if (isSelected) {
                component.setBackground(table.getSelectionBackground());
                setForeground(table.getSelectionForeground());
            }
            
            return component;
        }
    }
}
