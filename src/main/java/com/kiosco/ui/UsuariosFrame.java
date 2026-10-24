package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;

/**
 * Pantalla interna de gestión de usuarios: listado con búsqueda, alta, edición
 * (doble clic), baja y reseteo de contraseña, restringida a quien tenga permiso.
 *
 * <ul>
 *   <li>Qué se ve: tabla con usuario, rol, nombre, email y estado (activo/inactivo). Los
 *       inactivos se ocultan salvo que se tilde "Mostrar Inactivos", y se pintan en
 *       tono rojizo. Al pie, un resumen con el total y la cantidad por rol.</li>
 *   <li>Acciones: buscar por texto, "Nuevo Usuario" (abre {@link UsuarioDialog}), edición
 *       con doble clic en la fila, "Eliminar" (desactivar o eliminar) y "Reset Pass".</li>
 *   <li>Permiso: el menú principal solo muestra la entrada si el usuario tiene
 *       {@code USUARIOS_GESTION}. Además, cada operación de escritura vuelve a exigirlo en
 *       {@code UsuarioService}; si falta se muestra el aviso de falta de permiso.</li>
 *   <li>Las reglas de negocio (no cambiarse el propio rol, no eliminarse a sí mismo, no
 *       eliminar a quien tiene historial, política de contraseñas, auditoría) están en
 *       el service; esta pantalla solo las dispara y muestra el resultado.</li>
 *   <li>Baja: desactivar es una baja lógica (el usuario no puede entrar pero conserva su
 *       historial); eliminar borra el registro y solo se permite si no tiene ventas,
 *       movimientos de caja ni auditoría.</li>
 * </ul>
 */
public class UsuariosFrame extends JInternalFrame {
    
    /** Acceso a las operaciones sobre usuarios; controla permisos y registra la auditoría. */
    private final UsuarioService usuarioService;
    /** Quien está operando la pantalla; se pasa al service como autor y para controlar permisos. */
    private Usuario usuarioActual;
    
    private JTable table;
    /** Línea al pie con el total de usuarios, el desglose por rol y la cantidad de inactivos. */
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();
    /** Datos de la tabla; la columna 0 (ID) está oculta pero se lee para saber qué usuario es. */
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    private JButton btnEliminar;
    private JButton btnResetPassword; // Botón para resetear la contraseña del usuario seleccionado
    
    /**
     * Crea la ventana. La primera carga de datos se difiere con {@code invokeLater} para
     * que se haga recién cuando la ventana ya está armada, en el hilo de la interfaz
     * gráfica (EDT, el único hilo donde se pueden tocar los componentes Swing).
     *
     * @param usuario el usuario que inició sesión
     */
    public UsuariosFrame(Usuario usuario) {
        super("Gestión de Usuarios", true, true, true, true);
        this.usuarioService = new UsuarioService();
        this.usuarioActual = usuario;
        initializeComponents();
        setupLayout();
        setupEvents();
        
        SwingUtilities.invokeLater(this::loadUsuarios);
    }
    
