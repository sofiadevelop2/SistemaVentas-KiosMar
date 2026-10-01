package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProveedorService;

public class ProveedoresFrame extends JInternalFrame {

    private final ProveedorService proveedorService;
    private Usuario usuarioActual;

    private JTable table;
    private JLabel lblResumen;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    
    /**
     * La fila se identifica por id, no por nombre.
     *
     * Editar, eliminar y ver historial buscaban el proveedor con
     * findByFiltro(nombre) y se quedaban con el primero que coincidiera. Dos
     * proveedores con el mismo nombre -que la base permite- y se editaba o se
     * borraba cualquiera de los dos. Es el mismo defecto que ClientesFrame ya
     * documenta y resolvió con una columna de id oculta.
     */
    private static final int COL_ID     = 0;
    private static final int COL_ESTADO = 6;

    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    private JButton btnEliminar;
    private JButton btnHistorial;

    public ProveedoresFrame(Usuario usuarioActual) {
        super("Gestión de Proveedores", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.proveedorService = new ProveedorService();
        
        initializeComponents();
        setupLayout();
        setupEvents();
        
        SwingUtilities.invokeLater(this::loadProveedores);
    }
    
    private void initializeComponents() {
        // Modelo de tabla
        tableModel = new DefaultTableModel() {
            @Override public boolean isCellEditable(int row, int col) { return false; }
            @Override public Class<?> getColumnClass(int col) {
                if (col == COL_ID) return Integer.class;
                return col == COL_ESTADO ? Boolean.class : String.class;
            }
        };
        
        table = new JTable(tableModel);
        String[] cols = {"ID", "Nombre", "CUIT", "Teléfono", "Email", "Dirección", "Estado"};
        for(String c : cols) tableModel.addColumn(c);
        
        // --- 1. RENDERER GENERAL (Para filas inactivas) ---
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer(){
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
                
                if(!isSel) {
                    try {
                        int modelRow = table.convertRowIndexToModel(row);
                        Boolean activo = (Boolean)tableModel.getValueAt(modelRow, COL_ESTADO);
                        
                        if(!activo) {
                            c.setBackground(new Color(255, 240, 240)); // Rojo muy suave para toda la fila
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
        
        // --- 2. RENDERER ESPECÍFICO PARA COLUMNA ESTADO ---
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int row, int col) {
                super.getTableCellRendererComponent(table, value, isSel, hasFocus, row, col);
                setHorizontalAlignment(SwingConstants.CENTER);
                
                if (value instanceof Boolean) {
                    boolean activo = (Boolean) value;
                    setText(activo ? "ACTIVO" : "INACTIVO");
                    
                    if (!isSel) {
                        if (activo) {
                            setBackground(new Color(200, 255, 200)); // Verde claro
                        } else {
                            setBackground(new Color(255, 200, 200)); // Rojo claro
                        }
                        setForeground(Color.BLACK);
                    } else {
                        setBackground(table.getSelectionBackground());
                        setForeground(table.getSelectionForeground());
                    }
                }
                return this;
            }
        });
        // Tema AMELIA: badge en la columna Estado
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.util.Theme.badgeRenderer());

        // El id está en el modelo pero no se muestra: no le dice nada al usuario.
        javax.swing.table.TableColumn colIdProv = table.getColumnModel().getColumn(COL_ID);
        colIdProv.setMinWidth(0); colIdProv.setMaxWidth(0);
        colIdProv.setPreferredWidth(0); colIdProv.setWidth(0);

        // Ajuste de anchos
        int[] widths = {0, 200, 100, 100, 150, 150, 80};
        for(int i=0; i<widths.length; i++) {
            if(i < table.getColumnCount()) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        
        txtBuscar = new JTextField(20);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
        
        // Sin botón "Editar": se edita con doble clic en la fila. Existía el campo
        // y se lo habilitaba en updateButtons(), pero nunca se agregó a un panel.
        btnNuevo = new JButton("Nuevo Proveedor");
        btnEliminar = new JButton("Eliminar");
        btnHistorial = new JButton("Ver Historial");
    }
    
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createTitledBorder("Búsqueda"));
        pSearch.add(new JLabel("Buscar:"));
        pSearch.add(txtBuscar);
        pSearch.add(btnBuscar);
        pSearch.add(btnLimpiar);
        pSearch.add(chkMostrarInactivos);
        
        JPanel pBtns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pBtns.add(btnNuevo);
        pBtns.add(btnEliminar);
        pBtns.add(btnHistorial);
        JLabel hintProv = new JLabel("  (doble clic en una fila para editar)");
        hintProv.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        pBtns.add(hintProv);
        
        JPanel top = new JPanel(new BorderLayout());
        top.add(pSearch, BorderLayout.NORTH);
        top.add(pBtns, BorderLayout.CENTER);
        
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);

