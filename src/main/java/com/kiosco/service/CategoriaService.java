package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.dao.CategoriaDAO;
import com.kiosco.model.Categoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Las reglas para crear, editar, desactivar y borrar categorías de productos.
// Ejemplo: save(categoría "Helados", admin) → la guarda y deja en Logs "Nueva categoría".
//
// Una categoría agrupa productos (Bebidas, Golosinas, Helados) y ordena el catálogo de ventas.
//
// Mapa del archivo:
// - validarFormato / validarDuplicados: nombre válido y que no se repita.
// - findAll / findActivas / findByNombre / findById: buscar (no piden permiso).
// - contarProductosPorCategoria: cuántos productos tiene cada una.
// - save: crear o editar. cambiarEstado: activar o desactivar. delete: borrar.
//   Los tres piden el permiso CATEGORIAS_GESTION y quedan en Logs.
//
// Dos formas de dejar de usar una categoría:
// - Desactivar: no se ofrece más, pero queda guardada. No se puede si tiene productos activos.
// - Borrar: desaparece. No se puede si tiene cualquier producto (activo o dado de baja), para
//   no dejar productos sin categoría.
//
// Quién lo usa:
//   - pantallas: CategoriasFrame, PriceUpdateFrame, ProductoEditFrame, ProductoRapidoDialog y otras.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: ProductoService.
//
// PALABRAS QUE VAS A VER ACÁ
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - lista.stream().filter(...).map(...): recorrer una lista: filter = quedarse con algunos; map = transformar cada uno.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class CategoriaService {

    // Largo máximo del nombre: 100 letras.
    private static final int NOMBRE_MAX = 100;

    // Lee y escribe la tabla categorias.
    private final CategoriaDAO categoriaDAO;
    // Deja en Logs cada cambio.
    private final AuditoriaService auditoriaService;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;

    // Crea el service con sus ayudantes.
    public CategoriaService() {
        this.categoriaDAO = new CategoriaDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // ─── Validaciones ───

    // Revisa los campos. Si algo está mal, lanza un error con el motivo.
    // Ejemplo: nombre "x" → "El campo Nombre debe tener al menos 2 letras."
    // 1) Nombre obligatorio, solo letras y al menos 2 ("12345" o "@@" no son categorías).
    // 2) Nombre de hasta 100 letras.
    // 3) Descripción (opcional) de hasta 500.
    private void validarFormato(Categoria categoria) {
        // 1) Obligatorio y solo letras.
        if (categoria.getNombre() == null || categoria.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre es obligatorio.");
        com.kiosco.util.ValidationUtils.validarNombreDeCategoria(categoria.getNombre().trim(), "Nombre");

        // 2) Largo del nombre.
        if (categoria.getNombre().trim().length() > NOMBRE_MAX)
            throw new IllegalArgumentException(
                "El nombre no puede superar los " + NOMBRE_MAX + " caracteres.");

        // 3) Largo de la descripción.
        if (categoria.getDescripcion() != null &&
                categoria.getDescripcion().length() > 500)
            throw new IllegalArgumentException(
                "La descripción no puede superar los 500 caracteres.");
    }

    // Que no haya otra categoría con el mismo nombre.
    // Ejemplo: ya existe "Bebidas" y se carga otra "Bebidas" → "Ya existe una categoría con ese nombre."
    // Al editar no se cuenta a sí misma (así se puede guardar sin cambiar el nombre).
    private void validarDuplicados(Categoria categoria) throws SQLException {
        if (categoriaDAO.existeNombre(categoria.getNombre().trim(), categoria.getId()))
            throw new IllegalArgumentException(
                "Ya existe una categoría con ese nombre.");
    }

    // ─── Buscar ───
    // Todas las categorías, activas e inactivas.
    public List<Categoria> findAll() throws SQLException {
        return categoriaDAO.findAll();
    }

    // Solo las activas: las que se pueden elegir al cargar un producto.
    // Una desactivada sigue en la base (y en los productos viejos), pero no se ofrece.
    public List<Categoria> findActivas() throws SQLException {
        return findAll().stream().filter(Categoria::isActiva).collect(Collectors.toList());
    }

    // Las que coinciden con lo buscado. Ejemplo: findByNombre("beb") → [Bebidas].
    public List<Categoria> findByNombre(String nombre) throws SQLException {
        return categoriaDAO.findByFiltro(nombre);
    }

    // Cuántos productos tiene cada categoría: {id → [activos, total]}.
    // Ejemplo: Bebidas → [12, 15] (12 activos, 15 contando los dados de baja).
    // Hacen falta los dos: los activos dicen cuánto se usa; el total dice si se puede borrar
    // (con 0 activos pero 3 dados de baja, no se puede).
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return categoriaDAO.contarProductosPorCategoria();
    }

    // Los datos de la categoría que se comparan en Logs al editarla.
    // Ejemplo: {Nombre: Helados, Descripción: , Activa: Sí}.
    private static java.util.Map<String, String> datosParaAuditoria(Categoria categoria) {
        java.util.Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("Nombre", AuditoriaService.oVacio(categoria.getNombre()));
        datos.put("Descripción", AuditoriaService.oVacio(categoria.getDescripcion()));
        datos.put("Activa", categoria.isActiva() ? "Sí" : "No");
        return datos;
    }

    // La categoría con ese id, o null si no existe.
    public Categoria findById(Integer id) throws SQLException {
        return categoriaDAO.findById(id);
    }

    // Crea (si no tiene id) o edita (si tiene id) una categoría.
    // Ejemplo: save(categoría "Helados" sin id, admin) → nueva, con su id.
    // 1) Permiso CATEGORIAS_GESTION.
    // 2) Saca los espacios del nombre ("Bebidas " = "Bebidas").
    // 3) Revisa los campos.
    // 4) Que no se repita el nombre.
    // 5) Si al editar se destildó "Activa", mismas reglas que desactivar.
    // 6) Guarda los datos de antes (para Logs) y guarda.
    // 7) Logs: "Nueva categoría" o "Editó categoría", con lo que cambió.
    public Categoria save(Categoria categoria, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para crear o editar categorias.");
        // 2) Sin espacios.
        categoria.setNombre(categoria.getNombre().trim());

        // 3) Campos.
        validarFormato(categoria);

        // 4) Sin repetir.
        validarDuplicados(categoria);

        boolean esNueva = categoria.getId() == null;
        // 5) ¿Se destildó "Activa"? Es desactivar.
        if (!esNueva && !categoria.isActiva()) {
            Categoria enBase = categoriaDAO.findById(categoria.getId());
            if (enBase != null && enBase.isActiva()) validarQueSePuedaDesactivar(categoria.getId());
        }
        // 6) Datos de antes y guardar.
        java.util.Map<String, String> antes = esNueva ? null : datosParaAuditoria(categoriaDAO.findById(categoria.getId()));
        categoriaDAO.save(categoria);

        // 7) Logs.
        auditoriaService.registrarAccion(usuario,
            esNueva ? AccionAuditoria.CREAR_CATEGORIA : AccionAuditoria.EDITAR_CATEGORIA,
            "categorias", AuditoriaService.detalleConCambios(
                "Categoría: " + categoria.getNombre(), antes, datosParaAuditoria(categoria)));

        return categoria;
    }

    // Una categoría con productos activos no se puede desactivar (quedarían productos a la venta
    // en una categoría que no se ofrece). Ejemplo: Bebidas con 12 activos → error que dice qué hacer.
    private void validarQueSePuedaDesactivar(Integer categoriaId) throws SQLException {
        if (categoriaDAO.tieneProductosActivos(categoriaId))
            throw new IllegalStateException(
                "No se puede desactivar: la categoría tiene productos activos. " +
                "Desactivá los productos primero o pasalos a otra categoría.");
    }

    // Activa (activar = true) o desactiva (false) una categoría. No se borra: deja de usarse.
    // 1) Permiso CATEGORIAS_GESTION.
    // 2) Para desactivar, no puede tener productos activos.
    // 3) Cambia el estado.
    // 4) Logs: "Activó categoría" o "Desactivó categoría".
    public void cambiarEstado(Integer categoriaId, boolean activar, Usuario usuario)
            throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para activar o desactivar categorias.");

        // 2) ¿Se puede desactivar?
        if (!activar) validarQueSePuedaDesactivar(categoriaId);

        // 3) Cambiar.
        categoriaDAO.cambiarEstado(categoriaId, activar);
        // 4) Logs.
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_CATEGORIA : AccionAuditoria.DESACTIVAR_CATEGORIA,
            "categorias", "CategoríaId: " + categoriaId);

    }

    // Borra la categoría de la base, sin vuelta atrás.
    // 1) Permiso CATEGORIAS_GESTION.
    // 2) Si tiene productos (activos o no), no se puede: en ese caso, desactivarla.
    // 3) Borra.
    // 4) Logs: "Eliminó categoría".
    public void delete(Integer categoriaId, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CATEGORIAS_GESTION,
            "No tiene permiso para eliminar categorias.");
        // 2) ¿Tiene productos?
        if (categoriaDAO.tieneProductos(categoriaId))
            throw new IllegalStateException(
                "No se puede eliminar: la categoría tiene productos asociados.");

        // 3) Borrar.
        categoriaDAO.delete(categoriaId);
        // 4) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_CATEGORIA,
            "categorias", "CategoríaId: " + categoriaId);

    }
}