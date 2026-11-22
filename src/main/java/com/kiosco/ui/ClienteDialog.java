package com.kiosco.ui;

import com.kiosco.model.Cliente;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.util.ValidationUtils;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Diálogo modal de alta y edición de un cliente (la persona a la que se le vende y, eventualmente,
 * se le fía en cuenta corriente). Valida los datos y completa el objeto Cliente; quien lo
 * abre (ClientesFrame) lo guarda con el service si isConfirmed() es true.
 *
 * Qué ve el usuario: nombre, apellido, documento, teléfono, email, dirección y la casilla "Activo".
 * "Guardar" (Alt+G) valida; "Limpiar Campos" (Alt+L) vacía el formulario. No hay "Cancelar": para
 * salir sin guardar se usa la X de la ventana. Cada campo tiene una tecla Alt+letra y un nombre
 * accesible para lectores de pantalla.
 *
 * Reglas de pantalla:
 * - Nombre y apellido: obligatorios, solo letras.
 * - Documento: obligatorio, 7 u 8 dígitos sin puntos (DNI argentino, Documento Nacional
 *   de Identidad; los más antiguos tienen 7).
 * - Teléfono o email: al menos uno; el que se cargue debe tener formato válido.
 * - Dirección: opcional, hasta 200 caracteres.
 * No accede a la base: el permiso CLIENTES_GESTION y la detección de duplicados (mismo
 * documento o mismo nombre y apellido) los resuelve ClienteService.save, que vuelve a validar.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ClienteDialog: ventana sobre la que se centra.
 * LÓGICA (lo que hace la pantalla):
 * - limpiarCampos: Deja el formulario en blanco, listo para cargar otro cliente.
 * - cargarDatos: Carga el formulario: si el cliente ya existe (tiene id) muestra sus datos; si es
 *   nuevo deja los campos vacíos y la casilla "Activo" marcada.
 * - guardarCliente: Acción de "Guardar": valida y, si todo está bien, vuelca los campos (sin
 *   espacios sobrantes) al objeto Cliente, marca el diálogo como confirmado y lo cierra.
 * - validarCampos: Valida el formulario en orden y se detiene en el primer error.
 * - isConfirmed: true si el usuario guardó; false si cerró la ventana sin confirmar.
 * - getCliente: el cliente con los datos del formulario (válidos solo si isConfirmed() es true).
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma el formulario con sus campos, la nota sobre teléfono o email, y los
 *   botones.
 * - addField: Etiqueta asociada al campo (lector de pantalla + Alt+tecla) y nombre accesible sin
 *   el "(*):".
 */
