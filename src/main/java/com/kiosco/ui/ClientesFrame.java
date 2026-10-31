package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.service.ClienteService;

/**
 * Ventana interna (dentro del escritorio de la aplicación) para administrar clientes: buscar,
 * crear, editar (doble clic) y dar de baja (desactivar o eliminar) o reactivar. Con "Mostrar
 * Inactivos" se listan sólo los clientes inactivos. Usa {@link ClienteService}.
 * <p>
 * Qué ve el usuario: una barra de búsqueda (por nombre, apellido, documento, email o teléfono),
 * la casilla "Mostrar Inactivos", los botones "Nuevo Cliente" y "Eliminar" (que pasa a ser
 * "Reactivar" al ver inactivos) y una tabla con los datos de contacto y el estado.
 * <p>
 * Reglas importantes:
 * <ul>
 *   <li>Se muestra en el menú a quien tiene el permiso {@code CLIENTES_GESTION}; el service vuelve a
 *       verificarlo al guardar, y exige {@code CLIENTES_ELIMINAR} para desactivar, reactivar o eliminar.</li>
 *   <li>Desactivar es una baja lógica (el cliente se conserva con sus ventas y su cuenta corriente,
 *       el fiado) y se rechaza si tiene deuda pendiente.</li>
 *   <li>Eliminar es un borrado definitivo, solo posible si el cliente nunca tuvo ventas ni
 *       movimientos de cuenta corriente.</li>
 *   <li>Las reglas las aplica el service; esta clase muestra su mensaje cuando rechaza la operación.</li>
 * </ul>
 * Alta y edición se hacen en {@link ClienteDialog}. EDT es el hilo de eventos de Swing: la carga
 * inicial se difiere con {@code invokeLater} para que la ventana aparezca antes de consultar la base.
 */
public class ClientesFrame extends JInternalFrame {

    /** Columna oculta con el id: es lo que identifica la fila, ya que el nombre puede repetirse. */
    private static final int COL_ID = 0;
    /** Última columna ("Estado"); existe sólo cuando no se está viendo el listado de inactivos. */
    private static final int COL_ESTADO = 7;

    /** Service con las reglas de clientes (permisos, validaciones, duplicados, bajas) y acceso a la base. */
    private final ClienteService clienteService;
    /** Usuario logueado; se pasa al service para verificar permisos y registrar la auditoría. */
    private final Usuario usuarioActual;

    private JTable table;
    /** Datos de la tabla (solo lectura); la columna ID va oculta. */
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    /** Cambia entre el listado de activos (por defecto) y el de inactivos. */
    private JCheckBox chkMostrarInactivos;
    /** Pie con la cantidad de clientes listados. */
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();

    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    /** Botón de baja: dice "Eliminar" con el listado de activos y "Reactivar" con el de inactivos. */
    private JButton btnAccionEstado;

