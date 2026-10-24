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
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProveedorService;

/**
 * Pantalla de gestión de proveedores (las empresas o personas a las que el kiosco le compra
 * mercadería). Es una ventana interna ({@code JInternalFrame}) dentro de la ventana principal, en el
 * grupo "Catálogo", y solo aparece para usuarios con el permiso {@code PROVEEDORES_GESTION}.
 * <p>Qué ve el usuario: un buscador de texto libre (nombre, CUIT, teléfono, email o dirección), una
 * casilla para incluir inactivos, y una tabla con nombre, CUIT, teléfono, email, dirección y estado
 * (ACTIVO / INACTIVO). Al pie, un resumen con la cantidad de proveedores, activos e inactivos.</p>
 * <p>Acciones:</p>
 * <ul>
 *   <li>"Nuevo Proveedor": abre {@code ProveedorDialog} vacío.</li>
 *   <li>Doble clic en una fila: edita ese proveedor con el mismo diálogo (no hay botón "Editar").</li>
 *   <li>"Eliminar": pregunta si desactivar (baja lógica, conserva el historial) o borrar
 *       definitivamente (solo si no tiene compras ni productos asignados).</li>
 *   <li>"Ver Historial": abre {@code ProveedorHistorialDialog} con sus compras, pagos y deuda.</li>
 * </ul>
 * <p>La pantalla solo arma la interfaz. Las reglas (permisos, validación de CUIT y duplicados,
 * auditoría) las aplica {@code ProveedorService}; si el usuario no tiene permiso o se viola una regla,
 * el service lanza una excepción y la pantalla muestra el mensaje con {@code UiErrores}.</p>
 */
public class ProveedoresFrame extends JInternalFrame {

    // Service de proveedores: toda lectura y escritura pasa por acá.
    private final ProveedorService proveedorService;
    // Usuario logueado: el service lo usa para validar el permiso y registrar la auditoría.
    private Usuario usuarioActual;

    private JTable table;
    // Pie con el conteo de proveedores, activos e inactivos.
    private final com.kiosco.ui.soporte.BarraResumen barraResumen = new com.kiosco.ui.soporte.BarraResumen();
    // Modelo de datos de la tabla (solo lectura); la primera columna es el id, oculta.
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    private JCheckBox chkMostrarInactivos;
    
    /**
     * Índice de la columna oculta con el id del proveedor.
     *
     * La fila se identifica por id y no por nombre: la base permite dos
     * proveedores con el mismo nombre, y buscar por nombre podría editar o
     * borrar el equivocado. ClientesFrame usa el mismo criterio.
     */
    private static final int COL_ID     = 0;
    // Índice de la columna Estado (Boolean: true = activo).
    private static final int COL_ESTADO = 6;

    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JButton btnNuevo;
    private JButton btnEliminar;
    private JButton btnHistorial;

