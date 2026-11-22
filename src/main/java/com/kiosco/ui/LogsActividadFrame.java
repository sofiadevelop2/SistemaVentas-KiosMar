package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.constants.AccionAuditoria;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/**
 * Pantalla de logs de actividad (auditoría): la bitácora de quién hizo qué y cuándo en el
 * sistema. Sirve para revisar altas, bajas, cambios de contraseña, aperturas de caja, ventas, etc.,
 * y detectar acciones sospechosas o reconstruir qué pasó ante un faltante.
 *
 * Qué ve el usuario: una tabla con Usuario, Acción, Tabla, Detalle (una frase en castellano,
 * por ejemplo "Juan editó al cliente"), Datos (el texto crudo que dejó el service) y Fecha. Arriba
 * hay un buscador de texto libre y filtros por acción, usuario y rango de fechas (por defecto, los
 * último mes). Las filas de baja se pintan en rojo y las de contraseña en amarillo.
 *
 * Reglas:
 * - Permiso: AUDITORIA_VER. El menú de MainWindow solo muestra esta pantalla
 *   a quien lo tiene, y además AuditoriaService lo vuelve a verificar en cada consulta.
 * - El service devuelve como máximo AuditoriaService.MAX_LOGS registros (los más
 *   recientes); para ver registros más viejos se achica el rango de fechas.
 * - La pantalla es de solo lectura: nunca modifica la auditoría.
 *
 * Colabora con AuditoriaService (consulta de logs) y UsuarioService (lista de
 * usuarios para el filtro). Es un JInternalFrame: una ventana interna que vive dentro del
 * escritorio de MainWindow.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - LogsActividadFrame: Construye la pantalla y carga los registros del rango por defecto (último
 *   mes).
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Buscar, limpiar y cambiar un filtro recargan los datos; Enter en el texto
 *   también busca.
 * - cargarDatos (2 versiones): Recarga la tabla con el texto actual del campo de búsqueda y los
 *   filtros vigentes.
 * - contiene: Indica si campo contiene textoLower, sin distinguir mayúsculas.
 * - actualizarBotones: Deja habilitados los botones Buscar y Limpiar (no dependen de ninguna
 *   selección).
 * - buscarRegistros: Evento del botón Buscar (y de Enter en el campo de texto): recarga los datos.
 * - limpiarFiltros: Evento del botón Limpiar: borra texto y filtros, vuelve al rango por defecto y
 *   recarga.
 * - alCambiarFiltroDeAccion: Evento del combo de acción: recarga con el nuevo filtro.
 * - alCambiarFiltroDeUsuario: Evento del combo de usuario: recarga con el nuevo filtro.
 * - accionAmigable: Traduce los códigos genéricos INSERT/UPDATE/DELETE a Alta/Modificación/Baja
 *   para mostrarlos en el combo y en la columna Acción; cualquier otra acción se muestra tal cual.
 * - descripcionLegible: Arma una frase legible de lo ocurrido (por ejemplo, "Juan editó al
 *   cliente"), a partir del usuario y del código de la acción.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma toda la interfaz: búsqueda, filtros, tabla con orden y renderer,
 *   totales y eventos.
 * - configurarVentana: Título, tamaño y posición fija dentro de la ventana principal.
 * - armarFiltros: Arriba: búsqueda por texto y filtros de acción, usuario y rango de fechas.
 * - armarTabla: La tabla de registros, con columnas ocultas, colores por fila y orden por fecha.
 */
public class LogsActividadFrame extends JInternalFrame {

    // Índices de columna del modelo de la tabla (se usan para ocultar, ordenar y dar formato).
    private static final int COL_ID       = 0;
    private static final int COL_ACCION   = 2;
    private static final int COL_DETALLE  = 4;   // la frase legible
    private static final int COL_DATOS    = 5;   // el texto crudo del service
    private static final int COL_IP       = 6;
    private static final int COL_FECHA    = 7;
    /** Logger (registro de eventos) de la pantalla. */
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(LogsActividadFrame.class);
    
    /** Service de auditoría: busca los registros de actividad y las acciones distintas. */
    private final AuditoriaService auditoriaService;
    /** Service de usuarios, usado para poblar el filtro por usuario. */
    private final UsuarioService usuarioService;
    /** Usuario logueado; el service valida que pueda ver la auditoría. */
    private final Usuario usuarioActual;
    
