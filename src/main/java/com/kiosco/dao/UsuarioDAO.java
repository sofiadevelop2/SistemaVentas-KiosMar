package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

/**
 * Lee y escribe la tabla usuarios: cada cuenta con su rol, su contraseña (la huella BCrypt,
 * nunca el texto) y su bloqueo por intentos fallidos.
 * Ejemplo: findByUsername("rocio") → rocio con su rol VENDEDOR.
 * Las reglas y los permisos están en UsuarioService.
 *
 * Cosas a saber:
 * - save() al editar NO cambia la contraseña ni la marca "debe cambiarla": eso solo lo hace
 *   updatePassword(). Así editar el nombre o el rol nunca pisa la contraseña.
 * - findById y findByUsername devuelven null si no hay.
 * - tieneHistorial() mira en las tablas donde quedó guardado quién hizo cada cosa.
 */
public class UsuarioDAO {

    /** Todos los usuarios (activos o no), por nombre, con su rol (en la misma consulta). */
    public List<Usuario> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAll", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol ORDER BY u.nombre",
                Usuario.class
            ).getResultList());
    }

    /**
     * Los que tienen el texto en el usuario, el nombre o el email, por nombre. Ejemplo: "ro" → [rocio].
     * La base ya compara sin importar mayúsculas.
     */
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByFiltro", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE u.username LIKE :p OR u.nombre LIKE :p OR u.email LIKE :p " +
                "ORDER BY u.nombre",
                Usuario.class
            ).setParameter("p", "%" + filtro + "%").getResultList());
    }

    /** El usuario con ese id (con su rol), o null si no existe. */
    public Usuario findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findById", em -> {
            // El rol viene junto con el usuario (EAGER), así sirve después de cerrar la conexión.
            return em.find(Usuario.class, id);
        });
    }

    /**
     * ¿Ya hay otro con ese nombre de usuario (sin importar mayúsculas)? idExcluir = el que se edita.
     */
    public boolean existeUsername(String username, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.existeUsername", em -> {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.username) = LOWER(:username)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> consulta = em.createQuery(jpql, Long.class).setParameter("username", username);
            if (idExcluir != null) consulta.setParameter("idExcluir", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    /** ¿Ya hay otro con ese email (sin importar mayúsculas)? idExcluir = el que se edita. */
    public boolean existeEmail(String email, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.existeEmail", em -> {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.email) = LOWER(:email)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> consulta = em.createQuery(jpql, Long.class).setParameter("email", email);
            if (idExcluir != null) consulta.setParameter("idExcluir", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    /**
     * Crea (sin id) o actualiza (con id) un usuario.
     * 1) Nuevo: guarda todo, con la huella de la contraseña.
     * 2) Existente: cambia solo usuario, nombre, apellido, email, rol y activo. La contraseña y la
     *    marca "debe cambiarla" no se tocan (para eso está updatePassword).
     */
    public void save(Usuario usuario) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.save", em -> {
            if (usuario.getId() == null) {
                // 1) Nuevo: todo.
                em.persist(usuario);
                em.flush(); // fuerza el INSERT para poblar el id auto-generado
            } else {
                // 2) Existente: solo esos campos, sobre la fila de la base (JPA la guarda sola al confirmar).
                Usuario managed = em.find(Usuario.class, usuario.getId());
                if (managed != null) {
                    managed.setUsername(usuario.getUsername());
                    managed.setNombre(usuario.getNombre());
                    managed.setApellido(usuario.getApellido());
                    managed.setEmail(usuario.getEmail());
                    managed.setActivo(usuario.isActivo());
                    if (usuario.getRol() != null && usuario.getRol().getId() != null) {
                        managed.setRol(em.find(Rol.class, usuario.getRol().getId()));
                    }
                    // password y debe_cambiar_password se dejan intactos.
                }
            }
        });
    }

    /**
     * Cambia la huella de la contraseña y saca la marca "debe cambiarla" (la persona ya eligió la suya).
     */
    public void updatePassword(Integer id, String passwordHash) throws SQLException {
        updatePassword(id, passwordHash, false);
    }

    /**
     * Cambia la huella de la contraseña y pone la marca "debe cambiarla".
     * debeCambiar = true cuando el administrador la resetea (la persona elige una nueva al entrar);
     * false cuando la persona eligió la suya.
     * Es la ÚNICA forma de cambiar esos dos campos (save no los toca).
     * Si el usuario no existe, error.
     */
    public void updatePassword(Integer id, String passwordHash, boolean debeCambiar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.updatePassword", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed == null) {
                throw new IllegalArgumentException("Usuario no encontrado: " + id);
            }
            managed.setPasswordHash(passwordHash);
            managed.setDebeCambiarPassword(debeCambiar);
        });
    }

    /**
     * Borra al usuario. Que no tenga historia lo revisa el service (con historia, se da de baja).
     * Si no existe, no hace nada.
     */
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.delete", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) em.remove(managed);
        });
    }

    /**
     * Suma un intento fallido de contraseña. Si llegó al máximo, bloquea la cuenta hasta
     * "ahora + minutosBloqueo" y vuelve el contador a 0.
     * Ejemplo: registrarIntentoFallido(3, 5, 15) en el 5.º intento → bloqueada hasta las 18:45.
     * Devuelve hasta cuándo quedó bloqueada, o null si todavía no llegó al máximo.
     * Los números (5 intentos, 15 minutos) los decide UsuarioService.
     */
    public java.time.LocalDateTime registrarIntentoFallido(Integer usuarioId, int maxIntentos, int minutosBloqueo) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario managed = em.find(Usuario.class, usuarioId);
            java.time.LocalDateTime resultado = null;
            if (managed != null) {
                int intentos = managed.getIntentosFallidos() + 1;
                if (intentos >= maxIntentos) {
                    resultado = java.time.LocalDateTime.now().plusMinutes(minutosBloqueo);
                    managed.setBloqueadoHasta(resultado);
                    managed.setIntentosFallidos(0);
                } else {
                    managed.setIntentosFallidos(intentos);
                }
            }
            em.getTransaction().commit();
            return resultado;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en UsuarioDAO.registrarIntentoFallido: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Pone los intentos en 0 y saca el bloqueo (después de entrar bien, o cuando venció el bloqueo).
     * Así los errores viejos no se suman a los nuevos.
     */
    public void limpiarIntentosFallidos(Integer usuarioId) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.limpiarIntentosFallidos", em -> {
            Usuario managed = em.find(Usuario.class, usuarioId);
            if (managed != null) {
                managed.setIntentosFallidos(0);
                managed.setBloqueadoHasta(null);
            }
        });
    }

    /** Activa o da de baja al usuario, sin borrarlo. Si no existe, no hace nada. */
    public void cambiarEstado(Integer id, boolean activo) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.cambiarEstado", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) managed.setActivo(activo);
        });
    }

    /**
     * Todos los roles (para la lista de la pantalla de usuarios). Ejemplo: [ADMINISTRADOR, VENDEDOR].
     */
    public List<Rol> findAllRoles() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAllRoles", em ->
            em.createQuery("SELECT r FROM Rol r", Rol.class).getResultList());
    }

    /**
     * El usuario con ese nombre (sin importar mayúsculas), con su rol, o null si no existe.
     * Lo usa el login; si está activo y la contraseña lo revisa UsuarioService.
     */
    public Usuario findByUsername(String username) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByUsername", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE LOWER(u.username) = LOWER(:username)",
                Usuario.class
            ).setParameter("username", username)
             .getResultList().stream().findFirst().orElse(null));
    }

    /**
     * Dónde queda guardado quién hizo cada cosa (ventas, compras, caja, stock, fiado, Logs).
     * Si el usuario aparece en alguna, no se puede borrar.
     */
    private static final String[][] REFERENCIAS_A_USUARIO = {
        {"Venta", "usuario"},
        {"Venta", "usuarioAnulacion"},
        {"VentaPago", "usuario"},
        {"Compra", "usuario"},
        {"CompraPago", "usuario"},
        {"CajaTurno", "usuario"},
        {"CajaMovimiento", "usuario"},
        {"CuentaCorriente", "usuario"},
        {"CcMovimiento", "usuario"},
        {"MovimientoStock", "usuario"},
        {"Auditoria", "usuario"},
    };

    /**
     * ¿El usuario hizo algo? Mira en cada lugar de REFERENCIAS_A_USUARIO y corta en cuanto encuentra uno.
     * Si hizo algo no se borra (se perdería quién hizo cada operación): se da de baja.
     */
    public boolean tieneHistorial(Integer usuarioId) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.tieneHistorial", em -> {
            for (String[] referencia : REFERENCIAS_A_USUARIO) {
                String entidad = referencia[0];
                String atributo = referencia[1];
                long cantidad = em.createQuery(
                    "SELECT COUNT(x) FROM " + entidad + " x WHERE x." + atributo + ".id = :id", Long.class)
                    .setParameter("id", usuarioId)
                    .getSingleResult();
                if (cantidad > 0) return true;
            }
            return false;
        });
    }
}
