package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

/**
 * DAO de Usuario migrado a JPA/Hibernate.
 *
 * La API publica (nombres, firmas y "throws SQLException") es identica a la
 * version JDBC anterior, para no romper a UsuarioService ni CajaTurnoDAO. Los
 * errores de JPA (PersistenceException, no chequeada) se envuelven en
 * SQLException para preservar el manejo de errores existente.
 *
 * Comportamiento preservado del JDBC original:
 *   - save() en modo UPDATE NO modifica 'password' ni 'debe_cambiar_password'
 *     (esos campos se cambian solo por updatePassword()).
 *   - findById/findByUsername devuelven null si no hay resultado.
 *   - tieneHistorial() consulta ventas/auditoria/caja_turnos (tablas todavia
 *     no mapeadas como entidades) mediante SQL nativo.
 */
public class UsuarioDAO {

    public List<Usuario> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol ORDER BY u.nombre",
                Usuario.class
            ).getResultList();
        } catch (RuntimeException e) {
            throw wrap("findAll", e);
        } finally {
            em.close();
        }
    }

    // Busqueda flexible (Username, Nombre o Email). El collation utf8mb4_spanish_ci
    // ya hace el LIKE case-insensitive, igual que en la version JDBC.
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE u.username LIKE :p OR u.nombre LIKE :p OR u.email LIKE :p " +
                "ORDER BY u.nombre",
                Usuario.class
            ).setParameter("p", "%" + filtro + "%").getResultList();
        } catch (RuntimeException e) {
            throw wrap("findByFiltro", e);
        } finally {
            em.close();
        }
    }

    /**
     * @return el usuario, o null si no existe ese id.
     */
    public Usuario findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // rol es EAGER, asi que se carga junto con el usuario.
            return em.find(Usuario.class, id);
        } catch (RuntimeException e) {
            throw wrap("findById", e);
        } finally {
            em.close();
        }
    }

    // Validar duplicados - username (case-insensitive), excluyendo opcionalmente un id.
    /**
     * Duplicado de username.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeUsername(String username, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.username) = LOWER(:username)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> q = em.createQuery(jpql, Long.class).setParameter("username", username);
            if (idExcluir != null) q.setParameter("idExcluir", idExcluir);
            return q.getSingleResult() > 0;
        } catch (RuntimeException e) {
            throw wrap("existeUsername", e);
        } finally {
            em.close();
        }
    }

    // Validar duplicados - email (case-insensitive), excluyendo opcionalmente un id.
    /**
     * Duplicado de email.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     */
    public boolean existeEmail(String email, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.email) = LOWER(:email)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> q = em.createQuery(jpql, Long.class).setParameter("email", email);
            if (idExcluir != null) q.setParameter("idExcluir", idExcluir);
            return q.getSingleResult() > 0;
        } catch (RuntimeException e) {
            throw wrap("existeEmail", e);
        } finally {
            em.close();
        }
    }

    /**
     * Inserta (id == null) o actualiza (id != null) un usuario.
     * En UPDATE NO se toca el password ni debe_cambiar_password, igual que el
     * JDBC original (esos se cambian con updatePassword()).
     */
    public void save(Usuario u) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (u.getId() == null) {
                // INSERT: persiste todos los campos (incluido password y
                // debe_cambiar_password) y obtiene el id generado.
                em.persist(u);
                em.flush(); // fuerza el INSERT para poblar el id auto-generado
            } else {
                // UPDATE: solo username, nombre, apellido, email, rol y activo.
                Usuario managed = em.find(Usuario.class, u.getId());
                if (managed != null) {
                    managed.setUsername(u.getUsername());
                    managed.setNombre(u.getNombre());
                    managed.setApellido(u.getApellido());
                    managed.setEmail(u.getEmail());
                    managed.setActivo(u.isActivo());
                    if (u.getRol() != null && u.getRol().getId() != null) {
                        managed.setRol(em.find(Rol.class, u.getRol().getId()));
                    }
                    // password y debe_cambiar_password se dejan intactos.
                }
            }
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            rollback(em);
            throw wrap("save", e);
        } finally {
            em.close();
        }
    }

    /** Cambia el hash y deja debe_cambiar_password en false (el usuario ya eligió). */
    public void updatePassword(Integer id, String passwordHash) throws SQLException {
        updatePassword(id, passwordHash, false);
    }

    /**
     * Cambia el hash y fija debe_cambiar_password.
     *
     * Es la ÚNICA vía para escribir esos dos campos: save() en modo UPDATE los deja
     * intactos a propósito (comportamiento heredado del DAO JDBC y documentado arriba),
     * así que setearlos sobre la entidad y llamar a save() no hace absolutamente nada.
     * resetearPassword hacía exactamente eso y por eso no reseteaba: la contraseña
     * vieja seguía funcionando. Estuvo así todo el tiempo que el método estuvo muerto.
     *
     * @param debeCambiar true para un reseteo administrativo (obliga al usuario a
     *                    elegir una nueva en el próximo login), false cuando el propio
     *                    usuario ya eligió la suya.
     */
    public void updatePassword(Integer id, String passwordHash, boolean debeCambiar) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario managed = em.find(Usuario.class, id);
            if (managed == null) {
                throw new IllegalArgumentException("Usuario no encontrado: " + id);
            }
            managed.setPasswordHash(passwordHash);
            managed.setDebeCambiarPassword(debeCambiar);
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            rollback(em);
            throw wrap("updatePassword", e);
        } finally {
            em.close();
        }
    }

    public void actualizarPassword(Integer userId, String hash) throws SQLException {
        updatePassword(userId, hash);
    }

    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) em.remove(managed);
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            rollback(em);
            throw wrap("delete", e);
        } finally {
            em.close();
        }
    }

    public void toggleActivo(Integer id, boolean activo) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) managed.setActivo(activo);
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            rollback(em);
            throw wrap("toggleActivo", e);
        } finally {
            em.close();
        }
    }

    // Necesario para el combo de roles en el Dialog.
    public List<Rol> findAllRoles() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery("SELECT r FROM Rol r", Rol.class).getResultList();
        } catch (RuntimeException e) {
            throw wrap("findAllRoles", e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca usuario por username (case-insensitive). Usado para autenticacion
     * con hash. La verificacion BCrypt se hace en UsuarioService.
     */
    public Usuario findByUsername(String username) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE LOWER(u.username) = LOWER(:username)",
                Usuario.class
            ).setParameter("username", username)
             .getResultList().stream().findFirst().orElse(null);
        } catch (RuntimeException e) {
            throw wrap("findByUsername", e);
        } finally {
            em.close();
        }
    }

    /**
     * Verifica si el usuario tiene historial de operaciones (ventas, auditoria
     * o turnos de caja). Esas tablas aun no son entidades JPA, asi que se
     * consultan con SQL nativo.
     */
    public boolean tieneHistorial(Integer usuarioId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String[] tablas = { "ventas", "auditoria", "caja_turnos" };
            for (String tabla : tablas) {
                Number count = (Number) em.createNativeQuery(
                    "SELECT COUNT(*) FROM " + tabla + " WHERE usuario_id = ?")
                    .setParameter(1, usuarioId)
                    .getSingleResult();
                if (count != null && count.longValue() > 0) return true;
            }
            return false;
        } catch (RuntimeException e) {
            throw wrap("tieneHistorial", e);
        } finally {
            em.close();
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static void rollback(EntityManager em) {
        if (em.getTransaction().isActive()) em.getTransaction().rollback();
    }

    private static SQLException wrap(String op, RuntimeException e) {
        return new SQLException("Error en UsuarioDAO." + op + ": " + e.getMessage(), e);
    }
}
