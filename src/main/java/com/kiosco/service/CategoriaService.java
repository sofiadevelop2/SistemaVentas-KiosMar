package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.CategoriaDAO;
import com.kiosco.model.Categoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Reglas de negocio del ABM (alta, baja y modificación) de categorías de productos.
 * Valida el nombre, evita duplicados, exige el permiso CATEGORIAS_GESTION para
 * modificar y registra cada cambio en AuditoriaService. Persiste con CategoriaDAO
 * (DAO = clase de acceso a datos).
 * <p>
 * Una categoría agrupa productos (bebidas, golosinas, etc.) y ordena el catálogo del POS
 * (punto de venta). Tiene dos formas de salir de uso:
 * <ul>
 *   <li><b>Desactivar:</b> deja de ofrecerse, pero se conserva. Se bloquea si tiene productos activos.</li>
 *   <li><b>Eliminar:</b> borrado definitivo. Se bloquea si tiene cualquier producto asociado,
 *       activo o dado de baja, para no dejar productos sin categoría.</li>
 * </ul>
 * Las reglas se validan en el service (y no solo en la pantalla) para que valgan sin importar
 * desde dónde se invoque. Las consultas de lectura no exigen permiso.
 */
public class CategoriaService {

    /** Largo máximo del nombre de una categoría, en caracteres. */
    private static final int NOMBRE_MAX = 100;

    /** Acceso a la tabla de categorías y a sus conteos de productos. */
    private final CategoriaDAO categoriaDAO;
    /** Deja constancia de cada alta, edición, cambio de estado y baja. */
    private final AuditoriaService auditoriaService;
    /** Consulta de permisos del usuario. */
    private final UsuarioService usuarioService;

