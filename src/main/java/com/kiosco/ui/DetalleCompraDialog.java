package com.kiosco.ui;

import com.kiosco.service.CompraService;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import java.awt.BorderLayout;
import java.awt.Font;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana emergente (diálogo) que muestra el detalle de una compra hecha a un
 * proveedor. Es de solo lectura: no permite modificar nada.
 * <ul>
 *   <li>Cabecera: proveedor, número de factura y fecha de la compra.</li>
 *   <li>Tabla: un renglón por producto comprado, con cantidad, costo unitario y subtotal.</li>
 *   <li>Pie: total de la compra y botón Cerrar.</li>
 * </ul>
 * Se abre desde {@code HistorialComprasFrame}. Es "modal": mientras está abierta
 * bloquea la ventana de atrás, así el usuario termina de mirar antes de seguir.
 * La cabecera sale de la {@code Compra} que recibe; los ítems se piden a
 * {@code CompraService}, que los lee de la base de datos. Si esa lectura falla,
 * se avisa con un mensaje y la tabla queda vacía. No exige un permiso propio:
 * lo controla la pantalla que la abre.
 */
public class DetalleCompraDialog extends JDialog {

    /** Formato de fecha dd/MM/yyyy, el mismo que usa el resto de las pantallas. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    
    /** Compra cuyo detalle se muestra. */
    private final Compra compra;
    /** Service de compras, usado para traer los ítems de la compra. */
    private final CompraService compraService;
    /** Tabla visual de ítems; sus datos viven en {@code model}. */
    private JTable table;
    /** Datos de la tabla (una fila por ítem); ninguna celda es editable. */
    private DefaultTableModel model;
    
    /**
     * Arma y deja lista la ventana (todavía no la muestra: quien la crea llama a
     * {@code setVisible(true)}).
     *
     * @param parent ventana sobre la que se centra y a la que bloquea mientras está abierta
     * @param compra compra a mostrar; se usan sus datos de cabecera y su id para buscar los ítems
     */
    public DetalleCompraDialog(java.awt.Window parent, Compra compra) {
        super(parent, "Detalle de Compra #" + compra.getId(), ModalityType.APPLICATION_MODAL);
        this.compra = compra;
        this.compraService = new CompraService();
        
        // 1) construir la interfaz  2) cargar los ítems  3) dimensionar y centrar.
        initComponents();
        loadDetalles();

        // El tamaño se calcula según la cantidad de ítems: pack() mide el contenido
        // real (la tabla ya está cargada por loadDetalles(), que corre antes) y
        // la altura de la tabla se limita entre 3 y 10 filas, para que una compra
        // de 1 ítem no quede como una tira angosta ni una de 40 tape la pantalla.
        table.setRowHeight(26);
        int filas = Math.min(Math.max(model.getRowCount(), 3), 10);
        table.setPreferredScrollableViewportSize(new java.awt.Dimension(560, filas * table.getRowHeight()));
        pack();
        setMinimumSize(new java.awt.Dimension(520, 320));
        setLocationRelativeTo(parent);
    }
    
    /**
     * Arma la interfaz: cabecera, tabla de ítems y pie con el total y el botón Cerrar.
     * La tabla se crea vacía; {@code loadDetalles()} la completa después.
     */
    private void initComponents() {
        setLayout(new BorderLayout());
        
        // --- CABECERA ---
        JPanel pHeader = new JPanel(new java.awt.GridLayout(3, 2, 5, 5));
        pHeader.setBorder(BorderFactory.createTitledBorder("Información de Compra"));
        // Los valores van en JLabel y no en JTextField deshabilitado: el cuadro es
        // de solo lectura y una caja de texto invitaría a intentar editarla.
        pHeader.add(new JLabel("Proveedor:"));
        pHeader.add(valor(compra.getProveedor() != null ? compra.getProveedor().getNombre() : "-"));

        pHeader.add(new JLabel("N° Factura:"));
        pHeader.add(valor(compra.getNumeroFactura()));

        // Mismo formateador que la tabla desde la que se abre este cuadro
        // (HistorialComprasFrame), con la misma protección ante fecha nula.
        pHeader.add(new JLabel("Fecha:"));
        pHeader.add(valor(compra.getFechaCompra() != null
            ? compra.getFechaCompra().format(DF) : "-"));
        
        add(pHeader, BorderLayout.NORTH);
        
        // --- TABLA PRODUCTOS ---
        // Se redefine isCellEditable para que ninguna celda se pueda editar con doble clic.
        model = new DefaultTableModel(new String[]{"Producto", "Cantidad", "Costo Unit.", "Subtotal"}, 0) {
            public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        add(new JScrollPane(table), BorderLayout.CENTER);
        
        // --- FOOTER (TOTAL) ---
        // El total es el que quedó guardado en la compra (no se recalcula acá).
        // Formato.numero da el número con el formato monetario del sistema; el "$" se agrega aparte.
        JPanel pFooter = new JPanel(new BorderLayout());
        JLabel lblTotal = new JLabel("TOTAL: $" + com.kiosco.util.Formato.numero(compra.getTotalCompra()));
        lblTotal.setFont(com.kiosco.ui.soporte.Theme.FONT_TITULO);
        lblTotal.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        
        pFooter.add(lblTotal, BorderLayout.WEST);
        pFooter.add(btnCerrar, BorderLayout.EAST);
        add(pFooter, BorderLayout.SOUTH);
    }
    

    /**
     * Crea la etiqueta de un dato de la cabecera, en negrita para distinguirla del rótulo.
     * Si el dato viene nulo o vacío (p. ej. una compra sin número de factura) muestra "-".
     */
    private JLabel valor(String texto) {
        JLabel l = new JLabel(texto == null || texto.isBlank() ? "-" : texto);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        return l;
    }
    /**
     * Consulta en la base de datos los ítems de la compra y los vuelca en la tabla,
     * reemplazando lo que hubiera. Cada fila muestra producto, cantidad, costo
     * unitario y subtotal tal como están guardados. Si la consulta falla, avisa al
     * usuario con un mensaje de error de carga (la ventana sigue usable, con la tabla vacía).
     */
    private void loadDetalles() {
        try {
            // Se buscan en la base de datos los ítems de esta compra.
            List<CompraDetalle> detalles = compraService.getDetallesDeCompra(compra.getId());
            model.setRowCount(0);
            
            for (CompraDetalle d : detalles) {
                // Nombre a mostrar: el del producto; si no está cargado, su id.
                String nombreProd = (d.getProducto() != null) ? d.getProducto().getNombre() : "ID: " + d.getProductoId();
                // Si el ítem tiene descripción propia, esta tiene prioridad sobre el nombre.
                if (d.getDescripcion() != null && !d.getDescripcion().isEmpty()) nombreProd = d.getDescripcion();

                model.addRow(new Object[]{
                    nombreProd,
                    d.getCantidad(),
                    d.getPrecioUnitario(),
                    d.getSubtotal()
                });
            }
        } catch (Exception e) {
            com.kiosco.ui.soporte.UiErrores.carga(this, "el detalle de la compra", e);
        }
    }
}