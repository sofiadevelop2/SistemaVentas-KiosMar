package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los usuarios del
 * sistema: las cuentas de acceso, cada una con su rol (que define los permisos), su
 * contraseña y su bloqueo por intentos fallidos de ingreso.
 *
 * <p>Lo usa {@code UsuarioService} (que aplica los permisos y las reglas de negocio) y
 * las utilidades de arranque {@code SetupAdminInicial} y {@code ResetPasswordEmergencia}.
 * Usa JPA/Hibernate con un EntityManager (la sesión de trabajo con la base): cada método
 * abre el suyo y lo cierra siempre en el {@code finally}. Los errores de JPA
 * ({@code PersistenceException}, que es una excepción no chequeada, o sea que el
 * compilador no obliga a atraparla) se envuelven en {@code SQLException} para que la
 * pantalla maneje un único tipo de error.</p>
 *
 * <p>La contraseña nunca se guarda en texto plano: este DAO recibe y guarda el hash
 * (resultado de BCrypt, un algoritmo que convierte la contraseña en un texto del que no
 * se puede recuperar el original). La comparación con lo que escribe el usuario la hace
 * el service.</p>
 *
 * Reglas:
 * <ul>
 *   <li>{@code save()} en modo UPDATE NO modifica 'password' ni 'debe_cambiar_password'
 *       (esos campos se cambian solo por {@code updatePassword()}).</li>
 *   <li>{@code findById}/{@code findByUsername} devuelven null si no hay resultado.</li>
 *   <li>{@code tieneHistorial()} consulta ventas/auditoria/caja_turnos (no mapeadas como
 *       entidades) mediante SQL nativo.</li>
 *   <li>Las escrituras van en su propia transacción: si falla algo se hace rollback (se
 *       deshace todo lo hecho hasta ese punto).</li>
 * </ul>
 */
public class UsuarioDAO {

    /**
     * Todos los usuarios (activos o no), ordenados por nombre. El rol se trae con
     * LEFT JOIN FETCH, en la misma consulta, para poder mostrarlo con el EntityManager ya
     * cerrado.
     *
     * @throws SQLException si falla la consulta
     */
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

