package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.List;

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
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.service.ClienteService;

public class ClientesFrame extends JInternalFrame {

    /** Columna oculta con el id: es lo que identifica la fila, no el nombre. */
    private static final int COL_ID = 0;
    /** Última columna, solo cuando se muestran los activos. */
    private static final int COL_ESTADO = 7;

    private final ClienteService clienteService;
    private final Usuario usuarioActual;

    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    private JLabel lblTotalRegistros;

    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    private JButton btnEditar;
    private JButton btnAccionEstado;

    public ClientesFrame(Usuario usuarioActual) {
        super("Gestión de Clientes", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.clienteService = new ClienteService();

        initComponents();
        setupEvents();

        SwingUtilities.invokeLater(this::loadData);
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        
        JPanel pTop = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pTop.setBorder(BorderFactory.createTitledBorder("Búsqueda"));
        pTop.add(new JLabel("Buscar:"));
        txtBuscar = new JTextField(20);
        pTop.add(txtBuscar);
        btnBuscar = new JButton("Buscar");
        pTop.add(btnBuscar);
        btnLimpiar = new JButton("Limpiar");
        pTop.add(btnLimpiar);
        chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
        pTop.add(chkMostrarInactivos);
        
        JPanel pCrud = new JPanel(new FlowLayout(FlowLayout.LEFT));
        btnNuevo = new JButton("Nuevo Cliente");
        pCrud.add(btnNuevo);
        btnEditar = new JButton("Editar"); // no se agrega: se edita con doble clic
        btnAccionEstado = new JButton("Eliminar");
        pCrud.add(btnAccionEstado);
        JLabel hintCli = new JLabel("  (doble clic en una fila para editar)");
        hintCli.setForeground(com.kiosco.util.Theme.TEXT_INACTIVE);
        pCrud.add(hintCli);
        
        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pTop, BorderLayout.NORTH);
        pNorth.add(pCrud, BorderLayout.CENTER);
        add(pNorth, BorderLayout.NORTH);

        tableModel = new DefaultTableModel(0, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new ClienteColorRenderer()); 
        
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel pSouth = new JPanel(new BorderLayout());
        lblTotalRegistros = new JLabel("Registros: 0");
        pSouth.add(lblTotalRegistros, BorderLayout.WEST);
        add(pSouth, BorderLayout.SOUTH);
    }

