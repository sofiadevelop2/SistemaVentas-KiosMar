package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import com.kiosco.model.Proveedor;
import com.kiosco.util.ValidationUtils;

/**
 * Diálogo modal para dar de alta o editar un proveedor: nombre, CUIT, teléfono, email, dirección y
 * estado activo. Un proveedor es la empresa o persona a la que el kiosco le compra mercadería.
 * <p>Este diálogo solo pide y valida los datos y los deja en un objeto {@code Proveedor}; NO lo
 * guarda en la base. Quien lo abre ({@code ProveedoresFrame}, {@code NuevaCompraFrame} o
 * {@code ProductoEditFrame}) revisa {@link #isConfirmed()} y entrega {@link #getProveedor()} a
 * {@code ProveedorService.save}, que exige el permiso {@code PROVEEDORES_GESTION}, normaliza
 * (por ejemplo el CUIT), controla duplicados y deja auditoría.</p>
 * <p>Validación en este diálogo (con {@code ValidationUtils}, antes de cerrar): nombre solo con letras,
 * CUIT con formato y dígito verificador, teléfono y email con formato correcto. En esta pantalla los
 * cuatro son obligatorios (marcados con (*)); la dirección es opcional y admite hasta 200 caracteres.
 * CUIT significa Clave Única de Identificación Tributaria: es el número fiscal de 11 dígitos que
 * identifica a la empresa ante la AFIP.</p>
 */
public class ProveedorDialog extends JDialog {
    
    // Campos del formulario; chkActivo arranca tildado para que un proveedor nuevo nazca activo.
    private JTextField txtNombre;
    private JTextField txtCuit;
    private JTextField txtTelefono;
    private JTextField txtEmail;
    private JTextField txtDireccion;
    private JCheckBox chkActivo;
    
    private JButton btnGuardar;
    private JButton btnLimpiar;
    
    // Proveedor que se edita, o null en un alta; si es null se crea al confirmar.
    private Proveedor proveedor;
    // true solo si el usuario guardó con datos válidos (no si cerró la ventana).
    private boolean confirmed = false;
    
    /**
     * Crea el diálogo y, si se recibe un proveedor, carga sus datos para editarlos.
     *
     * @param parent    ventana sobre la que se centra
     * @param title     título de la ventana (por ejemplo "Nuevo Proveedor" o "Editar Proveedor")
     * @param proveedor proveedor a editar, o {@code null} para un alta. Si se edita, al confirmar se
     *                  modifican los campos de ese mismo objeto (conserva su id)
     */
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
    
    /** Crea los campos y botones, con atajos de teclado (mnemónicos) y una ayuda sobre el formato del CUIT. */
    private void initializeComponents() {
        txtNombre = new JTextField(25);
        txtCuit = new JTextField(15);
        txtCuit.setToolTipText("Ej: 20-12345678-6 o 20123456786");
        txtTelefono = new JTextField(15);
        txtEmail = new JTextField(25);
        txtDireccion = new JTextField(25);
        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(java.awt.event.KeyEvent.VK_V);
        chkActivo.setSelected(true);
        
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(java.awt.event.KeyEvent.VK_G);
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(java.awt.event.KeyEvent.VK_L);
    }
    
    /** Distribuye etiquetas y campos en una grilla de dos columnas, con los botones abajo. */
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        
        // Fila 0: Nombre (*)
        gbc.gridx=0; gbc.gridy=0; pForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Nombre (*):", txtNombre, java.awt.event.KeyEvent.VK_N), gbc);
        gbc.gridx=1; pForm.add(txtNombre, gbc);
        
