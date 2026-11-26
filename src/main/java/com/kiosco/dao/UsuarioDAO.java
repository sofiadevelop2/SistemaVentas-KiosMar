package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de usuarios (lo que se ve en la pantalla Usuarios).
// Cada fila es alguien que entra al sistema: usuario, nombre, email, rol, si está activo,
// su contraseña y su bloqueo por contraseñas equivocadas.
// Ej: rocio · Rocío Díaz · VENDEDOR · Activo
// La contraseña NUNCA se guarda tal cual: se guarda su "huella" (BCrypt), que no se puede dar
// vuelta. Al entrar, se compara la huella de lo que escribió con la guardada.
//
// Quién lo usa: UsuarioService (y las herramientas de consola, como el reset de emergencia).
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - BaseDeDatos.enTransaccion(..., em -> { ... }): abre la conexión, hace lo de adentro y lo confirma; si algo falla, deshace todo.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.remove(x): borrar x de la base.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - COUNT(...): contar cuántos hay.
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - LOWER(...): pasar a minúsculas (para comparar sin importar mayúsculas).
// - List: una lista de cosas, en orden.
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class UsuarioDAO {

    // ─── Leer ───

    // Todos los usuarios (activos o no), por nombre, con su rol.
    public List<Usuario> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAll", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol ORDER BY u.nombre",  // todos, con su rol, por nombre
                Usuario.class
            ).getResultList());
    }

    // Busca usuarios mientras se escribe. Ej: "ro" → [rocio].
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByFiltro", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +  // traer usuarios con su rol...
                "WHERE u.username LIKE :p OR u.nombre LIKE :p OR u.email LIKE :p " +  // ...cuyo usuario, nombre o email contenga el texto
                "ORDER BY u.nombre",
                Usuario.class
            ).setParameter("p", "%" + filtro + "%").getResultList());
    }

    // El usuario con ese número (con su rol), o null si no existe.
    public Usuario findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findById", em -> {
            // El rol viene siempre junto con el usuario.
            return em.find(Usuario.class, id);
        });
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro con ese nombre de usuario? (sin importar mayúsculas) Ej: "Rocio" = "rocio".
    // idExcluir = el que se está editando (null si es nuevo).
    public boolean existeUsername(String username, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.existeUsername", em -> {
            String jpql = "SELECT COUNT(u) FROM Usuario u WHERE LOWER(u.username) = LOWER(:username)";
            if (idExcluir != null) jpql += " AND u.id <> :idExcluir";
            TypedQuery<Long> consulta = em.createQuery(jpql, Long.class).setParameter("username", username);
            if (idExcluir != null) consulta.setParameter("idExcluir", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Ya hay otro con ese email? (sin importar mayúsculas)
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

    // Guarda un usuario desde la pantalla.
    // 1) Nuevo (sin número): lo crea, con la huella de su contraseña.
    // 2) Ya existía: le cambia usuario, nombre, apellido, email, rol y activo. La contraseña NO
    //    (para eso está updatePassword): editar el nombre nunca le cambia la contraseña.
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

    // Guarda la contraseña que eligió la persona (ya no le pide cambiarla al entrar).
    public void updatePassword(Integer id, String passwordHash) throws SQLException {
        updatePassword(id, passwordHash, false);
    }

    // Cambia la contraseña. Es la ÚNICA forma de cambiarla.
    // debeCambiar = true si la resetea el administrador: al entrar, la persona tiene que elegir una nueva.
    // debeCambiar = false si la eligió la persona.
    public void updatePassword(Integer id, String passwordHash, boolean debeCambiar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.updatePassword", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed == null) {
                throw new IllegalArgumentException("Usuario no encontrado: " + id);
            }
            managed.setPasswordHash(passwordHash);  // la huella nueva
            managed.setDebeCambiarPassword(debeCambiar);  // ¿tiene que cambiarla al entrar?
        });
    }

    // ─── Borrar ───

    // Lo borra. (Que no tenga historia ya lo revisó UsuarioService; con historia, se da de baja.)
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.delete", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) em.remove(managed);
        });
    }

    // ─── Bloqueo por contraseñas equivocadas ───

    // Anota una contraseña equivocada. Al llegar al máximo, bloquea la cuenta un rato.
    // Ej: con máximo 5 y 15 minutos: al 5.º error, rocio queda bloqueada 15 minutos.
    // Devuelve hasta qué hora quedó bloqueada, o null si todavía no llegó al máximo.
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
                    resultado = java.time.LocalDateTime.now().plusMinutes(minutosBloqueo);  // bloqueada hasta: ahora + los minutos de bloqueo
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

    // Pone los errores en 0 y saca el bloqueo (al entrar bien, o cuando ya pasó el bloqueo).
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

    // Lo activa o lo da de baja, sin borrarlo. Dado de baja no puede entrar.
    public void cambiarEstado(Integer id, boolean activo) throws SQLException {
        BaseDeDatos.enTransaccion("Error en UsuarioDAO.cambiarEstado", em -> {
            Usuario managed = em.find(Usuario.class, id);
            if (managed != null) managed.setActivo(activo);
        });
    }

    // ─── Roles y login ───

    // Todos los roles, para elegir en la ficha. Ej: [ADMINISTRADOR, ENCARGADO, VENDEDOR].
    public List<Rol> findAllRoles() throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findAllRoles", em ->
            em.createQuery("SELECT r FROM Rol r", Rol.class).getResultList());  // todos los roles
    }

    // El usuario con ese nombre (sin importar mayúsculas), con su rol, o null. Lo usa la pantalla
    // de ingreso: después UsuarioService revisa si está activo y si la contraseña coincide.
    public Usuario findByUsername(String username) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.findByUsername", em ->
            em.createQuery(
                "SELECT u FROM Usuario u LEFT JOIN FETCH u.rol " +
                "WHERE LOWER(u.username) = LOWER(:username)",  // con ese nombre de usuario (LOWER = en minúsculas)
                Usuario.class
            ).setParameter("username", username)
             .getResultList().stream().findFirst().orElse(null));
    }

    // ─── ¿Se puede borrar? ───

    // Los lugares donde queda anotado quién hizo cada cosa: ventas, pagos, compras, caja,
    // fiado, stock y Logs. Ej: {"Venta", "usuario"} = el cajero de cada venta.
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
    // Si hizo algo, no se borra (se perdería quién hizo cada venta o movimiento): se da de baja.
    public boolean tieneHistorial(Integer usuarioId) throws SQLException {
        return BaseDeDatos.leer("Error en UsuarioDAO.tieneHistorial", em -> {
            for (String[] referencia : REFERENCIAS_A_USUARIO) {
                String entidad = referencia[0];
                String atributo = referencia[1];
                long cantidad = em.createQuery(
                    "SELECT COUNT(x) FROM " + entidad + " x WHERE x." + atributo + ".id = :id", Long.class)  // ¿cuántas veces aparece ahí?
                    .setParameter("id", usuarioId)
                    .getSingleResult();
                if (cantidad > 0) return true;
            }
            return false;
        });
    }
}
