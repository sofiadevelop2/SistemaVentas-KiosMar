package com.kiosco.ui;

import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProveedorService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.ListadoAbm;

import java.awt.Window;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.JTable;
import javax.swing.SwingUtilities;

/**
 * ABM de proveedores (a quienes el kiosco le compra mercadería). La pantalla la arma
 * ListadoAbm; acá va lo propio: columnas, búsqueda por texto libre (nombre, CUIT,
 * teléfono, email o dirección), el diálogo ProveedorDialog y "Ver Historial", que abre
 * ProveedorHistorialDialog con sus compras, pagos y deuda.
 *
 * Reglas (las aplica ProveedorService): permiso PROVEEDORES_GESTION, CUIT válido
 * y sin duplicar; no se desactiva con compras sin pagar ni se elimina con compras o productos.
 */
public class ProveedoresFrame extends ListadoAbm<Proveedor> {

    private final ProveedorService proveedorService = new ProveedorService();

    public ProveedoresFrame(Usuario usuarioActual) {
        super("Gestión de Proveedores", usuarioActual);
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    @Override protected String textoNuevo() { return "Nuevo Proveedor"; }
    @Override protected String entidadConArticulo() { return "el proveedor"; }
    @Override protected String entidadPlural() { return "proveedores"; }
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no tiene compras registradas ni productos asignados.";
    }

    @Override
    protected List<Proveedor> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        List<Proveedor> lista = texto.isEmpty() ? proveedorService.findAll() : proveedorService.findByFiltro(texto);
        return lista.stream().filter(proveedor -> mostrarInactivos || proveedor.isActivo()).collect(Collectors.toList());
    }

    @Override protected Integer id(Proveedor proveedor) { return proveedor.getId(); }
    @Override protected String nombre(Proveedor proveedor) { return proveedor.getNombre(); }
    @Override protected boolean estaActivo(Proveedor proveedor) { return proveedor.isActivo(); }

    /** "Ver Historial": compras, pagos y deuda del proveedor elegido. */
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; } // sus botones van arriba, en los filtros

    @Override
    protected void accionesExtra() {
        accionDeFila("Ver Historial", proveedor -> {
            Proveedor actual = leer(proveedor);
            new ProveedorHistorialDialog(ventana(), actual).setVisible(true);
        });
    }

    @Override
    protected void nuevo() throws SQLException {
        ProveedorDialog dialog = new ProveedorDialog(ventana(), "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            proveedorService.save(dialog.getProveedor(), usuarioActual);
            Avisos.exito(this, "Proveedor guardado.");
        }
    }

    /** Edición: se relee por id para editar el dato vigente y no la copia de la tabla. */
    @Override
    protected void editar(Proveedor fila) throws SQLException {
        ProveedorDialog dialog = new ProveedorDialog(ventana(), "Editar Proveedor", leer(fila));
        dialog.setVisible(true);
        if (dialog.isConfirmed()) proveedorService.save(dialog.getProveedor(), usuarioActual);
    }

    @Override protected void desactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), false, usuarioActual); }
    @Override protected void reactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), true, usuarioActual); }
    @Override protected void eliminar(Proveedor proveedor) throws SQLException { proveedorService.delete(proveedor.getId(), usuarioActual); }

    private Proveedor leer(Proveedor fila) throws SQLException {
        Proveedor proveedor = proveedorService.findById(fila.getId());
        if (proveedor == null) throw new IllegalStateException("No se encontró el proveedor.");
        return proveedor;
    }

    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    @Override protected String[] columnas() { return new String[]{"Nombre", "CUIT", "Teléfono", "Email", "Dirección", "Estado"}; }
    @Override protected int columnaEstado() { return 5; }
    @Override protected Object[] fila(Proveedor proveedor) {
        return new Object[]{proveedor.getNombre(), proveedor.getCuit(), proveedor.getTelefono(), proveedor.getEmail(), proveedor.getDireccion(), proveedor.isActivo()};
    }

    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 200, 100, 100, 150, 150, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
    }
}
