package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

/**
 * Detalle de una venta con sus ítems y devolución parcial.
 * Estilo DetalleCompraDialog. La devolución está gateada por el permiso DEVOLVER_VENTAS.
 */
public class DetalleVentaDialog extends JDialog {

    private final Venta venta;
    private final Usuario usuarioActual;
    private final VentaService ventaService;
    private final boolean puedeDevolver;

    private JTable table;
    private DefaultTableModel model;

    public DetalleVentaDialog(Frame parent, Venta venta, Usuario usuarioActual, VentaService ventaService) {
        super(parent, "Detalle de Venta " + venta.getNumeroVenta(), ModalityType.APPLICATION_MODAL);
        this.venta = venta;
        this.usuarioActual = usuarioActual;
        this.ventaService = ventaService;
        this.puedeDevolver = new UsuarioService().hasPermission(usuarioActual, Permisos.DEVOLVER_VENTAS);

        initComponents();
        loadDetalles();
        setSize(740, 430);
        setLocationRelativeTo(parent);
    }

    private void initComponents() {
        setLayout(new BorderLayout(5, 5));

        // Cabecera
        JPanel pHeader = new JPanel(new FlowLayout(FlowLayout.LEFT));
        String cliente = (venta.getClienteNombre() != null && !venta.getClienteNombre().isEmpty())
            ? venta.getClienteNombre() : "Consumidor Final";
        JLabel lbl = new JLabel("Venta: " + venta.getNumeroVenta()
            + "    Cliente: " + cliente
            + "    Estado: " + venta.getEstadoVenta());
        lbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        pHeader.add(lbl);
        add(pHeader, BorderLayout.NORTH);

        // Tabla (columna ID oculta de la vista pero presente en el modelo)
        model = new DefaultTableModel(
            new String[]{"ID", "Producto", "Cant. Original", "Devuelto", "Disponible", "Precio Unit.", "Subtotal"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.removeColumn(table.getColumnModel().getColumn(0)); // oculta "ID" (sigue en el modelo)
        add(new JScrollPane(table), BorderLayout.CENTER);

        // Footer
        JPanel pFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton btnDevolver = new JButton("Devolver ítem");
        btnDevolver.setEnabled(puedeDevolver);
        btnDevolver.addActionListener(e -> devolverSeleccionado());
        JButton btnCerrar = new JButton("Cerrar");
        btnCerrar.addActionListener(e -> dispose());
        pFooter.add(btnDevolver);
        pFooter.add(btnCerrar);
        add(pFooter, BorderLayout.SOUTH);
    }

    private void loadDetalles() {
        try {
            model.setRowCount(0);
            List<VentaDetalle> detalles = ventaService.getDetallesDeVenta(venta.getId());
            for (VentaDetalle d : detalles) {
                int dev = d.getCantidadDevuelta() != null ? d.getCantidadDevuelta() : 0;
                String nombre = (d.getProducto() != null && d.getProducto().getNombre() != null)
                    ? d.getProducto().getNombre() : "—";
                model.addRow(new Object[]{
                    d.getId(),
                    nombre,
                    d.getCantidad(),
                    dev,
                    d.getCantidadDisponible(),
                    d.getPrecioUnitario(),
                    d.getSubtotal()
                });
            }
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.carga(this, "el detalle de la venta", ex);
        }
    }

    private void devolverSeleccionado() {
        if (!puedeDevolver) {
            JOptionPane.showMessageDialog(this, "No tenés permiso para devolver ítems.",
                "Permisos", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Seleccioná un ítem.");
            return;
        }
        Integer detalleId = (Integer) model.getValueAt(row, 0);
        int disponible = ((Number) model.getValueAt(row, 4)).intValue();
        if (disponible <= 0) {
            JOptionPane.showMessageDialog(this, "Este ítem no tiene unidades disponibles para devolver.");
            return;
        }

        String input = JOptionPane.showInputDialog(this,
            "Cantidad a devolver (disponible: " + disponible + "):", "1");
        if (input == null) return;

        int cant;
        try {
            cant = Integer.parseInt(input.trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Cantidad inválida.", "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (cant <= 0 || cant > disponible) {
            JOptionPane.showMessageDialog(this, "La cantidad debe estar entre 1 y " + disponible + ".",
                "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            ventaService.devolverItem(venta.getId(), detalleId, cant, usuarioActual);
            JOptionPane.showMessageDialog(this, "Devolución registrada.", "OK", JOptionPane.INFORMATION_MESSAGE);
            loadDetalles();
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "registrar la devolucion", ex);
        }
    }
}
