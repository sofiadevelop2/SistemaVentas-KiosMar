package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.util.List;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.util.ValidationUtils;

public class UsuarioDialog extends JDialog {
    
    private JTextField txtUsername;
    private JTextField txtNombre;
    private JTextField txtApellido;
    private JTextField txtEmail;
    private JPasswordField txtPassword;
    private JPasswordField txtConfirmPassword;
    private JComboBox<Rol> cmbRol;
    private JCheckBox chkActivo;
    
    private JButton btnGuardar;
    private JButton btnLimpiar;
    
    private final UsuarioService usuarioService;
    private Usuario usuario;
    private boolean confirmed = false;
    private boolean isEditMode = false;

    /**
     * Contraseña tipeada en el alta, en texto plano y SOLO en memoria del diálogo.
     * NO se escribe en la entidad Usuario: hashear es responsabilidad de
     * UsuarioService.save(Usuario, String, Usuario). Queda en cadena vacía en modo
     * edición (el formulario ni siquiera muestra los campos de contraseña al editar),
     * y el Service interpreta vacío como "no cambiar la contraseña".
     */
    private String passwordIngresado = "";
    
    public UsuarioDialog(Window parent, String title, Usuario usuario) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.usuario = usuario;
        this.isEditMode = (usuario != null);
        this.usuarioService = new UsuarioService();
        
        initializeComponents();
        setupLayout();
        loadData();
        
        pack();
        setLocationRelativeTo(parent);
    }
    
    private void initializeComponents() {
        txtUsername = new JTextField(20);
        txtNombre = new JTextField(20);
        txtApellido = new JTextField(20);
        txtEmail = new JTextField(25);
        
        txtPassword = new JPasswordField(20);
        txtConfirmPassword = new JPasswordField(20);
        
        cmbRol = new JComboBox<>();
        chkActivo = new JCheckBox("Activo");
        chkActivo.setSelected(true);
        
        btnGuardar = new JButton("Guardar");
        // "Limpiar Campos" y no "Cancelar", igual que Productos y Proveedores:
        // para salir está la X de la ventana.
        btnLimpiar = new JButton("Limpiar Campos");
        
        // Cargar roles
        try {
            List<Rol> roles = usuarioService.findAllRoles();
            for(Rol r : roles) cmbRol.addItem(r);
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "los roles", e);
        }

        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());
    }

    /** Deja el formulario en blanco, listo para cargar otro usuario. */
    private void limpiarCampos() {
        txtUsername.setText("");
        txtNombre.setText("");
        txtApellido.setText("");
        txtEmail.setText("");
        txtPassword.setText("");
        txtConfirmPassword.setText("");
        if (cmbRol.getItemCount() > 0) cmbRol.setSelectedIndex(0);
        chkActivo.setSelected(true);
        txtUsername.requestFocus();
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5,5,5,5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        
        int y=0;
        // Username
        g.gridx=0; g.gridy=y; pForm.add(new JLabel("Usuario (*):"), g);
        g.gridx=1; pForm.add(txtUsername, g); y++;
        
        // Passwords (Solo si es nuevo)
        if(!isEditMode) {
            g.gridx=0; g.gridy=y; pForm.add(new JLabel("Contraseña (*):"), g);
            g.gridx=1; pForm.add(txtPassword, g); y++;
            
            g.gridx=0; g.gridy=y; pForm.add(new JLabel("Repetir (*):"), g);
            g.gridx=1; pForm.add(txtConfirmPassword, g); y++;
        }
        
        // Datos personales
        g.gridx=0; g.gridy=y; pForm.add(new JLabel("Nombre (*):"), g);
        g.gridx=1; pForm.add(txtNombre, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(new JLabel("Apellido (*):"), g);
        g.gridx=1; pForm.add(txtApellido, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(new JLabel("Email (*):"), g);
        g.gridx=1; pForm.add(txtEmail, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(new JLabel("Rol (*):"), g);
        g.gridx=1; pForm.add(cmbRol, g); y++;
        
        g.gridx=1; g.gridy=y; pForm.add(chkActivo, g);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
    }
    
    private void loadData() {
        if(isEditMode) {
            txtUsername.setText(usuario.getUsername());
            txtNombre.setText(usuario.getNombre());
            txtApellido.setText(usuario.getApellido());
            txtEmail.setText(usuario.getEmail());
            chkActivo.setSelected(usuario.isActivo());
            
            if(usuario.getRol() != null) {
                for(int i=0; i<cmbRol.getItemCount(); i++) {
                    if(cmbRol.getItemAt(i).getId().equals(usuario.getRol().getId())) {
                        cmbRol.setSelectedIndex(i);
                        break;
                    }
                }
            }
        }
    }
    
    private void handleGuardar(ActionEvent e) {
        try {
            validar();
            
            if(usuario == null) usuario = new Usuario();
            
            usuario.setUsername(txtUsername.getText().trim());
            usuario.setNombre(txtNombre.getText().trim());
            usuario.setApellido(txtApellido.getText().trim());
            usuario.setEmail(txtEmail.getText().trim());
            usuario.setRol((Rol)cmbRol.getSelectedItem());
            usuario.setActivo(chkActivo.isSelected());
            
            if(!isEditMode) {
                // Se guarda aparte, no en la entidad: el hasheo BCrypt lo hace el Service.
                passwordIngresado = new String(txtPassword.getPassword());
            }

            confirmed = true;
            dispose();
        } catch(IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        }
    }
    
    private void validar() {
        String username = txtUsername.getText().trim();
        String nombre = txtNombre.getText().trim();
        String apellido = txtApellido.getText().trim();
        String email = txtEmail.getText().trim();
        
        // 1. Campos obligatorios
        ValidationUtils.validarObligatorio(username, "Usuario");
        ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(apellido, "Apellido");
        
        // 2. Validar formato username
        ValidationUtils.validarUsername(username, "Usuario");
        
        // 3. Validar rol seleccionado
        if (cmbRol.getSelectedItem() == null) {
            throw new IllegalArgumentException("Debe seleccionar un Rol.");
        }
        
        // 4. Email obligatorio + formato
        ValidationUtils.validarObligatorio(email, "Email");
        ValidationUtils.validarEmail(email, "Email");
        
        // 5. Validar contraseñas solo para usuarios nuevos
        if (!isEditMode) {
            String p1 = new String(txtPassword.getPassword());
            String p2 = new String(txtConfirmPassword.getPassword());
            
            ValidationUtils.validarObligatorio(p1, "Contraseña");
            ValidationUtils.validarLongitudMinima(p1, "Contraseña", 4);
            ValidationUtils.validarLongitudMaxima(p1, "Contraseña", 20);
            ValidationUtils.validarCamposIguales(p1, p2, "Contraseña", "Confirmación de Contraseña");
        }
    }
    
    public Usuario getUsuario() { return usuario; }

    /**
     * Contraseña en texto plano tipeada por el admin, para que el Service la hashee.
     * Cadena vacía si no se ingresó ninguna (siempre, en modo edición) → el Service
     * lo interpreta como "mantener la contraseña actual".
     */
    public String getPasswordIngresado() { return passwordIngresado; }

    public boolean isConfirmed() { return confirmed; }
}