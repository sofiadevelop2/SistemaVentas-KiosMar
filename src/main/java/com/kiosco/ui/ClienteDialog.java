package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.regex.Pattern;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import com.kiosco.model.Cliente;
import com.kiosco.util.ValidationUtils;

public class ClienteDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextField txtApellido;
    private JTextField txtDocumento;
    private JTextField txtTelefono;
    private JTextField txtEmail;
    private JTextField txtDireccion;
    private JCheckBox chkActivo;
    
    private final Cliente cliente;
    private boolean confirmed = false;
    
    public ClienteDialog(Window parent, String title, Cliente cliente) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.cliente = cliente;
        
        initComponents();
        loadData();
        pack();
        setLocationRelativeTo(parent);
    }
    
    private void initComponents() {
        setLayout(new BorderLayout());
        JPanel pForm = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        
        // Campos
        addField(pForm, "Nombre (*):", txtNombre = new JTextField(20), 0, gbc);
        addField(pForm, "Apellido (*):", txtApellido = new JTextField(20), 1, gbc);
        addField(pForm, "Documento (*):", txtDocumento = new JTextField(15), 2, gbc);
        addField(pForm, "Teléfono (*):", txtTelefono = new JTextField(15), 3, gbc);
        addField(pForm, "Email (*):", txtEmail = new JTextField(20), 4, gbc);
        addField(pForm, "Dirección:", txtDireccion = new JTextField(20), 5, gbc);

        JLabel nota = new JLabel("(*) Teléfono o Email: al menos uno es obligatorio");
        nota.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2;
        pForm.add(nota, gbc);
        gbc.gridwidth = 1;

        chkActivo = new JCheckBox("Activo");
        gbc.gridx = 1; gbc.gridy = 7;
        pForm.add(chkActivo, gbc);
        
        add(pForm, BorderLayout.CENTER);
        
        // Botones
        JPanel pBot = new JPanel(new BorderLayout());
        pBot.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JButton btnGuardar = new JButton("Guardar");
        // "Limpiar Campos" y no "Cancelar", igual que Productos y Proveedores:
        // para salir está la X de la ventana.
        JButton btnLimpiar = new JButton("Limpiar Campos");

        btnGuardar.addActionListener(e -> onGuardar());
        btnLimpiar.addActionListener(e -> limpiarCampos());
        pBot.add(btnLimpiar, BorderLayout.WEST);
        pBot.add(btnGuardar, BorderLayout.EAST);
        
        add(pBot, BorderLayout.SOUTH);
    }
    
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

    private void addField(JPanel p, String label, JTextField field, int y, GridBagConstraints gbc) {
        gbc.gridx = 0; gbc.gridy = y;
        p.add(new JLabel(label), gbc);
        gbc.gridx = 1;
        p.add(field, gbc);
    }
    
    private void loadData() {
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
    
    private void onGuardar() {
        try {
            validarCampos();
            
            // Si pasa validación, actualizamos objeto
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
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Error de Validación", JOptionPane.WARNING_MESSAGE);
        }
    }
    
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
        ValidationUtils.validarCampoObligatorioNumerico(dni, "Documento");
        
        // 2. Documento: Exactamente 8 números (formato DNI estándar)
        ValidationUtils.validarSoloNumerosLongitud(dni, "Documento", 8);
        
        // 3. Regla: Teléfono O Email (uno de los dos obligatorio)
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        // 4. Validar formato Teléfono si está presente
        if (!tel.isEmpty()) {
            ValidationUtils.validarTelefono(tel, "Teléfono");
        }
        
        // 5. Validar formato Email si está presente
        if (!mail.isEmpty()) {
            ValidationUtils.validarEmail(mail, "Email");
        }
        
        // 6. Validar longitud máxima para dirección si está presente
        if (!dir.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(dir, "Dirección", 200);
        }
    }
    
    public boolean isConfirmed() { return confirmed; }
    public Cliente getCliente() { return cliente; }
}