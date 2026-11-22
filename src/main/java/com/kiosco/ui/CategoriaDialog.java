package com.kiosco.ui;

import com.kiosco.model.Categoria;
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
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

/**
 * Diálogo modal de alta y edición de una categoría de productos (nombre, descripción y estado activa).
 * Una categoría agrupa productos (bebidas, golosinas, etc.) para ordenarlos y filtrarlos.
 *
 * Qué ve el usuario: nombre (obligatorio), descripción (opcional) y la casilla "Activa". Con una
 * categoría nueva el formulario arranca vacío y activa; al editar se cargan los datos existentes.
 * "Guardar" (Alt+G) valida; "Limpiar Campos" (Alt+L) vacía el formulario. No hay "Cancelar": para
 * salir sin guardar se usa la X de la ventana.
 *
 * Sólo valida y arma el objeto Categoria; no accede a la base. Quien lo abre (CategoriasFrame)
 * lo persiste con el service si isConfirmed() es true. El permiso CATEGORIAS_GESTION
 * y la verificación de nombres repetidos las hace CategoriaService.save.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CategoriaDialog: ventana sobre la que se centra.
 * LÓGICA (lo que hace la pantalla):
 * - limpiarCampos: Deja el formulario en blanco, listo para cargar otra categoría.
 * - cargarDatos: En una edición vuelca los datos de la categoría en el formulario; en un alta no
 *   hace nada.
 * - guardarCategoria: Acción de "Guardar".
 * - getCategoria: la categoría con los datos del formulario (válida solo si isConfirmed() es
 *   true).
 * - isConfirmed: true si el usuario guardó; false si cerró la ventana sin confirmar.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea el formulario (nombre, descripción, activa) y los botones.
 */
public class CategoriaDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextArea txtDescripcion;
    private JCheckBox chkActiva;
    private JButton btnGuardar, btnLimpiar;
    
    /** Categoría que se edita; null en un alta hasta que se confirma y se crea el objeto. */
    private Categoria categoria;
    /** true solo si el usuario guardó con datos válidos; el llamador lo consulta antes de persistir. */
    private boolean confirmado = false;
    
    /**
     * @param parent ventana sobre la que se centra
     * @param title título ("Nueva Categoría" o "Editar Categoría")
     * @param categoria categoría a editar, o null para crear una nueva
     */
    public CategoriaDialog(Window parent, String title, Categoria categoria) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.categoria = categoria;
        construirPantalla();
        cargarDatos();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /** Deja el formulario en blanco, listo para cargar otra categoría. */
    private void limpiarCampos() {
        txtNombre.setText("");
        txtDescripcion.setText("");
        chkActiva.setSelected(true);
        txtNombre.requestFocus();
    }

    /** En una edición vuelca los datos de la categoría en el formulario; en un alta no hace nada. */
    private void cargarDatos() {
        if (categoria != null) {
            txtNombre.setText(categoria.getNombre());
            txtDescripcion.setText(categoria.getDescripcion());
            chkActiva.setSelected(categoria.isActiva());
        }
    }
    
    /**
     * Acción de "Guardar".
     *
     * Pasos: 1) recortar espacios, 2) validar nombre (obligatorio, letras, números y signos habituales, hasta 100
     * caracteres) y descripción (opcional, hasta 500, que es el largo de la columna), 3) volcar los
     * datos al objeto Categoria (se crea si era un alta), 4) marcar confirmado y cerrar.
     * Si algo no es válido muestra el motivo y deja el diálogo abierto. El nombre repetido no se
     * revisa acá sino en el service, que consulta la base.
     */
    private void guardarCategoria(ActionEvent e) {
        if (!Formularios.completos(this, txtNombre)) return;
        try {
            String nombre = txtNombre.getText().trim();
            String descripcion = txtDescripcion.getText().trim();

            // Validar campos obligatorios
            ValidationUtils.validarNombreDeCategoria(nombre, "Nombre");
            ValidationUtils.validarLongitudMaxima(nombre, "Nombre", 100);

            // La descripción es opcional; si viene cargada, se limita su longitud (500)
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
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    /** @return la categoría con los datos del formulario (válida solo si isConfirmed() es true). */
    public Categoria getCategoria() { return categoria; }
    /** @return true si el usuario guardó; false si cerró la ventana sin confirmar. */
    public boolean isConfirmed() { return confirmado; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Crea el formulario (nombre, descripción, activa) y los botones. */
    private void construirPantalla() {
        setLayout(new BorderLayout());
        
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        txtNombre = new JTextField(20);
        txtDescripcion = new JTextArea(3, 20);
        txtDescripcion.setLineWrap(true);
        chkActiva = new JCheckBox("Activa");
        chkActiva.setMnemonic(KeyEvent.VK_V);
        chkActiva.setSelected(true);

        ubicacion.gridx=0; ubicacion.gridy=0; pForm.add(Accesibilidad.etiqueta("Nombre (*):", txtNombre, KeyEvent.VK_N), ubicacion);
        ubicacion.gridx=1; pForm.add(txtNombre, ubicacion);

        ubicacion.gridx=0; ubicacion.gridy=1; pForm.add(Accesibilidad.etiqueta("Descripción:", txtDescripcion, KeyEvent.VK_D), ubicacion);
        ubicacion.gridx=1; pForm.add(new JScrollPane(txtDescripcion), ubicacion);

        ubicacion.gridx=1; ubicacion.gridy=2; pForm.add(chkActiva, ubicacion);
        
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        // "Limpiar Campos" en lugar de "Cancelar" (criterio común a los diálogos de
        // Productos y Proveedores): para salir se usa la X de la ventana.
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
        
        btnGuardar.addActionListener(this::guardarCategoria);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // Teclado: Enter guarda, el cursor arranca en Nombre, y el nombre se revisa al salir del campo.
        Formularios.preparar(this, btnGuardar, txtNombre);
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarNombreDeCategoria(texto, "Nombre"));
    }
}