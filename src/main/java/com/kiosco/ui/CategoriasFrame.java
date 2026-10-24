package com.kiosco.ui;

import com.kiosco.model.Categoria;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana interna (dentro del escritorio de la aplicación) para administrar categorías de productos:
 * buscar, crear, editar (doble clic) y eliminar o desactivar. Usa {@link CategoriaService}.
 * <p>
 * Qué ve el usuario: una barra de búsqueda por nombre, la casilla "Mostrar Inactivos", los botones
 * "Nueva Categoría" y "Eliminar", y una tabla con nombre, descripción, estado y cantidad de
 * productos de cada categoría. Abajo un resumen con el total de filas visibles, activas e inactivas.
 * <p>
 * Reglas importantes:
 * <ul>
 *   <li>Se muestra en el menú solo a quien tiene el permiso {@code CATEGORIAS_GESTION}; además cada
 *       operación del service lo vuelve a verificar con el usuario recibido.</li>
 *   <li>"Eliminar" ofrece dos caminos: desactivar (baja lógica: la categoría se conserva pero
 *       deja de usarse; el service lo impide si tiene productos activos) o eliminar definitivamente
 *       (el service lo impide si tiene cualquier producto asociado).</li>
 *   <li>Las reglas de negocio las aplica el service; esta clase solo muestra su mensaje cuando
 *       la operación se rechaza.</li>
 * </ul>
 * Alta y edición se hacen en {@link CategoriaDialog}; la pantalla vuelve a cargar la tabla después
 * de cada cambio. EDT es el hilo de eventos de Swing: la carga inicial se difiere con
 * {@code invokeLater} para que la ventana aparezca antes de consultar la base.
 */
public class CategoriasFrame extends JInternalFrame {

    /**
     * Índices de columna de la tabla. La fila se identifica por id (columna oculta) y no por
     * nombre, porque la base permite dos categorías con el mismo nombre; editar y eliminar
     * resuelven la categoría con findById(). Mismo criterio que ClientesFrame y ProveedoresFrame.
     */
    private static final int COL_ID        = 0;
    private static final int COL_ESTADO    = 3;
    private static final int COL_PRODUCTOS = 4;
    
    /** Service con las reglas de categorías (permisos, duplicados, bajas) y el acceso a la base. */
    private final CategoriaService categoriaService;
    /** Usuario logueado; se pasa al service para verificar permisos y registrar la auditoría. */
    private final Usuario usuarioActual;
    
    private JTable table;
    /** Línea inferior con la cantidad de categorías visibles, activas e inactivas. */
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();
    /** Datos de la tabla (solo lectura); la columna ID va oculta. */
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    /** Si está tildada se listan también las categorías dadas de baja lógica. */
    private JCheckBox chkMostrarInactivos;
    
    // Botones Principales
    private JButton btnBuscar;
    private JButton btnLimpiar;
    
    // Botones CRUD
    private JButton btnNuevo;
    private JButton btnEliminar;

    /**
     * @param usuarioActual usuario que opera la pantalla; el service verifica sus permisos en cada acción
     */
    public CategoriasFrame(Usuario usuarioActual) {
        super("Gestión de Categorias", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.categoriaService = new CategoriaService();

        initComponents();
        SwingUtilities.invokeLater(this::loadData);

    }
    
    /** Arma la pantalla (búsqueda, botones, tabla, resumen) y conecta los eventos. */
    private void initComponents() {
        setLayout(new BorderLayout());
        
        // --- PANEL BÚSQUEDA ---
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4)); // sin marco con título, como los demás listados
        pSearch.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(20);
        pSearch.add(txtBuscar);
        btnBuscar = new JButton("Buscar");
        pSearch.add(btnBuscar);
        btnLimpiar = new JButton("Limpiar");
        pSearch.add(btnLimpiar);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        pSearch.add(chkMostrarInactivos);
        
        // --- PANEL BOTONES CRUD ---
        JPanel pCrud = new JPanel(new FlowLayout(FlowLayout.LEFT));
        btnNuevo = new JButton("Nueva Categoría");
        pCrud.add(btnNuevo);
        btnEliminar = new JButton("Eliminar");
        pCrud.add(btnEliminar);
        JLabel hintCat = new JLabel("  (doble clic en una fila para editar)");
        hintCat.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
        pCrud.add(hintCat);
        