    /** Tabla de registros y su modelo (no editable). */
    private JTable table;
    private DefaultTableModel tableModel;
    /** Texto libre a buscar en detalle, tabla, acción, usuario e IP. */
    private JTextField txtBuscar;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    /** Filtro por código de acción; el elemento null significa "Todas". */
    private JComboBox<String> cmbAccionFiltro;
    /** Filtro por usuario; el elemento null significa "Todos". */
    private JComboBox<Usuario> cmbUsuarioFiltro;
    /** Selectores de fecha del rango consultado (ambos días inclusive). */
    private JSpinner spnDesde;
    private JSpinner spnHasta;
    
  /**
   * Construye la pantalla y carga los registros del rango por defecto (último mes).
   *
   * @param usuarioActual usuario logueado; se pasa a los services para que verifiquen su permiso
   */
  public LogsActividadFrame(Usuario usuarioActual) {
        this.usuarioActual = usuarioActual;
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        
        construirPantalla();
        cargarDatos();
        actualizarBotones();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Buscar, limpiar y cambiar un filtro recargan los datos; Enter en el texto también busca. */
    private void conectarEventos() {
        btnBuscar.addActionListener(this::buscarRegistros);
        btnLimpiar.addActionListener(this::limpiarFiltros);
        cmbAccionFiltro.addActionListener(this::alCambiarFiltroDeAccion);
        cmbUsuarioFiltro.addActionListener(this::alCambiarFiltroDeUsuario);
        
        // Enter en el campo de texto también busca.
        txtBuscar.addActionListener(this::buscarRegistros);
    }

    /** Recarga la tabla con el texto actual del campo de búsqueda y los filtros vigentes. */
    private void cargarDatos() {
        cargarDatos(txtBuscar.getText());
    }
    
    /**
     * Consulta los registros del rango de fechas (con los filtros de acción y
     * usuario aplicados en la consulta) y luego filtra en memoria por el texto
     * libre. Avisa cuando el resultado llegó al tope de registros.
     *
     * Pasos: 1) leer filtros y fechas de la pantalla; 2) pedir los registros al service
     * (que verifica el permiso AUDITORIA_VER); 3) descartar los que no contienen el texto
     * buscado; 4) cargar cada fila con su frase legible; 5) actualizar el contador y el aviso de tope.
     *
     * Errores: un rango inválido (hasta anterior a desde) se informa como
     * advertencia de validación; un fallo de base de datos o la falta de permiso se informan con
     * los mensajes estándar de UiErrores.
     *
     * @param filtro texto libre (puede ser null o vacío, y no distingue mayúsculas)
     */
    private void cargarDatos(String filtro) {
        try {
            tableModel.setRowCount(0);

            String accionFiltro = (String) cmbAccionFiltro.getSelectedItem();
            Usuario usuarioFiltro = (Usuario) cmbUsuarioFiltro.getSelectedItem();
            String texto = (filtro != null) ? filtro.trim().toLowerCase() : "";

            LocalDate desde = Theme.spinnerDate(spnDesde);
            LocalDate hasta = Theme.spinnerDate(spnHasta);

            // Acción y usuario se filtran en la consulta (query), no en el bucle: si se
            // filtraran después del tope de filas, "buscar por acción" significaría
            // buscar solo entre los últimos MAX_LOGS registros y no en todo el rango.
            // El texto libre sí se filtra en memoria, porque no se puede indexar de forma simple.
            List<Auditoria> auditorias = auditoriaService.buscar(
                desde, hasta, accionFiltro,
                usuarioFiltro != null ? usuarioFiltro.getId() : null,
                usuarioActual);

            for (Auditoria auditoria : auditorias) {
                String nombreUsuario = (auditoria.getUsuario() != null)
                    ? auditoria.getUsuario().getNombreCompleto() : "(desconocido)";

                // Búsqueda de texto libre. Se mira el texto crudo del service (valores_nuevos, que es
                // lo que se ve en la columna Datos), la tabla, el código de acción, el usuario y la IP.
                // Ojo: la frase de la columna Detalle se arma a partir de la acción, por lo que se
                // encuentra buscando por esos mismos datos y no por las palabras de la frase.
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

        } catch (IllegalArgumentException ex) {
            // Rango inválido ('hasta' anterior a 'desde'): es una corrección del usuario, no una falla del sistema.
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.carga(this, "los logs de actividad", ex);
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        }
    }

    /**
     * Indica si campo contiene textoLower, sin distinguir mayúsculas.
     * Tolera null (devuelve false). textoLower ya debe venir en minúsculas.
     */
    private static boolean contiene(String campo, String textoLower) {
        return campo != null && campo.toLowerCase().contains(textoLower);
    }
    
    /** Deja habilitados los botones Buscar y Limpiar (no dependen de ninguna selección). */
    private void actualizarBotones() {
        btnBuscar.setEnabled(true);
        btnLimpiar.setEnabled(true);
    }
    
    /** Evento del botón Buscar (y de Enter en el campo de texto): recarga los datos. */
    private void buscarRegistros(ActionEvent e) {
        cargarDatos();
    }
    
    /** Evento del botón Limpiar: borra texto y filtros, vuelve al rango por defecto y recarga. */
    private void limpiarFiltros(ActionEvent e) {
        txtBuscar.setText("");
        cmbAccionFiltro.setSelectedItem(null);
        cmbUsuarioFiltro.setSelectedItem(null);
        // Vuelve al rango por defecto (el último mes), igual que HistorialVentasFrame.
        spnDesde.setValue(Date.from(LocalDate.now().minusMonths(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant()));
        spnHasta.setValue(new Date());
        cargarDatos();
    }
    
    /** Evento del combo de acción: recarga con el nuevo filtro. */
    private void alCambiarFiltroDeAccion(ActionEvent e) {
        cargarDatos();
    }
    
    /** Evento del combo de usuario: recarga con el nuevo filtro. */
    private void alCambiarFiltroDeUsuario(ActionEvent e) {
        cargarDatos();
    }
    
    /**
     * Traduce los códigos genéricos INSERT/UPDATE/DELETE a Alta/Modificación/Baja para mostrarlos en
     * el combo y en la columna Acción; cualquier otra acción se muestra tal cual. Es solo
     * presentación: el valor que se filtra y se guarda sigue siendo el código original.
     */
    private static String accionAmigable(String raw) {
        if (raw == null) return "";
        switch (raw) {
            case "INSERT": return "Alta";
            case "UPDATE": return "Modificación";
            case "DELETE": return "Baja";
            // Códigos con abreviaturas o en inglés: se les pone un nombre claro.
            case "CC_PAGO": return "Cobro de fiado";
            case "UPDATE_LIMITE_CC": return "Límite de fiado";
            case "ELIMINAR_CC": return "Eliminar cuenta de fiado";
            case "UPDATE_MASIVO": return "Actualización masiva de precios";
            case "DEVOLUCION_ITEM": return "Devolución de ítem";
            case "ERROR_TICKET": return "Error al imprimir ticket";
            case "CAMBIO_PASSWORD_PROPIA": return "Cambio de su contraseña";
            case "RESET_PASSWORD": return "Blanqueo de contraseña";
            case "RESET_PASSWORD_EMERGENCIA": return "Blanqueo de contraseña (emergencia)";
            case "INICIO_SESION": return "Inicio de sesión";
            case "CIERRE_SESION": return "Cierre de sesión";
            case "ACCESO_DENEGADO": return "Intento sin permiso";
            case "APERTURA_CAJA_NOTAS": return "Notas de apertura de caja";
            case "EXPORTAR_REPORTE_STOCK_CSV": return "Exportar stock (CSV)";
            case "EXPORTAR_REPORTE_STOCK_TXT": return "Exportar stock (TXT)";
            case "EXPORTAR_REPORTE_CSV": return "Exportar reporte (CSV)";
            // El resto, legible: sin guiones bajos y con mayúscula inicial ("REGISTRAR_COMPRA" -> "Registrar compra").
            default: return Theme.textoDeEstado(raw.replace('_', ' '));
        }
    }

    /**
     * Arma una frase legible de lo ocurrido (por ejemplo, "Juan editó al cliente"),
     * a partir del usuario y del código de la acción. Sirve para reconstruir
     * rápidamente quién hizo qué sin interpretar códigos como "EDITAR_CLIENTE".
     *
     * El código original se conserva en la columna "Acción" (que es la que se
     * usa para filtrar).
     *
     * @param registro registro de auditoría; si es null devuelve texto vacío
     * @return "quién" + "verbo de la acción", por ejemplo "Ana Pérez abrió la caja"
     */
    private static String descripcionLegible(Auditoria registro) {
        if (registro == null) return "";
        String quien = (registro.getUsuario() != null && registro.getUsuario().getNombreCompleto() != null)
            ? registro.getUsuario().getNombreCompleto() : "(usuario desconocido)";
        return quien + " " + AccionAuditoria.fraseDe(registro.getAccion(), registro.getTablaAfectada());
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /**
     * Arma toda la interfaz: búsqueda, filtros, tabla con orden y renderer, totales y eventos.
     * Los filtros de acción y de usuario se llenan con datos reales de la base (acciones
     * distintas ya registradas y usuarios existentes); si esa carga falla, la pantalla igual se
     * abre con el combo en "Todas" / "Todos".
     */
    private void construirPantalla() {
        configurarVentana();

        JPanel panelPrincipal = new JPanel(new BorderLayout());
        panelPrincipal.add(armarFiltros(), BorderLayout.NORTH);
        panelPrincipal.add(armarTabla(), BorderLayout.CENTER);
        add(panelPrincipal);

        conectarEventos();
    }

    /** Título, tamaño y posición fija dentro de la ventana principal. */
    private void configurarVentana() {
        setTitle("Logs de Actividad");
        setSize(1200, 700);
        setClosable(false);
        setMaximizable(false);
        setIconifiable(false);
        setResizable(false);
        setLocation(0, 0);
    }

    /** Arriba: búsqueda por texto y filtros de acción, usuario y rango de fechas. */
    private JPanel armarFiltros() {
        // Panel superior de búsqueda y filtros
        JPanel panelSuperior = new JPanel(new BorderLayout());
        
        // Panel de búsqueda
        JPanel panelBusqueda = FilaDeControles.panel();
        txtBuscar = new JTextField(20);
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        
        panelBusqueda.add(new JLabel("Buscar:"));
        panelBusqueda.add(txtBuscar);
        panelBusqueda.add(btnBuscar);
        panelBusqueda.add(btnLimpiar);
        
        // Panel de filtros
        JPanel panelFiltros = FilaDeControles.panel();
        
        // Filtro por acción
        cmbAccionFiltro = new JComboBox<>();
        cmbAccionFiltro.addItem(null); // Todas
        // Se puebla dinámicamente con los valores reales de la columna 'accion' (VARCHAR(50)).
        try {
            for (String accion : auditoriaService.getAccionesDistintas(usuarioActual)) {
                cmbAccionFiltro.addItem(accion);
            }
        } catch (SQLException ex) {
            log.warn("No se pudo poblar el filtro de acciones: {}", ex.getMessage(), ex);
            // Si falla la carga, el combo queda solo con "Todas" (null) y la pantalla igual se abre.
        } catch (SinPermisoException ex) {
            // No debería ocurrir en uso normal: MainWindow ya oculta este ítem del menú
            // lateral según el permiso AUDITORIA_VER. Si igual llega acá (defensa en
            // profundidad, es decir, una segunda barrera de seguridad), se avisa como
            // en el resto de la UI.
            UiErrores.sinPermiso(this, ex);
        }
        // Muestra etiquetas amigables (Alta/Modificación/Baja) sin cambiar el valor real que se filtra.
        cmbAccionFiltro.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                Component componente = super.getListCellRendererComponent(lista, valor, i, seleccionado, conFoco);
                setText(valor == null ? "Todas" : accionAmigable(valor.toString()));
                return componente;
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
            UiErrores.carga(this, "los usuarios del filtro", ex);
        }
        
        // Cada etiqueta se agrega junto a su combo, para que la fila las
        // muestre como "Acción: [combo] Usuario: [combo]".
        panelFiltros.add(new JLabel("Acción:"));
        panelFiltros.add(cmbAccionFiltro);
        panelFiltros.add(new JLabel("Usuario:"));
        panelFiltros.add(cmbUsuarioFiltro);

        // Rango de fechas: mismos helpers y mismo valor por defecto (el último mes) que
        // HistorialVentasFrame y MovimientosStockFrame, para mantener un criterio
        // único y no traer toda la tabla de auditoría.
        spnDesde = Theme.dateSpinner(LocalDate.now().minusMonths(1));
        spnHasta = Theme.dateSpinner(LocalDate.now());
        panelFiltros.add(new JLabel("Desde:"));
        panelFiltros.add(spnDesde);
        panelFiltros.add(new JLabel("Hasta:"));
        panelFiltros.add(spnHasta);

        panelSuperior.add(panelBusqueda, BorderLayout.NORTH);
        panelSuperior.add(panelFiltros, BorderLayout.CENTER);
        return panelSuperior;
    }

    /** La tabla de registros, con columnas ocultas, colores por fila y orden por fecha. */
    private JComponent armarTabla() {
        // Tabla
        tableModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            /**
             * La Fecha se guarda como LocalDateTime y no como texto, para que al
             * ordenar por fecha el orden sea cronológico (como texto
             * "dd/MM/yyyy HH:mm:ss" se ordenaría alfabéticamente, agrupando todos
             * los días 01 de cualquier mes y año).
             */
            @Override
            public Class<?> getColumnClass(int columna) {
                if (columna == COL_ID) return Integer.class;
                if (columna == COL_FECHA) return LocalDateTime.class;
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

        // Oculta la columna ID (sigue accesible en el modelo).
        TableColumn colIdLog = table.getColumnModel().getColumn(0);
        colIdLog.setMinWidth(0); colIdLog.setMaxWidth(0); colIdLog.setPreferredWidth(0); colIdLog.setWidth(0);
        TableColumn colIpLog = table.getColumnModel().getColumn(COL_IP); // la IP también se oculta: no aporta al usuario
        colIpLog.setMinWidth(0); colIpLog.setMaxWidth(0); colIpLog.setPreferredWidth(0); colIpLog.setWidth(0);

        // Anchos de columna: el Detalle es lo que se lee en esta pantalla, por eso es la más ancha.
        int[] anchos = {0, 140, 130, 100, 380, 240, 0, 150};
        for (int i = 0; i < anchos.length; i++) {
            if (anchos[i] > 0) table.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }

        // Un mismo renderer en TODAS las columnas: el color de la fila (baja,
        // cambio de contraseña) debe valer para la fila entera. Como Swing elige
        // el renderer según getColumnClass, sin esto la Fecha usaría otro renderer
        // y perdería el color.
        FilaLogRenderer rLog = new FilaLogRenderer();
        for (int i = 0; i < tableModel.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(rLog);
        }

        // Orden por columna. Es una de las tablas más largas del sistema, y ordenar
        // permite, por ejemplo, encontrar la última acción de un usuario. Con la
        // Fecha como LocalDateTime en el modelo, el orden por fecha es cronológico.
        TableRowSorter<DefaultTableModel> sorter =
            new TableRowSorter<>(tableModel);
        sorter.setComparator(COL_FECHA, (Comparator<LocalDateTime>) (x, y) -> {
            if (x == null && y == null) return 0;
            if (x == null) return -1;
            if (y == null) return 1;
            return x.compareTo(y);
        });
        // Por defecto, el registro más reciente arriba.
        sorter.setSortKeys(Collections.singletonList(
            new RowSorter.SortKey(COL_FECHA, SortOrder.DESCENDING)));
        table.setRowSorter(sorter);
        
        // Barra de desplazamiento de la tabla.
        JComponent scrollPane = Theme.tablaConEstadoVacio(table,
            "No hay registros de actividad",
            "Probá ampliar el rango de fechas o limpiar los filtros");
        scrollPane.setPreferredSize(new Dimension(1150, 450));
        return scrollPane;
    }

    /**
     * Da formato por columna (fecha, acción amigable, tooltip) y color a la fila
     * según la acción: rojo para las bajas y amarillo para los movimientos de
     * contraseña, que son lo que más interesa revisar en un registro de auditoría.
     *
     * Una fila seleccionada conserva los colores de selección de Swing, para que se vea cuál
     * está elegida. Para decidir el color se lee la acción del modelo (no de la vista), porque el
     * usuario puede haber reordenado la tabla.
     */
    private class FilaLogRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean sel,
                boolean foc, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, valor, sel, foc, row, col);
            int modelo = tabla.convertColumnIndexToModel(col);

            setToolTipText(null);
            setHorizontalAlignment(SwingConstants.LEFT);
            if (modelo == COL_FECHA) {
                setText(valor instanceof LocalDateTime
                    ? ((LocalDateTime) valor).format(fmt) : "");
            } else if (modelo == COL_ACCION) {
                setText(valor == null ? "" : accionAmigable(valor.toString()));
                setHorizontalAlignment(SwingConstants.CENTER);
            } else if (modelo == COL_DETALLE || modelo == COL_DATOS) {
                // Se muestra el texto completo al pasar el mouse, porque son las dos
                // columnas que suelen quedar cortadas. Mismo criterio que en Movimientos de Stock.
                String txt = valor == null ? "" : valor.toString();
                setToolTipText(txt.isBlank() ? null : txt);
            }

            if (!sel) {
                // Filas blancas: el color va solo en la columna Acción (misma regla que el resto del
                // sistema). Rojo para las bajas, ámbar para los cambios de contraseña.
                componente.setBackground(Theme.ROW_BACKGROUND);
                Object acc = tabla.getModel().getValueAt(tabla.convertRowIndexToModel(row), COL_ACCION);
                String accion = acc == null ? "" : acc.toString().toUpperCase();
                if (modelo == COL_ACCION && (accion.contains("ELIMINAR") || accion.equals("DELETE"))) {
                    componente.setForeground(Theme.BADGE_DANGER_TEXT);
                } else if (modelo == COL_ACCION && (accion.contains("RESET_PASSWORD") || accion.contains("CAMBIO_PASSWORD"))) {
                    componente.setForeground(Theme.BADGE_WARNING_TEXT);
                } else {
                    componente.setForeground(Theme.TEXT_PRIMARY);
                }
            }
            return componente;
        }
    }
}
