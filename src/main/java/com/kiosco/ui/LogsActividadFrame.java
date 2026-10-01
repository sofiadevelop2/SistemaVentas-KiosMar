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
    private static final int COL_ACCION   = 2;
    private static final int COL_DETALLE  = 4;   // la frase legible
    private static final int COL_DATOS    = 5;   // el texto crudo del service
    private static final int COL_IP       = 6;
    private static final int COL_FECHA    = 7;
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
        
        // Cada etiqueta pegada a SU combo: se agregaban los dos labels primero y
        // los dos combos después, y el FlowLayout los dejaba como
        // "Acción: Usuario: [combo] [combo]".
        panelFiltros.add(new JLabel("Acción:"));
        panelFiltros.add(cmbAccionFiltro);
        panelFiltros.add(new JLabel("Usuario:"));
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
        tableModel.addColumn("Detalle");   // qué pasó, en castellano
        tableModel.addColumn("Datos");     // lo que dejó el service, tal cual
        tableModel.addColumn("IP");
        tableModel.addColumn("Fecha");

        // FIX 3: ocultar columna ID (sigue accesible en el modelo)
        javax.swing.table.TableColumn colIdLog = table.getColumnModel().getColumn(0);
        colIdLog.setMinWidth(0); colIdLog.setMaxWidth(0); colIdLog.setPreferredWidth(0); colIdLog.setWidth(0);
        javax.swing.table.TableColumn colIpLog = table.getColumnModel().getColumn(COL_IP); // IP: no aporta al usuario
        colIpLog.setMinWidth(0); colIpLog.setMaxWidth(0); colIpLog.setPreferredWidth(0); colIpLog.setWidth(0);

        // El Detalle es lo que se viene a leer acá: se lleva el ancho.
        int[] anchos = {0, 140, 130, 100, 380, 240, 0, 150};
        for (int i = 0; i < anchos.length; i++) {
            if (anchos[i] > 0) table.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }

        // Un mismo renderer en TODAS las columnas: el color de la fila (baja,
        // cambio de contraseña) tiene que valer para la fila entera, y con el
        // modelo tipado Swing elige renderer por getColumnClass — la Fecha se
        // iría por otro lado y perdería el color.
        FilaLogRenderer rLog = new FilaLogRenderer();
        for (int i = 0; i < tableModel.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(rLog);
        }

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
                    descripcionLegible(auditoria),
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

    /**
     * Lo que pasó, en una frase. "EDITAR_CLIENTE" + "clientes" no se lee: se
     * descifra. Esta pantalla es la que se abre cuando algo no cuadra y hay que
     * reconstruir quién tocó qué, y el código de la acción obliga a traducir
     * mentalmente fila por fila.
     *
     * El código crudo sigue en la columna "Acción" (y es por donde se filtra),
     * así que esto agrega lectura sin sacar nada.
     */
    private static String descripcionLegible(Auditoria a) {
        if (a == null) return "";
        String quien = (a.getUsuario() != null && a.getUsuario().getNombreCompleto() != null)
            ? a.getUsuario().getNombreCompleto() : "(usuario desconocido)";
        String accion = a.getAccion() == null ? "" : a.getAccion().trim().toUpperCase();
        return quien + " " + fraseDeAccion(accion, a.getTablaAfectada());
    }

    /** El verbo de cada acción. Sin mapear, cae en el código con espacios. */
    private static String fraseDeAccion(String accion, String tabla) {
        switch (accion) {
            case "ABRIR_CAJA":              return "abrió la caja";
            case "CERRAR_CAJA":             return "cerró la caja";
            case "APERTURA_CAJA_NOTAS":     return "dejó una nota en la apertura de caja";
            case "CAMBIO_PASSWORD_PROPIA":  return "cambió su propia contraseña";
            case "RESET_PASSWORD":          return "blanqueó la contraseña de otro usuario";
            case "CAMBIO_ROL":              return "cambió el rol de un usuario";

            case "CREAR_PRODUCTO":          return "creó el producto";
            case "EDITAR_PRODUCTO":         return "editó el producto";
            case "ELIMINAR_PRODUCTO":       return "eliminó el producto";
            case "CREAR_CLIENTE":           return "creó el cliente";
            case "EDITAR_CLIENTE":          return "editó al cliente";
            case "ELIMINAR_CLIENTE":        return "eliminó al cliente";
            case "CREAR_CATEGORIA":         return "creó la categoría";
            case "EDITAR_CATEGORIA":        return "editó la categoría";
            case "ELIMINAR_CATEGORIA":      return "eliminó la categoría";
            case "CREAR_PROVEEDOR":         return "creó el proveedor";
            case "EDITAR_PROVEEDOR":        return "editó el proveedor";
            case "ELIMINAR_PROVEEDOR":      return "eliminó el proveedor";
            case "CREAR_USUARIO":           return "creó el usuario";
            case "EDITAR_USUARIO":          return "editó el usuario";
            case "ELIMINAR_USUARIO":        return "eliminó el usuario";

            case "UPDATE_LIMITE_CC":        return "cambió el límite de la cuenta corriente";
            case "ELIMINAR_CC":             return "eliminó la cuenta corriente";
            case "CC_PAGO":                 return "registró un pago en cuenta corriente";

            case "AJUSTE_STOCK":            return "ajustó el stock";
            case "UPDATE_MASIVO":           return "hizo una actualización masiva de productos";
            case "PROCESAR_VENTA":          return "registró una venta";
            case "DEVOLUCION_ITEM":         return "registró la devolución de un ítem";
            case "REGISTRAR_COMPRA":        return "registró una compra";
            case "CANCELAR_COMPRA":         return "canceló una compra";
            case "ERROR_TICKET":            return "no pudo imprimir un ticket";

            // Los genéricos del DAO no dicen sobre qué: ahí sí suma la tabla.
            case "INSERT":                  return "dio de alta un registro" + enTabla(tabla);
            case "UPDATE":                  return "modificó un registro" + enTabla(tabla);
            case "DELETE":                  return "dio de baja un registro" + enTabla(tabla);

            default:
                if (accion.isEmpty()) return "hizo una acción sin identificar" + enTabla(tabla);
                return accion.toLowerCase().replace("_", " ") + enTabla(tabla);
        }
    }

    private static String enTabla(String tabla) {
        return (tabla == null || tabla.isBlank()) ? "" : " en " + tabla;
    }

    /**
     * Formato por columna y color de fila por acción.
     *
     * Rojo para las bajas y amarillo para los movimientos de contraseña: son las
     * dos cosas que se buscan cuando se abre un log, y estaban al mismo tono que
     * el resto. El renderer anterior pintaba solo la celda de Acción, y con
     * códigos ("LOGIN", "CAJA_OPEN", "VENTA") que este sistema nunca escribe.
     */
    private class FilaLogRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                boolean foc, int row, int col) {
            Component c = super.getTableCellRendererComponent(t, v, sel, foc, row, col);
            int modelo = t.convertColumnIndexToModel(col);

            setToolTipText(null);
            setHorizontalAlignment(SwingConstants.LEFT);
            if (modelo == COL_FECHA) {
                setText(v instanceof java.time.LocalDateTime
                    ? ((java.time.LocalDateTime) v).format(fmt) : "");
            } else if (modelo == COL_ACCION) {
                setText(v == null ? "" : accionAmigable(v.toString()));
                setHorizontalAlignment(SwingConstants.CENTER);
            } else if (modelo == COL_DETALLE || modelo == COL_DATOS) {
                // El texto completo al pasar el mouse: son las dos columnas que
                // se cortan. Mismo criterio que en Movimientos de Stock.
                String txt = v == null ? "" : v.toString();
                setToolTipText(txt.isBlank() ? null : txt);
            }

            if (!sel) {
                Object acc = t.getModel().getValueAt(t.convertRowIndexToModel(row), COL_ACCION);
                String accion = acc == null ? "" : acc.toString().toUpperCase();
                if (accion.contains("ELIMINAR") || accion.equals("DELETE")) {
                    c.setBackground(com.kiosco.util.Theme.BADGE_DANGER_BG);
                    c.setForeground(com.kiosco.util.Theme.BADGE_DANGER_TEXT);
                } else if (accion.contains("RESET_PASSWORD") || accion.contains("CAMBIO_PASSWORD")) {
                    c.setBackground(com.kiosco.util.Theme.BADGE_WARNING_BG);
                    c.setForeground(com.kiosco.util.Theme.BADGE_WARNING_TEXT);
                } else {
                    c.setBackground(com.kiosco.util.Theme.CARD_WHITE);
                    c.setForeground(com.kiosco.util.Theme.TEXT_PRIMARY);
                }
            }
            return c;
        }
    }
}