    public CategoriaService() {
        this.categoriaDAO = new CategoriaDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // --- Validaciones ---

    /**
     * Valida el formato de los campos: nombre obligatorio de hasta 100 caracteres y
     * descripción (opcional) de hasta 500, que es el largo de la columna.
     *
     * @throws IllegalArgumentException con un mensaje apto para mostrar al usuario
     */
    private void validarFormato(Categoria categoria) {
        if (categoria.getNombre() == null || categoria.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre es obligatorio.");
        // Solo letras y al menos 2 (decisión de Sofia): "12345", "x" o "@@##" no son categorías.
        com.kiosco.util.ValidationUtils.validarNombreDeCategoria(categoria.getNombre().trim(), "Nombre");

        if (categoria.getNombre().trim().length() > NOMBRE_MAX)
            throw new IllegalArgumentException(
                "El nombre no puede superar los " + NOMBRE_MAX + " caracteres.");

        if (categoria.getDescripcion() != null &&
                categoria.getDescripcion().length() > 500)
            throw new IllegalArgumentException(
                "La descripción no puede superar los 500 caracteres.");
    }

    /**
     * Impide dos categorías con el mismo nombre. Al editar se excluye la propia categoría
     * (por su id) para que pueda guardarse sin cambiar el nombre.
     *
     * @throws IllegalArgumentException si ya existe otra con ese nombre
     */
    private void validarDuplicados(Categoria categoria) throws SQLException {
        if (categoriaDAO.existeNombre(categoria.getNombre().trim(), categoria.getId()))
            throw new IllegalArgumentException(
                "Ya existe una categoría con ese nombre.");
    }

    // --- Consultas y alta/baja/modificación ---
    /** @return todas las categorías, activas e inactivas. */
    public List<Categoria> findAll() throws SQLException {
        return categoriaDAO.findAll();
    }

    /**
     * Las categorías que se pueden elegir al cargar un producto: solo las activas. Una
     * categoría desactivada sigue en la base (y en los productos viejos), pero no se ofrece.
     */
    public List<Categoria> findActivas() throws SQLException {
        return findAll().stream().filter(Categoria::isActiva).collect(Collectors.toList());
    }

    /** @return las categorías que coinciden con el texto de búsqueda (el criterio exacto lo define el DAO). */
    public List<Categoria> findByNombre(String nombre) throws SQLException {
        return categoriaDAO.findByFiltro(nombre);
    }

    /**
     * Cuántos productos cuelgan de cada categoría: {@code [activos, total]} por id.
     *
     * Se devuelven los dos números porque responden preguntas distintas: los ACTIVOS
     * indican qué tan usada está la categoría, y el TOTAL decide si se puede borrar,
     * ya que {@link #delete} bloquea si hay <b>cualquier</b> producto asociado, incluidos
     * los dados de baja. Con solo los activos, una categoría con 0 activos y 3 inactivos
     * se vería vacía y el borrado fallaría igual, sin explicación a la vista.
     */
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return categoriaDAO.contarProductosPorCategoria();
    }

    /** @return la categoría, o null si no existe ese id. */
    /** Los datos de la categoría que se muestran en Logs al editarla. */
    private static java.util.Map<String, String> datosParaAuditoria(Categoria c) {
        java.util.Map<String, String> d = new java.util.LinkedHashMap<>();
        d.put("Nombre", AuditoriaService.oVacio(c.getNombre()));
        d.put("Descripción", AuditoriaService.oVacio(c.getDescripcion()));
        d.put("Activa", c.isActiva() ? "Sí" : "No");
        return d;
    }

    public Categoria findById(Integer id) throws SQLException {
        return categoriaDAO.findById(id);
    }

    /**
     * Crea o edita una categoría (es alta si no tiene id, edición si lo tiene).
     * <p>
     * Pasos: 1) verificar el permiso, 2) normalizar el nombre (sin espacios al inicio ni al final)
     * antes de validar, para que "Bebidas " y "Bebidas" cuenten como el mismo nombre,
     * 3) validar formato, 4) validar que no esté duplicado, 5) guardar, 6) auditar como
     * CREAR_CATEGORIA o EDITAR_CATEGORIA.
     *
     * @return la categoría guardada (con su id si era nueva)
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     * @throws IllegalArgumentException si el nombre falta, es demasiado largo o está duplicado
     */
    public Categoria save(Categoria categoria, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para crear o editar categorias.");
        // Se normaliza el nombre antes de validar
        categoria.setNombre(categoria.getNombre().trim());

        // Formato del nombre
        validarFormato(categoria);

        // No se permiten nombres duplicados
        validarDuplicados(categoria);

        boolean esNueva = categoria.getId() == null;
        // Destildar "Activa" en la ficha es desactivar: mismas reglas que el botón de baja.
        if (!esNueva && !categoria.isActiva()) {
            Categoria enBase = categoriaDAO.findById(categoria.getId());
            if (enBase != null && enBase.isActiva()) validarQueSePuedaDesactivar(categoria.getId());
        }
        // En una edición, Logs dice qué cambió (diagnóstico R2-15).
        java.util.Map<String, String> antes = esNueva ? null : datosParaAuditoria(categoriaDAO.findById(categoria.getId()));
        categoriaDAO.save(categoria);

        auditoriaService.registrarAccion(usuario,
            esNueva ? AccionAuditoria.CREAR_CATEGORIA : AccionAuditoria.EDITAR_CATEGORIA,
            "categorias", AuditoriaService.detalleConCambios(
                "Categoría: " + categoria.getNombre(), antes, datosParaAuditoria(categoria)));

        return categoria;
    }

    /**
     * Una categoría en uso no se desactiva: si tiene productos activos, quedarían colgando
     * de una categoría que ya no se ofrece. Vale para el botón de baja y para la ficha.
     *
     * @throws IllegalStateException si tiene productos activos
     */
    private void validarQueSePuedaDesactivar(Integer categoriaId) throws SQLException {
        if (categoriaDAO.tieneProductosActivos(categoriaId))
            throw new IllegalStateException(
                "No se puede desactivar: la categoría tiene productos activos. " +
                "Desactivá los productos primero o pasalos a otra categoría.");
    }

    /**
     * Activa o desactiva una categoría (baja lógica: no se borra, solo deja de usarse).
     * Para desactivar, la categoría no puede tener productos activos: así no quedan productos
     * a la venta dentro de una categoría oculta.
     *
     * @param activar true para activar, false para desactivar
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     * @throws IllegalStateException si se quiere desactivar y tiene productos activos
     */
    public void cambiarEstado(Integer categoriaId, boolean activar, Usuario usuario)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para activar o desactivar categorias.");

        if (!activar) validarQueSePuedaDesactivar(categoriaId);

        categoriaDAO.cambiarEstado(categoriaId, activar);
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_CATEGORIA : AccionAuditoria.DESACTIVAR_CATEGORIA,
            "categorias", "CategoríaId: " + categoriaId);

    }

    /**
     * Borrado físico (se elimina el registro de la base, sin vuelta atrás). Falla si la categoría
     * tiene productos asociados, activos o no; en ese caso la alternativa es desactivarla.
     * Si se borra, queda constancia en la auditoría.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     * @throws IllegalStateException si la categoría tiene productos asociados
     */
    public void delete(Integer categoriaId, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para eliminar categorias.");
        if (categoriaDAO.tieneProductos(categoriaId))
            throw new IllegalStateException(
                "No se puede eliminar: la categoría tiene productos asociados.");

        categoriaDAO.delete(categoriaId);
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_CATEGORIA,
            "categorias", "CategoríaId: " + categoriaId);

    }
}