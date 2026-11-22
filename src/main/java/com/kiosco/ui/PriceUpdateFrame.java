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

/**
 * Diálogo modal (bloquea la ventana de atrás hasta cerrarse) para actualizar de forma masiva los
 * precios de venta. Sirve cuando sube o baja el costo de una línea completa y no conviene editar
 * los productos de a uno.
 *
 * Cómo se usa:
 * - Se elige una categoría, un proveedor o ambos; "Todas"/"Todos" significa sin filtro.
 * - Se escribe el porcentaje (con punto decimal) y se marca si es aumento o disminución.
 * - El botón "Actualizar Precios" solo se habilita cuando el porcentaje es un número válido.
 * - Al confirmar se muestra una vista previa producto por producto (precio actual y precio
 *   nuevo); los cambios se escriben recién después de aceptarla.
 *
 * Colabora con ProductoService, que calcula la vista previa, valida el porcentaje, exige
 * el permiso PRODUCTOS_PRECIOS y guarda los precios dejando un registro de auditoría.
 * CategoriaService y ProveedorService solo alimentan los combos de filtro.
 * Quien abre el diálogo puede consultar isUpdated() para saber si hubo cambios y
 * refrescar su listado.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - PriceUpdateFrame: Arma el diálogo completo y lo deja listo para mostrar.
 * LÓGICA (lo que hace la pantalla):
 * - conectarEventos: Conecta los listeners.
 * - cargarDatos: Llena los combos de filtro con las categorías y los proveedores existentes.
 * - updateButtonStates: Habilita el botón "Actualizar Precios" solo si el porcentaje es un número
 *   interpretable.
 * - aplicarAjuste: Pide confirmación mostrando el resultado exacto, y recién ahí escribe.
 * - confirmarConVistaPrevia: La vista previa: cuántos productos y, uno por uno, de cuánto a
 *   cuánto.
 * - cancelar: Cierra el diálogo sin modificar nada.
 * - isUpdated: true si se actualizaron precios; permite a la pantalla que abrió el diálogo
 *   refrescar su listado.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea los componentes.
 * - ubicarComponentes: Ubica los componentes: aviso arriba, formulario (grilla) al centro y
 *   botones abajo a la derecha.
 * - alineadoDerecha: Dibujante de celdas que alinea el texto a la derecha (para las columnas de
 *   importes).
 */
public class PriceUpdateFrame extends JDialog {
    
    // --- Servicios y estado ---
    // Los servicios son la capa de reglas de negocio: la pantalla no accede a la base de datos
    // directamente, siempre pasa por ellos.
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
    
    /**
     * Arma el diálogo completo y lo deja listo para mostrar.
     *
     * @param parent ventana dueña del diálogo (sobre ella se centra y se bloquea mientras está abierto)
     * @param usuario usuario logueado; el service verifica que tenga permiso de actualizar precios
     */
    public PriceUpdateFrame(Window parent, Usuario usuario) {
        super(parent, "Actualización Masiva de Precios", ModalityType.APPLICATION_MODAL);
        this.usuarioActual = usuario;
        
        // --- Inicialización de servicios ---
        this.productoService = new ProductoService();
        this.usuarioService = new UsuarioService();
        this.categoriaService = new CategoriaService();
        this.proveedorService = new ProveedorService();
        
        construirPantalla();
        ubicarComponentes();
        conectarEventos(); // conecta los listeners de botones y campos
        
        // --- Carga de datos (categorías y proveedores para los filtros) ---
        cargarDatos(); 
        
        setSize(450, 350);
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════
    
    /** Conecta los listeners. Todo cambio en los filtros o el porcentaje re-evalúa si se puede actualizar. */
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
    
    /**
     * Llena los combos de filtro con las categorías y los proveedores existentes.
     *
     * El primer elemento de cada combo es un objeto "ficticio" con id 0 ("Todas"/"Todos"): no existe
     * en la base y representa la ausencia de filtro (ver aplicarAjuste). Si falla la
     * carga de una lista, se informa el error y el combo queda solo con la opción "sin filtro".
     */
    private void cargarDatos() {
        // Cargar categorías y proveedores
        cmbCategoria.removeAllItems();
        cmbProveedor.removeAllItems();
        
        // Objetos "dummy" para representar "Todas/Todos"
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
    
    /**
     * Habilita el botón "Actualizar Precios" solo si el porcentaje es un número interpretable.
     *
     * Es una ayuda visual para evitar clics inútiles. El rango permitido (por ejemplo, no bajar de
     * -99%) lo valida el service al calcular la vista previa.
     */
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
    
    /**
     * Pide confirmación mostrando el resultado exacto, y recién ahí escribe.
     * - 1) Lee los filtros y el porcentaje; si se eligió "Disminuir" lo vuelve negativo.
     * - 2) Convierte la opción "Todas"/"Todos" (id 0) en null, que para el service
     *   significa "sin filtro".
     * - 3) Pide al service la vista previa; si no hay productos, avisa y termina.
     * - 4) Muestra la vista previa y espera la confirmación.
     * - 5) Si se acepta, el service escribe los precios y se informa cuántos cambiaron.
     * No revalida el permiso en esta pantalla: la única guarda es la de ProductoService
     * (permiso PRODUCTOS_PRECIOS), y acá se atrapa SinPermisoException. Tener una
     * segunda guarda en la UI permitiría criterios que divergen entre sí.
     *
     * Errores: porcentaje no numérico y porcentaje fuera de rango se muestran como avisos de
     * corrección; cualquier falla de base de datos se informa como error de la operación.
     */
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

            // Se calcula ANTES de preguntar: la confirmación tiene que mostrar el resultado, no
            // describir la operación. Un "5%" tipeado como "500%" se ve al instante en la columna de
            // precios nuevos; en un mensaje que dice "¿aumentar 500%?" se lee por arriba y se acepta.
            List<ProductoService.AjustePrecio> ajustes =
                productoService.previsualizarAjustePrecios(categoriaId, proveedorId, porcentaje);

            if (ajustes.isEmpty()) {
                Avisos.info(this, "Ningún producto activo coincide con ese filtro.\nNo hay precios para actualizar.");
                return;
            }

            if (!confirmarConVistaPrevia(ajustes, porcentaje, categoria, proveedor)) return;

            // Escritura real: el service vuelve a validar permiso y porcentaje, aplica los precios y
            // registra la auditoría con los precios previos. Devuelve la cantidad de productos tocados.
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
            // Regla de negocio (porcentaje fuera de rango): es una corrección, no una falla.
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.operacion(this, "actualizar los precios", ex);
        } catch (Exception ex) {
            UiErrores.operacion(this, "actualizar los precios", ex);
        }
    }

