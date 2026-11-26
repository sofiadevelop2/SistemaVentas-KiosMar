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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el formulario para crear o editar un cliente.
//
// Ejemplo: "Nuevo Cliente" → Ana, Pérez, DNI 30123456, tel 376 412-3456 → Guardar → ClientesFrame lo guarda.
// Reglas de la pantalla:
// - Nombre y apellido obligatorios, solo letras.
// - DNI obligatorio, 7 u 8 números sin puntos.
// - Teléfono o email: al menos uno, y el que se cargue con su forma correcta.
// - Dirección opcional, hasta 200.
// "Guardar" (Alt+G), "Limpiar Campos" (Alt+L); para salir sin guardar, la X.
// No va a la base: el permiso y los repetidos (mismo DNI o mismo nombre) los revisa ClienteService.
//
// Mapa del archivo:
// - ClienteDialog: Abre la ventana centrada sobre "parent".
// LÓGICA (lo que hace la pantalla):
// - limpiarCampos: Deja el formulario en blanco, listo para cargar otro cliente.
// - cargarDatos: Carga el formulario: si el cliente ya existe (tiene id) muestra sus datos; si es
//   nuevo deja los campos vacíos y la casilla "Activo" marcada.
// - guardarCliente: Botón "Guardar".
// - validarCampos: Revisa los campos en orden y para en el primer error (las reglas están en
//   ValidationUtils).
// - isConfirmed: true si se guardó; false si se cerró con la X.
// - getCliente: El cliente con los datos cargados (sirve solo si isConfirmed() es true).
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el formulario de cliente.
// - addField: Agrega una fila "Etiqueta: [campo]" con su Alt+letra.
//
// Quién lo usa: ClientesFrame, CuentasCorrientesFrame, PointOfSaleFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class ClienteDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextField txtApellido;
    private JTextField txtDocumento;
    private JTextField txtTelefono;
    private JTextField txtEmail;
    private JTextField txtDireccion;
    private JCheckBox chkActivo;
    
    // Cliente que se completa: uno nuevo (sin id) en un alta, o el existente en una edición.
    private final Cliente cliente;
    // true solo si el usuario guardó con datos válidos; el llamador lo consulta antes de persistir.
    private boolean confirmed = false;
    
    // Abre la ventana centrada sobre "parent". cliente sin id = alta; con id = edición (nunca null).
    public ClienteDialog(Window parent, String title, Cliente cliente) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.cliente = cliente;
        
        construirPantalla();
        cargarDatos();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    // Deja el formulario en blanco, listo para cargar otro cliente.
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
    
    // Carga el formulario: si el cliente ya existe (tiene id) muestra sus datos; si es nuevo deja
    // los campos vacíos y la casilla "Activo" marcada.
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
    
    // Botón "Guardar".
    // Ejemplo: sin teléfono ni email → los dos en rojo y "Completá los campos marcados en rojo."
    // 1) Marca en rojo los obligatorios vacíos (teléfono y email solo si faltan los dos).
    // 2) Revisa cada campo (validarCampos).
    // 3) Pasa los datos, sin espacios de más, al objeto Cliente.
    // 4) Marca "confirmado" y cierra.
    private void guardarCliente() {
        // 1) Obligatorios vacíos, en rojo.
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
            // 2) Revisar.
            validarCampos();
            
            // 3) Pasar al objeto.
            cliente.setNombre(txtNombre.getText().trim());
            cliente.setApellido(txtApellido.getText().trim());
            cliente.setDocumento(txtDocumento.getText().trim());
            cliente.setTelefono(txtTelefono.getText().trim());
            cliente.setEmail(txtEmail.getText().trim());
            cliente.setDireccion(txtDireccion.getText().trim());
            cliente.setActivo(chkActivo.isSelected());
            
            // 4) Listo.
            confirmed = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            // Dato mal cargado: se muestra el motivo y la ventana sigue abierta.
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    // Revisa los campos en orden y para en el primer error (las reglas están en ValidationUtils).
    // Ejemplo: DNI "12.345.678" → "debe contener solo números, sin puntos."
    // El service vuelve a revisar: esto es para avisar rápido, sin ir a la base.
    private void validarCampos() {
        String nombre = txtNombre.getText().trim();
        String apellido = txtApellido.getText().trim();
        String dni = txtDocumento.getText().trim();
        String tel = txtTelefono.getText().trim();
        String mail = txtEmail.getText().trim();
        String dir = txtDireccion.getText().trim();
        
        // 1) Nombre y apellido.
        ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(apellido, "Apellido");
        // 2) DNI: 7 u 8 números.
        ValidationUtils.validarDni(dni, "Documento");
        
        // 3) Teléfono o email: al menos uno.
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        // 4) Teléfono, si se cargó.
        if (!tel.isEmpty()) {
            ValidationUtils.validarTelefono(tel, "Teléfono");
        }
        
        // 5) Email, si se cargó.
        if (!mail.isEmpty()) {
            ValidationUtils.validarEmail(mail, "Email");
        }
        
        // 6) Dirección: hasta 200.
        if (!dir.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(dir, "Dirección", 200);
        }
    }
    
    // true si se guardó; false si se cerró con la X.
    public boolean isConfirmed() { return confirmed; }
    // El cliente con los datos cargados (sirve solo si isConfirmed() es true).
    public Cliente getCliente() { return cliente; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Arma el formulario de cliente.
    // Ejemplo: Nombre (*): [Ana] / Apellido (*): [Pérez] / Documento (*): [30111222] / Teléfono / Email /
    // Dirección / [x] Activo / [Limpiar Campos] ... [Guardar]
    // 1) Los campos, en una grilla de 2 columnas, cada uno con su Alt+letra.
    // 2) La nota "(*) Teléfono o Email: al menos uno es obligatorio" y la casilla "Activo".
    // 3) Abajo los botones: "Limpiar Campos" y "Guardar". No hay "Cancelar": para salir, la X.
    // 4) Teclado: Enter guarda, el cursor arranca en Nombre y cada campo se revisa al salir de él.
    //    Ejemplo: Documento "12.345" → rojo.
    private void construirPantalla() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        
        // 1) Los campos.
        addField(pForm, "Nombre (*):", txtNombre = new JTextField(20), 0, 'N', ubicacion);
        addField(pForm, "Apellido (*):", txtApellido = new JTextField(20), 1, 'A', ubicacion);
        addField(pForm, "Documento (*):", txtDocumento = new JTextField(15), 2, 'D', ubicacion);
        addField(pForm, "Teléfono (*):", txtTelefono = new JTextField(15), 3, 'T', ubicacion);
        addField(pForm, "Email (*):", txtEmail = new JTextField(20), 4, 'E', ubicacion);
        addField(pForm, "Dirección:", txtDireccion = new JTextField(20), 5, 'I', ubicacion);

        // 2) Nota y Activo.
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
        
        // 3) Botones.
        JPanel pBot = new JPanel(new BorderLayout());
        pBot.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JButton btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        JButton btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);

        btnGuardar.addActionListener(e -> guardarCliente());
        btnLimpiar.addActionListener(e -> limpiarCampos());
        pBot.add(btnLimpiar, BorderLayout.WEST);
        pBot.add(btnGuardar, BorderLayout.EAST);
        
        add(pBot, BorderLayout.SOUTH);

        // 4) Teclado y revisión al salir de cada campo.
        Formularios.preparar(this, btnGuardar, txtNombre);
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Nombre"));
        Formularios.validarAlSalir(txtApellido, texto -> ValidationUtils.validarCampoObligatorioLetras(texto, "Apellido"));
        Formularios.validarAlSalir(txtDocumento, texto -> ValidationUtils.validarDni(texto, "Documento"));
        Formularios.validarAlSalir(txtTelefono, texto -> { if (!texto.isEmpty()) ValidationUtils.validarTelefono(texto, "Teléfono"); });
        Formularios.validarAlSalir(txtEmail, texto -> { if (!texto.isEmpty()) ValidationUtils.validarEmail(texto, "Email"); });
    }

    // Agrega una fila "Etiqueta: [campo]" con su Alt+letra.
    // Ejemplo: addField(panel, "Nombre (*):", txtNombre, 0, 'N', ubicacion) → Alt+N va a Nombre, y el
    // lector de pantalla dice "Nombre" (sin el "(*):").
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