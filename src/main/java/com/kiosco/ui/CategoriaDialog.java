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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana para crear o editar una categoría: nombre, descripción y "Activa".
// Ejemplo: "Nueva Categoría" → se escribe "Helados" → Guardar → CategoriasFrame la guarda.
// "Guardar" (Alt+G) revisa los datos; "Limpiar Campos" (Alt+L) vacía todo; para salir sin guardar, la X.
// No va a la base: solo arma el objeto. Lo guarda CategoriasFrame con CategoriaService (que revisa
// el permiso y que el nombre no se repita) si isConfirmed() es true.
//
// Mapa del archivo:
// - CategoriaDialog: Abre la ventana centrada sobre "parent".
// LÓGICA (lo que hace la pantalla):
// - limpiarCampos: Deja el formulario en blanco, listo para cargar otra categoría.
// - cargarDatos: En una edición vuelca los datos de la categoría en el formulario; en un alta no
//   hace nada.
// - guardarCategoria: Botón "Guardar".
// - getCategoria: La categoría con los datos cargados (sirve solo si isConfirmed() es true).
// - isConfirmed: true si se guardó; false si se cerró con la X.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el formulario de categoría.
//
// Quién lo usa: CategoriasFrame, ProductoEditFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class CategoriaDialog extends JDialog {
    
    private JTextField txtNombre;
    private JTextArea txtDescripcion;
    private JCheckBox chkActiva;
    private JButton btnGuardar, btnLimpiar;
    
    // Categoría que se edita; null en un alta hasta que se confirma y se crea el objeto.
    private Categoria categoria;
    // true solo si el usuario guardó con datos válidos; el llamador lo consulta antes de persistir.
    private boolean confirmado = false;
    
    // Abre la ventana centrada sobre "parent". categoria = la que se edita, o null para una nueva.
    public CategoriaDialog(Window parent, String title, Categoria categoria) {
        super(parent, title, ModalityType.APPLICATION_MODAL);
        this.categoria = categoria;
        construirPantalla();
        cargarDatos();
        pack();
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    // Deja el formulario en blanco, listo para cargar otra categoría.
    private void limpiarCampos() {
        txtNombre.setText("");
        txtDescripcion.setText("");
        chkActiva.setSelected(true);
        txtNombre.requestFocus();
    }

    // En una edición vuelca los datos de la categoría en el formulario; en un alta no hace nada.
    private void cargarDatos() {
        if (categoria != null) {
            txtNombre.setText(categoria.getNombre());
            txtDescripcion.setText(categoria.getDescripcion());
            chkActiva.setSelected(categoria.isActiva());
        }
    }
    
    // Botón "Guardar".
    // Ejemplo: nombre "x" → aviso "debe tener al menos 2 letras" y la ventana sigue abierta.
    // 1) Nombre obligatorio (si falta, se marca en rojo).
    // 2) Revisa: nombre con al menos 2 letras y hasta 100; descripción hasta 500.
    // 3) Pasa los datos al objeto (si es nueva, lo crea).
    // 4) Marca "confirmado" y cierra.
    // Si algo está mal, muestra el motivo. El nombre repetido lo revisa el service.
    private void guardarCategoria(ActionEvent e) {
        // 1) ¿Hay nombre?
        if (!Formularios.completos(this, txtNombre)) return;
        try {
            String nombre = txtNombre.getText().trim();
            String descripcion = txtDescripcion.getText().trim();

            // 2) Revisar.
            ValidationUtils.validarNombreDeCategoria(nombre, "Nombre");
            ValidationUtils.validarLongitudMaxima(nombre, "Nombre", 100);

            // La descripción es opcional; si viene cargada, se limita su longitud (500)
            if (!descripcion.isEmpty()) {
                ValidationUtils.validarLongitudMaxima(descripcion, "Descripción", 500);
            }

            // 3) Pasar al objeto.
            if (categoria == null) categoria = new Categoria();
            categoria.setNombre(nombre);
            categoria.setDescripcion(descripcion);
            categoria.setActiva(chkActiva.isSelected());
            
            // 4) Listo.
            confirmado = true;
            dispose();
            
        } catch (IllegalArgumentException ex) {
            // Dato mal cargado: se muestra el motivo y la ventana sigue abierta.
            Avisos.advertencia(this, ex.getMessage());
        }
    }
    
    // La categoría con los datos cargados (sirve solo si isConfirmed() es true).
    public Categoria getCategoria() { return categoria; }
    // true si se guardó; false si se cerró con la X.
    public boolean isConfirmed() { return confirmado; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Arma el formulario de categoría.
    // Ejemplo: Nombre (*): [Bebidas] / Descripción: [Gaseosas y aguas] / [x] Activa / [Limpiar Campos] ... [Guardar]
    // 1) El formulario, en una grilla (GridBagLayout) de 2 columnas: etiqueta a la izquierda, campo a
    //    la derecha.
    // 2) Los campos: Nombre, Descripción (varias líneas) y "Activa" (marcada al empezar).
    // 3) Abajo los botones: "Limpiar Campos" a la izquierda y "Guardar" a la derecha. No hay
    //    "Cancelar": para salir, la X (igual que en Productos y Proveedores).
    // 4) Qué hace cada botón.
    // 5) Teclado: Enter guarda, el cursor arranca en Nombre y el nombre se revisa al salir del campo.
    private void construirPantalla() {
        setLayout(new BorderLayout());
        
        // 1) La grilla.
        JPanel pForm = new JPanel(new GridBagLayout());
        pForm.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        
        // 2) Los campos.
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
        
        // 3) Botones.
        JPanel pBtns = new JPanel(new BorderLayout());
        pBtns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        btnGuardar = new JButton("Guardar");
        btnGuardar.setMnemonic(KeyEvent.VK_G);
        btnLimpiar = new JButton("Limpiar Campos");
        btnLimpiar.setMnemonic(KeyEvent.VK_L);
        pBtns.add(btnLimpiar, BorderLayout.WEST);
        pBtns.add(btnGuardar, BorderLayout.EAST);
        
        add(pForm, BorderLayout.CENTER);
        add(pBtns, BorderLayout.SOUTH);
        
        // 4) Qué hace cada botón.
        btnGuardar.addActionListener(this::guardarCategoria);
        btnLimpiar.addActionListener(e -> limpiarCampos());

        // 5) Teclado.
        Formularios.preparar(this, btnGuardar, txtNombre);
        Formularios.validarAlSalir(txtNombre, texto -> ValidationUtils.validarNombreDeCategoria(texto, "Nombre"));
    }
}