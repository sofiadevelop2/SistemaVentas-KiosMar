package com.kiosco.dao;

import com.kiosco.model.Categoria;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * CategoriaDAO — JPA puro.
 *
 * API pública idéntica a la versión JDBC original para no romper callers
 * (CategoriaService, ProductoService.findAllCategorias, etc.).
 */
public class CategoriaDAO {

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

    /** Busca por nombre o descripción (LIKE, case-insensitive del lado SQL). */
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

    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    /** Alias histórico de tieneProductos (se conserva la firma pública). */
    /**
     * Si algun producto usa esta categoria. Bloquea el borrado.
     */
    public boolean tieneProductosAsociados(Integer id) throws SQLException {
        return contarProductos(id, false);
    }

    /** Cuántos productos tiene cada categoría: {@code [activos, total]} por id. */
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // UNA consulta para toda la tabla, no una por fila. La pantalla de
            // Categorías es corta hoy, pero el patrón de consultar dentro del bucle
            // que llena la tabla es el que ya hizo falta desarmar en el Historial
            // de Caja.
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

    public void save(Categoria c) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (c.getId() == null) {
                em.persist(c);
                em.flush();          // asigna el id generado sobre el objeto recibido
            } else {
                em.merge(c);
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar categoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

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
