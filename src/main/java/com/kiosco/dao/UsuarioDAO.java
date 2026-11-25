package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

// Lee y guarda los usuarios: cada uno con su rol, su contraseña (guardada como huella BCrypt,
// nunca el texto) y su bloqueo por intentos fallidos.
// Ej: findByUsername("rocio") → rocio, rol VENDEDOR.
// Ojo: editar (save) NUNCA cambia la contraseña; eso solo lo hace updatePassword.
// Las reglas y los permisos están en UsuarioService.
// Camino: UsuarioService (y las herramientas de consola) → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class UsuarioDAO {

    // ─── Leer ───

    // Todos los usuarios (activos o no), por nombre, con su rol.
    public List<Usuario> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAll", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol ORDER BY u.nombre",
                Usuario.class
            ).getResultList());
    }

    // Los que tienen el texto en el usuario, el nombre o el email. Ej: "ro" → [rocio].
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByFiltro", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE u.username LIKE :p OR u.nombre LIKE :p OR u.email LIKE :p " +
                "ORDER BY u.nombre",
                Usuario.class
            ).setParameter("p", "%" + filtro + "%").getResultList());
    }

    // El usuario con ese id (con su rol), o null.
    public Usuario findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findById", em -> {
            // El rol viene siempre junto con el usuario.
            return em.find(Usuario.class, id);
        });
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro con ese nombre de usuario (sin importar mayúsculas)? idExcluir = el que se edita.
    public boolean existeUsername(String username, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.existeUsername", em -> {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.username) = LOWER(:username)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> consulta = em.createQuery(jpql, Long.class).setParameter("username", username);
            if (idExcluir != null) consulta.setParameter("idExcluir", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Ya hay otro con ese email (sin importar mayúsculas)? idExcluir = el que se edita.
    public boolean existeEmail(String email, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.existeEmail", em -> {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.email) = LOWER(:email)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> consulta = em.createQuery(jpql, Long.class).setParameter("email", email);
            if (idExcluir != null) consulta.setParameter("idExcluir", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ─── Guardar ───

    // Guarda el usuario.
    // 1) Nuevo (sin id): lo crea, con la huella de su contraseña.
    // 2) Existente: cambia solo usuario, nombre, apellido, email, rol y activo. La contraseña no.
    public void save(Usuario usuario) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.save", em -> {
            if (usuario.getId() == null) {
                // 1) Nuevo.
                em.persist(usuario);
                em.flush(); // así ya tiene su id
            } else {
                // 2) Existente: solo esos datos.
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
                    // La contraseña no se toca.
                }
            }
        });
    }

    // ─── Contraseña ───

    // Cambia la contraseña que eligió la persona (ya no tiene que cambiarla al entrar).
    public void updatePassword(Integer id, String passwordHash) throws SQLException {
        updatePassword(id, passwordHash, false);
    }

    // Cambia la contraseña. Es la ÚNICA forma de cambiarla.
    // debeCambiar = true si la resetea el administrador (al entrar tiene que elegir una nueva);
    // false si la eligió la persona. Si el usuario no existe, error.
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

    // ─── Borrar ───

    // Lo borra. Que no tenga historia ya lo revisó el service (con historia, se da de baja).
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.delete", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) em.remove(managed);
        });
    }

    // ─── Bloqueo por contraseñas equivocadas ───

    // Suma un intento de contraseña equivocada. Al llegar al máximo, bloquea la cuenta un rato.
    // Ej: registrarIntentoFallido(3, 5, 15) en el 5.º intento → bloqueada 15 minutos.
    // Devuelve hasta cuándo quedó bloqueada, o null si todavía no llegó al máximo.
    public java.time.LocalDateTime registrarIntentoFallido(Integer usuarioId, int maxIntentos, int minutosBloqueo) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // 1) Leer al usuario.
            Usuario managed = em.find(Usuario.class, usuarioId);
            java.time.LocalDateTime resultado = null;
            if (managed != null) {
                // 2) Sumar el intento; si llegó al máximo, bloquear y volver a 0.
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

    // Pone los intentos en 0 y saca el bloqueo (al entrar bien, o cuando venció el bloqueo).
    public void limpiarIntentosFallidos(Integer usuarioId) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.limpiarIntentosFallidos", em -> {
            Usuario managed = em.find(Usuario.class, usuarioId);
            if (managed != null) {
                managed.setIntentosFallidos(0);
                managed.setBloqueadoHasta(null);
            }
        });
    }

    // ─── Activar / dar de baja ───

    // Lo activa o lo da de baja, sin borrarlo. Si no existe, nada.
    public void cambiarEstado(Integer id, boolean activo) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.cambiarEstado", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) managed.setActivo(activo);
        });
    }

    // ─── Roles y login ───

    // Todos los roles. Ej: [ADMINISTRADOR, ENCARGADO, VENDEDOR].
    public List<Rol> findAllRoles() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAllRoles", em ->
            em.createQuery("SELECT r FROM Rol r", Rol.class).getResultList());
    }

    // El usuario con ese nombre (sin importar mayúsculas), con su rol, o null. Lo usa el login.
    public Usuario findByUsername(String username) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByUsername", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE LOWER(u.username) = LOWER(:username)",
                Usuario.class
            ).setParameter("username", username)
             .getResultList().stream().findFirst().orElse(null));
    }

    // ─── ¿Se puede borrar? ───

    // Dónde queda anotado quién hizo cada cosa: ventas, compras, caja, stock, fiado y Logs.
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

    // ¿El usuario hizo algo? Busca en cada lugar de la lista y corta en cuanto encuentra uno.
    // Si hizo algo no se borra (se perdería quién hizo cada cosa): se da de baja.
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
