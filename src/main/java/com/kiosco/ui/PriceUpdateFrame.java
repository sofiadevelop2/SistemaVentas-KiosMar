package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Categoria;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.sql.SQLException;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana para subir o bajar el precio de muchos productos a la vez.
// Ejemplo: Categoría Bebidas, Aumentar 10% → vista previa "Coca 500: $1.500 → $1.650 ..." →
// Confirmar → se actualizan y queda en Logs (con los precios viejos, para poder deshacerlo).
// Antes de cambiar nada muestra la vista previa con cada producto, de cuánto a cuánto: así un
// "500%" escrito en vez de "5%" se ve enseguida.
// Las cuentas, el permiso PRODUCTOS_PRECIOS y Logs los hace ProductoService.
//
// Mapa del archivo:
// - PriceUpdateFrame: Arma la ventana y carga las categorías y los proveedores de los filtros.
// LÓGICA (lo que hace la pantalla):
// - conectarEventos: Conecta los botones.
// - cargarDatos: Llena las listas de filtro con las categorías y proveedores activos.
// - updateButtonStates: "Actualizar Precios" se prende solo si el porcentaje es un número.
// - aplicarAjuste: Botón "Actualizar Precios".
// - confirmarConVistaPrevia: La vista previa: arriba "AUMENTO del 10%  ·  3 productos  ·
//   Bebidas", abajo cada producto con el precio de hoy y el nuevo.
// - cancelar: Cierra sin cambiar nada.
// - isUpdated: true si se cambiaron precios (así la pantalla que la abrió recarga su lista).
// DISEÑO (cómo se ve):
// - construirPantalla: Crea las piezas: categoría, proveedor, porcentaje, Aumentar/Disminuir y los
//   botones.
// - ubicarComponentes: Acomoda la pantalla:
// - alineadoDerecha: Pone el texto a la derecha, para la plata.
//
// Quién lo usa: ProductManagementFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class PriceUpdateFrame extends JDialog {
    
    // Los services: la pantalla nunca va directo a la base.
    private final ProductoService productoService;
    private final UsuarioService usuarioService;
    private final CategoriaService categoriaService; // alimenta el combo de categorías
    private final ProveedorService proveedorService; // alimenta el combo de proveedores
    // Usuario que opera la pantalla; se envía al service para validar su permiso y registrar la auditoría.
    private final Usuario usuarioActual;
    // Pasa a true solo si se escribieron precios; lo lee quien abrió el diálogo (ver isUpdated()).
    private boolean updated = false;
    
    // Filtros de alcance (el elemento con id 0 representa "sin filtro"), porcentaje y sentido del ajuste.
    // Componentes
    private JComboBox<Categoria> cmbCategoria;
    private JComboBox<Proveedor> cmbProveedor;
    private JTextField txtPorcentaje;
    private JRadioButton rbtnAumentar;
    private JRadioButton rbtnDisminuir;
    private ButtonGroup grupoPorcentaje;
    private JButton btnActualizar;
    private JButton btnCancelar;
    
    // Arma la ventana y carga las categorías y los proveedores de los filtros.
    public PriceUpdateFrame(Window parent, Usuario usuario) {
        super(parent, "Actualización Masiva de Precios", ModalityType.APPLICATION_MODAL);
        this.usuarioActual = usuario;
        
        this.productoService = new ProductoService();
        this.usuarioService = new UsuarioService();
        this.categoriaService = new CategoriaService();
        this.proveedorService = new ProveedorService();
        
        construirPantalla();
        ubicarComponentes();
        conectarEventos(); // conecta los listeners de botones y campos
        
        // Categorías y proveedores para los filtros.
        cargarDatos(); 
        
        setSize(450, 350);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    // Conecta los botones. Cada cambio en los filtros o el porcentaje revisa si se puede actualizar.
    private void conectarEventos() {
        btnActualizar.addActionListener(this::aplicarAjuste);
        btnCancelar.addActionListener(this::cancelar);
        
        // Eventos para habilitar botón actualizar
        cmbCategoria.addActionListener(e -> updateButtonStates());
        cmbProveedor.addActionListener(e -> updateButtonStates());
        txtPorcentaje.addKeyListener(new KeyAdapter() {
            public void keyReleased(KeyEvent evt) {
                updateButtonStates();
            }
        });
        rbtnAumentar.addActionListener(e -> updateButtonStates());
        rbtnDisminuir.addActionListener(e -> updateButtonStates());
    }
    
    // Llena las listas de filtro con las categorías y proveedores activos.
    // La primera opción es "Todas"/"Todos" (id 0, no existe en la base) = sin filtro.
    private void cargarDatos() {
        // Cargar categorías y proveedores
        cmbCategoria.removeAllItems();
        cmbProveedor.removeAllItems();
        
        // "Todas" / "Todos": de mentira (id 0), para no filtrar.
        Categoria catTodas = new Categoria(); catTodas.setId(0); catTodas.setNombre("Todas");
        Proveedor provTodos = new Proveedor(); provTodos.setId(0); provTodos.setNombre("Todos");
        
        cmbCategoria.addItem(catTodas);
        cmbProveedor.addItem(provTodos);
        
        // Solo activas y activos: lo desactivado no se ofrece para usar en ningún lado, y el ajuste
        // solo toca productos activos, que no pueden estar en una categoría inactiva.
        try {
            for (Categoria categoria : categoriaService.findActivas()) {
                cmbCategoria.addItem(categoria);
            }
        } catch (SQLException ex) {
            UiErrores.carga(this, "las categorias", ex);
        }
        
        try {
            for (Proveedor proveedor : proveedorService.findActivos()) {
                cmbProveedor.addItem(proveedor);
            }
        } catch (SQLException ex) {
            UiErrores.carga(this, "los proveedores", ex);
        }
    }
    
    // "Actualizar Precios" se prende solo si el porcentaje es un número. Que no sea menos de -99% lo
    // revisa el service.
    private void updateButtonStates() {
        // Validar que haya porcentaje escrito
        boolean hasPorcentaje = !txtPorcentaje.getText().trim().isEmpty();
        // Validar que sea un número válido
        try {
            if (hasPorcentaje) Formato.parsearImporte(txtPorcentaje.getText());
        } catch (NumberFormatException e) {
            hasPorcentaje = false;
        }
        
        btnActualizar.setEnabled(hasPorcentaje);
    }
    
    // Botón "Actualizar Precios".
    // 1) Lee los filtros y el porcentaje; con "Disminuir" lo pasa a negativo.
    // 2) "Todas"/"Todos" (id 0) pasan a null = sin filtro.
    // 3) Pide la vista previa; si no hay productos, avisa y termina.
    // 4) Muestra la vista previa y espera que confirme.
    // 5) Si confirma, el service escribe los precios y se avisa cuántos cambiaron.
    // El permiso lo revisa solo el service (acá se atrapa el "sin permiso").
    private void aplicarAjuste(ActionEvent e) {
        try {
            Categoria categoria = (Categoria) cmbCategoria.getSelectedItem();
            Proveedor proveedor = (Proveedor) cmbProveedor.getSelectedItem();
            Double porcentaje = Formato.parsearImporte(txtPorcentaje.getText()).doubleValue();

            if (rbtnDisminuir.isSelected()) {
                porcentaje = -porcentaje;
            }

            Integer categoriaId = (categoria != null && categoria.getId() != 0) ? categoria.getId() : null;
            Integer proveedorId = (proveedor != null && proveedor.getId() != 0) ? proveedor.getId() : null;

            // 3) y 4) Se calcula ANTES de preguntar: la pregunta muestra el resultado, no la operación.
            List<ProductoService.AjustePrecio> ajustes =
                productoService.previsualizarAjustePrecios(categoriaId, proveedorId, porcentaje);

            if (ajustes.isEmpty()) {
                Avisos.info(this, "Ningún producto activo coincide con ese filtro.\nNo hay precios para actualizar.");
                return;
            }

            if (!confirmarConVistaPrevia(ajustes, porcentaje, categoria, proveedor)) return;

            // 5) Guardar: el service vuelve a revisar y deja Logs con los precios viejos.
            int afectados = productoService.actualizarPreciosPorPorcentaje(
                categoriaId, proveedorId, porcentaje, usuarioActual);

            Avisos.exito(this, afectados + (afectados == 1 ? " precio actualizado." : " precios actualizados."));
            updated = true;
            dispose();

        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (NumberFormatException ex) {
            Avisos.error(this, "Ingrese un porcentaje válido");
        } catch (IllegalArgumentException ex) {
            // Porcentaje fuera de rango: hay que corregirlo (no es una falla).
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.operacion(this, "actualizar los precios", ex);
        } catch (Exception ex) {
            UiErrores.operacion(this, "actualizar los precios", ex);
        }
    }

    // La vista previa: arriba "AUMENTO del 10%  ·  3 productos  ·  Bebidas", abajo cada producto
    // con el precio de hoy y el nuevo. Si no hay ningún filtro, avisa en rojo que cambia TODOS los
    // productos activos. Devuelve true si confirma.
    private boolean confirmarConVistaPrevia(List<ProductoService.AjustePrecio> ajustes,
                                            double porcentaje,
                                            Categoria categoria, Proveedor proveedor) {
        DefaultTableModel modelo = new DefaultTableModel(
                new String[]{"Producto", "Precio actual", "Precio nuevo"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        for (ProductoService.AjustePrecio ajuste : ajustes) {
            modelo.addRow(new Object[]{
                ajuste.producto.getNombre(),
                Formato.moneda(ajuste.precioViejo),
                Formato.moneda(ajuste.precioNuevo)
            });
        }

        // Los importes se alinean a la derecha para poder comparar las cifras de un vistazo.
        JTable tabla = new JTable(modelo);
        tabla.setRowHeight(22);
        tabla.getColumnModel().getColumn(1).setCellRenderer(alineadoDerecha());
        tabla.getColumnModel().getColumn(2).setCellRenderer(alineadoDerecha());
        JScrollPane scroll = new JScrollPane(tabla);
        scroll.setPreferredSize(new Dimension(460, 220));

        // Encabezado: "AUMENTO del 10.0%  ·  3 productos  ·  Bebidas  ·  Proveedor" (filtros solo si hay).
        StringBuilder encabezado = new StringBuilder();
        encabezado.append(porcentaje > 0 ? "AUMENTO" : "BAJA")
                  .append(" del ").append(Math.abs(porcentaje)).append("%   ·   ")
                  .append(ajustes.size())
                  .append(ajustes.size() == 1 ? " producto" : " productos");
        if (categoria != null && categoria.getId() != 0) encabezado.append("   ·   ").append(categoria.getNombre());
        if (proveedor != null && proveedor.getId() != 0) encabezado.append("   ·   ").append(proveedor.getNombre());

        JPanel contenido = new JPanel(new BorderLayout(0, 8));
        JLabel lblCabecera = new JLabel(encabezado.toString());
        lblCabecera.setFont(lblCabecera.getFont().deriveFont(Font.BOLD, 13f));
        contenido.add(lblCabecera, BorderLayout.NORTH);
        contenido.add(scroll, BorderLayout.CENTER);

        // Sin filtros el alcance es todo el catálogo activo: se advierte de forma destacada.
        boolean todos = (categoria == null || categoria.getId() == 0)
                     && (proveedor == null || proveedor.getId() == 0);
        if (todos) {
            JLabel alcance = new JLabel(Theme.AVISO
                + " Sin filtros: alcanza a TODOS los productos activos del sistema.");
            alcance.setForeground(Theme.BADGE_DANGER_TEXT);
            contenido.add(alcance, BorderLayout.SOUTH);
        }

        int respuesta = JOptionPane.showConfirmDialog(this, contenido,
            "Confirmar actualización de precios",
            JOptionPane.YES_NO_OPTION, JOptionPane.PLAIN_MESSAGE);
        return respuesta == JOptionPane.YES_OPTION;
    }
    
    // Cierra sin cambiar nada.
    private void cancelar(ActionEvent e) {
        dispose();
    }
    
    // true si se cambiaron precios (así la pantalla que la abrió recarga su lista).
    public boolean isUpdated() {
        return updated;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    // Crea las piezas: categoría, proveedor, porcentaje, Aumentar/Disminuir y los botones.
    // "Aumentar" arranca marcado y "Actualizar Precios" arranca gris (se prende al elegir algo).
    private void construirPantalla() {
        // Categoría.
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        // Porcentaje.
        txtPorcentaje = new JTextField(10);
        
        // Aumentar o Disminuir (uno solo a la vez).
        rbtnAumentar = new JRadioButton("Aumentar");
        rbtnDisminuir = new JRadioButton("Disminuir");
        grupoPorcentaje = new ButtonGroup();
        grupoPorcentaje.add(rbtnAumentar);
        grupoPorcentaje.add(rbtnDisminuir);
        rbtnAumentar.setSelected(true);
        
        // Botones.
        btnActualizar = new JButton("Actualizar Precios");
        btnCancelar = new JButton("Cancelar");
        
        // Actualizar, gris al empezar.
        btnActualizar.setEnabled(false);
    }
    
    // Acomoda la pantalla:
    // Ejemplo:
    //   Seleccione categoría o proveedor para filtrar (o ambos)
    //   Actualización Masiva de Precios
    //   Categoría: [Bebidas ▼]   Proveedor: [Todos ▼]
    //   Porcentaje: [10] %       Tipo: (•) Aumentar  ( ) Disminuir
    //                                    [Actualizar Precios] [Cancelar]
    // 1) Arriba, la ayuda. 2) En el medio, el formulario en una grilla. 3) Abajo a la derecha, los botones.
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        // 2) El formulario.
        JPanel mainPanel = new JPanel(new GridBagLayout());
        mainPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        
        // Título.
        ubicacion.gridx = 0; ubicacion.gridy = 0; ubicacion.gridwidth = 2;
        mainPanel.add(new JLabel("Actualización Masiva de Precios"), ubicacion);
        
        // Fila 1: Categoría
        ubicacion.gridy = 1; ubicacion.gridwidth = 1;
        mainPanel.add(new JLabel("Categoría:"), ubicacion);
        ubicacion.gridx = 1; ubicacion.fill = GridBagConstraints.HORIZONTAL;
        mainPanel.add(cmbCategoria, ubicacion);
        
        // Fila 2: Proveedor
        ubicacion.gridx = 0; ubicacion.gridy = 2; ubicacion.fill = GridBagConstraints.NONE;
        mainPanel.add(new JLabel("Proveedor:"), ubicacion);
        ubicacion.gridx = 1; ubicacion.fill = GridBagConstraints.HORIZONTAL;
        mainPanel.add(cmbProveedor, ubicacion);
        
        // Fila 3: Porcentaje
        ubicacion.gridx = 0; ubicacion.gridy = 3; ubicacion.fill = GridBagConstraints.NONE;
        mainPanel.add(new JLabel("Porcentaje:"), ubicacion);
        ubicacion.gridx = 1;
        JPanel porcentajePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        porcentajePanel.add(txtPorcentaje);
        porcentajePanel.add(new JLabel("%"));
        mainPanel.add(porcentajePanel, ubicacion);
        
        // Fila 4: Tipo de ajuste
        ubicacion.gridx = 0; ubicacion.gridy = 4;
        mainPanel.add(new JLabel("Tipo:"), ubicacion);
        ubicacion.gridx = 1;
        JPanel tipoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        tipoPanel.add(rbtnAumentar);
        tipoPanel.add(rbtnDisminuir);
        mainPanel.add(tipoPanel, ubicacion);
        
        // 3) Botones.
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.add(btnActualizar);
        buttonPanel.add(btnCancelar);
        
        add(mainPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        
        // 1) La ayuda.
        JPanel infoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        infoPanel.setBorder(BorderFactory.createEtchedBorder());
        infoPanel.add(new JLabel("Seleccione categoría o proveedor para filtrar (o ambos)"));
        add(infoPanel, BorderLayout.NORTH);
    }

    // Pone el texto a la derecha, para la plata. Ejemplo: "$1.320,00".
    private DefaultTableCellRenderer alineadoDerecha() {
        DefaultTableCellRenderer dibujante = new DefaultTableCellRenderer();
        dibujante.setHorizontalAlignment(SwingConstants.RIGHT);
        return dibujante;
    }
}