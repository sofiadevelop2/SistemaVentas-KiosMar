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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la pantalla de clientes: crear, editar, buscar y dar de baja.
//
// Ejemplo: buscar "30123" → Ana Pérez → doble clic para editar su teléfono.
// La pantalla la arma ListadoAbm; acá van las columnas, la búsqueda (nombre, apellido, DNI, email
// o teléfono) y ClienteDialog.
// Reglas (ClienteService): DNI y un contacto obligatorios, sin repetir; al crearlo se le abre su
// cuenta de fiado; con deuda no se da de baja; con ventas o fiado no se borra.
//
// Mapa del archivo:
// - ClientesFrame: Arma la pantalla con el molde ListadoAbm.
// LÓGICA (lo que hace la pantalla):
// - textoNuevo: Texto del botón de alta.
// - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
// - entidadPlural: Plural del registro, para los mensajes.
// - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
// - buscar: Lo que se lista según lo buscado.
// - id: El id del registro.
// - nombre: El nombre que se muestra en los mensajes.
// - estaActivo: Si el registro está activo.
// - nuevo: Botón Nuevo.
// - editar: Botón Editar.
// - desactivar: Baja lógica: lo marca inactivo con el service.
// - reactivar: Lo vuelve a activar con el service.
// - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
// - permisoDeBaja: Ver la lista alcanza con CLIENTES_GESTION; dar de baja o reactivar pide
//   CLIENTES_ELIMINAR.
// DISEÑO (cómo se ve):
// - columnas: Títulos de las columnas de la tabla.
// - columnaEstado: En qué columna está el Estado.
// - fila: Los datos de una fila.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - @Override: "esta versión reemplaza a la de la clase madre".
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class ClientesFrame extends ListadoAbm<Cliente> {

    private final ClienteService clienteService = new ClienteService();

    // Arma la pantalla con el molde ListadoAbm.
    // 1) El molde recibe el título y quién usa la pantalla (para los permisos).
    // 2) construir() arma todo: filtros, botones y tabla, llamando a los métodos de abajo.
    public ClientesFrame(Usuario usuarioActual) {
        // 1) Título y usuario.
        super("Gestión de Clientes", usuarioActual);
        // 2) Armar la pantalla.
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Texto del botón de alta.
    @Override protected String textoNuevo() { return "Nuevo Cliente"; }
    // Cómo se nombra un registro en la pregunta de baja.
    @Override protected String entidadConArticulo() { return "el cliente"; }
    // Plural del registro, para los mensajes.
    @Override protected String entidadPlural() { return "clientes"; }
    // Qué implica eliminar, para la pregunta de baja.
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no tiene ventas ni movimientos de cuenta corriente.";
    }

    // Lo que se lista según lo buscado.
    // 1) Los clientes activos que coinciden con el texto (nombre, apellido, DNI, email o teléfono).
    // 2) Si está tildado "Mostrar Inactivos", también los dados de baja que coinciden.
    @Override
    protected List<Cliente> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        // 1) Activos.
        List<Cliente> lista = new ArrayList<>(clienteService.findByFiltroGlobal(texto, false));
        // 2) Más los inactivos, si se pidieron.
        if (mostrarInactivos) lista.addAll(clienteService.findByFiltroGlobal(texto, true));
        return lista;
    }

    // El id del registro.
    @Override protected Integer id(Cliente cliente) { return cliente.getId(); }
    // El nombre que se muestra en los mensajes.
    @Override protected String nombre(Cliente cliente) { return cliente.getNombreCompleto(); }
    // Si el registro está activo.
    @Override protected boolean estaActivo(Cliente cliente) { return cliente.isActivo(); }

    // Botón Nuevo.
    // 1) Abrir el formulario vacío (ClienteDialog con un cliente nuevo).
    // 2) Si se confirmó, guardar con ClienteService (controla permiso, DNI repetido y le crea
    //    la cuenta de fiado) y avisar.
    @Override
    protected void nuevo() throws SQLException {
        // 1) Formulario vacío.
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", new Cliente());
        dialog.setVisible(true);
        // 2) Guardar y avisar.
        if (dialog.isConfirmed()) {
            clienteService.save(dialog.getCliente(), usuarioActual);
            Avisos.exito(this, "Cliente guardado.");
        }
    }

    // Botón Editar.
    // 1) Volver a leer el cliente de la base por su id (la fila de la tabla puede estar vieja).
    // 2) Abrir el formulario con sus datos.
    // 3) Si se confirmó, guardar con ClienteService y avisar.
    @Override
    protected void editar(Cliente fila) throws SQLException {
        // 1) Releer de la base.
        Cliente cliente = clienteService.findById(fila.getId());
        if (cliente == null) throw new IllegalStateException("No se encontró el cliente.");
        // 2) Formulario con los datos.
        ClienteDialog dialog = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Editar Cliente", cliente);
        dialog.setVisible(true);
        // 3) Guardar y avisar.
        if (dialog.isConfirmed()) {
            clienteService.save(dialog.getCliente(), usuarioActual);
            Avisos.exito(this, "Cambios guardados.");
        }
    }

    // Baja lógica: lo marca inactivo con el service.
    @Override protected void desactivar(Cliente cliente) throws SQLException { clienteService.cambiarEstado(cliente.getId(), false, usuarioActual); }
    // Lo vuelve a activar con el service.
    @Override protected void reactivar(Cliente cliente) throws SQLException { clienteService.cambiarEstado(cliente.getId(), true, usuarioActual); }
    // Lo borra de la base con el service, si las reglas lo permiten.
    @Override protected void eliminar(Cliente cliente) throws SQLException { clienteService.deleteFisico(cliente.getId(), usuarioActual); }
    // Ver la lista alcanza con CLIENTES_GESTION; dar de baja o reactivar pide CLIENTES_ELIMINAR.
    @Override protected String permisoDeBaja() { return Permisos.CLIENTES_ELIMINAR; }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Títulos de las columnas de la tabla.
    @Override protected String[] columnas() {
        return new String[]{"Nombre", "Apellido", "Documento", "Teléfono", "Email", "Dirección", "Estado"};
    }
    // En qué columna está el Estado.
    @Override protected int columnaEstado() { return 6; }
    // Los datos de una fila. Ejemplo: {"Ana", "Pérez", "30111222", "11 5555-1234", "", "Mitre 123", true}.
    @Override protected Object[] fila(Cliente cliente) {
        return new Object[]{cliente.getNombre(), cliente.getApellido(), cliente.getDocumento(), cliente.getTelefono(),
            cliente.getEmail(), cliente.getDireccion(), cliente.isActivo()};
    }
}
