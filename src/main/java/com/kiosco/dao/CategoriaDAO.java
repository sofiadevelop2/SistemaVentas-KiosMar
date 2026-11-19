package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Categoria;

import java.sql.SQLException;
import java.util.List;


/**
 * DAO de las categorías de productos (rubros como bebidas, golosinas, cigarrillos) que
 * sirven para ordenar el catálogo. Lo usan CategoriaService y ProductoService.
 * Usa JPA con un EntityManager (sesión con la base) por operación y declara
 * throws SQLException.
 */
public class CategoriaDAO {

    /** Todas las categorías, ordenadas por nombre. */
    public List<Categoria> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll categorias", em ->
            em.createQuery(
                "SELECT c FROM Categoria c ORDER BY c.nombre", Categoria.class
            ).getResultList());
    }

    /**
     * Busca por nombre o descripción (LIKE, case-insensitive del lado SQL).
     * El texto se rodea con % para que coincida en cualquier parte; se pasa como
     * parámetro y no concatenado a la consulta, para evitar inyección SQL.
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

    /**
     * @return la categoria, o null si no existe ese id.
     */
    public Categoria findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById categoria", em ->
            em.find(Categoria.class, id));
    }

    /**
     * Duplicado de nombre, sin distinguir mayusculas.
     *
     * @param idExcluir id que NO cuenta como duplicado. Se pasa al EDITAR, para que la categoria no choque consigo misma; null al crear.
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

    /** Indica si la categoría tiene al menos un producto (activo o no). */
    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    /** Indica si la categoría tiene al menos un producto activo. */
    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    /** Cuántos productos tiene cada categoría: [activos, total] por id. */
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return BaseDeDatos.leer("Error en contarProductosPorCategoria", em -> {
            // Una sola consulta agrupada para todas las categorías, en lugar de una consulta
            // por fila al llenar la tabla (evita el problema N+1).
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
     * Crea o actualiza la categoría; al crear, deja el id generado en el objeto recibido.
     * Corre en su propia transacción: si algo falla se deshace (rollback) y se lanza
     * SQLException.
     */
    public void save(Categoria categoria) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar categoria", em -> {
            if (categoria.getId() == null) {
                em.persist(categoria);
                em.flush();          // asigna el id generado al objeto recibido
            } else {
                // Solo los datos de la ficha, sobre la fila actual. No se usa em.merge(): copiaría
                // el objeto de la pantalla tal como estaba al abrirla.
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
     * Elimina físicamente la categoría (borra la fila). Si todavía tiene productos asociados
     * la base puede rechazar el borrado; esa verificación previa (tieneProductos) la
     * hace el service. Si el id no existe, no hace nada.
     */
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) em.remove(categoria);
        });
    }

    /**
     * Activa o desactiva la categoría sin borrarla (baja lógica). Es la alternativa segura al
     * borrado cuando la categoría ya tiene productos. Si el id no existe, no hace nada.
     */
    public void cambiarEstado(Integer id, boolean activa) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) categoria.setActiva(activa);
        });
    }
}
