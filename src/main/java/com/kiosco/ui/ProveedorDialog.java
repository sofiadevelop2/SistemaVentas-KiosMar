package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import com.kiosco.model.Proveedor;
import com.kiosco.util.ValidationUtils;

public class ProveedorDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextField txtCuit;
    private JTextField txtTelefono;
    private JTextField txtEmail;
    private JTextField txtDireccion;
    private JCheckBox chkActivo;
    
    private JButton btnGuardar;
    private JButton btnLimpiar;
    
    private Proveedor proveedor;
    private boolean confirmed = false;
    
    public ProveedorDialog(Window parent, String title, Proveedor proveedor) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        
        initializeComponents();
        setupLayout();
        loadData();
        setupEvents();
        
        pack();
        setLocationRelativeTo(parent);
    }
    
    private void initializeComponents() {
        txtNombre = new JTextField(25);
        txtCuit = new JTextField(15);
        txtCuit.setToolTipText("Ej: 20-12345678-6 o 20123456786");
        txtTelefono = new JTextField(15);
        txtEmail = new JTextField(25);
        txtDireccion = new JTextField(25);
        chkActivo = new JCheckBox("Activo");
        chkActivo.setSelected(true);
        
        btnGuardar = new JButton("Guardar");
        btnLimpiar = new JButton("Limpiar Campos");
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Fila 0: Nombre (*)
        gbc.gridx=0; gbc.gridy=0; pForm.add(new JLabel("Nombre (*):"), gbc);
        gbc.gridx=1; pForm.add(txtNombre, gbc);
        
        // Fila 1: CUIT (*)
        gbc.gridx=0; gbc.gridy=1; pForm.add(new JLabel("CUIT (*):"), gbc);
        gbc.gridx=1; pForm.add(txtCuit, gbc);
        
        // Fila 2: Telefono (*)
        gbc.gridx=0; gbc.gridy=2; pForm.add(new JLabel("Teléfono (*):"), gbc);
        gbc.gridx=1; pForm.add(txtTelefono, gbc);
        
        // Fila 3: Email (*)
        gbc.gridx=0; gbc.gridy=3; pForm.add(new JLabel("Email (*):"), gbc);
        gbc.gridx=1; pForm.add(txtEmail, gbc);
        
        // Fila 4: Dirección (Opcional)
        gbc.gridx=0; gbc.gridy=4; pForm.add(new JLabel("Dirección:"), gbc);
        gbc.gridx=1; pForm.add(txtDireccion, gbc);
        
        // Fila 5: Activo
        gbc.gridx=1; gbc.gridy=5; pForm.add(chkActivo, gbc);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
    }
    
    private void setupEvents() {
        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());
    }
    
    private void loadData() {
        if (proveedor != null) {
            txtNombre.setText(proveedor.getNombre());
            txtCuit.setText(proveedor.getCuit());
            txtTelefono.setText(proveedor.getTelefono());
            txtEmail.setText(proveedor.getEmail());
            txtDireccion.setText(proveedor.getDireccion());
            chkActivo.setSelected(proveedor.isActivo());
        }
    }
    
    private void handleGuardar(ActionEvent e) {
        try {
            validarCampos();
            
            if (proveedor == null) proveedor = new Proveedor();
            
            proveedor.setNombre(txtNombre.getText().trim());
            proveedor.setCuit(txtCuit.getText().trim());
            proveedor.setTelefono(txtTelefono.getText().trim());
            proveedor.setEmail(txtEmail.getText().trim());
            proveedor.setDireccion(txtDireccion.getText().trim());
            proveedor.setActivo(chkActivo.isSelected());
            
            confirmed = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Error de Validación", JOptionPane.WARNING_MESSAGE);
        }
    }
    
    private void validarCampos() {
        String nombre = txtNombre.getText().trim();
        String cuit = txtCuit.getText().trim();
        String telefono = txtTelefono.getText().trim();
        String email = txtEmail.getText().trim();
        String direccion = txtDireccion.getText().trim();
        
        // 1. Validar campos obligatorios
        ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioCUIT(cuit, "CUIT");
        ValidationUtils.validarCampoObligatorioTelefono(telefono, "Teléfono");
        ValidationUtils.validarCampoObligatorioEmail(email, "Email");
        
        // 2. Validar longitud máxima para dirección si está presente
        if (!direccion.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(direccion, "Dirección", 200);
        }
    }
    
    private void limpiarCampos() {
        txtNombre.setText("");
        txtCuit.setText("");
        txtTelefono.setText("");
        txtEmail.setText("");
        txtDireccion.setText("");
        chkActivo.setSelected(true);
    }
    
    public Proveedor getProveedor() { return proveedor; }
    public boolean isConfirmed() { return confirmed; }
}