        // --- COMBINAR PANELES ---
        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pSearch, BorderLayout.NORTH);
        pNorth.add(pCrud, BorderLayout.CENTER);
        add(pNorth, BorderLayout.NORTH);
        
        // --- TABLA ---
        // "Productos" al final: es el dato que decide si una categoría se puede
        // borrar (delete bloquea si hay CUALQUIER producto asociado, incluidos los
        // inactivos); mostrarlo evita tener que intentar el borrado para saberlo.
        String[] cols = {"ID", "Nombre", "Descripción", "Estado", "Productos"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
            @Override public Class<?> getColumnClass(int col) {
                if (col == COL_ID) return Integer.class;
                return col == COL_ESTADO ? Boolean.class : String.class;
            }
        };
        table = new JTable(tableModel);
        
        // --- RENDERER GENERAL (tinte tenue de filas inactivas; la col Estado usa el badge) ---
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
                if (!isSel && col != COL_ESTADO) {
                    try {
                        int modelRow = table.convertRowIndexToModel(row);
                        Boolean activa = (Boolean) tableModel.getValueAt(modelRow, COL_ESTADO);

                        if (!activa) {
                            c.setBackground(com.kiosco.ui.soporte.Theme.FILA_INACTIVA);
                            c.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
                        } else {
                            c.setBackground(Color.WHITE);
                            c.setForeground(Color.BLACK);
                        }
                    } catch (Exception e) {
                        c.setBackground(Color.WHITE);
                    }
                }
                return c;
            }
        });

        // Estilo visual común de la aplicación: badge (texto en negrita y color) en la columna Estado
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer());

        // El id está en el modelo pero se oculta (ancho 0): no aporta al usuario, sólo sirve para identificar la fila.
        javax.swing.table.TableColumn colIdCat = table.getColumnModel().getColumn(COL_ID);
        colIdCat.setMinWidth(0); colIdCat.setMaxWidth(0);
        colIdCat.setPreferredWidth(0); colIdCat.setWidth(0);

        // Anchos
        table.getColumnModel().getColumn(1).setPreferredWidth(150);
        table.getColumnModel().getColumn(2).setPreferredWidth(250);
        table.getColumnModel().getColumn(COL_ESTADO).setPreferredWidth(80);
        table.getColumnModel().getColumn(COL_PRODUCTOS).setPreferredWidth(110);
        
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(table,
            "No hay categorías para mostrar",
            "Probá limpiar el filtro, o creá una nueva con \"Nueva Categoría\""), BorderLayout.CENTER);

        add(barraResumen, BorderLayout.SOUTH);
        
        // EVENTOS
        btnBuscar.addActionListener(e -> loadData());
        txtBuscar.addActionListener(e -> loadData());
        btnLimpiar.addActionListener(e -> { txtBuscar.setText(""); loadData(); });
        chkMostrarInactivos.addActionListener(e -> loadData());
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEliminar.addActionListener(this::handleEliminar); // elimina o desactiva según lo que elija el usuario

        // Habilitar/Deshabilitar botones según selección
        table.getSelectionModel().addListSelectionListener(e -> {
            boolean rowSelected = table.getSelectedRow() >= 0;
            btnEliminar.setEnabled(rowSelected);
        });
        
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) handleEditar(null);
            }
        });
    }
    
    /**
     * Recarga la tabla según el texto de búsqueda y la casilla de inactivos.
     * <p>
     * Pasos: 1) pedir al service todas las categorías o solo las que coinciden con el nombre,
     * 2) pedir en una sola consulta la cantidad de productos de cada una, 3) llenar la tabla
     * saltando las inactivas si la casilla no está marcada, 4) actualizar el resumen.
     * Si la consulta falla muestra el error y deja la pantalla utilizable.
     */
    private void loadData() {
        try {
            String filtro = txtBuscar.getText().trim();
            List<Categoria> lista;
            
            if (filtro.isEmpty()) {
                lista = categoriaService.findAll();
            } else {
                lista = categoriaService.findByNombre(filtro);
            }
            
            // Una sola consulta trae los conteos de todas las categorías (evita una consulta por fila).
            java.util.Map<Integer, int[]> conteos = categoriaService.contarProductosPorCategoria();

            tableModel.setRowCount(0);
            int activas = 0, inactivas = 0;
            for (Categoria c : lista) {
                // Si el checkbox de inactivos NO está marcado, mostrar solo activas
                if (!chkMostrarInactivos.isSelected() && !c.isActiva()) {
                    continue;
                }

                tableModel.addRow(new Object[]{
                    c.getId(), c.getNombre(), c.getDescripcion(), c.isActiva(),
                    textoProductos(conteos.get(c.getId()))
                });
                // Se cuenta lo que se MUESTRA, no la lista entera, para que el resumen
                // coincida con las filas visibles.
                if (c.isActiva()) activas++; else inactivas++;
            }
            int total = tableModel.getRowCount();
            if (inactivas > 0) {
                barraResumen.setDatos(total + (total == 1 ? " categoría" : " categorías"),
                    activas + (activas == 1 ? " activa" : " activas"),
                    inactivas + (inactivas == 1 ? " inactiva" : " inactivas"));
            } else {
                barraResumen.setDatos(total + (total == 1 ? " categoría" : " categorías"),
                    activas + (activas == 1 ? " activa" : " activas"));
            }
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "las categorias", ex);
        }
    }
    
    /**
     * Texto de la columna "Productos": cantidad de activos y, si los hay, de inactivos.
     *
     * Se muestran ambos porque el total decide si se puede borrar
     * ({@code CategoriaService.delete} bloquea si hay CUALQUIER producto asociado, incluidos
     * los dados de baja); una categoría con 0 activos y 3 inactivos parecería vacía pero
     * no se podría eliminar.
     *
     * @param conteo {activos, total} de la categoría, o null si no tiene productos
     */
    private String textoProductos(int[] conteo) {
        if (conteo == null) return "—";
        int activos = conteo[0];
        int inactivos = conteo[1] - activos;
        if (inactivos == 0) return String.valueOf(activos);
        return activos + "  (+" + inactivos + " inactivo" + (inactivos == 1 ? "" : "s") + ")";
    }

    /**
     * Acción de "Nueva Categoría": abre el diálogo vacío y, si se confirma, guarda con el service
     * (que verifica permiso, nombre no repetido y registra la auditoría) y recarga la tabla.
     */
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        CategoriaDialog dialog = new CategoriaDialog(parent, "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                loadData();
            } catch (Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar la categoria", ex);
            }
        }
    }
    
    /**
     * El id de la categoría de la fila seleccionada, o null si no hay ninguna.
     *
     * Punto único donde se resuelve "qué fila eligió el usuario", compartido por
     * editar y eliminar.
     */
    private Integer idSeleccionado() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), COL_ID);
    }

    /**
     * Acción de doble clic sobre una fila: relee la categoría de la base por id (para editar el
     * dato vigente y no una copia de la tabla), abre el diálogo con sus datos y guarda si se confirma.
     * Si la categoría ya no existe en la base, avisa y no hace nada.
     */
    private void handleEditar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Categoria cat = categoriaService.findById(id);
            if (cat == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró la categoría.");
                return;
            }
            
            Window parent = SwingUtilities.getWindowAncestor(this);
            CategoriaDialog dialog = new CategoriaDialog(parent, "Editar Categoría", cat);
            dialog.setVisible(true);
            if (dialog.isConfirmed()) {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                loadData();
            }
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar la categoria", ex);
        }
    }

    /**
     * Baja de una categoría: el usuario elige entre desactivarla o eliminarla definitivamente, o
     * cancelar.
     * <ul>
     *   <li>Desactivar: baja lógica; el service la rechaza si hay productos activos en la categoría.</li>
     *   <li>Eliminar: borrado físico, sin vuelta atrás; el service lo rechaza si hay cualquier
     *       producto asociado.</li>
     * </ul>
     * Cuando el service rechaza por una regla de negocio (IllegalStateException) se muestra su mensaje
     * como advertencia; cualquier otro error se informa como falla de la operación.
     */
    private void handleEliminar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Categoria cat = categoriaService.findById(id);
            if (cat == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró la categoría.");
                return;
            }

            // El nombre sólo se usa para el texto del diálogo; la acción se hace por id.
            String nombre = cat.getNombre();

            com.kiosco.ui.soporte.DialogoBaja.Opcion opcion = com.kiosco.ui.soporte.DialogoBaja.preguntar(
                this, "la categoría", nombre,
                "Solo se puede eliminar si no tiene productos asociados.");

            if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.DESACTIVAR) {
                categoriaService.cambiarEstado(id, false, usuarioActual);
                loadData();
            } else if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.ELIMINAR) {
                categoriaService.delete(id, usuarioActual);
                loadData();
            }
        } catch (IllegalStateException ex) {
            // Incumplimiento de una regla de negocio (p. ej. tiene productos), no una falla del sistema: se muestra el mensaje tal cual.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "eliminar o desactivar la categoria", ex);
        }
    }
}