    /**
     * Búsqueda flexible: devuelve los usuarios donde el filtro aparece en cualquier parte
     * del username, del nombre o del email ({@code LIKE %filtro%}), ordenados por nombre.
     * La collation (regla de comparación de textos de la columna) utf8mb4_spanish_ci ya
     * hace el LIKE sin distinguir mayúsculas.
     *
     * @param filtro texto a buscar; viaja como parámetro de la consulta, no pegado al SQL
     * @throws SQLException si falla la consulta
     */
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
     * Busca un usuario por id.
     *
     * @return el usuario, o null si no existe ese id.
     * @throws SQLException si falla la consulta
     */
    public Usuario findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // rol es EAGER (se carga junto con el usuario), así que queda disponible
            // aunque el EntityManager se cierre.
            return em.find(Usuario.class, id);
        } catch (RuntimeException e) {
            throw wrap("findById", e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si ya existe un usuario con ese nombre de usuario (username), sin distinguir
     * mayúsculas. El username es el que se escribe para ingresar, así que no puede
     * repetirse.
     *
     * @param username  nombre de usuario a verificar
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return {@code true} si hay al menos otro usuario con ese username
     * @throws SQLException si falla la consulta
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

    /**
     * Indica si ya existe un usuario con ese email, sin distinguir mayúsculas.
     *
     * @param email     email a verificar
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return {@code true} si hay al menos otro usuario con ese email
     * @throws SQLException si falla la consulta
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
     * En UPDATE NO se toca el password ni debe_cambiar_password
     * (esos se cambian con updatePassword()).
     *
     * <p>Se separa así a propósito: editar los datos de una persona (nombre, rol, etc.) no
     * debe poder pisar su contraseña por accidente con un valor viejo que traiga el objeto.
     * Los únicos campos que se actualizan son username, nombre, apellido, email, activo y
     * rol. Si el usuario no existe, el UPDATE no hace nada.</p>
     *
     * @param u usuario a guardar; en INSERT debe traer ya el hash de la contraseña
     * @throws SQLException si falla el guardado; antes se hace rollback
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
                // Se busca la fila existente (entidad "gestionada") y se le copian los
                // campos permitidos; al confirmar, JPA detecta el cambio y hace el UPDATE.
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

    /**
     * Cambia el hash de la contraseña y deja debe_cambiar_password en false (el usuario ya
     * eligió la suya). Atajo de {@link #updatePassword(Integer, String, boolean)}.
     *
     * @param id           id del usuario
     * @param passwordHash hash BCrypt de la nueva contraseña (nunca el texto plano)
     * @throws SQLException si falla el guardado
     */
    public void updatePassword(Integer id, String passwordHash) throws SQLException {
        updatePassword(id, passwordHash, false);
    }

    /**
     * Cambia el hash y fija debe_cambiar_password.
     *
     * Es la ÚNICA vía para escribir esos dos campos: save() en modo UPDATE los deja
     * intactos a propósito (ver arriba), así que setearlos sobre la entidad y llamar a
     * save() no tiene ningún efecto.
     *
     * @param id           id del usuario
     * @param passwordHash hash BCrypt de la nueva contraseña (nunca el texto plano)
     * @param debeCambiar true para un reseteo administrativo (obliga al usuario a
     *                    elegir una nueva en el próximo login), false cuando el propio
     *                    usuario ya eligió la suya.
     * @throws SQLException si no existe un usuario con ese id (se lanza internamente un
     *                      {@code IllegalArgumentException} que se envuelve) o si falla el
     *                      guardado; en ambos casos antes se hace rollback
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

    /**
     * Elimina físicamente al usuario (borrado real de la fila). Solo corresponde si no tiene
     * historial (ver {@link #tieneHistorial}): este método no lo verifica, y con historial
     * lo normal es dar de baja con {@link #toggleActivo}. Si no existe el id, no hace nada.
     *
     * @param id id del usuario
     * @throws SQLException si falla el borrado; antes se hace rollback
     */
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

    /**
     * Registra un intento de login fallido: suma 1 a intentos_fallidos y, si con
     * este intento se alcanza {@code maxIntentos}, fija bloqueado_hasta a
     * ahora + minutosBloqueo (y reinicia el contador a 0 para el próximo ciclo).
     * Devuelve el bloqueadoHasta resultante (null si todavía no se bloqueó).
     *
     * <p>Es una defensa contra adivinar contraseñas por prueba y error: tras varios
     * intentos fallidos seguidos la cuenta queda bloqueada un tiempo. Los límites (cuántos
     * intentos y cuántos minutos) los decide {@code UsuarioService} y llegan por parámetro;
     * este método solo aplica la cuenta y guarda el resultado en el usuario. Si no existe el
     * id, no hace nada y devuelve {@code null}.</p>
     *
     * @param usuarioId     id del usuario que falló
     * @param maxIntentos   cantidad de fallos que dispara el bloqueo
     * @param minutosBloqueo duración del bloqueo, en minutos desde ahora
     * @return fecha y hora hasta la que queda bloqueado, o {@code null} si todavía no llegó
     *         al máximo
     * @throws SQLException si falla el guardado; antes se hace rollback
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
            rollback(em);
            throw wrap("registrarIntentoFallido", e);
        } finally {
            em.close();
        }
    }

    /**
     * Se llama tras un login exitoso (o cuando venció el bloqueo): pone en cero el contador
     * de intentos fallidos y quita cualquier fecha de bloqueo, para que los fallos viejos no
     * se acumulen con los futuros. Si no existe el id, no hace nada.
     *
     * @param usuarioId id del usuario
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
    public void limpiarIntentosFallidos(Integer usuarioId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario managed = em.find(Usuario.class, usuarioId);
            if (managed != null) {
                managed.setIntentosFallidos(0);
                managed.setBloqueadoHasta(null);
            }
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            rollback(em);
            throw wrap("limpiarIntentosFallidos", e);
        } finally {
            em.close();
        }
    }

    /**
     * Activa o desactiva al usuario (baja lógica: no puede ingresar, pero se conserva su
     * historial de ventas y auditoría). Si no existe el id, no hace nada.
     *
     * @param id     id del usuario
     * @param activo {@code true} para habilitarlo, {@code false} para darlo de baja
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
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

    /**
     * Todos los roles (por ejemplo administrador o cajero); alimenta el combo de roles del
     * diálogo de usuarios. Sin orden explícito.
     *
     * @throws SQLException si falla la consulta
     */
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
     * Busca usuario por username (sin distinguir mayúsculas). Se usa para autenticar:
     * la verificación del hash BCrypt se hace en UsuarioService.
     *
     * <p>Trae el rol con LEFT JOIN FETCH porque el service lo necesita después para los
     * permisos. Se usa {@code getResultList().stream().findFirst()} en lugar de
     * {@code getSingleResult}, que lanzaría excepción cuando no hay coincidencia.</p>
     *
     * @param username nombre de usuario escrito en el login
     * @return el usuario (activo o no: ese chequeo es del service), o null si no existe
     * @throws SQLException si falla la consulta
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
     * Tablas y columnas que guardan quién hizo cada operación (todas tienen clave foránea a
     * {@code usuarios}). Si el usuario aparece en alguna, borrarlo rompería esa referencia.
     */
    private static final String[][] REFERENCIAS_A_USUARIO = {
        {"ventas", "usuario_id"},
        {"ventas", "usuario_anulacion_id"},
        {"venta_pagos", "usuario_id"},
        {"compras", "usuario_id"},
        {"compra_pagos", "usuario_id"},
        {"caja_turnos", "usuario_id"},
        {"caja_movimientos", "usuario_id"},
        {"cuentas_corrientes", "usuario_id"},
        {"cc_movimientos", "usuario_id"},
        {"movimientos_stock", "usuario_id"},
        {"auditoria", "usuario_id"},
    };

    /**
     * Verifica si el usuario tiene historial: si aparece en alguna de las tablas de
     * {@link #REFERENCIAS_A_USUARIO}.
     *
     * <p>Sirve para decidir entre borrar y dar de baja: un usuario con historial no se puede
     * borrar sin romper la referencia de esas filas (y perder quién hizo cada operación).
     * Se corta en cuanto encuentra una. Los nombres de tabla y columna son fijos (no vienen
     * del usuario); el id va como parámetro.</p>
     *
     * @param usuarioId id del usuario
     * @return {@code true} si aparece en alguna operación registrada
     * @throws SQLException si falla la consulta
     */
    public boolean tieneHistorial(Integer usuarioId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            for (String[] referencia : REFERENCIAS_A_USUARIO) {
                String tabla = referencia[0];
                String columna = referencia[1];
                Number cantidad = (Number) em.createNativeQuery(
                    "SELECT COUNT(*) FROM " + tabla + " WHERE " + columna + " = ?")
                    .setParameter(1, usuarioId)
                    .getSingleResult();
                if (cantidad != null && cantidad.longValue() > 0) return true;
            }
            return false;
        } catch (RuntimeException e) {
            throw wrap("tieneHistorial", e);
        } finally {
            em.close();
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Deshace la transacción si todavía está abierta (evita un error al hacer rollback dos veces). */
    private static void rollback(EntityManager em) {
        if (em.getTransaction().isActive()) em.getTransaction().rollback();
    }

    /**
     * Convierte una excepción de JPA en {@code SQLException}, con el nombre de la operación
     * en el mensaje y la causa original adjunta.
     */
    private static SQLException wrap(String op, RuntimeException e) {
        return new SQLException("Error en UsuarioDAO." + op + ": " + e.getMessage(), e);
    }
}