        lblResumen = new JLabel(" ");
        lblResumen.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(lblResumen, BorderLayout.SOUTH);
    }
    
    private void setupEvents() {
        btnBuscar.addActionListener(this::handleBuscar);
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            loadProveedores();
        });
        txtBuscar.addActionListener(this::handleBuscar);
        
        btnNuevo.addActionListener(this::handleNuevo);
        btnEliminar.addActionListener(this::handleEliminar);
        btnHistorial.addActionListener(this::handleHistorial);

        chkMostrarInactivos.addActionListener(e -> loadProveedores());
        
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if(e.getClickCount() == 2) handleEditar(null);
            }
        });
    }
    
    private void loadProveedores() {
        try {
            String filtro = txtBuscar.getText().trim();
            List<Proveedor> lista;
            
            if(filtro.isEmpty()) lista = proveedorService.findAll();
            else lista = proveedorService.findByFiltro(filtro);
            
            if(!chkMostrarInactivos.isSelected()) {
                lista = lista.stream().filter(Proveedor::isActivo).collect(Collectors.toList());
            }
            
            tableModel.setRowCount(0);
            int activos = 0, inactivos = 0;
            for(Proveedor p : lista) {
                tableModel.addRow(new Object[]{
                    p.getId(), p.getNombre(), p.getCuit(), p.getTelefono(),
                    p.getEmail(), p.getDireccion(), p.isActivo()
                });
                if (p.isActivo()) activos++; else inactivos++;
            }
            lblResumen.setText(" Proveedores: " + tableModel.getRowCount()
                + "   |   Activos: " + activos
                + (inactivos > 0 ? "   ·   Inactivos: " + inactivos : ""));
        } catch(SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los proveedores", ex);
        }
    }
    
    private void handleBuscar(ActionEvent e) {
        loadProveedores();
    }
    
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        ProveedorDialog dialog = new ProveedorDialog(parent, "Nuevo Proveedor", null);
        dialog.setVisible(true);
        
        if(dialog.isConfirmed()) {
            try {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                loadProveedores();
                JOptionPane.showMessageDialog(this, "Proveedor guardado.");
            } catch (Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "guardar el proveedor", ex);
            }
        }
    }
    
    /**
     * El id del proveedor de la fila seleccionada, o null si no hay ninguna.
     *
     * Un solo lugar donde se resuelve "qué fila eligió el usuario", para que
     * editar, eliminar e historial no puedan diferir.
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
            Proveedor p = proveedorService.findById(id);
            if (p == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el proveedor.");
                return;
            }
            Window parent = SwingUtilities.getWindowAncestor(this);
            ProveedorDialog dialog = new ProveedorDialog(parent, "Editar Proveedor", p);
            dialog.setVisible(true);
            
            if(dialog.isConfirmed()) {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                loadProveedores();
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el proveedor", ex);
        }
    }
    
    private void handleEliminar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Proveedor proveedorSeleccionado = proveedorService.findById(id);
            if (proveedorSeleccionado == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el proveedor.");
                return;
            }

            // El nombre sale del objeto recién leído, no de la tabla: es para el
            // texto del diálogo, mientras que el id es lo que manda para actuar.
            String nombre = proveedorSeleccionado.getNombre();

            com.kiosco.util.DialogoBaja.Opcion opcion = com.kiosco.util.DialogoBaja.preguntar(
                this, "el proveedor", nombre,
                "Solo se puede eliminar si no tiene compras registradas ni productos asignados.");

            if (opcion == com.kiosco.util.DialogoBaja.Opcion.DESACTIVAR) {
                Proveedor p = proveedorService.findById(id);
                p.setActivo(false);
                proveedorService.save(p, usuarioActual);
                loadProveedores();
            } else if (opcion == com.kiosco.util.DialogoBaja.Opcion.ELIMINAR) {
                proveedorService.delete(id, usuarioActual);
                loadProveedores();
            }
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede eliminar", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "eliminar o desactivar el proveedor", ex);
        }
    }
    
    private void handleHistorial(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;
        try {
            Proveedor p = proveedorService.findById(id);
            if (p == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el proveedor.");
                return;
            }
            Window parent = SwingUtilities.getWindowAncestor(this);
            new ProveedorHistorialDialog(parent, p).setVisible(true);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "los proveedores", ex);
        }
    }

    private void updateButtons() {
        boolean sel = table.getSelectedRow() >= 0;
        btnEliminar.setEnabled(sel);
        btnHistorial.setEnabled(sel);
    }
}