    /**
     * La vista previa: cuántos productos y, uno por uno, de cuánto a cuánto.
     *
     * Una acción que toca muchos registros a la vez tiene que dejar ver el resultado antes de
     * escribirlo (mismo criterio que la anulación de compra, que muestra número, proveedor y
     * factura antes de confirmar).
     *
     * El cuadro muestra un encabezado (tipo de ajuste, porcentaje, cantidad de productos y filtros
     * aplicados), una tabla de solo lectura con precio actual y nuevo, y, si no hay ningún filtro,
     * una advertencia en rojo de que el cambio alcanza a todos los productos activos.
     *
     * @param ajustes resultado calculado por el service (los mismos valores que se guardarán)
     * @param porcentaje porcentaje con signo: negativo es una baja
     * @return true si la usuaria aceptó (botón Sí); false si dijo No o cerró el cuadro
     */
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
    
    /** Cierra el diálogo sin modificar nada. */
    private void cancelar(ActionEvent e) {
        dispose();
    }
    
    /** @return true si se actualizaron precios; permite a la pantalla que abrió el diálogo refrescar su listado. */
    public boolean isUpdated() {
        return updated;
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════
    
    /** Crea los componentes. "Aumentar" arranca marcado y el botón de actualizar, deshabilitado. */
    private void construirPantalla() {
        // Combobox
        cmbCategoria = new JComboBox<>();
        cmbProveedor = new JComboBox<>();
        
        // Campo de porcentaje
        txtPorcentaje = new JTextField(10);
        
        // Radio buttons
        rbtnAumentar = new JRadioButton("Aumentar");
        rbtnDisminuir = new JRadioButton("Disminuir");
        grupoPorcentaje = new ButtonGroup();
        grupoPorcentaje.add(rbtnAumentar);
        grupoPorcentaje.add(rbtnDisminuir);
        rbtnAumentar.setSelected(true);
        
        // Botones
        btnActualizar = new JButton("Actualizar Precios");
        btnCancelar = new JButton("Cancelar");
        
        // Configurar componentes
        btnActualizar.setEnabled(false);
    }
    
    /** Ubica los componentes: aviso arriba, formulario (grilla) al centro y botones abajo a la derecha. */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());
        
        // Panel principal
        JPanel mainPanel = new JPanel(new GridBagLayout());
        mainPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.insets = new Insets(5, 5, 5, 5);
        ubicacion.anchor = GridBagConstraints.WEST;
        
        // Título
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
        
        // Panel de botones
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.add(btnActualizar);
        buttonPanel.add(btnCancelar);
        
        add(mainPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        
        // Panel de información
        JPanel infoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        infoPanel.setBorder(BorderFactory.createEtchedBorder());
        infoPanel.add(new JLabel("Seleccione categoría o proveedor para filtrar (o ambos)"));
        add(infoPanel, BorderLayout.NORTH);
    }

    /** Dibujante de celdas que alinea el texto a la derecha (para las columnas de importes). */
    private DefaultTableCellRenderer alineadoDerecha() {
        DefaultTableCellRenderer dibujante = new DefaultTableCellRenderer();
        dibujante.setHorizontalAlignment(SwingConstants.RIGHT);
        return dibujante;
    }
}