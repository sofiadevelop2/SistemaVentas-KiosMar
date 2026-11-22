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
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ProveedoresFrame: Arma la pantalla con el molde ListadoAbm.
 * LÓGICA (lo que hace la pantalla):
 * - textoNuevo: Texto del botón de alta.
 * - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
 * - entidadPlural: Plural del registro, para los mensajes.
 * - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
 * - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
 * - id: El id del registro.
 * - nombre: El nombre que se muestra en los mensajes.
 * - estaActivo: Si el registro está activo.
 * - accionesEnLaFilaDeFiltros: "Ver Historial": compras, pagos y deuda del proveedor elegido.
 * - accionesExtra: Botones propios de esta pantalla.
 * - nuevo: Botón Nuevo: abre el formulario vacío y guarda con el service.
 * - editar: Edición: se relee por id para editar el dato vigente y no la copia de la tabla.
 * - desactivar: Baja lógica: lo marca inactivo con el service.
 * - reactivar: Lo vuelve a activar con el service.
 * - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
 * - leer: Vuelve a leer el proveedor de la base antes de editarlo.
 * - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
 * DISEÑO (cómo se ve):
 * - columnas: Títulos de las columnas de la tabla.
 * - columnaEstado: En qué columna está el Estado.
 * - fila: Los valores de una fila de la tabla.
 * - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
 */
public class ProveedoresFrame extends ListadoAbm<Proveedor> {

    private final ProveedorService proveedorService = new ProveedorService();

    /** Arma la pantalla con el molde ListadoAbm. */
    public ProveedoresFrame(Usuario usuarioActual) {
        super("Gestión de Proveedores", usuarioActual);
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Texto del botón de alta. */
    @Override protected String textoNuevo() { return "Nuevo Proveedor"; }
    /** Cómo se nombra un registro en la pregunta de baja. */
    @Override protected String entidadConArticulo() { return "el proveedor"; }
    /** Plural del registro, para los mensajes. */
    @Override protected String entidadPlural() { return "proveedores"; }
    /** Qué implica eliminar, para la pregunta de baja. */
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no tiene compras registradas ni productos asignados.";
    }

    /** Lo que se lista según lo buscado y si se muestran los inactivos. */
    @Override
    protected List<Proveedor> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        List<Proveedor> lista = texto.isEmpty() ? proveedorService.findAll() : proveedorService.findByFiltro(texto);
        return lista.stream().filter(proveedor -> mostrarInactivos || proveedor.isActivo()).collect(Collectors.toList());
    }

    /** El id del registro. */
    @Override protected Integer id(Proveedor proveedor) { return proveedor.getId(); }
    /** El nombre que se muestra en los mensajes. */
    @Override protected String nombre(Proveedor proveedor) { return proveedor.getNombre(); }
    /** Si el registro está activo. */
    @Override protected boolean estaActivo(Proveedor proveedor) { return proveedor.isActivo(); }

    /** "Ver Historial": compras, pagos y deuda del proveedor elegido. */
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; } // sus botones van arriba, en los filtros

    /** Botones propios de esta pantalla. */
    @Override
    protected void accionesExtra() {
        accionDeFila("Ver Historial", proveedor -> {
            Proveedor actual = leer(proveedor);
            new ProveedorHistorialDialog(ventana(), actual).setVisible(true);
        });
    }

    /** Botón Nuevo: abre el formulario vacío y guarda con el service. */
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

    /** Baja lógica: lo marca inactivo con el service. */
    @Override protected void desactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), false, usuarioActual); }
    /** Lo vuelve a activar con el service. */
    @Override protected void reactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), true, usuarioActual); }
    /** Lo borra de la base con el service, si las reglas lo permiten. */
    @Override protected void eliminar(Proveedor proveedor) throws SQLException { proveedorService.delete(proveedor.getId(), usuarioActual); }

    /** Vuelve a leer el proveedor de la base antes de editarlo. */
    private Proveedor leer(Proveedor fila) throws SQLException {
        Proveedor proveedor = proveedorService.findById(fila.getId());
        if (proveedor == null) throw new IllegalStateException("No se encontró el proveedor.");
        return proveedor;
    }

    /** La ventana que contiene esta pantalla, para centrar los diálogos. */
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Títulos de las columnas de la tabla. */
    @Override protected String[] columnas() { return new String[]{"Nombre", "CUIT", "Teléfono", "Email", "Dirección", "Estado"}; }
    /** En qué columna está el Estado. */
    @Override protected int columnaEstado() { return 5; }
    /** Los valores de una fila de la tabla. */
    @Override protected Object[] fila(Proveedor proveedor) {
        return new Object[]{proveedor.getNombre(), proveedor.getCuit(), proveedor.getTelefono(), proveedor.getEmail(), proveedor.getDireccion(), proveedor.isActivo()};
    }

    /** Ajustes de la tabla (anchos, cómo se dibujan las columnas). */
    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 200, 100, 100, 150, 150, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
    }
}
