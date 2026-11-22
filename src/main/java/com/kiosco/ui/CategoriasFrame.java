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

/**
 * ABM de categorías de productos. La pantalla (filtros, botonera, tabla, baja, errores) la arma
 * ListadoAbm; acá solo va lo propio de las categorías: sus columnas, cómo se buscan y qué
 * service se llama en cada acción.
 *
 * Reglas (las aplica CategoriaService): se exige el permiso CATEGORIAS_GESTION;
 * no se desactiva una categoría con productos activos ni se elimina una con productos asociados
 * (activos o no). Alta y edición se hacen en CategoriaDialog.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CategoriasFrame: Arma la pantalla con el molde ListadoAbm.
 * LÓGICA (lo que hace la pantalla):
 * - textoNuevo: Texto del botón de alta.
 * - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
 * - entidadPlural: Plural del registro, para los mensajes.
 * - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
 * - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
 * - id: El id del registro.
 * - nombre: El nombre que se muestra en los mensajes.
 * - estaActivo: Si el registro está activo.
 * - nuevo: Alta: diálogo vacío; si se confirma, el service valida y guarda.
 * - editar: Edición: se relee la categoría por id para editar el dato vigente y no la copia de la
 *   tabla.
 * - desactivar: Baja lógica: lo marca inactivo con el service.
 * - reactivar: Lo vuelve a activar con el service.
 * - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
 * - textoProductos: Texto de la columna "Productos": activos y, si los hay, inactivos.
 * - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
 * DISEÑO (cómo se ve):
 * - columnas: "Productos" va al final: es el dato que decide si se puede borrar (delete bloquea si
 *   hay CUALQUIER producto asociado, incluidos los inactivos).
 * - columnaEstado: En qué columna está el Estado.
 * - fila: Los valores de una fila de la tabla.
 * - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
 */
public class CategoriasFrame extends ListadoAbm<Categoria> {

    private final CategoriaService categoriaService = new CategoriaService();
    /** Cantidad de productos por categoría ({activos, total}), leída junto con la lista. */
    private Map<Integer, int[]> conteos = Map.of();

    /** Arma la pantalla con el molde ListadoAbm. */
    public CategoriasFrame(Usuario usuarioActual) {
        super("Gestión de Categorias", usuarioActual);
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Texto del botón de alta. */
    @Override protected String textoNuevo() { return "Nueva Categoría"; }
    /** Cómo se nombra un registro en la pregunta de baja. */
    @Override protected String entidadConArticulo() { return "la categoría"; }
    /** Plural del registro, para los mensajes. */
    @Override protected String entidadPlural() { return "categorías"; }
    /** Qué implica eliminar, para la pregunta de baja. */
    @Override protected String aclaracionAlEliminar() { return "Solo se puede eliminar si no tiene productos asociados."; }

    /** Lo que se lista según lo buscado y si se muestran los inactivos. */
    @Override
    protected List<Categoria> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        List<Categoria> lista = texto.isEmpty() ? categoriaService.findAll() : categoriaService.findByNombre(texto);
        // Una sola consulta trae los conteos de todas las categorías (evita una consulta por fila).
        conteos = categoriaService.contarProductosPorCategoria();
        return lista.stream().filter(categoria -> mostrarInactivos || categoria.isActiva()).collect(Collectors.toList());
    }

    /** El id del registro. */
    @Override protected Integer id(Categoria categoria) { return categoria.getId(); }
    /** El nombre que se muestra en los mensajes. */
    @Override protected String nombre(Categoria categoria) { return categoria.getNombre(); }
    /** Si el registro está activo. */
    @Override protected boolean estaActivo(Categoria categoria) { return categoria.isActiva(); }

    /** Alta: diálogo vacío; si se confirma, el service valida y guarda. */
    @Override
    protected void nuevo() throws SQLException {
        CategoriaDialog dialog = new CategoriaDialog(ventana(), "Nueva Categoría", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) categoriaService.save(dialog.getCategoria(), usuarioActual);
    }

    /** Edición: se relee la categoría por id para editar el dato vigente y no la copia de la tabla. */
    @Override
    protected void editar(Categoria fila) throws SQLException {
        Categoria cat = categoriaService.findById(fila.getId());
        if (cat == null) throw new IllegalStateException("No se encontró la categoría.");
        CategoriaDialog dialog = new CategoriaDialog(ventana(), "Editar Categoría", cat);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) categoriaService.save(dialog.getCategoria(), usuarioActual);
    }

    /** Baja lógica: lo marca inactivo con el service. */
    @Override protected void desactivar(Categoria categoria) throws SQLException { categoriaService.cambiarEstado(categoria.getId(), false, usuarioActual); }
    /** Lo vuelve a activar con el service. */
    @Override protected void reactivar(Categoria categoria) throws SQLException { categoriaService.cambiarEstado(categoria.getId(), true, usuarioActual); }
    /** Lo borra de la base con el service, si las reglas lo permiten. */
    @Override protected void eliminar(Categoria categoria) throws SQLException { categoriaService.delete(categoria.getId(), usuarioActual); }

    /**
     * Texto de la columna "Productos": activos y, si los hay, inactivos. Se muestran ambos porque
     * una categoría con 0 activos y 3 inactivos parece vacía pero no se puede eliminar.
     *
     * @param conteo {activos, total} de la categoría, o null si no tiene productos
     */
    private String textoProductos(int[] conteo) {
        if (conteo == null) return "—";
        int activos = conteo[0];
        int inactivos = conteo[1] - activos;
        if (inactivos == 0) return String.valueOf(activos);
        return activos + "  (+" + inactivos + " inactivo" + (inactivos == 1 ? "" : "s") + ")";
    }

    /** La ventana que contiene esta pantalla, para centrar los diálogos. */
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * "Productos" va al final: es el dato que decide si se puede borrar (delete bloquea si hay
     * CUALQUIER producto asociado, incluidos los inactivos).
     */
    @Override protected String[] columnas() { return new String[]{"Nombre", "Descripción", "Estado", "Productos"}; }
    /** En qué columna está el Estado. */
    @Override protected int columnaEstado() { return 2; }
    /** Los valores de una fila de la tabla. */
    @Override protected Object[] fila(Categoria categoria) {
        return new Object[]{categoria.getNombre(), categoria.getDescripcion(), categoria.isActiva(), textoProductos(conteos.get(categoria.getId()))};
    }

    /** Ajustes de la tabla (anchos, cómo se dibujan las columnas). */
    @Override
    protected void configurarTabla(JTable tabla) {
        // Índices del modelo: 0 = id oculto, 1 = Nombre, 2 = Descripción, 3 = Estado, 4 = Productos.
        tabla.getColumnModel().getColumn(1).setPreferredWidth(150);
        tabla.getColumnModel().getColumn(2).setPreferredWidth(250);
        tabla.getColumnModel().getColumn(3).setPreferredWidth(80);
        tabla.getColumnModel().getColumn(4).setPreferredWidth(110);
    }
}
