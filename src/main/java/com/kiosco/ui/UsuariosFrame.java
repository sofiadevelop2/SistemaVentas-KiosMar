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
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;

public class UsuariosFrame extends JInternalFrame {
    
    private final UsuarioService usuarioService;
    private Usuario usuarioActual;
    
    private JTable table;
    private JLabel lblResumen;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    private JButton btnEliminar;
    private JButton btnResetPassword; // Botón extra para usuarios
    
    public UsuariosFrame(Usuario usuario) {
        super("Gestión de Usuarios", true, true, true, true);
        this.usuarioService = new UsuarioService();
        this.usuarioActual = usuario;
        initializeComponents();
        setupLayout();
        setupEvents();
        
        SwingUtilities.invokeLater(this::loadUsuarios);
    }
    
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
        // FIX 3: ocultar columna ID (sigue accesible en el modelo)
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
                            c.setBackground(new Color(255, 240, 240)); // Rojo suave
                            c.setForeground(Color.GRAY);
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
        table.getColumnModel().getColumn(5).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());

        // Anchos
        int[] widths = {40, 100, 100, 150, 150, 80};
        for(int i=0; i<widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        
        txtBuscar = new JTextField(20);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        
        // Sin botón "Editar": se edita con doble clic en la fila. Existía el campo
        // y se lo habilitaba en updateButtons(), pero nunca se agregó a pBtns.
        btnNuevo = new JButton("Nuevo Usuario");
        btnEliminar = new JButton("Eliminar");
        btnResetPassword = new JButton("Reset Pass");
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createTitledBorder("Búsqueda"));
        pSearch.add(new JLabel("Filtrar:"));
        pSearch.add(txtBuscar);
        pSearch.add(btnBuscar);
        pSearch.add(btnLimpiar);
        pSearch.add(chkMostrarInactivos);
        
        JPanel pBtns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pBtns.add(btnNuevo);
        pBtns.add(btnEliminar);
        JLabel hintUsr = new JLabel("  (doble clic en una fila para editar)");
        hintUsr.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        pBtns.add(hintUsr);
        pBtns.add(new JLabel("|"));
        pBtns.add(btnResetPassword);
        
        JPanel top = new JPanel(new BorderLayout());
        top.add(pSearch, BorderLayout.NORTH);
        top.add(pBtns, BorderLayout.CENTER);
        
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);

        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(lblResumen, BorderLayout.SOUTH);
    }
    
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
    
    private void loadUsuarios() {
        try {
            String filtro = txtBuscar.getText().trim();
            List<Usuario> lista;
            
            if(filtro.isEmpty()) lista = usuarioService.findAll();
            else lista = usuarioService.findByFiltro(filtro); // Implementado en DAO/Service
            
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

            // Acá el desglose útil es por rol: saber cuántos administradores hay
            // es justamente lo que uno viene a controlar a esta pantalla.
            StringBuilder roles = new StringBuilder();
            for (java.util.Map.Entry<String, Integer> e : porRol.entrySet()) {
                if (roles.length() > 0) roles.append("   ·   ");
                roles.append(e.getKey().charAt(0)).append(e.getKey().substring(1).toLowerCase())
                     .append(": ").append(e.getValue());
            }
            lblResumen.setText(" Usuarios: " + tableModel.getRowCount()
                + (roles.length() > 0 ? "   |   " + roles : "")
                + (inactivos > 0 ? "   ·   Inactivos: " + inactivos : ""));
        } catch(SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los usuarios", ex);
        }
    }
    
    private void handleBuscar(ActionEvent e) { loadUsuarios(); }
    
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        UsuarioDialog dialog = new UsuarioDialog(parent, "Nuevo Usuario", null);
        dialog.setVisible(true);
        if(dialog.isConfirmed()) {
            try {
                usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
                loadUsuarios();
                JOptionPane.showMessageDialog(this, "Usuario creado exitosamente.");
            } catch(com.kiosco.constants.SinPermisoException ex) {
                com.kiosco.util.UiErrores.sinPermiso(this, ex);
            } catch(Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "crear el usuario", ex);
            }
        }
    }
    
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
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el usuario", ex);
        }
    }
    
    private void handleEliminar(ActionEvent e) {
        int row = table.getSelectedRow();
        if(row < 0) return;
        
        Integer id = (Integer)tableModel.getValueAt(table.convertRowIndexToModel(row), 0);
        String user = (String)tableModel.getValueAt(table.convertRowIndexToModel(row), 1);
        Boolean activo = (Boolean)tableModel.getValueAt(table.convertRowIndexToModel(row), 5);
        
        com.kiosco.util.DialogoBaja.Opcion opcion = com.kiosco.util.DialogoBaja.preguntar(
            this, "el usuario", user,
            "Solo se puede eliminar si no registró ventas, movimientos de caja ni auditoría.");

        try {
            if (opcion == com.kiosco.util.DialogoBaja.Opcion.DESACTIVAR) {
                usuarioService.toggleActivo(id, false, usuarioActual);
                loadUsuarios();
            } else if (opcion == com.kiosco.util.DialogoBaja.Opcion.ELIMINAR) {
                usuarioService.delete(id, usuarioActual);
                loadUsuarios();
            }
        } catch(com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede eliminar", JOptionPane.WARNING_MESSAGE);
        } catch(Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "eliminar el usuario", ex);
        }
    }

    /**
     * Resetea la contraseña del usuario seleccionado.
     *
     * Antes le pedía al admin que TIPEARA la contraseña nueva en un
     * JOptionPane.showInputDialog — o sea: en un campo de texto visible, elegida
     * por una persona (con lo que eso implica: "1234", el nombre del local), y sin
     * marcar que hubiera que cambiarla después. Ahora la genera el sistema con
     * SecureRandom, queda marcada como "debe cambiarse" y el próximo login del
     * usuario fuerza el cambio antes de dejarlo entrar.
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
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "resetear la contrasena", ex);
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
        campo.setFont(new java.awt.Font("Monospaced", java.awt.Font.BOLD, 18));
        campo.setHorizontalAlignment(JTextField.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("<html>Contraseña temporal para <b>" + username + "</b>:</html>"),
                  BorderLayout.NORTH);
        panel.add(campo, BorderLayout.CENTER);
        panel.add(new JLabel("<html><i>Anotala o copiala ahora: no se vuelve a mostrar.<br>"
                + "El usuario deberá cambiarla al entrar.</i></html>"), BorderLayout.SOUTH);

        JOptionPane.showMessageDialog(this, panel, "Contraseña temporal generada",
            JOptionPane.INFORMATION_MESSAGE);
        campo.setText("");   // no queda en memoria del componente tras cerrar
    }
    
    private void updateButtons() {
        boolean sel = table.getSelectedRow() >= 0;
        btnEliminar.setEnabled(sel);
        btnResetPassword.setEnabled(sel);
    }
}