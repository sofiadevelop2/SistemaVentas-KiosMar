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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el formulario para crear o editar un proveedor.
//
// Ejemplo: "Nuevo Proveedor" → Distribuidora Norte, CUIT 20-12345678-6, tel 376 412-3456 → Guardar.
// Reglas de la pantalla: nombre, CUIT válido y teléfono obligatorios; email opcional (muchos
// distribuidores solo usan WhatsApp); dirección hasta 200.
// No va a la base: quien la abre (Proveedores, Nueva Compra o la ficha de producto) lo guarda con
// ProveedorService (que revisa el permiso, los repetidos y deja Logs) si isConfirmed() es true.
// CUIT = el número de impuestos de 11 dígitos.
//
// Mapa del archivo:
// - ProveedorDialog: Abre la ventana.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Conecta Guardar y Limpiar Campos.
// - cargarDatos: En una edición, vuelca los datos actuales del proveedor en los campos; en un alta
//   no hace nada.
// - guardarProveedor: Botón "Guardar".
// - validarCampos: Revisa los campos y para en el primer error.
// - limpiarCampos: Vacía todos los campos y vuelve a tildar "Activo".
// - getProveedor: El proveedor con los datos cargados (sin guardar en la base; sirve si
//   isConfirmed() es true).
// - isConfirmed: true si se guardó; false si se cerró con la X.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea los campos y botones, con su Alt+letra y una ayuda sobre cómo escribir
//   el CUIT (al pasar el mouse).
// - ubicarComponentes: Acomoda la ficha en una grilla de 2 columnas, con los botones abajo.
//
// Quién lo usa: NuevaCompraFrame, ProductoEditFrame, ProveedoresFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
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
    
    // Abre la ventana. proveedor = el que se edita (se cambian sus datos y conserva el id), o null para uno nuevo.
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
    
    // Conecta Guardar y Limpiar Campos. Enter guarda, el cursor arranca en Nombre, y cada campo se
    // revisa al salir de él.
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
    
    // En una edición, vuelca los datos actuales del proveedor en los campos; en un alta no hace nada.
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
    
    // Botón "Guardar".
    // 1) Nombre, CUIT y teléfono obligatorios (si faltan, en rojo).
    // 2) Revisa cada campo (validarCampos).
    // 3) Pasa los datos, sin espacios de más, al objeto (si es nuevo, lo crea).
    // 4) Marca "confirmado" y cierra.
    private void guardarProveedor(ActionEvent e) {
        // 1) Obligatorios.
        if (!Formularios.completos(this, txtNombre, txtCuit, txtTelefono)) return;
        try {
            // 2) Revisar.
            validarCampos();
            
            // 3) Pasar al objeto.
            if (proveedor == null) proveedor = new Proveedor();
            
            proveedor.setNombre(txtNombre.getText().trim());
            proveedor.setCuit(txtCuit.getText().trim());
            proveedor.setTelefono(txtTelefono.getText().trim());
            proveedor.setEmail(txtEmail.getText().trim());
            proveedor.setDireccion(txtDireccion.getText().trim());
            proveedor.setActivo(chkActivo.isSelected());
            
            // 4) Listo.
            confirmed = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            // Dato mal cargado: se muestra el motivo y la ventana sigue abierta.
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    // Revisa los campos y para en el primer error. Ejemplo: CUIT "20-12345678-5" → "el dígito verificador no coincide".
    private void validarCampos() {
        String nombre = txtNombre.getText().trim();
        String cuit = txtCuit.getText().trim();
        String telefono = txtTelefono.getText().trim();
        String email = txtEmail.getText().trim();
        String direccion = txtDireccion.getText().trim();
        
        // 1) Nombre, CUIT y teléfono; email solo si se cargó.
        ValidationUtils.validarNombreComercial(nombre, "Nombre");
        ValidationUtils.validarCampoObligatorioCUIT(cuit, "CUIT");
        ValidationUtils.validarCampoObligatorioTelefono(telefono, "Teléfono");
        if (!email.isEmpty()) ValidationUtils.validarEmail(email, "Email");   // opcional
        
        // 2) Dirección: hasta 200.
        if (!direccion.isEmpty()) {
            ValidationUtils.validarLongitudMaxima(direccion, "Dirección", 200);
        }
    }
    
    // Vacía todos los campos y vuelve a tildar "Activo".
    private void limpiarCampos() {
        txtNombre.setText("");
        txtCuit.setText("");
        txtTelefono.setText("");
        txtEmail.setText("");
        txtDireccion.setText("");
        chkActivo.setSelected(true);
    }
    
    // El proveedor con los datos cargados (sin guardar en la base; sirve si isConfirmed() es true).
    public Proveedor getProveedor() { return proveedor; }

    // true si se guardó; false si se cerró con la X.
    public boolean isConfirmed() { return confirmed; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Crea los campos y botones, con su Alt+letra y una ayuda sobre cómo escribir el CUIT (al pasar el mouse).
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
    
    // Acomoda la ficha en una grilla de 2 columnas, con los botones abajo.
    // Ejemplo:
    //   Nombre (*): [Distribuidora Sur]
    //   CUIT (*): [20-12345678-6]
    //   Teléfono (*): [11 4444-5555]
    //   Email: [ventas@sur.com]   Dirección: [Av. Mitre 500]
    //   [x] Activo
    //   [Limpiar Campos] ......... [Guardar]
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
        
        // Fila 2: Teléfono (*)
        ubicacion.gridx=0; ubicacion.gridy=2; pForm.add(Accesibilidad.etiqueta("Teléfono (*):", txtTelefono, KeyEvent.VK_T), ubicacion);
        ubicacion.gridx=1; pForm.add(txtTelefono, ubicacion);
        
        // Fila 3: Email (opcional)
        ubicacion.gridx=0; ubicacion.gridy=3; pForm.add(Accesibilidad.etiqueta("Email:", txtEmail, KeyEvent.VK_E), ubicacion);
        ubicacion.gridx=1; pForm.add(txtEmail, ubicacion);
        
        // Fila 4: Dirección (opcional)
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