    /**
     * Crea la pantalla: arma componentes, diseño y eventos, y carga la lista con {@code invokeLater}
     * para que la ventana se dibuje antes de consultar la base.
     *
     * @param usuarioActual usuario logueado; se usa para validar permisos y auditar cada cambio
     */
    public ProveedoresFrame(Usuario usuarioActual) {
        super("Gestión de Proveedores", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.proveedorService = new ProveedorService();
        
        initializeComponents();
        setupLayout();
        setupEvents();
        
        SwingUtilities.invokeLater(this::loadProveedores);
    }
    
    /**
     * Crea la tabla, sus renderers (cómo se dibuja cada celda) y los botones.
     *
     * Las filas de proveedores inactivos se pintan rosadas con letra gris; la columna Estado se dibuja
     * como etiqueta de color según el tema del sistema, y la columna del id se oculta (ver
     * {@code COL_ID}).
     */
    private void initializeComponents() {
        // Modelo de tabla: sin celdas editables; los tipos declarados son los reales de cada columna.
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
        
        // --- 1. RENDERER GENERAL: color de fila según el estado (inactivo = rosado y gris) ---
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer(){
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasF, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, isSel, hasF, row, col);
                
                if(!isSel) {
                    try {
                        int modelRow = table.convertRowIndexToModel(row);
                        Boolean activo = (Boolean)tableModel.getValueAt(modelRow, COL_ESTADO);
                        
                        if(!activo) {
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
        
        // --- 2. RENDERER PARA LA COLUMNA ESTADO: texto ACTIVO / INACTIVO con fondo verde o rojo ---
        // Este renderer queda reemplazado por el de la línea siguiente (Theme.badgeRenderer), que es
        // el que efectivamente se usa para dibujar esta columna.
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int row, int col) {
                super.getTableCellRendererComponent(table, value, isSel, hasFocus, row, col);
                setHorizontalAlignment(SwingConstants.CENTER);
                
                if (value instanceof Boolean) {
                    boolean activo = (Boolean) value;
                    setText(activo ? "ACTIVO" : "INACTIVO");
                    
                    if (!isSel) {
                        setBackground(activo ? com.kiosco.ui.soporte.Theme.BADGE_ACTIVE_BG : com.kiosco.ui.soporte.Theme.BADGE_DANGER_BG);
                        setForeground(activo ? com.kiosco.ui.soporte.Theme.BADGE_ACTIVE_TEXT : com.kiosco.ui.soporte.Theme.BADGE_DANGER_TEXT);
                    } else {
                        setBackground(table.getSelectionBackground());
                        setForeground(table.getSelectionForeground());
                    }
                }
                return this;
            }
        });
        // La columna Estado se dibuja como etiqueta de color según el tema del sistema
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(com.kiosco.ui.soporte.Theme.badgeRenderer());

        // El id está en el modelo pero se oculta: no aporta nada al usuario.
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
        
        // No hay botón "Editar": la edición se hace con doble clic en la fila.
        btnNuevo = new JButton("Nuevo Proveedor");
        btnEliminar = new JButton("Eliminar");
        btnHistorial = new JButton("Ver Historial");
    }
    
    /**
     * Acomoda los componentes: arriba la búsqueda y los botones; al centro la tabla (con un mensaje
     * cuando no hay filas); abajo el resumen.
     */
    private void setupLayout() {
        setLayout(new BorderLayout());
        
        JPanel pSearch = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pSearch.setBorder(BorderFactory.createEmptyBorder(4, 4, 0, 4)); // sin marco con título, como los demás listados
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
        hintProv.setForeground(com.kiosco.ui.soporte.Theme.TEXT_INACTIVE);
        pBtns.add(hintProv);
        
        JPanel top = new JPanel(new BorderLayout());
        top.add(pSearch, BorderLayout.NORTH);
        top.add(pBtns, BorderLayout.CENTER);
        
        add(top, BorderLayout.NORTH);
        add(com.kiosco.ui.soporte.Theme.tablaConEstadoVacio(table,
            "No hay proveedores para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"Nuevo Proveedor\""), BorderLayout.CENTER);

        add(barraResumen, BorderLayout.SOUTH);
    }
    
    /**
     * Conecta cada control con su acción. Buscar se dispara con el botón, con Enter en el campo de texto
     * y al tildar "Mostrar Inactivos". "Limpiar" borra el texto, destilda la casilla y recarga. Doble
     * clic en una fila edita el proveedor. Los botones Eliminar e Historial se habilitan con una fila
     * seleccionada.
     */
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
    
    /**
     * Recarga la tabla con el texto de búsqueda actual.
     *
     * <ul>
     *   <li>1) Sin texto trae todos los proveedores; con texto usa la búsqueda libre del service.</li>
     *   <li>2) Salvo que esté tildada la casilla, descarta los inactivos.</li>
     *   <li>3) Reemplaza las filas de la tabla y recalcula el resumen (total, activos, inactivos).</li>
     * </ul>
     * Si la consulta falla, informa el error con {@code UiErrores} y deja la tabla como estaba.
     */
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
            int total = tableModel.getRowCount();
            java.util.List<String> partes = new java.util.ArrayList<>();
            partes.add(total + (total == 1 ? " proveedor" : " proveedores"));
            partes.add(activos + (activos == 1 ? " activo" : " activos"));
            if (inactivos > 0) partes.add(inactivos + (inactivos == 1 ? " inactivo" : " inactivos"));
            barraResumen.setDatos(partes.toArray(new String[0]));
        } catch(SQLException ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los proveedores", ex);
        }
    }
    
    /** Ejecuta la búsqueda: es lo mismo que recargar la lista con el filtro escrito. */
    private void handleBuscar(ActionEvent e) {
        loadProveedores();
    }
    
    /**
     * Alta de proveedor. Abre el diálogo vacío; si el usuario confirma, entrega el proveedor a
     * {@code ProveedorService.save} (que valida, controla duplicados, guarda y audita), recarga la
     * tabla y avisa que se guardó. Si el service rechaza el guardado (por ejemplo por falta de permiso
     * o CUIT repetido), se muestra el error y no se recarga.
     */
    private void handleNuevo(ActionEvent e) {
        Window parent = SwingUtilities.getWindowAncestor(this);
        ProveedorDialog dialog = new ProveedorDialog(parent, "Nuevo Proveedor", null);
        dialog.setVisible(true);
        
        if(dialog.isConfirmed()) {
            try {
                proveedorService.save(dialog.getProveedor(), usuarioActual);
                loadProveedores();
                com.kiosco.ui.soporte.Avisos.exito(this, "Proveedor guardado.");
            } catch (Exception ex) {
                com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el proveedor", ex);
            }
        }
    }
    
    /**
     * Devuelve el id del proveedor de la fila seleccionada, o null si no hay ninguna.
     *
     * Centraliza la resolución de "qué fila eligió el usuario" para que editar,
     * eliminar e historial siempre actúen sobre el mismo registro.
     */
    private Integer idSeleccionado() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return (Integer) tableModel.getValueAt(table.convertRowIndexToModel(row), COL_ID);
    }

    /**
     * Edición del proveedor de la fila seleccionada (doble clic).
     *
     * Vuelve a leer el proveedor desde la base por id, para editar los datos vigentes y no los de la
     * tabla; si ya no existe, avisa. Si el usuario confirma el diálogo, guarda con
     * {@code ProveedorService.save} y recarga la tabla.
     */
    private void handleEditar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Proveedor p = proveedorService.findById(id);
            if (p == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró el proveedor.");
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
            com.kiosco.ui.soporte.UiErrores.operacion(this, "guardar el proveedor", ex);
        }
    }
    
    /**
     * Da de baja el proveedor seleccionado, según lo que elija el usuario en el diálogo.
     *
     * <ul>
     *   <li>Desactivar: lo marca inactivo con {@code ProveedorService.cambiarEstado}, que exige el
     *       permiso, rechaza la baja si hay compras pendientes y deja registro en la auditoría;
     *       conserva el historial de compras y se puede revertir.</li>
     *   <li>Eliminar definitivamente: {@code ProveedorService.delete} lo borra solo si no tiene compras
     *       ni productos asignados; si no, lanza {@code IllegalStateException}.</li>
     *   <li>Cancelar: no hace nada.</li>
     * </ul>
     * Las reglas "tiene historial" y "tiene compras pendientes" se muestran tal cual al usuario, porque es una regla del negocio y no
     * una falla del sistema. Cualquier otro error (incluida la falta de permiso) se informa con
     * {@code UiErrores}.
     */
    private void handleEliminar(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;

        try {
            Proveedor proveedorSeleccionado = proveedorService.findById(id);
            if (proveedorSeleccionado == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró el proveedor.");
                return;
            }

            // El nombre sale del objeto leído de la base y sólo se usa en el texto del
            // diálogo; para actuar sobre el registro manda el id.
            String nombre = proveedorSeleccionado.getNombre();

            com.kiosco.ui.soporte.DialogoBaja.Opcion opcion = com.kiosco.ui.soporte.DialogoBaja.preguntar(
                this, "el proveedor", nombre,
                "Solo se puede eliminar si no tiene compras registradas ni productos asignados.");

            if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.DESACTIVAR) {
                proveedorService.cambiarEstado(id, false, usuarioActual);
                loadProveedores();
            } else if (opcion == com.kiosco.ui.soporte.DialogoBaja.Opcion.ELIMINAR) {
                proveedorService.delete(id, usuarioActual);
                loadProveedores();
            }
        } catch (IllegalStateException ex) {
            // Regla de negocio, no falla del sistema: se muestra tal cual.
            com.kiosco.ui.soporte.Avisos.advertencia(this, ex.getMessage());
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.operacion(this, "eliminar o desactivar el proveedor", ex);
        }
    }
    
    /** Abre el historial de compras y pagos del proveedor seleccionado (diálogo de solo lectura). */
    private void handleHistorial(ActionEvent e) {
        Integer id = idSeleccionado();
        if (id == null) return;
        try {
            Proveedor p = proveedorService.findById(id);
            if (p == null) {
                com.kiosco.ui.soporte.Avisos.advertencia(this, "No se encontró el proveedor.");
                return;
            }
            Window parent = SwingUtilities.getWindowAncestor(this);
            new ProveedorHistorialDialog(parent, p).setVisible(true);
        } catch (Exception ex) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "los proveedores", ex);
        }
    }

    /** Habilita "Eliminar" y "Ver Historial" solo si hay una fila seleccionada. */
    private void updateButtons() {
        boolean sel = table.getSelectedRow() >= 0;
        btnEliminar.setEnabled(sel);
        btnHistorial.setEnabled(sel);
    }
}