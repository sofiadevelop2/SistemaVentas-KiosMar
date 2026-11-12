package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.service.ClienteService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.ListadoAbm;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;


/**
 * ABM de clientes (las personas a las que se les puede fiar). La pantalla la arma
 * {@link ListadoAbm}; acá va lo propio: columnas, búsqueda por nombre, apellido, DNI, email o
 * teléfono, y el diálogo {@link ClienteDialog}.
 * <p>
 * Reglas (las aplica {@link ClienteService}): DNI y un medio de contacto obligatorios, sin
 * duplicar; al darlo de alta se le crea su cuenta de fiado; no se desactiva con deuda pendiente
 * ni se elimina con ventas o movimientos de fiado (para no perder el rastro de la plata).
 */
public class ClientesFrame extends ListadoAbm<Cliente> {

    private final ClienteService clienteService = new ClienteService();

    public ClientesFrame(Usuario usuarioActual) {
        super("Gestión de Clientes", usuarioActual);
        construir();
    }

    @Override protected String textoNuevo() { return "Nuevo Cliente"; }
    @Override protected String entidadConArticulo() { return "el cliente"; }
    @Override protected String entidadPlural() { return "clientes"; }
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no tiene ventas ni movimientos de cuenta corriente.";
    }

    @Override protected String[] columnas() {
        return new String[]{"Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección", "Estado"};
    }
    @Override protected int columnaEstado() { return 6; }

    /** Activos y, si se pide, también los dados de baja (igual que en las demás pantallas). */
    @Override
    protected List<Cliente> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        List<Cliente> lista = new ArrayList<>(clienteService.findByFiltroGlobal(texto, false));
        if (mostrarInactivos) lista.addAll(clienteService.findByFiltroGlobal(texto, true));
        return lista;
    }

    @Override protected Integer id(Cliente c) { return c.getId(); }
    @Override protected String nombre(Cliente c) { return c.getNombreCompleto(); }
    @Override protected boolean estaActivo(Cliente c) { return c.isActivo(); }
    @Override protected Object[] fila(Cliente c) {
        return new Object[]{c.getNombre(), c.getApellido(), c.getDocumento(), c.getTelefono(),
            c.getEmail(), c.getDireccion(), c.isActivo()};
    }

    @Override
    protected void nuevo() throws SQLException {
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", new Cliente());
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            clienteService.save(dialog.getCliente(), usuarioActual);
            Avisos.exito(this, "Cliente guardado.");
        }
    }

    /** Edición: se relee por id para editar el dato vigente y no la copia de la tabla. */
    @Override
    protected void editar(Cliente fila) throws SQLException {
        Cliente c = clienteService.findById(fila.getId());
        if (c == null) throw new IllegalStateException("No se encontró el cliente.");
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Editar Cliente", c);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            clienteService.save(dialog.getCliente(), usuarioActual);
            Avisos.exito(this, "Cambios guardados.");
        }
    }

    @Override protected void desactivar(Cliente c) throws SQLException { clienteService.cambiarEstado(c.getId(), false, usuarioActual); }
    @Override protected void reactivar(Cliente c) throws SQLException { clienteService.cambiarEstado(c.getId(), true, usuarioActual); }
    @Override protected void eliminar(Cliente c) throws SQLException { clienteService.deleteFisico(c.getId(), usuarioActual); }
    /** Ver la lista alcanza con CLIENTES_GESTION; dar de baja o reactivar pide CLIENTES_ELIMINAR. */
    @Override protected String permisoDeBaja() { return Permisos.CLIENTES_ELIMINAR; }
}
