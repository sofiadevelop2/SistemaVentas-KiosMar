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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la pantalla de proveedores: crear, editar, buscar, dar de baja y ver historial.
//
// Ejemplo: elegir Distribuidora Norte → "Ver Historial" → sus compras, pagos y lo que se le debe.
// La pantalla la arma ListadoAbm; acá van las columnas, la búsqueda, ProveedorDialog y el historial.
// Reglas (ProveedorService, permiso PROVEEDORES_GESTION): CUIT válido y sin repetir; con compras
// sin pagar no se da de baja; con compras o productos no se borra.
//
// Mapa del archivo:
// - ProveedoresFrame: Arma la pantalla con el molde ListadoAbm.
// LÓGICA (lo que hace la pantalla):
// - textoNuevo: Texto del botón de alta.
// - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
// - entidadPlural: Plural del registro, para los mensajes.
// - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
// - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
// - id: El id del registro.
// - nombre: El nombre que se muestra en los mensajes.
// - estaActivo: Si el registro está activo.
// - accionesEnLaFilaDeFiltros: Los botones propios de esta pantalla van arriba, en la fila de
//   filtros.
// - accionesExtra: Botón propio: "Ver Historial", con las compras, pagos y deuda del proveedor
//   elegido.
// - nuevo: Botón Nuevo.
// - editar: Botón Editar.
// - desactivar: Baja lógica: lo marca inactivo con el service.
// - reactivar: Lo vuelve a activar con el service.
// - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
// - leer: Vuelve a leer el proveedor de la base antes de editarlo.
// - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
// DISEÑO (cómo se ve):
// - columnas: Títulos de las columnas de la tabla.
// - columnaEstado: En qué columna está el Estado.
// - fila: Los datos de una fila.
// - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JTable: una tabla con filas y columnas.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class ProveedoresFrame extends ListadoAbm<Proveedor> {

    private final ProveedorService proveedorService = new ProveedorService();

    // Arma la pantalla con el molde ListadoAbm.
    // 1) El molde recibe el título y quién usa la pantalla (para los permisos).
    // 2) construir() arma todo: filtros, botones y tabla, llamando a los métodos de abajo.
    public ProveedoresFrame(Usuario usuarioActual) {
        // 1) Título y usuario.
        super("Gestión de Proveedores", usuarioActual);
        // 2) Armar la pantalla.
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Texto del botón de alta.
    @Override protected String textoNuevo() { return "Nuevo Proveedor"; }
    // Cómo se nombra un registro en la pregunta de baja.
    @Override protected String entidadConArticulo() { return "el proveedor"; }
    // Plural del registro, para los mensajes.
    @Override protected String entidadPlural() { return "proveedores"; }
    // Qué implica eliminar, para la pregunta de baja.
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no tiene compras registradas ni productos asignados.";
    }

    // Lo que se lista según lo buscado y si se muestran los inactivos.
    // 1) Sin texto: todos los proveedores; con texto: los que coinciden (nombre, CUIT, teléfono,
    //    email o dirección).
    // 2) Quedarse con los activos, salvo que esté tildado "Mostrar Inactivos".
    @Override
    protected List<Proveedor> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        // 1) Todos o los que coinciden.
        List<Proveedor> lista = texto.isEmpty() ? proveedorService.findAll() : proveedorService.findByFiltro(texto);
        // 2) Solo activos, salvo que se pidan también los inactivos.
        return lista.stream().filter(proveedor -> mostrarInactivos || proveedor.isActivo()).collect(Collectors.toList());
    }

    // El id del registro.
    @Override protected Integer id(Proveedor proveedor) { return proveedor.getId(); }
    // El nombre que se muestra en los mensajes.
    @Override protected String nombre(Proveedor proveedor) { return proveedor.getNombre(); }
    // Si el registro está activo.
    @Override protected boolean estaActivo(Proveedor proveedor) { return proveedor.isActivo(); }

    // Los botones propios de esta pantalla van arriba, en la fila de filtros.
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; }

    // Botón propio: "Ver Historial", con las compras, pagos y deuda del proveedor elegido.
    // 1) Volver a leer el proveedor de la base.
    // 2) Abrir su historial (ProveedorHistorialDialog).
    @Override
    protected void accionesExtra() {
        accionDeFila("Ver Historial", proveedor -> {
            // 1) Releer y 2) abrir el historial.
            Proveedor actual = leer(proveedor);
            new ProveedorHistorialDialog(ventana(), actual).setVisible(true);
        });
    }

    // Botón Nuevo.
    // 1) Abrir el formulario vacío (ProveedorDialog con null = alta).
    // 2) Si se confirmó, guardar con ProveedorService (controla permiso y CUIT repetido) y avisar.
    @Override
    protected void nuevo() throws SQLException {
        // 1) Formulario vacío.
        ProveedorDialog dialog = new ProveedorDialog(ventana(), "Nuevo Proveedor", null);
        dialog.setVisible(true);
        // 2) Guardar y avisar.
        if (dialog.isConfirmed()) {
            proveedorService.save(dialog.getProveedor(), usuarioActual);
            Avisos.exito(this, "Proveedor guardado.");
        }
    }

    // Botón Editar.
    // 1) Releer el proveedor de la base (leer) y abrir el formulario con sus datos.
    // 2) Si se confirmó, guardar con ProveedorService.
    @Override
    protected void editar(Proveedor fila) throws SQLException {
        // 1) Releer y abrir el formulario con los datos.
        ProveedorDialog dialog = new ProveedorDialog(ventana(), "Editar Proveedor", leer(fila));
        dialog.setVisible(true);
        // 2) Guardar.
        if (dialog.isConfirmed()) proveedorService.save(dialog.getProveedor(), usuarioActual);
    }

    // Baja lógica: lo marca inactivo con el service.
    @Override protected void desactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), false, usuarioActual); }
    // Lo vuelve a activar con el service.
    @Override protected void reactivar(Proveedor proveedor) throws SQLException { proveedorService.cambiarEstado(proveedor.getId(), true, usuarioActual); }
    // Lo borra de la base con el service, si las reglas lo permiten.
    @Override protected void eliminar(Proveedor proveedor) throws SQLException { proveedorService.delete(proveedor.getId(), usuarioActual); }

    // Vuelve a leer el proveedor de la base antes de editarlo.
    private Proveedor leer(Proveedor fila) throws SQLException {
        Proveedor proveedor = proveedorService.findById(fila.getId());
        if (proveedor == null) throw new IllegalStateException("No se encontró el proveedor.");
        return proveedor;
    }

    // La ventana que contiene esta pantalla, para centrar los diálogos.
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Títulos de las columnas de la tabla.
    @Override protected String[] columnas() { return new String[]{"Nombre", "CUIT", "Teléfono", "Email", "Dirección", "Estado"}; }
    // En qué columna está el Estado.
    @Override protected int columnaEstado() { return 5; }
    // Los datos de una fila. Ejemplo: {"Distribuidora Sur", "20-12345678-6", "11 4444-5555", "", "Av. Mitre 500", true}.
    @Override protected Object[] fila(Proveedor proveedor) {
        return new Object[]{proveedor.getNombre(), proveedor.getCuit(), proveedor.getTelefono(), proveedor.getEmail(), proveedor.getDireccion(), proveedor.isActivo()};
    }

    // Ajustes de la tabla (anchos, cómo se dibujan las columnas).
    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 200, 100, 100, 150, 150, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
    }
}
