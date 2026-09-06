package com.kiosco.ui;

import com.kiosco.service.CompraService;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import java.awt.BorderLayout;
import java.awt.Font;
import java.text.DecimalFormat;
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

public class DetalleCompraDialog extends JDialog {

    /** El mismo patrón que usa el resto del sistema (10 pantallas). */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    
    private final Compra compra;
    private final CompraService compraService;
    private JTable table;
    private DefaultTableModel model;
    
    public DetalleCompraDialog(java.awt.Window parent, Compra compra) {
        super(parent, "Detalle de Compra #" + compra.getId(), ModalityType.APPLICATION_MODAL);
        this.compra = compra;
        this.compraService = new CompraService();
        
        initComponents();
        loadDetalles();
        setSize(600, 400);
        setLocationRelativeTo(parent);
    }
    
    private void initComponents() {
        setLayout(new BorderLayout());
        
        // --- CABECERA ---
        JPanel pHeader = new JPanel(new java.awt.GridLayout(3, 2, 5, 5));
        pHeader.setBorder(BorderFactory.createTitledBorder("Información de Compra"));
        // Valores en JLabel y no en JTextField deshabilitado: este cuadro es de
        // solo lectura —no guarda nada— y una caja de texto, aunque no se pueda
        // escribir en ella, invita a intentarlo.
        pHeader.add(new JLabel("Proveedor:"));
        pHeader.add(valor(compra.getProveedor() != null ? compra.getProveedor().getNombre() : "-"));

        pHeader.add(new JLabel("N° Factura:"));
        pHeader.add(valor(compra.getNumeroFactura()));

        // MISMO formateador que la tabla desde la que se abre este cuadro
        // (HistorialComprasFrame), con su misma guarda de null. Antes hacía
        // getFechaCompra().toString() sobre un LocalDateTime, o sea que mostraba
        // "2026-06-11T00:00": el formato interno de Java, no el del sistema.
        pHeader.add(new JLabel("Fecha:"));
        pHeader.add(valor(compra.getFechaCompra() != null
            ? compra.getFechaCompra().format(DF) : "-"));
        
        add(pHeader, BorderLayout.NORTH);
        
        // --- TABLA PRODUCTOS ---
        model = new DefaultTableModel(new String[]{"Producto", "Cantidad", "Costo Unit.", "Subtotal"}, 0) {
            public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        add(new JScrollPane(table), BorderLayout.CENTER);
        
        // --- FOOTER (TOTAL) ---
        JPanel pFooter = new JPanel(new BorderLayout());
        JLabel lblTotal = new JLabel("TOTAL: $" + com.kiosco.util.Formato.numero(compra.getTotalCompra()));
        lblTotal.setFont(new Font("Arial", Font.BOLD, 16));
        lblTotal.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        
        pFooter.add(lblTotal, BorderLayout.WEST);
        pFooter.add(btnCerrar, BorderLayout.EAST);
        add(pFooter, BorderLayout.SOUTH);
    }
    

    /** Un dato de la cabecera: etiqueta de solo lectura, en negrita para separarla del rótulo. */
    private JLabel valor(String texto) {
        JLabel l = new JLabel(texto == null || texto.isBlank() ? "-" : texto);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        return l;
    }
    private void loadDetalles() {
        try {
            // Buscamos los detalles en la base de datos para esta compra
            List<CompraDetalle> detalles = compraService.getDetallesDeCompra(compra.getId());
            model.setRowCount(0);
            
            for (CompraDetalle d : detalles) {
                // Obtenemos el nombre del producto. 
                // Nota: Tu DAO de detalles debe traer el producto o el nombre del producto en el join
                String nombreProd = (d.getProducto() != null) ? d.getProducto().getNombre() : "ID: " + d.getProductoId();
                // Si getDescripcion() está seteado, úsalo, sino el nombre
                if (d.getDescripcion() != null && !d.getDescripcion().isEmpty()) nombreProd = d.getDescripcion();

                model.addRow(new Object[]{
                    nombreProd,
                    d.getCantidad(),
                    d.getPrecioUnitario(),
                    d.getSubtotal()
                });
            }
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "el detalle de la compra", e);
        }
    }
}