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
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import com.kiosco.model.Categoria;
import com.kiosco.util.ValidationUtils;

public class CategoriaDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextArea txtDescripcion;
    private JCheckBox chkActiva;
    private JButton btnGuardar, btnLimpiar;
    
    private Categoria categoria;
    private boolean confirmado = false;
    
    public CategoriaDialog(Window parent, String title, Categoria categoria) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.categoria = categoria;
        initComponents();
        loadData();
        pack();
        setLocationRelativeTo(parent);
    }
    
    private void initComponents() {
        setLayout(new BorderLayout());
        
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        txtNombre = new JTextField(20);
        txtDescripcion = new JTextArea(3, 20);
        txtDescripcion.setLineWrap(true);
        chkActiva = new JCheckBox("Activa");
        chkActiva.setSelected(true);

        gbc.gridx=0; gbc.gridy=0; pForm.add(new JLabel("Nombre (*):"), gbc);
        gbc.gridx=1; pForm.add(txtNombre, gbc);

        gbc.gridx=0; gbc.gridy=1; pForm.add(new JLabel("Descripción:"), gbc);
        gbc.gridx=1; pForm.add(new JScrollPane(txtDescripcion), gbc);

        gbc.gridx=1; gbc.gridy=2; pForm.add(chkActiva, gbc);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        btnGuardar = new JButton("Guardar");
        // "Limpiar Campos" y no "Cancelar", igual que Productos y Proveedores:
        // para salir está la X de la ventana.
        btnLimpiar = new JButton("Limpiar Campos");
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
        
        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());
    }
    
    /** Deja el formulario en blanco, listo para cargar otra categoría. */
    private void limpiarCampos() {
        txtNombre.setText("");
        txtDescripcion.setText("");
        chkActiva.setSelected(true);
        txtNombre.requestFocus();
    }

    private void loadData() {
        if (categoria != null) {
            txtNombre.setText(categoria.getNombre());
            txtDescripcion.setText(categoria.getDescripcion());
            chkActiva.setSelected(categoria.isActiva());
        }
    }
    
    private void handleGuardar(ActionEvent e) {
        try {
            String nombre = txtNombre.getText().trim();
            String descripcion = txtDescripcion.getText().trim();

            // Validar campos obligatorios
            ValidationUtils.validarCampoObligatorioLetras(nombre, "Nombre");
            ValidationUtils.validarLongitudMaxima(nombre, "Nombre", 100);

            // Validar longitud máxima para descripción si está presente
            if (!descripcion.isEmpty()) {
                ValidationUtils.validarLongitudMaxima(descripcion, "Descripción", 500);
            }

            if (categoria == null) categoria = new Categoria();
            categoria.setNombre(nombre);
            categoria.setDescripcion(descripcion);
            categoria.setActiva(chkActiva.isSelected());
            
            confirmado = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
        }
    }
    
    public Categoria getCategoria() { return categoria; }
    public boolean isConfirmed() { return confirmado; }
}