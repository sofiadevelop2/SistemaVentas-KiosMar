package com.kiosco.ui;

import com.kiosco.model.Proveedor;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.util.ValidationUtils;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Diálogo modal para dar de alta o editar un proveedor: nombre, CUIT, teléfono, email, dirección y
 * estado activo. Un proveedor es la empresa o persona a la que el kiosco le compra mercadería.
 *
 * Este diálogo solo pide y valida los datos y los deja en un objeto Proveedor; NO lo
 * guarda en la base. Quien lo abre (ProveedoresFrame, NuevaCompraFrame o
 * ProductoEditFrame) revisa isConfirmed() y entrega getProveedor() a
 * ProveedorService.save, que exige el permiso PROVEEDORES_GESTION, normaliza
 * (por ejemplo el CUIT), controla duplicados y deja auditoría.
 *
 * Validación en este diálogo (con ValidationUtils, antes de cerrar): nombre solo con letras,
 * CUIT con formato y dígito verificador, teléfono y email con formato correcto. Nombre, CUIT y
 * teléfono son obligatorios (marcados con (*)), igual que en ProveedorService; el email y la
 * dirección son opcionales (muchos distribuidores solo usan WhatsApp). La dirección admite hasta
 * 200 caracteres.
 * CUIT significa Clave Única de Identificación Tributaria: es el número fiscal de 11 dígitos que
 * identifica a la empresa ante la AFIP.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ProveedorDialog: Crea el diálogo y, si se recibe un proveedor, carga sus datos para editarlos.
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta los botones Guardar y Limpiar Campos.
 * - cargarDatos: En una edición, vuelca los datos actuales del proveedor en los campos; en un alta
 *   no hace nada.
 * - guardarProveedor: Valida los campos y, si son correctos, los copia al objeto Proveedor y
 *   cierra el diálogo marcándolo como confirmado.
 * - validarCampos: Aplica las reglas de formato a lo escrito en el formulario.
 * - limpiarCampos: Vacía todos los campos y vuelve a tildar "Activo".
 * - getProveedor: Proveedor con los datos del formulario (sin guardar en la base); válido solo si
 *   isConfirmed().
 * - isConfirmed: Indica si el usuario confirmó con datos válidos; si es false, no hay que guardar
 *   nada.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los campos y botones, con atajos de teclado (mnemónicos) y una ayuda
 *   sobre el formato del CUIT.
 * - ubicarComponentes: Distribuye etiquetas y campos en una grilla de dos columnas, con los
 *   botones abajo.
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
     * @param parent ventana sobre la que se centra
     * @param title título de la ventana (por ejemplo "Nuevo Proveedor" o "Editar Proveedor")
     * @param proveedor proveedor a editar, o null para un alta. Si se edita, al confirmar se
     * modifican los campos de ese mismo objeto (conserva su id)
     */
    public ProveedorDialog(Window parent, String title, Proveedor proveedor) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.proveedor = proveedor;
        
        construirPantalla();
        ubicarComponentes();
        cargarDatos();
        conectarEventos();
        
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /** Conecta los botones Guardar y Limpiar Campos. */
    private void conectarEventos() {
        btnGuardar.addActionListener(this::guardarProveedor);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // Teclado: Enter guarda, el cursor arranca en Nombre, y los campos se revisan al salir de ellos.
        Formularios.preparar(this, btnGuardar, txtNombre);
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarNombreComercial(texto, "Nombre"));
        Formularios.validarAlSalir(txtCuit, texto -> ValidationUtils.validarCampoObligatorioCUIT(texto, "CUIT"));
        Formularios.validarAlSalir(txtTelefono, texto -> ValidationUtils.validarCampoObligatorioTelefono(texto, "Teléfono"));
        Formularios.validarAlSalir(txtEmail, texto -> { if (!texto.isEmpty()) ValidationUtils.validarEmail(texto, "Email"); });
    }
    
    /** En una edición, vuelca los datos actuales del proveedor en los campos; en un alta no hace nada. */
    private void cargarDatos() {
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
     * Valida los campos y, si son correctos, los copia al objeto Proveedor y cierra el diálogo
     * marcándolo como confirmado. Si la validación falla, muestra el mensaje de error y deja el
     * diálogo abierto para corregir. Los textos se guardan sin espacios sobrantes.
     */
    private void guardarProveedor(ActionEvent e) {
        if (!Formularios.completos(this, txtNombre, txtCuit, txtTelefono)) return;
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
            Avisos.advertencia(this, ex.getMessage());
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
        if (!email.isEmpty()) ValidationUtils.validarEmail(email, "Email");   // opcional
        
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
    
    /** Proveedor con los datos del formulario (sin guardar en la base); válido solo si isConfirmed(). */
    public Proveedor getProveedor() { return proveedor; }

    /** Indica si el usuario confirmó con datos válidos; si es false, no hay que guardar nada. */
    public boolean isConfirmed() { return confirmed; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Crea los campos y botones, con atajos de teclado (mnemónicos) y una ayuda sobre el formato del CUIT. */
    private void construirPantalla() {
        txtNombre = new JTextField(25);
        txtCuit = new JTextField(15);
        txtCuit.setToolTipText("Ej: 20-12345678-6 o 20123456786");
        txtTelefono = new JTextField(15);
        txtEmail = new JTextField(25);
        txtDireccion = new JTextField(25);
        chkActivo = new JCheckBox("Activo");
        chkActivo.setMnemonic(KeyEvent.VK_V);
        chkActivo.setSelected(true);
        
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
    }
    
    /** Distribuye etiquetas y campos en una grilla de dos columnas, con los botones abajo. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // Fila 0: Nombre (*)
        ubicacion.gridx=0; ubicacion.gridy=0; pForm.add(Accesibilidad.etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N), ubicacion);
        ubicacion.gridx=1; pForm.add(txtNombre, ubicacion);
        
        // Fila 1: CUIT (*)
        ubicacion.gridx=0; ubicacion.gridy=1; pForm.add(Accesibilidad.etiqueta("CUIT (*):", txtCuit, KeyEvent.VK_U), ubicacion);
        ubicacion.gridx=1; pForm.add(txtCuit, ubicacion);
        
        // Fila 2: Telefono (*)
        ubicacion.gridx=0; ubicacion.gridy=2; pForm.add(Accesibilidad.etiqueta("Teléfono (*):", txtTelefono, KeyEvent.VK_T), ubicacion);
        ubicacion.gridx=1; pForm.add(txtTelefono, ubicacion);
        
        // Fila 3: Email (opcional)
        ubicacion.gridx=0; ubicacion.gridy=3; pForm.add(Accesibilidad.etiqueta("Email:", txtEmail, KeyEvent.VK_E), ubicacion);
        ubicacion.gridx=1; pForm.add(txtEmail, ubicacion);
        
        // Fila 4: Dirección (Opcional)
        ubicacion.gridx=0; ubicacion.gridy=4; pForm.add(Accesibilidad.etiqueta("Dirección:", txtDireccion, KeyEvent.VK_I), ubicacion);
        ubicacion.gridx=1; pForm.add(txtDireccion, ubicacion);
        
        // Fila 5: Activo
        ubicacion.gridx=1; ubicacion.gridy=5; pForm.add(chkActivo, ubicacion);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
    }
}