package com.kiosco.ui;

import com.kiosco.model.Categoria;
import com.kiosco.model.Usuario;
import com.kiosco.service.CategoriaService;
import com.kiosco.ui.soporte.ListadoAbm;

import java.awt.Window;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.JTable;
import javax.swing.SwingUtilities;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la pantalla de categorías: crear, editar, buscar y dar de baja.
//
// Ejemplo: "Nueva Categoría" → "Helados" → Guardar → aparece arriba de la lista.
// La pantalla la arma ListadoAbm; acá van las columnas, cómo se busca y qué se llama en cada botón.
// Reglas (CategoriaService, permiso CATEGORIAS_GESTION): con productos activos no se da de baja;
// con productos (activos o no) no se borra.
//
// Mapa del archivo:
// - CategoriasFrame: Arma la pantalla con el molde ListadoAbm.
// LÓGICA (lo que hace la pantalla):
// - textoNuevo: Texto del botón de alta.
// - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
// - entidadPlural: Plural del registro, para los mensajes.
// - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
// - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
// - id: El id del registro.
// - nombre: El nombre que se muestra en los mensajes.
// - estaActivo: Si el registro está activo.
// - nuevo: Botón Nuevo.
// - editar: Botón Editar.
// - desactivar: Baja lógica: lo marca inactivo con el service.
// - reactivar: Lo vuelve a activar con el service.
// - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
// - textoProductos: Texto de la columna "Productos": activos y, si los hay, inactivos.
// - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
// DISEÑO (cómo se ve):
// - columnas: Las columnas: Nombre, Descripción, Estado y Productos.
// - columnaEstado: En qué columna está el Estado.
// - fila: Los datos de una fila.
// - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JTable: una tabla con filas y columnas.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class CategoriasFrame extends ListadoAbm<Categoria> {

    private final CategoriaService categoriaService = new CategoriaService();
    // Cantidad de productos por categoría ({activos, total}), leída junto con la lista.
    private Map<Integer, int[]> conteos = Map.of();

    // Arma la pantalla con el molde ListadoAbm.
    // 1) El molde recibe el título y quién usa la pantalla (para los permisos).
    // 2) construir() arma todo: filtros, botones y tabla, llamando a los métodos de abajo.
    public CategoriasFrame(Usuario usuarioActual) {
        // 1) Título y usuario.
        super("Gestión de Categorias", usuarioActual);
        // 2) Armar la pantalla.
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Texto del botón de alta.
    @Override protected String textoNuevo() { return "Nueva Categoría"; }
    // Cómo se nombra un registro en la pregunta de baja.
    @Override protected String entidadConArticulo() { return "la categoría"; }
    // Plural del registro, para los mensajes.
    @Override protected String entidadPlural() { return "categorías"; }
    // Qué implica eliminar, para la pregunta de baja.
    @Override protected String aclaracionAlEliminar() { return "Solo se puede eliminar si no tiene productos asociados."; }

    // Lo que se lista según lo buscado y si se muestran los inactivos.
    // 1) Sin texto: todas las categorías; con texto: las que coinciden por nombre.
    // 2) Cuántos productos tiene cada una (para la columna "Productos").
    // 3) Quedarse con las activas, salvo que esté tildado "Mostrar Inactivos".
    @Override
    protected List<Categoria> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        // 1) Todas o las que coinciden.
        List<Categoria> lista = texto.isEmpty() ? categoriaService.findAll() : categoriaService.findByNombre(texto);
        // 2) Conteo de productos: una sola consulta para todas (evita una consulta por fila).
        conteos = categoriaService.contarProductosPorCategoria();
        // 3) Solo activas, salvo que se pidan también las inactivas.
        return lista.stream().filter(categoria -> mostrarInactivos || categoria.isActiva()).collect(Collectors.toList());
    }

    // El id del registro.
    @Override protected Integer id(Categoria categoria) { return categoria.getId(); }
    // El nombre que se muestra en los mensajes.
    @Override protected String nombre(Categoria categoria) { return categoria.getNombre(); }
    // Si el registro está activo.
    @Override protected boolean estaActivo(Categoria categoria) { return categoria.isActiva(); }

    // Botón Nuevo.
    // 1) Abrir el formulario vacío (CategoriaDialog con null = alta).
    // 2) Si se confirmó, guardar con CategoriaService (controla permiso y nombre repetido).
    @Override
    protected void nuevo() throws SQLException {
        // 1) Formulario vacío.
        CategoriaDialog dialog = new CategoriaDialog(ventana(), "Nueva Categoría", null);
        dialog.setVisible(true);
        // 2) Guardar.
        if (dialog.isConfirmed()) categoriaService.save(dialog.getCategoria(), usuarioActual);
    }

    // Botón Editar.
    // 1) Volver a leer la categoría de la base por su id (la fila de la tabla puede estar vieja).
    // 2) Abrir el formulario con sus datos.
    // 3) Si se confirmó, guardar con CategoriaService.
    @Override
    protected void editar(Categoria fila) throws SQLException {
        // 1) Releer de la base.
        Categoria cat = categoriaService.findById(fila.getId());
        if (cat == null) throw new IllegalStateException("No se encontró la categoría.");
        // 2) Formulario con los datos.
        CategoriaDialog dialog = new CategoriaDialog(ventana(), "Editar Categoría", cat);
        dialog.setVisible(true);
        // 3) Guardar.
        if (dialog.isConfirmed()) categoriaService.save(dialog.getCategoria(), usuarioActual);
    }

    // Baja lógica: lo marca inactivo con el service.
    @Override protected void desactivar(Categoria categoria) throws SQLException { categoriaService.cambiarEstado(categoria.getId(), false, usuarioActual); }
    // Lo vuelve a activar con el service.
    @Override protected void reactivar(Categoria categoria) throws SQLException { categoriaService.cambiarEstado(categoria.getId(), true, usuarioActual); }
    // Lo borra de la base con el service, si las reglas lo permiten.
    @Override protected void eliminar(Categoria categoria) throws SQLException { categoriaService.delete(categoria.getId(), usuarioActual); }

    // Texto de la columna "Productos": activos y, si los hay, inactivos. Se muestran ambos porque
    // una categoría con 0 activos y 3 inactivos parece vacía pero no se puede eliminar.
    //
    // 1) Sin productos: un guion.
    // 2) Calcular activos e inactivos.
    // 3) Solo activos: el número; si hay inactivos: "5  (+3 inactivos)".
    //
    // conteo = {activos, total} de la categoría, o null si no tiene productos
    private String textoProductos(int[] conteo) {
        // 1) Sin productos.
        if (conteo == null) return "—";
        // 2) Activos e inactivos.
        int activos = conteo[0];
        int inactivos = conteo[1] - activos;
        // 3) El texto.
        if (inactivos == 0) return String.valueOf(activos);
        return activos + "  (+" + inactivos + " inactivo" + (inactivos == 1 ? "" : "s") + ")";
    }

    // La ventana que contiene esta pantalla, para centrar los diálogos.
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Las columnas: Nombre, Descripción, Estado y Productos.
    // "Productos" (cuántos tiene) va al final: decide si se puede borrar. Ejemplo: Bebidas con 12
    // productos (aunque estén inactivos) → no se puede eliminar, solo desactivar.
    @Override protected String[] columnas() { return new String[]{"Nombre", "Descripción", "Estado", "Productos"}; }
    // En qué columna está el Estado.
    @Override protected int columnaEstado() { return 2; }
    // Los datos de una fila. Ejemplo: {"Bebidas", "Gaseosas y aguas", true, "12  (+1 inactivo)"}.
    @Override protected Object[] fila(Categoria categoria) {
        return new Object[]{categoria.getNombre(), categoria.getDescripcion(), categoria.isActiva(), textoProductos(conteos.get(categoria.getId()))};
    }

    // Ajustes de la tabla (anchos, cómo se dibujan las columnas).
    @Override
    protected void configurarTabla(JTable tabla) {
        // Columnas: 0 = id escondido, 1 = Nombre, 2 = Descripción, 3 = Estado, 4 = Productos.
        tabla.getColumnModel().getColumn(1).setPreferredWidth(150);
        tabla.getColumnModel().getColumn(2).setPreferredWidth(250);
        tabla.getColumnModel().getColumn(3).setPreferredWidth(80);
        tabla.getColumnModel().getColumn(4).setPreferredWidth(110);
    }
}