    /**
     * @param usuarioActual usuario que opera la pantalla; el service verifica sus permisos en cada acción
     */
    public ClientesFrame(Usuario usuarioActual) {
        super("Gestión de Clientes", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.clienteService = new ClienteService();

        initComponents();
        setupEvents();

        SwingUtilities.invokeLater(this::loadData);
    }

    /**
     * Arma la pantalla como los demás listados: búsqueda arriba y, debajo, la barra con los
     * botones a la izquierda y el total a la derecha; el resto es la tabla.
     */
    private void initComponents() {
        setLayout(new BorderLayout());
        
        JPanel pTop = com.kiosco.ui.soporte.FilaDeControles.panel();
        pTop.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(20);
        pTop.add(txtBuscar);
        btnBuscar = new JButton("Buscar");
        pTop.add(btnBuscar);
        btnLimpiar = new JButton("Limpiar");
        pTop.add(btnLimpiar);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        pTop.add(chkMostrarInactivos);
        
        btnNuevo = new JButton("Nuevo Cliente");
        barraResumen.agregarAccion(btnNuevo);
        btnAccionEstado = new JButton("Eliminar");
        barraResumen.agregarAccion(btnAccionEstado);
        JLabel hintCli = new JLabel("  (doble clic en una fila para editar)");
        hintCli.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
        barraResumen.agregarAccion(hintCli);
        
        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pTop, BorderLayout.NORTH);
        pNorth.add(barraResumen, BorderLayout.CENTER);
        add(pNorth, BorderLayout.NORTH);

        tableModel = new DefaultTableModel(0, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new ClienteColorRenderer()); 
        
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(table,
            "No hay clientes para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"Nuevo Cliente\""), BorderLayout.CENTER);
    }

    /** Conecta búsqueda, limpieza, alternancia de inactivos, botones y doble clic de edición. */
    private void setupEvents() {
        btnBuscar.addActionListener(e -> loadData());
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            loadData();
        });
        
        chkMostrarInactivos.addActionListener(e -> {
            loadData();
            if (chkMostrarInactivos.isSelected()) {
                btnAccionEstado.setText("Reactivar");
            } else {
                btnAccionEstado.setText("Eliminar");
            }
        });

        btnNuevo.addActionListener(e -> handleNuevo());
        btnAccionEstado.addActionListener(e -> handleAccionBoton());
        
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if(e.getClickCount() == 2) handleEditar();
            }
        });

        // Eliminar/Reactivar actúa sobre la fila elegida: gris hasta que haya una (igual en todas las pantallas).
        table.getSelectionModel().addListSelectionListener(e -> actualizarBotones());
        actualizarBotones();
    }

    /** Los botones que actúan sobre una fila solo se habilitan con una fila elegida. */
    private void actualizarBotones() {
        btnAccionEstado.setEnabled(table.getSelectedRow() >= 0);
    }

    /**
     * Recarga la tabla con los clientes que cumplen el estado elegido y el texto de búsqueda.
     * <p>
     * Con "Mostrar Inactivos" la tabla no lleva la columna "Estado" (todos son inactivos); con los
     * activos sí, para distinguir cada fila. Como las columnas cambian entre un modo y otro, se
     * reasignan en cada carga y se vuelve a ocultar el id. Si la consulta falla muestra el error.
     */
    private void loadData() {
        try {
            boolean mostrarSoloInactivos = chkMostrarInactivos.isSelected();
            List<Cliente> lista = clienteService.findByFiltroGlobal(txtBuscar.getText(), mostrarSoloInactivos);
            
            // La columna 0 es el ID y va oculta. Editar y eliminar buscan al cliente por id
            // y no por nombre: los clientes son únicos por nombre + apellido, no por nombre
            // ("Juan Pérez" y "Juan Gómez" conviven), así que buscar por nombre podría
            // afectar al cliente equivocado. Mismo criterio que UsuariosFrame.
            String[] cols = mostrarSoloInactivos ?
                new String[]{"ID", "Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección"} :
                new String[]{"ID", "Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección", "Estado"};

            tableModel.setColumnIdentifiers(cols);
            tableModel.setRowCount(0);

            for (Cliente c : lista) {
                if (mostrarSoloInactivos) {
                    tableModel.addRow(new Object[]{
                        c.getId(), c.getNombre(), c.getApellido(), c.getDocumento(),
                        c.getTelefono(), c.getEmail(), c.getDireccion()
                    });
                } else {
                    tableModel.addRow(new Object[]{
                        c.getId(), c.getNombre(), c.getApellido(), c.getDocumento(),
                        c.getTelefono(), c.getEmail(), c.getDireccion(),
                        c.isActivo()   // Boolean: el badge lo muestra como "Activo"/"Inactivo", igual que el resto
                    });
                }
            }

            ocultarColumnaId();
            if (!mostrarSoloInactivos) {
                table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(
                    com.kiosco.ui.soporte.Theme.badgeRenderer());
            }

        } catch (SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los clientes", ex);
        }
    }

    /** El id está en el modelo pero se oculta (ancho 0): no aporta al usuario, sólo identifica la fila. */
    private void ocultarColumnaId() {
        javax.swing.table.TableColumn col = table.getColumnModel().getColumn(COL_ID);
        col.setMinWidth(0);
        col.setMaxWidth(0);
        col.setPreferredWidth(0);
        col.setWidth(0);
    }

    /**
     * El id del cliente de la fila seleccionada, o null si no hay ninguna.
     *
     * Punto único donde se resuelve "qué fila eligió el usuario", compartido por
     * editar y eliminar. {@code convertRowIndexToModel} es necesario porque la vista
     * puede estar ordenada distinto que el modelo.
     */
    private Integer idSeleccionado() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), COL_ID);
    }

    /**
     * Acción de "Nuevo Cliente": abre el diálogo con un cliente vacío y, si se confirma, lo guarda
     * con el service (permiso, formato, duplicados y auditoría) y recarga la tabla.
     */
    private void handleNuevo() {
        Cliente nuevo = new Cliente();
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                clienteService.save(dialog.getCliente(), usuarioActual);
                com.kiosco.ui.soporte.Avisos.exito(this, "Cliente guardado.");
                loadData();
            } catch (Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el cliente", ex);
            }
        }
    }

    /**
     * Acción de doble clic sobre una fila: relee el cliente de la base por id, abre el diálogo con
     * sus datos y guarda si se confirma. Si el cliente ya no existe, avisa y no hace nada.
     */
    private void handleEditar() {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Cliente c = clienteService.findById(id);

            if (c == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró el cliente.");
                return;
            }

            ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Editar Cliente", c);
            dialog.setVisible(true);
            
            if (dialog.isConfirmed()) {
                clienteService.save(dialog.getCliente(), usuarioActual);
                com.kiosco.ui.soporte.Avisos.exito(this, "Cambios guardados.");
                loadData();
            }
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el cliente", ex);
        }
    }

    /**
     * Acción del botón de baja, que depende de qué listado se está viendo.
     * <ul>
     *   <li>Listado de inactivos: reactiva al cliente seleccionado.</li>
     *   <li>Listado de activos: pregunta si desactivarlo o eliminarlo definitivamente. El service
     *       rechaza desactivar con deuda pendiente y eliminar con historial de ventas o de cuenta corriente.</li>
     * </ul>
     * El rechazo por una regla de negocio (IllegalStateException) se muestra como advertencia con el
     * mensaje del service; cualquier otro error se informa como falla de la operación.
     */
    private void handleAccionBoton() {
        Integer id = idSeleccionado();
        if (id == null) {
            com.kiosco.ui.soporte.Avisos.advertencia(this, "Seleccione un cliente.");
            return;
        }

        try {
            Cliente clienteSeleccionado = clienteService.findById(id);

            if (clienteSeleccionado == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró el cliente.");
                return;
            }

            // Nombre y apellido para el texto del diálogo (como el usuario reconoce al
            // cliente); la acción se hace por id.
            String nombre = (clienteSeleccionado.getNombre() + " "
                + (clienteSeleccionado.getApellido() != null
                    ? clienteSeleccionado.getApellido() : "")).trim();

            if (chkMostrarInactivos.isSelected()) {
                clienteService.cambiarEstado(id, true, usuarioActual);
                com.kiosco.ui.soporte.Avisos.exito(this, "Cliente Reactivado Exitosamente.");
                loadData();
            } else {
                com.kiosco.ui.soporte.DialogoBaja.Opcion opcion = com.kiosco.ui.soporte.DialogoBaja.preguntar(
                    this, "el cliente", nombre,
                    "Solo se puede eliminar si no tiene ventas ni movimientos de cuenta corriente.");

                if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.DESACTIVAR) {
                    clienteService.cambiarEstado(id, false, usuarioActual);
                    com.kiosco.ui.soporte.Avisos.exito(this, "Cliente enviado a Inactivos.");
                    loadData();
                } else if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.ELIMINAR) {
                    clienteService.deleteFisico(id, usuarioActual);
                    com.kiosco.ui.soporte.Avisos.exito(this, "Cliente eliminado permanentemente.");
                    loadData();
                }
            }
        } catch (IllegalStateException ex) {
            // Incumplimiento de una regla de negocio (p. ej. tiene ventas), no una falla del sistema: se muestra el mensaje tal cual.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "cambiar el estado del cliente", ex);
        }
    }

    /**
     * Pinta con tinte rojizo y texto gris las filas de clientes inactivos, para distinguirlas de un vistazo.
     * Con el listado de inactivos no hay columna "Estado" y todas las filas se pintan así; con el de
     * activos se mira el valor (activo sí/no) de la columna "Estado" de cada fila. Las filas seleccionadas conservan
     * el color de selección.
     */
    class ClienteColorRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            
            if (!isSelected) {
                int estadoColumn = chkMostrarInactivos.isSelected() ? -1 : COL_ESTADO;
                
                if (estadoColumn >= 0) {
                    Object estado = table.getValueAt(row, estadoColumn);
                    if (Boolean.FALSE.equals(estado)) {
                        c.setBackground(com.kiosco.ui.soporte.Theme.FILA_INACTIVA);
                        c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                    } else {
                        c.setBackground(com.kiosco.ui.soporte.Theme.ROW_BACKGROUND);
                        c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_PRIMARY);
                    }
                } else {
                    c.setBackground(com.kiosco.ui.soporte.Theme.FILA_INACTIVA);
                    c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                }
            }
            return c;
        }
    }
}