package com.kiosco.ui;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.PasswordPolicy;
import com.kiosco.util.ValidationUtils;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/**
 * Diálogo para dar de alta o editar un usuario del sistema (usuario, rol, datos
 * personales y, sólo en el alta, la contraseña), con validación de los campos.
 *
 * - Modo alta (se crea con usuario == null): pide usuario, contraseña y su
 *   repetición, nombre, apellido, email y rol. Modo edición (se recibe un
 *   Usuario): carga sus datos y no muestra los campos de contraseña; para
 *   cambiarla existe el reseteo de contraseña en UsuariosFrame.
 * - Es modal: bloquea el resto de la aplicación hasta que se guarda o se cierra con la X.
 * - Este diálogo solo valida el formato y reúne los datos; no guarda en la base.
 *   Quien lo abre (UsuariosFrame) lee isConfirmed(),
 *   getUsuario() y getPasswordIngresado() y llama a
 *   UsuarioService.save, que exige el permiso USUARIOS_GESTION,
 *   repite las validaciones, controla duplicados, aplica las reglas de cambio de
 *   rol, hashea la contraseña con BCrypt (algoritmo de hash con sal pensado para
 *   contraseñas) y registra la auditoría.
 * - Las validaciones del diálogo existen para dar un mensaje inmediato al usuario;
 *   la garantía final está en el service.
 * - Atajos: Alt+G guarda, Alt+L limpia los campos, Alt+V tilda "Activo" y cada campo
 *   tiene su letra subrayada (U usuario, C contraseña, R repetir, N nombre,
 *   A apellido, E email, O rol).
 *
 * Mapa del archivo, en el orden en que aparece:
 * - UsuarioDialog: ventana sobre la que se centra el diálogo.
 * LÓGICA (lo que hace la pantalla):
 * - limpiarCampos: Alta: deja el formulario en blanco.
 * - cargarDatos: En modo edición vuelca al formulario los datos del usuario y selecciona en el
 *   combo su rol actual (se busca por id porque son objetos distintos de la base).
 * - guardarUsuario: Acción del botón Guardar.
 * - validar: Comprueba el formulario en este orden y se detiene en el primer error.
 * - getUsuario: El usuario con los datos del formulario; solo es confiable si isConfirmed() es
 *   true.
 * - getPasswordIngresado: Contraseña en texto plano tipeada por el admin, para que el Service la
 *   hashee.
 * - isConfirmed: true si el usuario apretó Guardar con datos válidos; false si cerró el diálogo
 *   sin guardar.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los campos y botones, y carga los roles disponibles en el combo.
 * - ubicarComponentes: Acomoda el formulario en una grilla de dos columnas (etiqueta y campo).
 */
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
    
    /** Se usa solo para cargar la lista de roles del combo. */
    private final UsuarioService usuarioService;
    /** Usuario que se edita; en el alta empieza en null y se crea al guardar. */
    private Usuario usuario;
    /** Pasa a true solo si el usuario apretó Guardar y los datos son válidos. */
    private boolean confirmed = false;
    /** true cuando se recibió un usuario existente; decide si se piden contraseñas. */
    private boolean isEditMode = false;

    /**
     * Contraseña tipeada en el alta, en texto plano y SOLO en memoria del diálogo.
     * NO se escribe en la entidad Usuario: hashear es responsabilidad de
     * UsuarioService.save(Usuario, String, Usuario). Queda en cadena vacía en modo
     * edición (el formulario ni siquiera muestra los campos de contraseña al editar),
     * y el Service interpreta vacío como "no cambiar la contraseña".
     */
    private String passwordIngresado = "";
    
    /**
     * @param parent ventana sobre la que se centra el diálogo
     * @param title título de la ventana ("Nuevo Usuario" o "Editar Usuario")
     * @param usuario el usuario a editar, o null para crear uno nuevo
     */
    public UsuarioDialog(Window parent, String title, Usuario usuario) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.usuario = usuario;
        this.isEditMode = (usuario != null);
        this.usuarioService = new UsuarioService();
        
        construirPantalla();
        ubicarComponentes();
        cargarDatos();
        
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Alta: deja el formulario en blanco. Edición: descarta lo tipeado y vuelve a mostrar los
     * datos guardados del usuario; no se vacía porque un Guardar posterior sobrescribiría a ese
     * mismo usuario con otros datos. En ambos casos el objeto Usuario no cambia hasta guardar.
     */
    private void limpiarCampos() {
        if (isEditMode) {
            cargarDatos();
            txtUsername.requestFocus();
            return;
        }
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
    
    /**
     * En modo edición vuelca al formulario los datos del usuario y selecciona en el combo
     * su rol actual (se busca por id porque son objetos distintos de la base). En el
     * alta no hace nada: el formulario queda con "Activo" tildado por defecto.
     */
    private void cargarDatos() {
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
    
    /**
     * Acción del botón Guardar.
     *
     * - Valida el formulario; si algo está mal muestra el motivo y el diálogo sigue abierto.
     * - Copia los datos a la entidad Usuario (nueva en el alta), sin espacios
     *   sobrantes en los extremos.
     * - En el alta, guarda la contraseña escrita en un campo aparte (no en la entidad).
     * - Marca el diálogo como confirmado y lo cierra.
     * El guardado en la base lo hace quien abrió el diálogo, después de cerrarlo.
     */
    private void guardarUsuario(ActionEvent e) {
        // En el alta también son obligatorias la contraseña y su repetición.
        boolean completos = isEditMode
            ? Formularios.completos(this, txtUsername, txtNombre, txtApellido, cmbRol)
            : Formularios.completos(this, txtUsername, txtPassword, txtConfirmPassword, txtNombre,
                txtApellido, cmbRol);
        if (!completos) return;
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
                // Se guarda aparte y no en la entidad: el hash BCrypt lo calcula el Service.
                passwordIngresado = new String(txtPassword.getPassword());
            }

            confirmed = true;
            dispose();
        } catch(IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /**
     * Comprueba el formulario en este orden y se detiene en el primer error.
     * Lanza IllegalArgumentException con un mensaje listo para mostrar.
     * - Usuario, nombre y apellido obligatorios (nombre y apellido solo con letras).
     * - Formato del usuario (3 a 20 caracteres: letras, números y guión bajo).
     * - Rol elegido.
     * - Email opcional (el sistema no manda correos); si se carga, con formato válido.
     * - Solo en el alta: contraseña obligatoria, que cumpla la política
     *   (PasswordPolicy: largo mínimo, no ser el usuario ni una clave
     *   demasiado común) y que coincida con su repetición.
     */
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
        
        // 4. Email opcional (decisión de Sofia, igual que en UsuarioService); si viene, con formato
        if (!email.isEmpty()) ValidationUtils.validarEmail(email, "Email");
        
        // 5. Validar contraseñas solo para usuarios nuevos
        if (!isEditMode) {
            String password = new String(txtPassword.getPassword());
            String confirmacion = new String(txtConfirmPassword.getPassword());
            
            ValidationUtils.validarObligatorio(password, "Contraseña");
            PasswordPolicy.validar(password, txtUsername.getText().trim());
            ValidationUtils.validarCamposIguales(password, confirmacion, "Contraseña", "Confirmación de Contraseña");
        }
    }
    
    /** El usuario con los datos del formulario; solo es confiable si isConfirmed() es true. */
    public Usuario getUsuario() { return usuario; }

    /**
     * Contraseña en texto plano tipeada por el admin, para que el Service la hashee.
     * Cadena vacía si no se ingresó ninguna (siempre, en modo edición) → el Service
     * lo interpreta como "mantener la contraseña actual".
     */
    public String getPasswordIngresado() { return passwordIngresado; }

    /** true si el usuario apretó Guardar con datos válidos; false si cerró el diálogo sin guardar. */
    public boolean isConfirmed() { return confirmed; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /**
     * Crea los campos y botones, y carga los roles disponibles en el combo. Si no se
     * pueden leer los roles se muestra un aviso y el combo queda vacío; en ese caso
     * la validación impide guardar porque exige elegir un rol.
     */
    private void construirPantalla() {
        txtUsername = new JTextField(20);
        txtNombre = new JTextField(20);
        txtApellido = new JTextField(20);
        txtEmail = new JTextField(25);
        
        txtPassword = new JPasswordField(20);
        txtConfirmPassword = new JPasswordField(20);
        
        cmbRol = new JComboBox<>();
        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(KeyEvent.VK_V);
        chkActivo.setSelected(true);
        
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        // El botón es "Limpiar Campos" y no "Cancelar", igual que en Productos y
        // Proveedores: para salir se usa la X de la ventana.
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        
        // Carga los roles disponibles en el combo
        try {
            List<Rol> roles = usuarioService.findAllRoles();
            for(Rol rol : roles) cmbRol.addItem(rol);
        } catch (Exception e) {
            UiErrores.carga(this, "los roles", e);
        }

        btnGuardar.addActionListener(this::guardarUsuario);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // Teclado: Enter guarda, el cursor arranca en Usuario, y los campos se revisan al salir de ellos.
        Formularios.preparar(this, btnGuardar, txtUsername);
        Formularios.validarAlSalir(txtUsername, texto -> ValidationUtils.validarUsername(texto, "Usuario"));
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Nombre"));
        Formularios.validarAlSalir(txtApellido, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Apellido"));
        Formularios.validarAlSalir(txtEmail, texto -> { if (!texto.isEmpty()) ValidationUtils.validarEmail(texto, "Email"); });
    }
    
    /**
     * Acomoda el formulario en una grilla de dos columnas (etiqueta y campo). Las
     * etiquetas con "(*)" son obligatorias. Los campos de contraseña solo se agregan
     * en el alta.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5,5,5,5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        
        int y=0;
        // Username
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Usuario (*):", txtUsername, KeyEvent.VK_U), g);
        g.gridx=1; pForm.add(txtUsername, g); y++;
        
        // Passwords (Solo si es nuevo)
        if(!isEditMode) {
            g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Contraseña (*):", txtPassword, KeyEvent.VK_C), g);
            g.gridx=1; pForm.add(txtPassword, g); y++;
            
            g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Repetir (*):", txtConfirmPassword, KeyEvent.VK_R), g);
            g.gridx=1; pForm.add(txtConfirmPassword, g); y++;
        }
        
        // Datos personales
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N), g);
        g.gridx=1; pForm.add(txtNombre, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Apellido (*):", txtApellido, KeyEvent.VK_A), g);
        g.gridx=1; pForm.add(txtApellido, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Email:", txtEmail, KeyEvent.VK_E), g);
        g.gridx=1; pForm.add(txtEmail, g); y++;
        
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Rol (*):", cmbRol, KeyEvent.VK_O), g);
        g.gridx=1; pForm.add(cmbRol, g); y++;
        
        g.gridx=1; g.gridy=y; pForm.add(chkActivo, g);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
    }
}