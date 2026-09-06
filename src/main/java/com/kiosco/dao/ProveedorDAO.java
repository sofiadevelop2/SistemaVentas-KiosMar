package com.kiosco.dao;

import com.kiosco.model.Proveedor;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * ProveedorDAO — JPA puro.
 *
 * API pública idéntica a la versión JDBC original para no romper callers
 * (ProveedorService, CompraService.findById, etc.).
 */
public class ProveedorDAO {

    public List<Proveedor> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Proveedor p ORDER BY p.nombre", Proveedor.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll proveedores: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Búsqueda por nombre, CUIT, teléfono, email o dirección (LIKE). */
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String patron = "%" + filtro + "%";
            return em.createQuery(
                "SELECT p FROM Proveedor p WHERE " +
                "p.nombre LIKE :patron OR p.cuit LIKE :patron OR p.telefono LIKE :patron " +
                "OR p.email LIKE :patron OR p.direccion LIKE :patron " +
                "ORDER BY p.nombre", Proveedor.class
            ).setParameter("patron", patron).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFiltro proveedores: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * @return el proveedor, o null si no existe ese id.
     */
    public Proveedor findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Proveedor.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public void save(Proveedor p) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (p.getId() == null) {
                em.persist(p);
                em.flush();          // asigna el id generado sobre el objeto recibido
            } else {
                em.merge(p);
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = em.find(Proveedor.class, id);
            if (p != null) em.remove(p);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Alias histórico usado por el buscador del service. */
    public List<Proveedor> findByName(String nombre) throws SQLException {
        return findByFiltro(nombre);
    }

    // -----------------------------------------------------------------
    // MÉTODOS DE VALIDACIÓN Y VERIFICACIÓN
    // -----------------------------------------------------------------

    /**
     * Duplicado de nombre, sin distinguir mayusculas.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre) AND p.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeNombre proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Compara CUIT sin guiones. Query nativa para conservar el REPLACE del SQL original. */
    /**
     * Duplicado de CUIT.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeCUIT(String cuit, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String sql = "SELECT COUNT(*) FROM proveedores WHERE REPLACE(cuit, '-', '') = ?"
                + (idExcluir != null ? " AND id <> ?" : "");
            var q = em.createNativeQuery(sql).setParameter(1, cuit.replaceAll("[-]", ""));
            if (idExcluir != null) q.setParameter(2, idExcluir);
            return ((Number) q.getSingleResult()).longValue() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeCUIT proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Si el proveedor tiene alguna compra registrada. Se consulta antes de borrar.
     */
    /**
     * Si el proveedor tiene algo que impida borrarlo: compras registradas o
     * productos asignados.
     *
     * Son exactamente las dos tablas con FK hacia proveedores, ambas con
     * DELETE_RULE = NO ACTION. Antes solo miraba compras, así que un proveedor
     * con productos cargados y ninguna compra todavía -- una secuencia normal:
     * se da de alta el proveedor, se cargan sus productos, se le compra después --
     * pasaba el chequeo y el borrado moría con un error de clave foránea en la
     * cara del usuario.
     *
     * A diferencia de {@link ProductoDAO#delete}, acá no hay nada que limpiar
     * antes de borrar: un producto asignado no es un registro derivado del
     * proveedor, es otra entidad viva. Lo correcto es bloquear, no arrastrarla.
     */
    public boolean tieneHistorial(Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            long compras = em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult();
            if (compras > 0) return true;

            return em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneHistorial proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Si el proveedor tiene compras en estado PENDIENTE.
     */
    public boolean tieneComprasPendientes(Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id AND c.estadoCompra = 'PENDIENTE'", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneComprasPendientes proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public void cambiarEstado(Integer proveedorId, boolean activar) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Proveedor p = em.find(Proveedor.class, proveedorId);
            if (p != null) p.setActivo(activar);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en cambiarEstado proveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
