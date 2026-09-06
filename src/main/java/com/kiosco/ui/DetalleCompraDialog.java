package com.kiosco.ui;

import com.kiosco.service.CompraService;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import java.awt.BorderLayout;
import java.awt.Font;
import java.text.DecimalFormat;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

public class DetalleCompraDialog extends JDialog {
    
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
        
        pHeader.add(new JLabel("Proveedor:"));
        JTextField txtProv = new JTextField(compra.getProveedor() != null ? compra.getProveedor().getNombre() : "-");
        txtProv.setEditable(false);
        pHeader.add(txtProv);
        
        pHeader.add(new JLabel("N° Factura:"));
        JTextField txtFact = new JTextField(compra.getNumeroFactura());
        txtFact.setEditable(false);
        pHeader.add(txtFact);

        pHeader.add(new JLabel("Fecha:"));
        JTextField txtFecha = new JTextField(compra.getFechaCompra().toString()); // Podrías formatearlo mejor
        txtFecha.setEditable(false);
        pHeader.add(txtFecha);
        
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