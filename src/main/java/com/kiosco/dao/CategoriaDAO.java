package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Categoria;

import java.sql.SQLException;
import java.util.List;


// Lee y guarda las categorías. (DAO = la clase que habla con la base.)
// Ej: findAll() → [Bebidas, Golosinas, Helados].
// No revisa permisos ni reglas: eso lo hace CategoriaService.
// Camino: CategoriaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class CategoriaDAO {

    // ─── Leer ───

    // Todas, por nombre.
    public List<Categoria> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll categorias", em ->
            em.createQuery(
                "SELECT c FROM Categoria c ORDER BY c.nombre", Categoria.class
            ).getResultList());
    }

    // Las que tienen el texto en el nombre o la descripción. Ej: "beb" → [Bebidas].
    // El texto va aparte de la consulta (:patron): así nadie puede meter SQL escribiendo en el buscador.
    public List<Categoria> findByFiltro(String texto) throws SQLException {
        return BaseDeDatos.leer("Error en findByFiltro categorias", em -> {
            String patron = "%" + texto + "%";
            return em.createQuery(
                "SELECT c FROM Categoria c " +
                "WHERE c.nombre LIKE :patron OR c.descripcion LIKE :patron " +
                "ORDER BY c.nombre", Categoria.class
            ).setParameter("patron", patron).getResultList();
        });
    }

    // La categoría con ese id, o null.
    public Categoria findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById categoria", em ->
            em.find(Categoria.class, id));
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otra con ese nombre (sin importar mayúsculas)? Ej: "bebidas" y ya existe "Bebidas" → sí.
    // idExcluir = la que se está editando, para no contarse a sí misma (null al crear).
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeNombre categoria", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre) AND c.id <> :id";
            var consulta = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Tiene algún producto, activo o no? (si tiene, no se puede borrar)
    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    // ¿Tiene algún producto activo?
    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    // Cuántos productos tiene cada categoría: {id → [activos, total]}. Ej: Bebidas → [12, 15].
    // Una sola consulta para todas, no una por fila.
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return BaseDeDatos.leer("Error en contarProductosPorCategoria", em -> {
            List<Object[]> filas = em.createQuery(
                "SELECT p.categoria.id, COUNT(p), SUM(CASE WHEN p.activo = true THEN 1 ELSE 0 END) " +
                "FROM Producto p WHERE p.categoria IS NOT NULL GROUP BY p.categoria.id",
                Object[].class).getResultList();

            java.util.Map<Integer, int[]> out = new java.util.HashMap<>();
            for (Object[] fila : filas) {
                int total   = ((Number) fila[1]).intValue();
                int activos = fila[2] != null ? ((Number) fila[2]).intValue() : 0;
                out.put((Integer) fila[0], new int[]{activos, total});
            }
            return out;
        });
    }

    // ¿Tiene productos? (con soloActivos, cuenta solo los activos)
    private boolean contarProductos(Integer categoriaId, boolean soloActivos) throws SQLException {
        return BaseDeDatos.leer("Error contando productos de categoria", em -> {
            String jpql = "SELECT COUNT(p) FROM Producto p WHERE p.categoria.id = :catId"
                + (soloActivos ? " AND p.activo = true" : "");
            return em.createQuery(jpql, Long.class)
                     .setParameter("catId", categoriaId)
                     .getSingleResult() > 0;
        });
    }

    // ─── Guardar, borrar y dar de baja ───

    // Guarda la categoría.
    // 1) Nueva (sin id): la crea.
    // 2) Existente: le copia los datos de la ficha a la fila de la base (no la reemplaza entera).
    public void save(Categoria categoria) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar categoria", em -> {
            if (categoria.getId() == null) {
                // 1) Nueva.
                em.persist(categoria);
                em.flush();          // ahora tiene su id
            } else {
                // 2) Existente.
                Categoria enBase = em.find(Categoria.class, categoria.getId());
                if (enBase == null) throw new IllegalArgumentException("La categoría ya no existe.");
                enBase.setNombre(categoria.getNombre());
                enBase.setDescripcion(categoria.getDescripcion());
                enBase.setCodigoRapido(categoria.getCodigoRapido());
                enBase.setActiva(categoria.isActiva());
            }
        });
    }

    // La borra. Que no tenga productos ya lo revisó el service. Si no existe, nada.
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) em.remove(categoria);
        });
    }

    // La activa o desactiva, sin borrarla. Si no existe, nada.
    public void cambiarEstado(Integer id, boolean activa) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) categoria.setActiva(activa);
        });
    }
}