public class ClienteDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextField txtApellido;
    private JTextField txtDocumento;
    private JTextField txtTelefono;
    private JTextField txtEmail;
    private JTextField txtDireccion;
    private JCheckBox chkActivo;
    
    /** Cliente que se completa: uno nuevo (sin id) en un alta, o el existente en una edición. */
    private final Cliente cliente;
    /** true solo si el usuario guardó con datos válidos; el llamador lo consulta antes de persistir. */
    private boolean confirmed = false;
    
    /**
     * @param parent ventana sobre la que se centra
     * @param title título ("Nuevo Cliente" o "Editar Cliente")
     * @param cliente objeto a completar; sin id se trata como alta (no puede ser null)
     */
    public ClienteDialog(Window parent, String title, Cliente cliente) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.cliente = cliente;
        
        construirPantalla();
        cargarDatos();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /** Deja el formulario en blanco, listo para cargar otro cliente. */
    private void limpiarCampos() {
        txtNombre.setText("");
        txtApellido.setText("");
        txtDocumento.setText("");
        txtTelefono.setText("");
        txtEmail.setText("");
        txtDireccion.setText("");
        chkActivo.setSelected(true);
        txtNombre.requestFocus();
    }
    
    /**
     * Carga el formulario: si el cliente ya existe (tiene id) muestra sus datos; si es nuevo deja
     * los campos vacíos y la casilla "Activo" marcada.
     */
    private void cargarDatos() {
        if (cliente.getId() != null) {
            txtNombre.setText(cliente.getNombre());
            txtApellido.setText(cliente.getApellido());
            txtDocumento.setText(cliente.getDocumento());
            txtTelefono.setText(cliente.getTelefono());
            txtEmail.setText(cliente.getEmail());
            txtDireccion.setText(cliente.getDireccion());
            chkActivo.setSelected(cliente.isActivo());
        } else {
            chkActivo.setSelected(true);
        }
    }
    
    /**
     * Acción de "Guardar": valida y, si todo está bien, vuelca los campos (sin espacios sobrantes)
     * al objeto Cliente, marca el diálogo como confirmado y lo cierra. Ante un dato inválido
     * muestra el motivo y deja el diálogo abierto, sin modificar el cliente.
     */
    private void guardarCliente() {
        boolean completos = Formularios.marcarObligatoriosVacios(txtNombre, txtApellido, txtDocumento);
        // Teléfono o email: alcanza con uno. Si faltan los dos, se marcan los dos.
        if (txtTelefono.getText().trim().isEmpty() && txtEmail.getText().trim().isEmpty()) {
            completos &= Formularios.marcarObligatoriosVacios(txtTelefono, txtEmail);
        }
        if (!completos) {
            Avisos.advertencia(this, "Completá los campos marcados en rojo.");
            return;
        }
        try {
            validarCampos();
            
            // Con los datos válidos se vuelcan los campos al objeto Cliente
            cliente.setNombre(txtNombre.getText().trim());
            cliente.setApellido(txtApellido.getText().trim());
            cliente.setDocumento(txtDocumento.getText().trim());
            cliente.setTelefono(txtTelefono.getText().trim());
            cliente.setEmail(txtEmail.getText().trim());
            cliente.setDireccion(txtDireccion.getText().trim());
            cliente.setActivo(chkActivo.isSelected());
            
            confirmed = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /**
     * Valida el formulario en orden y se detiene en el primer error.
     *
     * Las reglas de formato viven en ValidationUtils, compartidas por todas las pantallas
     * para que los mensajes sean uniformes. El service repite la validación, así que esta es la
     * primera barrera para avisar rápido sin consultar la base.
     *
     * @throws IllegalArgumentException con el mensaje listo para mostrar al usuario
     */
    private void validarCampos() {
        String nombre = txtNombre.getText().trim();
        String apellido = txtApellido.getText().trim();
        String dni = txtDocumento.getText().trim();
        String tel = txtTelefono.getText().trim();
        String mail = txtEmail.getText().trim();
        String dir = txtDireccion.getText().trim();
        
        // 1. Campos obligatorios: Nombre, Apellido, Documento
        ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(apellido, "Apellido");
        // 2. Documento: DNI argentino, 7 u 8 números
        ValidationUtils.validarDni(dni, "Documento");
        
        // 3. Regla: Teléfono O Email (uno de los dos obligatorio)
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        // 4. Formato del teléfono, si fue cargado
        if (!tel.isEmpty()) {
            ValidationUtils.validarTelefono(tel, "Teléfono");
        }
        
        // 5. Formato del email, si fue cargado
        if (!mail.isEmpty()) {
            ValidationUtils.validarEmail(mail, "Email");
        }
        
        // 6. Longitud máxima de la dirección (opcional)
        if (!dir.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(dir, "Dirección", 200);
        }
    }
    
    /** @return true si el usuario guardó; false si cerró la ventana sin confirmar. */
    public boolean isConfirmed() { return confirmed; }
    /** @return el cliente con los datos del formulario (válidos solo si isConfirmed() es true). */
    public Cliente getCliente() { return cliente; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Arma el formulario con sus campos, la nota sobre teléfono o email, y los botones. */
    private void construirPantalla() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        
        // Campos
        addField(pForm, "Nombre (*):", txtNombre = new JTextField(20), 0, 'N', ubicacion);
        addField(pForm, "Apellido (*):", txtApellido = new JTextField(20), 1, 'A', ubicacion);
        addField(pForm, "Documento (*):", txtDocumento = new JTextField(15), 2, 'D', ubicacion);
        addField(pForm, "Teléfono (*):", txtTelefono = new JTextField(15), 3, 'T', ubicacion);
        addField(pForm, "Email (*):", txtEmail = new JTextField(20), 4, 'E', ubicacion);
        addField(pForm, "Dirección:", txtDireccion = new JTextField(20), 5, 'I', ubicacion);

        JLabel nota = new JLabel("(*) Teléfono o Email: al menos uno es obligatorio");
        nota.setForeground(Theme.TEXT_INACTIVE);
        ubicacion.gridx = 0; ubicacion.gridy = 6; ubicacion.gridwidth = 2;
        pForm.add(nota, ubicacion);
        ubicacion.gridwidth = 1;

        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(KeyEvent.VK_V);
        ubicacion.gridx = 1; ubicacion.gridy = 7;
        pForm.add(chkActivo, ubicacion);
        
        add(pForm, BorderLayout.CENTER);
        
        // Botones
        JPanel pBot = new JPanel(new BorderLayout());
        pBot.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JButton btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        // "Limpiar Campos" en lugar de "Cancelar" (criterio común a los diálogos de
        // Productos y Proveedores): para salir se usa la X de la ventana.
        JButton btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);

        btnGuardar.addActionListener(e -> guardarCliente());
        btnLimpiar.addActionListener(e -> limpiarCampos());
        pBot.add(btnLimpiar, BorderLayout.WEST);
        pBot.add(btnGuardar, BorderLayout.EAST);
        
        add(pBot, BorderLayout.SOUTH);

        // Teclado: Enter guarda, el cursor arranca en Nombre, y los campos se revisan al salir de ellos.
        Formularios.preparar(this, btnGuardar, txtNombre);
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Nombre"));
        Formularios.validarAlSalir(txtApellido, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Apellido"));
        Formularios.validarAlSalir(txtDocumento, texto -> ValidationUtils.validarDni(texto, "Documento"));
        Formularios.validarAlSalir(txtTelefono, texto -> { if (!texto.isEmpty()) ValidationUtils.validarTelefono(texto, "Teléfono"); });
        Formularios.validarAlSalir(txtEmail, texto -> { if (!texto.isEmpty()) ValidationUtils.validarEmail(texto, "Email"); });
    }

    /** Etiqueta asociada al campo (lector de pantalla + Alt+tecla) y nombre accesible sin el "(*):". */
    private void addField(JPanel panel, String label, JTextField field, int y, char mnemonico, GridBagConstraints ubicacion) {
        JLabel lbl = new JLabel(label);
        lbl.setLabelFor(field);
        lbl.setDisplayedMnemonic(mnemonico);
        field.getAccessibleContext().setAccessibleName(label.replace("(*)", "").replace(":", "").trim());
        ubicacion.gridx = 0; ubicacion.gridy = y;
        panel.add(lbl, ubicacion);
        ubicacion.gridx = 1;
        panel.add(field, ubicacion);
    }
}