        // Fila 1: CUIT (*)
        gbc.gridx=0; gbc.gridy=1; pForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("CUIT (*):", txtCuit, java.awt.event.KeyEvent.VK_U), gbc);
        gbc.gridx=1; pForm.add(txtCuit, gbc);
        
        // Fila 2: Telefono (*)
        gbc.gridx=0; gbc.gridy=2; pForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Teléfono (*):", txtTelefono, java.awt.event.KeyEvent.VK_T), gbc);
        gbc.gridx=1; pForm.add(txtTelefono, gbc);
        
        // Fila 3: Email (*)
        gbc.gridx=0; gbc.gridy=3; pForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Email (*):", txtEmail, java.awt.event.KeyEvent.VK_E), gbc);
        gbc.gridx=1; pForm.add(txtEmail, gbc);
        
        // Fila 4: Dirección (Opcional)
        gbc.gridx=0; gbc.gridy=4; pForm.add(com.kiosco.ui.soporte.Accesibilidad.etiqueta("Dirección:", txtDireccion, java.awt.event.KeyEvent.VK_I), gbc);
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
    
    /** Conecta los botones Guardar y Limpiar Campos. */
    private void setupEvents() {
        btnGuardar.addActionListener(this::handleGuardar);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // Teclado: Enter guarda, el cursor arranca en Nombre, y los campos se revisan al salir de ellos.
        com.kiosco.ui.soporte.Formularios.preparar(this, btnGuardar, txtNombre);
        com.kiosco.ui.soporte.Formularios.validarAlSalir(txtNombre, v -> com.kiosco.util.ValidationUtils.validarNombreComercial(v, "Nombre"));
        com.kiosco.ui.soporte.Formularios.validarAlSalir(txtCuit, v -> com.kiosco.util.ValidationUtils.validarCampoObligatorioCUIT(v, "CUIT"));
        com.kiosco.ui.soporte.Formularios.validarAlSalir(txtTelefono, v -> com.kiosco.util.ValidationUtils.validarCampoObligatorioTelefono(v, "Teléfono"));
        com.kiosco.ui.soporte.Formularios.validarAlSalir(txtEmail, v -> com.kiosco.util.ValidationUtils.validarCampoObligatorioEmail(v, "Email"));
    }
    
    /** En una edición, vuelca los datos actuales del proveedor en los campos; en un alta no hace nada. */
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
    
    /**
     * Valida los campos y, si son correctos, los copia al objeto {@code Proveedor} y cierra el diálogo
     * marcándolo como confirmado. Si la validación falla, muestra el mensaje de error y deja el
     * diálogo abierto para corregir. Los textos se guardan sin espacios sobrantes.
     */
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
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /**
     * Aplica las reglas de formato a lo escrito en el formulario.
     *
     * @throws IllegalArgumentException con un mensaje para el usuario, ante el primer campo inválido
     */
    private void validarCampos() {
        String nombre = txtNombre.getText().trim();
        String cuit = txtCuit.getText().trim();
        String telefono = txtTelefono.getText().trim();
        String email = txtEmail.getText().trim();
        String direccion = txtDireccion.getText().trim();
        
        // 1. Campos obligatorios
        ValidationUtils.validarNombreComercial(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioCUIT(cuit, "CUIT");
        ValidationUtils.validarCampoObligatorioTelefono(telefono, "Teléfono");
        ValidationUtils.validarCampoObligatorioEmail(email, "Email");
        
        // 2. Longitud máxima de la dirección (campo opcional)
        if (!direccion.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(direccion, "Dirección", 200);
        }
    }
    
    /** Vacía todos los campos y vuelve a tildar "Activo". */
    private void limpiarCampos() {
        txtNombre.setText("");
        txtCuit.setText("");
        txtTelefono.setText("");
        txtEmail.setText("");
        txtDireccion.setText("");
        chkActivo.setSelected(true);
    }
    
    /** Proveedor con los datos del formulario (sin guardar en la base); válido solo si {@link #isConfirmed()}. */
    public Proveedor getProveedor() { return proveedor; }

    /** Indica si el usuario confirmó con datos válidos; si es false, no hay que guardar nada. */
    public boolean isConfirmed() { return confirmed; }
}