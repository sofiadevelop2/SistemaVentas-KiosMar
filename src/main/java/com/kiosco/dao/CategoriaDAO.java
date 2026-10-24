package com.kiosco.dao;

import com.kiosco.model.Categoria;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO de las categorías de productos (rubros como bebidas, golosinas, cigarrillos) que
 * sirven para ordenar el catálogo. Lo usan CategoriaService y ProductoService.
 * Usa JPA con un EntityManager (sesión con la base) por operación y declara
 * {@code throws SQLException}.
 */
public class CategoriaDAO {

    /** Todas las categorías, ordenadas por nombre. */
    public List<Categoria> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Categoria c ORDER BY c.nombre", Categoria.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll categorias: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca por nombre o descripción (LIKE, case-insensitive del lado SQL).
     * El texto se rodea con {@code %} para que coincida en cualquier parte; se pasa como
     * parámetro y no concatenado a la consulta, para evitar inyección SQL.
     */
    public List<Categoria> findByFiltro(String texto) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String patron = "%" + texto + "%";
            return em.createQuery(
                "SELECT c FROM Categoria c " +
                "WHERE c.nombre LIKE :patron OR c.descripcion LIKE :patron " +
                "ORDER BY c.nombre", Categoria.class
            ).setParameter("patron", patron).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFiltro categorias: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * @return la categoria, o null si no existe ese id.
     */
    public Categoria findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Categoria.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Duplicado de nombre, sin distinguir mayusculas.
     *
     * @param idExcluir id que NO cuenta como duplicado. Se pasa al EDITAR, para que la categoria no choque consigo misma; null al crear.
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre) AND c.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeNombre categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Indica si la categoría tiene al menos un producto (activo o no). */
    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    /** Indica si la categoría tiene al menos un producto activo. */
    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    /** Cuántos productos tiene cada categoría: {@code [activos, total]} por id. */
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // Una sola consulta agrupada para todas las categorías, en lugar de una consulta
            // por fila al llenar la tabla (evita el problema N+1).
            List<Object[]> filas = em.createQuery(
                "SELECT p.categoria.id, COUNT(p), SUM(CASE WHEN p.activo = true THEN 1 ELSE 0 END) " +
                "FROM Producto p WHERE p.categoria IS NOT NULL GROUP BY p.categoria.id",
                Object[].class).getResultList();

            java.util.Map<Integer, int[]> out = new java.util.HashMap<>();
            for (Object[] f : filas) {
                int total   = ((Number) f[1]).intValue();
                int activos = f[2] != null ? ((Number) f[2]).intValue() : 0;
                out.put((Integer) f[0], new int[]{activos, total});
            }
            return out;
        } catch (Exception e) {
            throw new SQLException("Error en contarProductosPorCategoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    private boolean contarProductos(Integer categoriaId, boolean soloActivos) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = "SELECT COUNT(p) FROM Producto p WHERE p.categoria.id = :catId"
                + (soloActivos ? " AND p.activo = true" : "");
            return em.createQuery(jpql, Long.class)
                     .setParameter("catId", categoriaId)
                     .getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error contando productos de categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Crea o actualiza la categoría; al crear, deja el id generado en el objeto recibido.
     * Corre en su propia transacción: si algo falla se deshace (rollback) y se lanza
     * {@code SQLException}.
     */
    public void save(Categoria c) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (c.getId() == null) {
                em.persist(c);
                em.flush();          // asigna el id generado al objeto recibido
            } else {
                // Solo los datos de la ficha, sobre la fila actual. No se usa em.merge(): copiaría
                // el objeto de la pantalla tal como estaba al abrirla.
                Categoria enBase = em.find(Categoria.class, c.getId());
                if (enBase == null) throw new IllegalArgumentException("La categoría ya no existe.");
                enBase.setNombre(c.getNombre());
                enBase.setDescripcion(c.getDescripcion());
                enBase.setCodigoRapido(c.getCodigoRapido());
                enBase.setActiva(c.isActiva());
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Elimina físicamente la categoría (borra la fila). Si todavía tiene productos asociados
     * la base puede rechazar el borrado; esa verificación previa ({@link #tieneProductos}) la
     * hace el service. Si el id no existe, no hace nada.
     */
    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Categoria c = em.find(Categoria.class, id);
            if (c != null) em.remove(c);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Activa o desactiva la categoría sin borrarla (baja lógica). Es la alternativa segura al
     * borrado cuando la categoría ya tiene productos. Si el id no existe, no hace nada.
     */
    public void cambiarEstado(Integer id, boolean activa) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Categoria c = em.find(Categoria.class, id);
            if (c != null) c.setActiva(activa);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en cambiarEstado categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
