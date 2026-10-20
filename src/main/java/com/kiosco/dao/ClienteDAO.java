package com.kiosco.dao;

import com.kiosco.model.Cliente;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO de los clientes (los que compran, incluidos los que tienen cuenta corriente o "fiado").
 * Usa JPA con un EntityManager (sesión con la base) por operación y declara {@code throws SQLException}.
 *
 * tieneDeudaActiva y tieneHistorial usan SQL nativo sobre cuentas_corrientes,
 * ventas y cc_movimientos (no están mapeadas como @Entity). Sirven para bloquear
 * la baja o eliminación de clientes con deuda o con historial.
 */
public class ClienteDAO {

    /** Todos los clientes (activos o no), ordenados por apellido y nombre. */
    public List<Cliente> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Cliente c ORDER BY c.apellido, c.nombre",
                Cliente.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll clientes: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * @return el cliente, o null si no existe ese id.
     */
    public Cliente findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Cliente.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById cliente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Clientes cuyo nombre, apellido o documento contiene el texto (activos o no). */
    public List<Cliente> findByNombre(String texto) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String patron = "%" + texto + "%";
            return em.createQuery(
                "SELECT c FROM Cliente c " +
                "WHERE c.nombre LIKE :p OR c.apellido LIKE :p OR c.documento LIKE :p " +
                "ORDER BY c.apellido",
                Cliente.class
            ).setParameter("p", patron).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByNombre cliente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Búsqueda del autocompletado del POS: clientes ACTIVOS por nombre, apellido,
     * nombre completo o documento, ordenados por apellido y acotados a {@code max}
     * filas por la base.
     *
     * Se diferencia de findByNombre en que filtra solo clientes activos y también
     * compara contra el nombre completo (buscar "juan perez" encuentra a Juan Pérez,
     * cosa que findByNombre no hace porque ni nombre ni apellido contienen esa cadena).
     *
     * El CONCAT arma "nombre apellido" para comparar contra el nombre completo. No usa
     * LOWER(): la collation utf8mb4_spanish_ci ya hace el LIKE sin distinguir mayúsculas.
     */
    public List<Cliente> buscarActivosParaPOS(String texto, int max) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Cliente c " +
                "WHERE c.activo = true AND (" +
                "     c.nombre LIKE :patron " +
                "  OR c.apellido LIKE :patron " +
                "  OR c.documento LIKE :patron " +
                "  OR CONCAT(c.nombre, ' ', COALESCE(c.apellido, '')) LIKE :patron) " +
                "ORDER BY c.apellido, c.nombre",
                Cliente.class
            )
            .setParameter("patron", "%" + texto.trim() + "%")
            .setMaxResults(max)
            .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en buscarActivosParaPOS clientes: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Crea (si no tiene id) o actualiza el cliente. Corre en su propia transacción; si falla
     * se deshace (rollback) y se lanza {@code SQLException}. Al crear, deja el id generado en
     * el objeto recibido.
     */
    public void save(Cliente cliente) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (cliente.getId() == null) {
                em.persist(cliente);
                em.flush(); // fuerza el INSERT para obtener el id generado
            } else {
                // Solo los datos de la ficha. No se usa em.merge(): copiaría también la deuda y
                // la fecha de última compra tal como estaban al abrir la pantalla, y pisaría un
                // fiado o un cobro registrado mientras tanto.
                Cliente enBase = em.find(Cliente.class, cliente.getId());
                if (enBase == null) throw new IllegalArgumentException("El cliente ya no existe.");
                enBase.setNombre(cliente.getNombre());
                enBase.setApellido(cliente.getApellido());
                enBase.setDocumento(cliente.getDocumento());
                enBase.setTelefono(cliente.getTelefono());
                enBase.setEmail(cliente.getEmail());
                enBase.setDireccion(cliente.getDireccion());
                enBase.setActivo(cliente.isActivo());
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar cliente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Elimina físicamente al cliente. Devuelve false si no existía.
     * {@code ClienteService.deleteFisico} lo llama solo si el cliente no tiene historial de
     * ventas ni de cuenta corriente ({@link #tieneHistorial}); la baja habitual es desactivarlo,
     * que se bloquea si tiene deuda ({@link #tieneDeudaActiva}).
     */
    public boolean delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Cliente c = em.find(Cliente.class, id);
            if (c != null) {
                em.remove(c);
                em.getTransaction().commit();
                return true;
            }
            em.getTransaction().rollback();
            return false;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar cliente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Duplicado de documento.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeDocumento(String documento, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Cliente c WHERE c.documento = :doc"
                : "SELECT COUNT(c) FROM Cliente c WHERE c.documento = :doc AND c.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("doc", documento);
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeDocumento: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si ya hay otro cliente con el mismo nombre y apellido (sin distinguir mayúsculas).
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeNombreCompleto(String nombre, String apellido, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Cliente c " +
                  "WHERE LOWER(c.nombre) = LOWER(:nom) AND LOWER(c.apellido) = LOWER(:ape)"
                : "SELECT COUNT(c) FROM Cliente c " +
                  "WHERE LOWER(c.nombre) = LOWER(:nom) AND LOWER(c.apellido) = LOWER(:ape) " +
                  "AND c.id <> :id";
            var q = em.createQuery(jpql, Long.class)
                      .setParameter("nom", nombre)
                      .setParameter("ape", apellido);
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeNombreCompleto: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Verifica si el cliente tiene deuda activa en cuenta corriente (saldo > 0).
     * SQL nativo, porque cuentas_corrientes no es @Entity.
     */
    public boolean tieneDeudaActiva(Integer clienteId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Number count = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM cuentas_corrientes WHERE cliente_id = ? AND saldo_deuda > 0")
                .setParameter(1, clienteId).getSingleResult();
            return count != null && count.longValue() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneDeudaActiva: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Verifica si el cliente tiene historial de ventas o movimientos de CC.
     * SQL nativo, porque ventas / cc_movimientos no son @Entity.
     */
    public boolean tieneHistorial(Integer clienteId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Number ventas = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM ventas WHERE cliente_id = ?")
                .setParameter(1, clienteId).getSingleResult();
            if (ventas != null && ventas.longValue() > 0) return true;

            Number ccMovs = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM cc_movimientos cc " +
                "JOIN cuentas_corrientes c ON cc.cc_id = c.id " +
                "WHERE c.cliente_id = ?")
                .setParameter(1, clienteId).getSingleResult();
            return ccMovs != null && ccMovs.longValue() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneHistorial: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
