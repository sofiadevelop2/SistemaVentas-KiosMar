package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Categoria;

import java.sql.SQLException;
import java.util.List;


/**
 * Lee y escribe la tabla categorias. (DAO = la clase que habla con la base.)
 * Ejemplo: findAll() → [Bebidas, Golosinas, Helados].
 * No revisa permisos ni reglas: eso lo hace CategoriaService. Cada método abre y cierra su
 * propia conexión con BaseDeDatos.leer o BaseDeDatos.enTransaccion.
 */
public class CategoriaDAO {

    /** Todas las categorías, por nombre. */
    public List<Categoria> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll categorias", em ->
            em.createQuery(
                "SELECT c FROM Categoria c ORDER BY c.nombre", Categoria.class
            ).getResultList());
    }

    /**
     * Las que tienen el texto en el nombre o la descripción. Ejemplo: "beb" → [Bebidas].
     * El texto va como parámetro (:patron), nunca pegado a la consulta: así nadie puede meter SQL.
     */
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

    /** La categoría con ese id, o null si no existe. */
    public Categoria findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById categoria", em ->
            em.find(Categoria.class, id));
    }

    /**
     * ¿Ya hay una con ese nombre (sin importar mayúsculas)?
     * idExcluir = la que se está editando (no se cuenta a sí misma); null al crear.
     */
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

    /** ¿Tiene algún producto, activo o no? */
    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    /** ¿Tiene algún producto activo? */
    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    /**
     * Cuántos productos tiene cada categoría: {id → [activos, total]}. Ejemplo: 1 → [12, 15].
     * Una sola consulta para todas (no una por fila de la tabla, que sería lento).
     */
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

    /** ¿Tiene productos? (soloActivos = true cuenta solo los activos). */
    private boolean contarProductos(Integer categoriaId, boolean soloActivos) throws SQLException {
        return BaseDeDatos.leer("Error contando productos de categoria", em -> {
            String jpql = "SELECT COUNT(p) FROM Producto p WHERE p.categoria.id = :catId"
                + (soloActivos ? " AND p.activo = true" : "");
            return em.createQuery(jpql, Long.class)
                     .setParameter("catId", categoriaId)
                     .getSingleResult() > 0;
        });
    }

    /**
     * Crea (sin id) o actualiza (con id) la categoría.
     * 1) Nueva: la guarda y le pone su id.
     * 2) Existente: busca la fila y le copia solo los datos de la ficha. No se usa em.merge(): copiaría
     *    la categoría tal como estaba cuando se abrió la pantalla.
     */
    public void save(Categoria categoria) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar categoria", em -> {
            if (categoria.getId() == null) {
                // 1) Nueva.
                em.persist(categoria);
                em.flush();          // ahora tiene su id
            } else {
                // 2) Existente: solo los datos de la ficha, sobre la fila de la base.
                Categoria enBase = em.find(Categoria.class, categoria.getId());
                if (enBase == null) throw new IllegalArgumentException("La categoría ya no existe.");
                enBase.setNombre(categoria.getNombre());
                enBase.setDescripcion(categoria.getDescripcion());
                enBase.setCodigoRapido(categoria.getCodigoRapido());
                enBase.setActiva(categoria.isActiva());
            }
        });
    }

    /**
     * Borra la categoría (que no tenga productos lo revisa el service). Si no existe, no hace nada.
     */
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) em.remove(categoria);
        });
    }

    /** Activa o desactiva la categoría, sin borrarla. Si no existe, no hace nada. */
    public void cambiarEstado(Integer id, boolean activa) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) categoria.setActiva(activa);
        });
    }
}