    private void setupEvents() {
        btnBuscar.addActionListener(e -> loadData());
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            loadData();
        });
        
        chkMostrarInactivos.addActionListener(e -> {
            loadData();
            if (chkMostrarInactivos.isSelected()) {
                btnAccionEstado.setText("Reactivar");
            } else {
                btnAccionEstado.setText("Eliminar");
            }
        });

        btnNuevo.addActionListener(e -> handleNuevo());
        btnAccionEstado.addActionListener(e -> handleAccionBoton());
        
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if(e.getClickCount() == 2) handleEditar();
            }
        });
    }

    private void loadData() {
        try {
            boolean mostrarSoloInactivos = chkMostrarInactivos.isSelected();
            List<Cliente> lista = clienteService.findByFiltroGlobal(txtBuscar.getText(), mostrarSoloInactivos);
            
            // La columna 0 es el ID y va oculta. Antes la tabla arrancaba en
            // "Nombre" y editar/eliminar volvían a buscar el cliente POR NOMBRE:
            //   findByNombre(nombre).filter(c -> c.getNombre().equals(nombre)).findFirst()
            // El problema es que los clientes son únicos por nombre + apellido, no
            // por nombre: "Juan Pérez" y "Juan Gómez" conviven perfectamente, y ahí
            // findFirst() devolvía cualquiera de los dos. O sea que se podía
            // eliminar definitivamente al cliente equivocado. Con el id no hay
            // ambigüedad posible. (UsuariosFrame ya lo hacía así.)
            String[] cols = mostrarSoloInactivos ?
                new String[]{"ID", "Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección"} :
                new String[]{"ID", "Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección", "Estado"};

            tableModel.setColumnIdentifiers(cols);
            tableModel.setRowCount(0);

            for (Cliente c : lista) {
                if (mostrarSoloInactivos) {
                    tableModel.addRow(new Object[]{
                        c.getId(), c.getNombre(), c.getApellido(), c.getDocumento(),
                        c.getTelefono(), c.getEmail(), c.getDireccion()
                    });
                } else {
                    tableModel.addRow(new Object[]{
                        c.getId(), c.getNombre(), c.getApellido(), c.getDocumento(),
                        c.getTelefono(), c.getEmail(), c.getDireccion(),
                        c.isActivo() ? "ACTIVO" : "INACTIVO"
                    });
                }
            }
            lblTotalRegistros.setText("Total: " + lista.size());

            ocultarColumnaId();
            if (!mostrarSoloInactivos) {
                table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(
                    com.kiosco.util.Theme.badgeRenderer());
            }

        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.carga(this, "los clientes", ex);
        }
    }

    /** El id está en el modelo pero no se muestra: no le dice nada al usuario. */
    private void ocultarColumnaId() {
        javax.swing.table.TableColumn col = table.getColumnModel().getColumn(COL_ID);
        col.setMinWidth(0);
        col.setMaxWidth(0);
        col.setPreferredWidth(0);
        col.setWidth(0);
    }

    /**
     * El id del cliente de la fila seleccionada, o null si no hay ninguna.
     *
     * Un solo lugar donde se resuelve "qué fila eligió el usuario", para que
     * editar y eliminar no puedan diferir. {@code convertRowIndexToModel} es
     * obligatorio: la vista puede estar ordenada distinto que el modelo.
     */
    private Integer idSeleccionado() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), COL_ID);
    }

    private void handleNuevo() {
        Cliente nuevo = new Cliente();
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            try {
                clienteService.save(dialog.getCliente(), usuarioActual);
                JOptionPane.showMessageDialog(this, "Cliente guardado.");
                loadData();
            } catch (Exception ex) {
                com.kiosco.util.UiErrores.operacion(this, "guardar el cliente", ex);
            }
        }
    }

    private void handleEditar() {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Cliente c = clienteService.findById(id);

            if (c == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el cliente.");
                return;
            }

            ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Editar Cliente", c);
            dialog.setVisible(true);
            
            if (dialog.isConfirmed()) {
                clienteService.save(dialog.getCliente(), usuarioActual);
                JOptionPane.showMessageDialog(this, "Cambios guardados.");
                loadData();
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el cliente", ex);
        }
    }

    private void handleAccionBoton() {
        Integer id = idSeleccionado();
        if (id == null) {
            JOptionPane.showMessageDialog(this, "Seleccione un cliente.");
            return;
        }

        try {
            Cliente clienteSeleccionado = clienteService.findById(id);

            if (clienteSeleccionado == null) {
                JOptionPane.showMessageDialog(this, "No se encontró el cliente.");
                return;
            }

            // Para el diálogo: nombre y apellido, que es como el usuario lo
            // reconoce. El id manda para actuar; el nombre completo, para leer.
            String nombre = (clienteSeleccionado.getNombre() + " "
                + (clienteSeleccionado.getApellido() != null
                    ? clienteSeleccionado.getApellido() : "")).trim();

            if (chkMostrarInactivos.isSelected()) {
                clienteService.cambiarEstado(id, true, usuarioActual);
                JOptionPane.showMessageDialog(this, "Cliente Reactivado Exitosamente.");
                loadData();
            } else {
                com.kiosco.util.DialogoBaja.Opcion opcion = com.kiosco.util.DialogoBaja.preguntar(
                    this, "el cliente", nombre,
                    "Solo se puede eliminar si no tiene ventas ni movimientos de cuenta corriente.");

                if (opcion == com.kiosco.util.DialogoBaja.Opcion.DESACTIVAR) {
                    clienteService.cambiarEstado(id, false, usuarioActual);
                    JOptionPane.showMessageDialog(this, "Cliente enviado a Inactivos.");
                    loadData();
                } else if (opcion == com.kiosco.util.DialogoBaja.Opcion.ELIMINAR) {
                    clienteService.deleteFisico(id, usuarioActual);
                    JOptionPane.showMessageDialog(this, "Cliente eliminado permanentemente.");
                    loadData();
                }
            }
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "No se puede eliminar", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "cambiar el estado del cliente", ex);
        }
    }

    class ClienteColorRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            
            if (!isSelected) {
                int estadoColumn = chkMostrarInactivos.isSelected() ? -1 : COL_ESTADO;
                
                if (estadoColumn >= 0) {
                    String estado = (String) table.getValueAt(row, estadoColumn); 
                    if ("INACTIVO".equals(estado)) {
                        c.setBackground(new Color(255, 240, 240));
                        c.setForeground(Color.GRAY);
                    } else {
                        c.setBackground(Color.WHITE);
                        c.setForeground(Color.BLACK);
                    }
                } else {
                    c.setBackground(new Color(255, 240, 240));
                    c.setForeground(Color.GRAY);
                }
            }
            return c;
        }
    }
}