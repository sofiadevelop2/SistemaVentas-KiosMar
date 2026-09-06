package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.CategoriaDAO;
import com.kiosco.model.Categoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;

public class CategoriaService {

    private static final int NOMBRE_MAX = 100;

    private final CategoriaDAO categoriaDAO;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;

    public CategoriaService() {
        this.categoriaDAO = new CategoriaDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // === VALIDACIONES ===
    private void validarFormato(Categoria categoria) {
        if (categoria.getNombre() == null || categoria.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre es obligatorio.");

        if (categoria.getNombre().trim().length() > NOMBRE_MAX)
            throw new IllegalArgumentException(
                "El nombre no puede superar los " + NOMBRE_MAX + " caracteres.");

        if (categoria.getDescripcion() != null &&
                categoria.getDescripcion().length() > 500)
            throw new IllegalArgumentException(
                "La descripción no puede superar los 500 caracteres.");
    }

    private void validarDuplicados(Categoria categoria) throws SQLException {
        if (categoriaDAO.existeNombre(categoria.getNombre().trim(), categoria.getId()))
            throw new IllegalArgumentException(
                "Ya existe una categoría con ese nombre.");
    }

    // === CRUD ===
    public List<Categoria> findAll() throws SQLException {
        return categoriaDAO.findAll();
    }

    public List<Categoria> findByNombre(String nombre) throws SQLException {
        return categoriaDAO.findByFiltro(nombre);
    }

    /**
     * @return la categoria, o null si no existe ese id.
     */
    /**
     * Cuántos productos cuelgan de cada categoría: {@code [activos, total]} por id.
     *
     * Se muestran los dos números porque responden preguntas distintas: los
     * ACTIVOS dicen qué tan usada está la categoría, y el TOTAL es el que decide
     * si se puede borrar — {@link #delete} bloquea si hay <b>cualquier</b>
     * producto asociado, incluidos los dados de baja. Mostrando solo los activos,
     * una categoría con 0 activos y 3 inactivos se vería vacía y el borrado
     * fallaría igual, sin explicación a la vista.
     */
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return categoriaDAO.contarProductosPorCategoria();
    }

    public Categoria findById(Integer id) throws SQLException {
        return categoriaDAO.findById(id);
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     */
    public Categoria save(Categoria categoria, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CATEGORIAS_GESTION)) {
            throw new SinPermisoException(Permisos.CATEGORIAS_GESTION,
                "No tiene permiso para crear o editar categorias.");
        }
        // Normalización
        categoria.setNombre(categoria.getNombre().trim());

        // Formato
        validarFormato(categoria);

        // Duplicados
        validarDuplicados(categoria);

        boolean esNueva = categoria.getId() == null;
        categoriaDAO.save(categoria);

        auditoriaService.registrarAccion(usuario,
            esNueva ? "CREAR_CATEGORIA" : "EDITAR_CATEGORIA",
            "categorias", "Categoría: " + categoria.getNombre());

        return categoria;
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     */
    public void cambiarEstado(Integer categoriaId, boolean activar, Usuario usuario)
            throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CATEGORIAS_GESTION)) {
            throw new SinPermisoException(Permisos.CATEGORIAS_GESTION,
                "No tiene permiso para activar o desactivar categorias.");
        }

        if (!activar) {
            if (categoriaDAO.tieneProductosActivos(categoriaId))
                throw new IllegalStateException(
                    "No se puede desactivar: la categoría tiene productos activos. " +
                    "Desactivá los productos primero.");
        }

        categoriaDAO.cambiarEstado(categoriaId, activar);
        auditoriaService.registrarAccion(usuario,
            activar ? "ACTIVAR_CATEGORIA" : "DESACTIVAR_CATEGORIA",
            "categorias", "CategoríaId: " + categoriaId);

    }

    /**
     * Borrado fisico. Falla si la categoria tiene productos asociados.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CATEGORIAS_GESTION
     */
    public void delete(Integer categoriaId, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CATEGORIAS_GESTION)) {
            throw new SinPermisoException(Permisos.CATEGORIAS_GESTION,
                "No tiene permiso para eliminar categorias.");
        }
        if (categoriaDAO.tieneProductos(categoriaId))
            throw new IllegalStateException(
                "No se puede eliminar: la categoría tiene productos asociados.");

        categoriaDAO.delete(categoriaId);
        auditoriaService.registrarAccion(usuario, "ELIMINAR_CATEGORIA",
            "categorias", "CategoríaId: " + categoriaId);

    }
}