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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana para crear o editar un usuario: usuario, nombre, apellido, email, rol y "Activo".
// Ejemplo: "Nuevo Usuario" → lucia, Lucía Gómez, rol VENDEDOR, contraseña inicial → Guardar.
// - Al crear, pide la contraseña y su repetición. Al editar no se muestran (para cambiarla, el
//   botón "Reset Pass" de Usuarios).
// - La contraseña queda solo en memoria (passwordIngresado): la huella BCrypt la calcula
//   UsuarioService al guardar.
// No va a la base: lo guarda UsuariosFrame con UsuarioService (permiso, repetidos y Logs).
//
// Mapa del archivo:
// - UsuarioDialog: Abre la ventana.
// LÓGICA (lo que hace la pantalla):
// - limpiarCampos: Botón "Limpiar Campos".
// - cargarDatos: Al editar, pone los datos del usuario y elige su rol en la lista (se busca por
//   id).
// - guardarUsuario: Botón "Guardar".
// - validar: Revisa los campos en orden y para en el primer error.
// - getUsuario: El usuario con los datos cargados (sirve solo si isConfirmed() es true).
// - getPasswordIngresado: La contraseña escrita al crear, para que el service calcule su huella.
// - isConfirmed: true si se guardó; false si se cerró con la X.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los campos y botones y llena el combo de roles (ADMINISTRADOR,
//   ENCARGADO, VENDEDOR).
// - ubicarComponentes: Acomoda el formulario en una grilla de 2 columnas ("(*)" = obligatorio).
//
// Quién lo usa: UsuariosFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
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
    
    // Se usa solo para cargar la lista de roles del combo.
    private final UsuarioService usuarioService;
    // Usuario que se edita; en el alta empieza en null y se crea al guardar.
    private Usuario usuario;
    // Pasa a true solo si el usuario apretó Guardar y los datos son válidos.
    private boolean confirmed = false;
    // true cuando se recibió un usuario existente; decide si se piden contraseñas.
    private boolean isEditMode = false;

    // Contraseña tipeada en el alta, en texto plano y SOLO en memoria del diálogo.
    // NO se escribe en la entidad Usuario: hashear es responsabilidad de
    // UsuarioService.save(Usuario, String, Usuario). Queda en cadena vacía en modo
    // edición (el formulario ni siquiera muestra los campos de contraseña al editar),
    // y el Service interpreta vacío como "no cambiar la contraseña".
    private String passwordIngresado = "";
    
    // Abre la ventana. usuario = el que se edita, o null para uno nuevo.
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

    // Botón "Limpiar Campos". Al crear: deja todo en blanco. Al editar: vuelve a mostrar los datos
    // guardados (no lo vacía: un Guardar después le pondría otros datos a ese mismo usuario).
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
    
    // Al editar, pone los datos del usuario y elige su rol en la lista (se busca por id). Al crear no
    // hace nada ("Activo" ya viene tildado).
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
    
    // Botón "Guardar".
    // Ejemplo: contraseña "kiosco123" → "Esa contraseña es demasiado fácil de adivinar."
    // 1) Obligatorios (al crear, también la contraseña y su repetición); los vacíos, en rojo.
    // 2) Revisa todo (validar).
    // 3) Pasa los datos al objeto (si es nuevo, lo crea), sin espacios de más.
    // 4) Al crear, guarda la contraseña aparte (no en el objeto).
    // 5) Marca "confirmado" y cierra.
    private void guardarUsuario(ActionEvent e) {
        // 1) Obligatorios.
        boolean completos = isEditMode
            ? Formularios.completos(this, txtUsername, txtNombre, txtApellido, cmbRol)
            : Formularios.completos(this, txtUsername, txtPassword, txtConfirmPassword, txtNombre,
                txtApellido, cmbRol);
        if (!completos) return;
        try {
            // 2) Revisar.
            validar();
            
            // 3) Pasar al objeto.
            if(usuario == null) usuario = new Usuario();
            
            usuario.setUsername(txtUsername.getText().trim());
            usuario.setNombre(txtNombre.getText().trim());
            usuario.setApellido(txtApellido.getText().trim());
            usuario.setEmail(txtEmail.getText().trim());
            usuario.setRol((Rol)cmbRol.getSelectedItem());
            usuario.setActivo(chkActivo.isSelected());
            
            // 4) Contraseña aparte: la huella la calcula el service.
            if(!isEditMode) {
                passwordIngresado = new String(txtPassword.getPassword());
            }

            // 5) Listo.
            confirmed = true;
            dispose();
        } catch(IllegalArgumentException ex) {
            // Dato mal cargado: se muestra el motivo y la ventana sigue abierta.
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    // Revisa los campos en orden y para en el primer error.
    // 1) Usuario, nombre y apellido obligatorios (nombre y apellido, solo letras).
    // 2) Usuario: de 3 a 20 letras, números o _.
    // 3) Un rol elegido.
    // 4) Email opcional; si se carga, con su forma.
    // 5) Al crear: contraseña con las reglas de PasswordPolicy e igual a la repetición.
    private void validar() {
        String username = txtUsername.getText().trim();
        String nombre = txtNombre.getText().trim();
        String apellido = txtApellido.getText().trim();
        String email = txtEmail.getText().trim();
        
        // 1) Obligatorios.
        ValidationUtils.validarObligatorio(username, "Usuario");
        ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(apellido, "Apellido");
        
        // 2) Forma del usuario.
        ValidationUtils.validarUsername(username, "Usuario");
        
        // 3) Rol.
        if (cmbRol.getSelectedItem() == null) {
            throw new IllegalArgumentException("Debe seleccionar un Rol.");
        }
        
        // 4) Email, si se cargó.
        if (!email.isEmpty()) ValidationUtils.validarEmail(email, "Email");
        
        // 5) Contraseña, solo al crear.
        if (!isEditMode) {
            String password = new String(txtPassword.getPassword());
            String confirmacion = new String(txtConfirmPassword.getPassword());
            
            ValidationUtils.validarObligatorio(password, "Contraseña");
            PasswordPolicy.validar(password, txtUsername.getText().trim());
            ValidationUtils.validarCamposIguales(password, confirmacion, "Contraseña", "Confirmación de Contraseña");
        }
    }
    
    // El usuario con los datos cargados (sirve solo si isConfirmed() es true).
    public Usuario getUsuario() { return usuario; }

    // La contraseña escrita al crear, para que el service calcule su huella. Vacía al editar: el
    // service entiende "dejar la que tenía".
    public String getPasswordIngresado() { return passwordIngresado; }

    // true si se guardó; false si se cerró con la X.
    public boolean isConfirmed() { return confirmed; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Crea los campos y botones y llena el combo de roles (ADMINISTRADOR, ENCARGADO, VENDEDOR).
    // Si no se pueden leer los roles, avisa y el combo queda vacío: no se puede guardar sin elegir rol.
    // No hay "Cancelar" sino "Limpiar Campos" (como en Productos y Proveedores): para salir, la X.
    // Teclado: Enter guarda, el cursor arranca en Usuario y cada campo se revisa al salir de él.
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
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        
        // Los roles, en el combo.
        try {
            List<Rol> roles = usuarioService.findAllRoles();
            for(Rol rol : roles) cmbRol.addItem(rol);
        } catch (Exception e) {
            UiErrores.carga(this, "los roles", e);
        }

        btnGuardar.addActionListener(this::guardarUsuario);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // Teclado y revisión al salir de cada campo.
        Formularios.preparar(this, btnGuardar, txtUsername);
        Formularios.validarAlSalir(txtUsername, texto -> ValidationUtils.validarUsername(texto, "Usuario"));
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Nombre"));
        Formularios.validarAlSalir(txtApellido, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Apellido"));
        Formularios.validarAlSalir(txtEmail, texto -> { if (!texto.isEmpty()) ValidationUtils.validarEmail(texto, "Email"); });
    }
    
    // Acomoda el formulario en una grilla de 2 columnas ("(*)" = obligatorio).
    // Ejemplo (alta):
    //   Usuario (*): [rocio]
    //   Contraseña (*): [••••]   Repetir (*): [••••]     ← solo al crear uno nuevo
    //   Nombre (*): [Rocío]   Apellido (*): [Díaz]   Email: [...]   Rol (*): [Vendedor ▼]
    //   [x] Activo
    //   [Limpiar Campos] .......... [Guardar]
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5,5,5,5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        
        int y=0;
        // Usuario.
        g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Usuario (*):", txtUsername, KeyEvent.VK_U), g);
        g.gridx=1; pForm.add(txtUsername, g); y++;
        
        // Contraseñas (solo al crear uno nuevo).
        if(!isEditMode) {
            g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Contraseña (*):", txtPassword, KeyEvent.VK_C), g);
            g.gridx=1; pForm.add(txtPassword, g); y++;
            
            g.gridx=0; g.gridy=y; pForm.add(Accesibilidad.etiqueta("Repetir (*):", txtConfirmPassword, KeyEvent.VK_R), g);
            g.gridx=1; pForm.add(txtConfirmPassword, g); y++;
        }
        
        // Datos personales.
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