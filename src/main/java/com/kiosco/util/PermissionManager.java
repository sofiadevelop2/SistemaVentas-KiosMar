package com.kiosco.util;

import com.kiosco.model.Usuario;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestor centralizado de permisos del sistema.
 *
 * Schema real usado:
 *   - usuarios.rol_id  → FK a roles.id (un rol por usuario, no tabla intermedia)
 *   - roles_permisos   → qué permisos tiene cada rol
 *   - permisos         → catálogo de permisos
 *
 * Las tablas usuarios_roles y usuarios_permisos NO existen en este schema.
 * El PermissionManager original las referenciaba por error de diseño anticipatorio.
 *
 * Las lecturas usan SQL nativo (permisos/roles_permisos no son @Entity) corrido
 * por el EntityManager (HikariCP/Hibernate), no por DatabaseManager. La caché,
 * el TTL, la invalidación y la normalización a MAYÚSCULAS quedan intactas.
 */
public class PermissionManager {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(PermissionManager.class);

    private static PermissionManager instance;

    // Caché de permisos por usuario
    private final Map<Integer, Set<String>> userPermissionCache;

    // Caché de permisos por rol

    // TTL de caché: 5 minutos
    private static final long CACHE_TTL = 5 * 60 * 1000;

    // Tiempo de última actualización por userId (positivo) o roleId (negativo)
    private final Map<Integer, Long> cacheUpdateTime;

    private PermissionManager() {
        this.userPermissionCache  = new ConcurrentHashMap<>();
        this.cacheUpdateTime      = new ConcurrentHashMap<>();
    }

    public static synchronized PermissionManager getInstance() {
        if (instance == null) {
            instance = new PermissionManager();
        }
        return instance;
    }

    /**
     * Ejecuta una consulta nativa de una sola columna (nombre) por el EntityManager
     * y devuelve los valores normalizados a MAYÚSCULAS. Envuelve las excepciones
     * runtime de JPA como SQLException para conservar el contrato de los métodos.
     */
    private Set<String> queryNombresUpper(String sql, int param) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            @SuppressWarnings("unchecked")
            List<Object> filas = em.createNativeQuery(sql)
                .setParameter(1, param)
                .getResultList();
            Set<String> nombres = new HashSet<>();
            for (Object nombre : filas) {
                if (nombre != null) nombres.add(nombre.toString().toUpperCase());
            }
            return nombres;
        } catch (RuntimeException e) {
            throw new SQLException("Error consultando permisos/roles: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // ── API pública — sin cambios de firma ───────────────────────────────────

    public boolean hasPermission(Usuario usuario, String permission) {
        if (usuario == null || permission == null || permission.trim().isEmpty()) return false;
        try {
            return getUserPermissions(usuario.getId()).contains(permission.toUpperCase());
        } catch (Exception e) {
            // ERROR y no WARN: al fallar, el chequeo devuelve false, o sea DENIEGA el
            // acceso. Falla en la dirección segura, pero significa que un problema de
            // base se le presenta al usuario como "no tenés permiso" — sin este log no
            // había forma de distinguir un caso del otro.
            log.error("Fallo al verificar el permiso '{}'; se deniega por seguridad: {}",
                    permission, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Obtiene todos los permisos de un usuario.
     *
     * Schema real:
     *   usuarios.rol_id → roles_permisos.rol_id → permisos.nombre
     *
     * Un usuario tiene exactamente un rol. Los permisos son los del rol.
     */
    public Set<String> getUserPermissions(int userId) throws SQLException {
        if (isCacheValid(userId)) return userPermissionCache.get(userId);

        // Permisos del rol asignado al usuario (via usuarios.rol_id)
        String query =
            "SELECT DISTINCT p.nombre " +
            "FROM usuarios u " +
            "JOIN roles_permisos rp ON u.rol_id = rp.rol_id " +
            "JOIN permisos p ON rp.permiso_id = p.id " +
            "WHERE u.id = ?";

        Set<String> permissions = queryNombresUpper(query, userId);

        userPermissionCache.put(userId, permissions);
        cacheUpdateTime.put(userId, System.currentTimeMillis());
        return permissions;
    }
    /**
     * Obtiene el nombre del rol del usuario.
     *
     * Con el schema real (un rol por usuario via usuarios.rol_id)
     * devuelve un Set con un solo elemento para mantener compatibilidad
     * con el código existente que llama getUserRoles().
     */
    public Set<String> getUserRoles(int userId) throws SQLException {
        String query =
            "SELECT r.nombre " +
            "FROM usuarios u " +
            "JOIN roles r ON u.rol_id = r.id " +
            "WHERE u.id = ?";

        return queryNombresUpper(query, userId);
    }

    public boolean hasRole(Usuario usuario, String roleName) {
        if (usuario == null || roleName == null || roleName.trim().isEmpty()) return false;

        // Atajo directo: el rol ya está cargado en el objeto Usuario (EAGER fetch)
        if (usuario.getRol() != null && usuario.getRol().getNombre() != null) {
            return usuario.getRol().getNombre().equalsIgnoreCase(roleName);
        }

        // Fallback a BD si por alguna razón el rol no está en memoria
        try {
            return getUserRoles(usuario.getId()).contains(roleName.toUpperCase());
        } catch (SQLException e) {
            log.error("Fallo al verificar el rol '{}'; se deniega por seguridad: {}",
                    roleName, e.getMessage(), e);
            return false;
        }
    }

    // ── Gestión de caché ─────────────────────────────────────────────────────

    public void invalidateUserCache(int userId) {
        userPermissionCache.remove(userId);
        cacheUpdateTime.remove(userId);
    }

    private boolean isCacheValid(int userId) {
        Long last = cacheUpdateTime.get(userId);
        return last != null && (System.currentTimeMillis() - last) < CACHE_TTL;
    }

}