    /**
     * Crea la tabla, sus renderers (objetos que dibujan las celdas) y los controles.
     * La columna Estado guarda un booleano (activo o no) y se muestra como etiqueta
     * coloreada; la columna ID se esconde con ancho cero pero sigue en el modelo.
     */
    private void initializeComponents() {
        tableModel = new DefaultTableModel() {
            @Override public boolean isCellEditable(int row, int col) { return false; }
            @Override public Class<?> getColumnClass(int col) { 
                return col == 5 ? Boolean.class : String.class; // Columna 5 es Activo
            }
        };
        
        table = new JTable(tableModel);
        // Columnas: 0:ID, 1:Usuario, 2:Rol, 3:Nombre Completo, 4:Email, 5:Estado
        String[] cols = {"ID", "Usuario", "Rol", "Nombre", "Email", "Estado"};
        for(String c : cols) tableModel.addColumn(c);
        // Se oculta la columna ID; sigue disponible en el modelo
        javax.swing.table.TableColumn colIdUsr = table.getColumnModel().getColumn(0);
        colIdUsr.setMinWidth(0); colIdUsr.setMaxWidth(0); colIdUsr.setPreferredWidth(0); colIdUsr.setWidth(0);
        // --- RENDERER GENERAL (tinte tenue de filas inactivas; la col Estado usa el badge) ---
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer(){
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
                if(!isSel && col != 5) {
                    try {
                        int modelRow = table.convertRowIndexToModel(row);
                        Boolean activo = (Boolean)tableModel.getValueAt(modelRow, 5);
                        if(!activo) {
                            c.setBackground(com.kiosco.ui.soporte.Theme.FILA_INACTIVA);
                            c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                        } else {
                            c.setBackground(Color.WHITE);
                            c.setForeground(Color.BLACK);
                        }
                    } catch (Exception e) { c.setBackground(Color.WHITE); }
                }
                return c;
            }
        });

        // Tema AMELIA: badge (solo texto negrita+color) en la columna Estado
        table.getColumnModel().getColumn(5).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer());

        // Anchos
        int[] widths = {40, 100, 100, 150, 150, 80};
        for(int i=0; i<widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        
        txtBuscar = new JTextField(20);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        
        // No hay botón "Editar": la edición se hace con doble clic en la fila.
        btnNuevo = new JButton("Nuevo Usuario");
        btnEliminar = new JButton("Eliminar");
        btnResetPassword = new JButton("Reset Pass");
    }
    
    /** Ubica la búsqueda y los botones arriba, la tabla (con mensaje cuando está vacía) en el centro y el resumen abajo. */
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4)); // sin marco con título, como los demás listados
        pSearch.add(new JLabel("Filtrar:"));
        pSearch.add(txtBuscar);
        pSearch.add(btnBuscar);
        pSearch.add(btnLimpiar);
        pSearch.add(chkMostrarInactivos);
        
        JPanel pBtns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pBtns.add(btnNuevo);
        pBtns.add(btnEliminar);
        JLabel hintUsr = new JLabel("  (doble clic en una fila para editar)");
        hintUsr.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
        pBtns.add(hintUsr);
        pBtns.add(javax.swing.Box.createHorizontalStrut(12));
        pBtns.add(btnResetPassword);
        
        JPanel top = new JPanel(new BorderLayout());
        top.add(pSearch, BorderLayout.NORTH);
        top.add(pBtns, BorderLayout.CENTER);
        
        add(top, BorderLayout.NORTH);
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(table,
            "No hay usuarios para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"Nuevo Usuario\""), BorderLayout.CENTER);

        add(barraResumen, BorderLayout.SOUTH);
    }
    
    /**
     * Conecta los controles. Buscar, Enter en el cuadro de texto y tildar "Mostrar
     * Inactivos" recargan la lista. Los botones Eliminar y Reset Pass se habilitan según
     * la selección, y el doble clic en una fila abre la edición.
     */
    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            loadUsuarios();
        });
        txtBuscar.addActionListener(this::handleBuscar);
        chkMostrarInactivos.addActionListener(e -> loadUsuarios());
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEliminar.addActionListener(this::handleEliminar);
        btnResetPassword.addActionListener(this::handleResetPassword);
        
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if(e.getClickCount() == 2) handleEditar(null);
            }
        });
    }
    
    /**
     * Recarga la tabla y el resumen del pie.
     *
     * <ol>
     *   <li>Trae todos los usuarios, o los que coinciden con el texto de búsqueda.</li>
     *   <li>Si "Mostrar Inactivos" no está tildado, descarta los inactivos (el filtro
     *       se aplica aquí, en pantalla, no en la consulta).</li>
     *   <li>Llena la tabla y cuenta usuarios por rol e inactivos.</li>
     *   <li>Arma el texto del resumen. El nombre del rol se muestra con solo la primera
     *       letra en mayúscula.</li>
     * </ol>
     * Si falla la lectura se informa el error. Un usuario sin rol se muestra como "-".
     */
    private void loadUsuarios() {
        try {
            String filtro = txtBuscar.getText().trim();
            List<Usuario> lista;
            
            if(filtro.isEmpty()) lista = usuarioService.findAll();
            else lista = usuarioService.findByFiltro(filtro); // DAO = clase de acceso a datos
            
            if(!chkMostrarInactivos.isSelected()) {
                lista = lista.stream().filter(Usuario::isActivo).collect(Collectors.toList());
            }
            
            tableModel.setRowCount(0);
            int activos = 0, inactivos = 0;
            java.util.Map<String, Integer> porRol = new java.util.LinkedHashMap<>();
            for(Usuario u : lista) {
                tableModel.addRow(new Object[]{
                    u.getId(), u.getUsername(),
                    u.getRol() != null ? u.getRol().getNombre() : "-",
                    u.getNombre() + " " + u.getApellido(),
                    u.getEmail(), u.isActivo()
                });
                if (u.isActivo()) activos++; else inactivos++;
                String rol = u.getRol() != null ? u.getRol().getNombre() : "Sin rol";
                porRol.merge(rol, 1, Integer::sum);
            }

            // El desglose útil es por rol: saber cuántos administradores hay es lo
            // que se controla en esta pantalla.
            int total = tableModel.getRowCount();
            java.util.List<String> partes = new java.util.ArrayList<>();
            partes.add(total + (total == 1 ? " usuario" : " usuarios"));
            for (java.util.Map.Entry<String, Integer> e : porRol.entrySet()) {
                partes.add(e.getKey().charAt(0) + e.getKey().substring(1).toLowerCase()
                    + ": " + e.getValue());
            }
            if (inactivos > 0) partes.add(inactivos + (inactivos == 1 ? " inactivo" : " inactivos"));
            barraResumen.setDatos(partes.toArray(new String[0]));
        } catch(SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los usuarios", ex);
        }
    }
    
    private void handleBuscar(ActionEvent e) { loadUsuarios(); }
    
    /**
     * Alta de un usuario. Abre {@link UsuarioDialog} (modal); si se confirma, pide al
     * service guardarlo con la contraseña ingresada. El service hashea la contraseña,
     * valida duplicados y registra la auditoría. Si falta el permiso se muestra el aviso
     * correspondiente; cualquier otro error se informa como falla de la operación.
     */
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        UsuarioDialog dialog = new UsuarioDialog(parent, "Nuevo Usuario", null);
        dialog.setVisible(true);
        if(dialog.isConfirmed()) {
            try {
                usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
                loadUsuarios();
                com.kiosco.ui.soporte.Avisos.exito(this, "Usuario creado exitosamente.");
            } catch(com.kiosco.constants.SinPermisoException ex) {
                com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
            } catch(Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "crear el usuario", ex);
            }
        }
    }
    
    /**
     * Edición del usuario de la fila seleccionada (se llama con doble clic).
     * Vuelve a leer el usuario de la base por id para editar datos actuales, abre el
     * diálogo y, si se confirma, guarda con contraseña vacía, lo que significa
     * "mantener la contraseña actual". Las reglas de cambio de rol las aplica el
     * service y se informan como error de operación.
     */
    private void handleEditar(ActionEvent e) {
        int row = table.getSelectedRow();
        if(row < 0) return;
        Integer id = (Integer)tableModel.getValueAt(table.convertRowIndexToModel(row), 0);
        try {
            Usuario u = usuarioService.findById(id);
            Window parent = SwingUtilities.getWindowAncestor(this);
            UsuarioDialog dialog = new UsuarioDialog(parent, "Editar Usuario", u);
            dialog.setVisible(true);
            if(dialog.isConfirmed()) {
                // En edición el diálogo no pide contraseña → getPasswordIngresado() viene
                // vacío y el Service mantiene el hash existente sin tocarlo.
                usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
                loadUsuarios();
            }
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el usuario", ex);
        }
    }
    
    /**
     * Baja del usuario seleccionado. Pregunta con {@code DialogoBaja} si se quiere
     * desactivar, eliminar definitivamente o cancelar.
     * <ul>
     *   <li>Desactivar: baja lógica; el usuario conserva su historial pero no puede entrar.</li>
     *   <li>Eliminar: borra el registro; el service lo rechaza (IllegalStateException) si es
     *       el propio usuario o si tiene ventas, caja o auditoría. Ese mensaje es una regla
     *       de negocio y se muestra tal cual, no como falla del sistema.</li>
     * </ul>
     * Cancelar o cerrar el diálogo no hace nada.
     */
    private void handleEliminar(ActionEvent e) {
        int row = table.getSelectedRow();
        if(row < 0) return;
        
        Integer id = (Integer)tableModel.getValueAt(table.convertRowIndexToModel(row), 0);
        String user = (String)tableModel.getValueAt(table.convertRowIndexToModel(row), 1);
        Boolean activo = (Boolean)tableModel.getValueAt(table.convertRowIndexToModel(row), 5);
        
        com.kiosco.ui.soporte.DialogoBaja.Opcion opcion = com.kiosco.ui.soporte.DialogoBaja.preguntar(
            this, "el usuario", user,
            "Solo se puede eliminar si no registró ventas, movimientos de caja ni auditoría.");

        try {
            if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.DESACTIVAR) {
                usuarioService.toggleActivo(id, false, usuarioActual);
                loadUsuarios();
            } else if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.ELIMINAR) {
                usuarioService.delete(id, usuarioActual);
                loadUsuarios();
            }
        } catch(com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch(Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "eliminar el usuario", ex);
        }
    }

    /**
     * Resetea la contraseña del usuario seleccionado.
     *
     * La contraseña nueva no la elige una persona: la genera el sistema con
     * SecureRandom (evita claves predecibles como "1234"), queda marcada como
     * "debe cambiarse" y el próximo inicio de sesión del usuario fuerza el cambio
     * antes de permitirle entrar.
     *
     * La temporal se muestra una sola vez, para que el admin se la dicte al usuario.
     * No se deja en ningún campo editable ni se escribe en la auditoría (el registro
     * guarda que hubo un reseteo, no la contraseña).
     */
    private void handleResetPassword(ActionEvent e) {
        int row = table.getSelectedRow();
        if (row < 0) return;
        Integer id = (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), 0);
        String username = String.valueOf(tableModel.getValueAt(table.convertRowIndexToModel(row), 1));

        int confirma = JOptionPane.showConfirmDialog(this,
            "Se va a generar una contraseña temporal para \"" + username + "\".\n\n" +
            "La contraseña actual dejará de funcionar y el usuario tendrá que\n" +
            "elegir una nueva la próxima vez que entre.\n\n¿Continuar?",
            "Resetear contraseña", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirma != JOptionPane.YES_OPTION) return;

        try {
            String temporal = usuarioService.resetearPassword(id, usuarioActual);
            mostrarPasswordTemporal(username, temporal);
            loadUsuarios();
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.ui.soporte.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "resetear la contrasena", ex);
        }
    }

    /**
     * Muestra la contraseña temporal una única vez. Se usa un JTextField no editable
     * en vez de un simple mensaje para que el admin pueda seleccionarla y copiarla
     * sin transcribirla a mano (una temporal mal dictada es un llamado al soporte).
     */
    private void mostrarPasswordTemporal(String username, String temporal) {
        JTextField campo = new JTextField(temporal);
        campo.setEditable(false);
        campo.setFont(com.kiosco.ui.soporte.Theme.FONT_MONO_GRANDE);
        campo.setHorizontalAlignment(JTextField.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("<html>Contraseña temporal para <b>"
                + com.kiosco.util.Formato.htmlSeguro(username) + "</b>:</html>"),
                  BorderLayout.NORTH);
        panel.add(campo, BorderLayout.CENTER);
        panel.add(new JLabel("<html><i>Anotala o copiala ahora: no se vuelve a mostrar.<br>"
                + "El usuario deberá cambiarla al entrar.</i></html>"), BorderLayout.SOUTH);

        JOptionPane.showMessageDialog(this, panel, "Contraseña temporal generada",
            JOptionPane.INFORMATION_MESSAGE);
        campo.setText("");   // no queda en memoria del componente tras cerrar
    }
    
    /** Habilita Eliminar y Reset Pass solo cuando hay una fila seleccionada. */
    private void updateButtons() {
        boolean sel = table.getSelectedRow() >= 0;
        btnEliminar.setEnabled(sel);
        btnResetPassword.setEnabled(sel);
    }
}