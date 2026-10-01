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

public class CategoriasFrame extends JInternalFrame {

    /**
     * La fila se identifica por id, no por nombre.
     *
     * Editar y eliminar buscaban la categoría con findByNombre(nombre) y se
     * quedaban con la primera que coincidiera. Dos categorías con el mismo
     * nombre -que la base permite- y se editaba o se borraba cualquiera de las
     * dos. Mismo criterio que ClientesFrame y ProveedoresFrame: columna de id
     * oculta y findById().
     */
    private static final int COL_ID        = 0;
    private static final int COL_ESTADO    = 3;
    private static final int COL_PRODUCTOS = 4;
    
    private final CategoriaService categoriaService;
    private final Usuario usuarioActual;
    
    private JTable table;
    private JLabel lblResumen;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    
    // Botones Principales
    private JButton btnBuscar;
    private JButton btnLimpiar;
    
    // Botones CRUD
    private JButton btnNuevo;
    private JButton btnEliminar;

    public CategoriasFrame(Usuario usuarioActual) {
        super("Gestión de Categorias", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.categoriaService = new CategoriaService();

        initComponents();
        SwingUtilities.invokeLater(this::loadData);

    }
    
    private void initComponents() {
        setLayout(new BorderLayout());
        
        // --- PANEL BÚSQUEDA ---
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createTitledBorder("Búsqueda"));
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
        hintCat.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        pCrud.add(hintCat);
        
        // --- COMBINAR PANELES ---
        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pSearch, BorderLayout.NORTH);
        pNorth.add(pCrud, BorderLayout.CENTER);
        add(pNorth, BorderLayout.NORTH);
        
        // --- TABLA ---
        // "Productos" al final: es el dato que decide si una categoría se puede
        // borrar (delete bloquea si hay CUALQUIER producto asociado, incluidos los
        // inactivos) y hasta ahora no se veía en ningún lado — había que intentar
        // el borrado para enterarse.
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
                            c.setBackground(new Color(255, 240, 240)); // Rojo muy suave
                            c.setForeground(Color.GRAY);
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

        // Tema AMELIA: badge (solo texto negrita+color) en la columna Estado
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());

        // El id está en el modelo pero no se muestra: no le dice nada al usuario.
        javax.swing.table.TableColumn colIdCat = table.getColumnModel().getColumn(COL_ID);
        colIdCat.setMinWidth(0); colIdCat.setMaxWidth(0);
        colIdCat.setPreferredWidth(0); colIdCat.setWidth(0);

        // Anchos
        table.getColumnModel().getColumn(1).setPreferredWidth(150);
        table.getColumnModel().getColumn(2).setPreferredWidth(250);
        table.getColumnModel().getColumn(COL_ESTADO).setPreferredWidth(80);
        table.getColumnModel().getColumn(COL_PRODUCTOS).setPreferredWidth(110);
        
        add(new JScrollPane(table), BorderLayout.CENTER);

        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(lblResumen, BorderLayout.SOUTH);
        
        // EVENTOS
        btnBuscar.addActionListener(e -> loadData());
        txtBuscar.addActionListener(e -> loadData());
        btnLimpiar.addActionListener(e -> { txtBuscar.setText(""); loadData(); });
        chkMostrarInactivos.addActionListener(e -> loadData());
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEliminar.addActionListener(this::handleEliminar); // Unificado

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
    
    private void loadData() {
        try {
            String filtro = txtBuscar.getText().trim();
            List<Categoria> lista;
            
            if (filtro.isEmpty()) {
                lista = categoriaService.findAll();
            } else {
                lista = categoriaService.findByNombre(filtro);
            }
            
            // Una sola consulta para todos los conteos, fuera del bucle.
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
                // Se cuenta lo que se MUESTRA, no la lista entera: con el filtro
                // de inactivas puesto, un total que las incluyera no coincidiría
                // con las filas que se ven.
                if (c.isActiva()) activas++; else inactivas++;
            }
            lblResumen.setText(" Categorías: " + tableModel.getRowCount()
                + "   |   Activas: " + activas
                + (inactivas > 0 ? "   ·   Inactivas: " + inactivas : ""));
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "las categorias", ex);
        }
    }
    
    /**
     * El conteo de productos, con los inactivos a la vista si los hay.
     *
     * Se muestran los dos números porque contestan cosas distintas: el activo
     * dice qué tan usada está la categoría, y el total es el que decide si se
     * puede borrar — {@code CategoriaService.delete} bloquea si hay CUALQUIER
     * producto asociado, incluidos los dados de baja. Mostrando solo los activos,
     * una categoría con 0 activos y 3 inactivos se vería vacía y el borrado
     * fallaría igual, sin nada en pantalla que lo explicara.
     */
    private String textoProductos(int[] conteo) {
        if (conteo == null) return "—";
        int activos = conteo[0];
        int inactivos = conteo[1] - activos;
        if (inactivos == 0) return String.valueOf(activos);
        return activos + "  (+" + inactivos + " inactivo" + (inactivos == 1 ? "" : "s") + ")";
    }

    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        CategoriaDialog dialog = new CategoriaDialog(parent, "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                categoriaService.save(dialog.getCategoria(), usuarioActual);
                loadData();
            } catch (Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "guardar la categoria", ex);
            }
        }
    }
    
    /**
     * El id de la categoría de la fila seleccionada, o null si no hay ninguna.
     *
     * Un solo lugar donde se resuelve "qué fila eligió el usuario", para que
     * editar y eliminar no puedan diferir.
     */
    private Integer idSeleccionado() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), COL_ID);
    }

    private void handleEditar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Categoria cat = categoriaService.findById(id);
            if (cat == null) {
                JOptionPane.showMessageDialog(this, "No se encontró la categoría.");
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
            com.kiosco.util.UiErrores.operacion(this, "guardar la categoria", ex);
        }
    }

    // LÓGICA UNIFICADA: ELIMINAR O DESACTIVAR
    private void handleEliminar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Categoria cat = categoriaService.findById(id);
            if (cat == null) {
                JOptionPane.showMessageDialog(this, "No se encontró la categoría.");
                return;
            }

            // El nombre sale del objeto recién leído, no de la tabla: es para el
            // texto del diálogo, mientras que el id es lo que manda para actuar.
            String nombre = cat.getNombre();

            com.kiosco.util.DialogoBaja.Opcion opcion = com.kiosco.util.DialogoBaja.preguntar(
                this, "la categoría", nombre,
                "Solo se puede eliminar si no tiene productos asociados.");

            if (opcion == com.kiosco.util.DialogoBaja.Opcion.DESACTIVAR) {
                categoriaService.cambiarEstado(id, false, usuarioActual);
                loadData();
            } else if (opcion == com.kiosco.util.DialogoBaja.Opcion.ELIMINAR) {
                categoriaService.delete(id, usuarioActual);
                loadData();
            }
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede eliminar", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "eliminar o desactivar la categoria", ex);
        }
    }
}