package com.kiosco.infra;

import com.kiosco.model.Usuario;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gestor centralizado de permisos del sistema: responde si un usuario puede hacer algo
 * (por ejemplo vender o administrar usuarios) según su rol. Los services lo consultan
 * antes de ejecutar una operación protegida; la regla "quién puede qué" vive en la base
 * de datos y no en el código, así que se ajusta sin recompilar.
 * <p>
 * Modelo de datos:
 * <ul>
 *   <li>{@code usuarios.rol_id}: FK (clave foránea) a {@code roles.id}; un rol por
 *       usuario, sin tabla intermedia.</li>
 *   <li>{@code roles_permisos}: qué permisos tiene cada rol.</li>
 *   <li>{@code permisos}: catálogo de permisos.</li>
 * </ul>
 * Las lecturas usan SQL nativo (permisos y roles_permisos no son entidades JPA) ejecutado
 * por el EntityManager (objeto de JPA que abre una sesión de trabajo con la base; acá lo
 * provee Hibernate con el pool de conexiones HikariCP). Los nombres de permiso se
 * normalizan a MAYÚSCULAS para que la comparación no dependa de cómo estén escritos.
 * <p>
 * Para no consultar la base en cada clic, los permisos de cada usuario se guardan en una
 * caché con TTL (tiempo de vida) de 5 minutos, que se puede invalidar con
 * {@link #invalidateUserCache}. Es un singleton: hay una única instancia compartida por
 * toda la aplicación, obtenida con {@link #getInstance()}. Colabora con {@code Usuario}.
 */
public class PermissionManager {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(PermissionManager.class);

    // Única instancia compartida (patrón singleton).
    private static PermissionManager instance;

    // Caché de permisos por usuario: id de usuario -> permisos en MAYÚSCULAS.
    private final Map<Integer, Set<String>> userPermissionCache;

    // TTL de caché: 5 minutos. Es también el tiempo máximo que tarda en notarse un cambio de
    // permisos hecho en la base si nadie invalida la caché a mano.
    private static final long CACHE_TTL = 5 * 60 * 1000;

    // Momento (en milisegundos) en que se cargó la caché de cada usuario, por id de usuario.
    private final Map<Integer, Long> cacheUpdateTime;

    // Constructor privado: sólo getInstance() crea el objeto. Se usan mapas concurrentes
    // porque distintas pantallas pueden consultar permisos desde hilos distintos.
    private PermissionManager() {
        this.userPermissionCache  = new ConcurrentHashMap<>();
        this.cacheUpdateTime      = new ConcurrentHashMap<>();
    }

    /** Devuelve la instancia única, creándola la primera vez ({@code synchronized} evita que dos hilos creen dos). */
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
     * <p>
     * Abre un EntityManager por consulta y siempre lo cierra en el {@code finally}, para
     * devolver la conexión al pool aunque la consulta falle. Es una lectura: no abre
     * transacción ni modifica datos.
     *
     * @param sql   consulta con un único parámetro posicional {@code ?1} (el id de usuario)
     * @param param valor de ese parámetro
     * @throws SQLException si la consulta o la conexión fallan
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

    /**
     * Indica si el usuario tiene el permiso (sin distinguir mayúsculas); ante un error de lectura devuelve false (deniega).
     * <p>
     * Devuelve false también si el usuario o el nombre del permiso son null o vacíos.
     * Ante cualquier falla se deniega: es más seguro bloquear una acción legítima por un
     * error de base que dejar pasar una que no corresponde.
     *
     * @param usuario    quien intenta la acción
     * @param permission nombre del permiso (por ejemplo {@code USUARIOS_GESTION})
     */
    public boolean hasPermission(Usuario usuario, String permission) {
        if (usuario == null || permission == null || permission.trim().isEmpty()) return false;
        try {
            return getUserPermissions(usuario.getId()).contains(permission.toUpperCase());
        } catch (Exception e) {
            // Nivel ERROR y no WARN: al fallar se deniega el acceso (falla del lado seguro), pero
            // un problema de base le llega al usuario como "no tenés permiso"; este log permite
            // distinguir ambos casos.
            log.error("Fallo al verificar el permiso '{}'; se deniega por seguridad: {}",
                    permission, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Obtiene todos los permisos de un usuario, usando la caché si sigue vigente.
     * <p>
     * Recorrido en la base: {@code usuarios.rol_id → roles_permisos.rol_id → permisos.nombre}.
     * Un usuario dado de baja ({@code activo = false}) no tiene ningún permiso.
     * El {@code DISTINCT} evita repetidos. Un usuario tiene exactamente un rol, así que sus
     * permisos son los de ese rol. El resultado se guarda en la caché junto con la hora de
     * carga.
     *
     * @param userId id del usuario
     * @return conjunto de nombres de permiso en MAYÚSCULAS (vacío si no tiene ninguno)
     * @throws SQLException si falla la lectura en la base
     */
    public Set<String> getUserPermissions(int userId) throws SQLException {
        if (isCacheValid(userId)) return userPermissionCache.get(userId);

        // Permisos del rol asignado al usuario (vía usuarios.rol_id)
        String query =
            "SELECT DISTINCT p.nombre " +
            "FROM usuarios u " +
            "JOIN roles_permisos rp ON u.rol_id = rp.rol_id " +
            "JOIN permisos p ON rp.permiso_id = p.id " +
            // Un usuario dado de baja no tiene ningún permiso, aunque siga con la sesión abierta.
            "WHERE u.id = ? AND u.activo = TRUE";

        Set<String> permissions = queryNombresUpper(query, userId);

        userPermissionCache.put(userId, permissions);
        cacheUpdateTime.put(userId, System.currentTimeMillis());
        return permissions;
    }

    /**
     * Obtiene el nombre del rol del usuario.
     * <p>
     * Como hay un solo rol por usuario ({@code usuarios.rol_id}), devuelve un Set con un único
     * elemento. A diferencia de los permisos, este dato no pasa por la caché: se lee de la
     * base en cada llamada.
     *
     * @throws SQLException si falla la lectura en la base
     */
    public Set<String> getUserRoles(int userId) throws SQLException {
        String query =
            "SELECT r.nombre " +
            "FROM usuarios u " +
            "JOIN roles r ON u.rol_id = r.id " +
            "WHERE u.id = ?";

        return queryNombresUpper(query, userId);
    }

    /**
     * Borra lo guardado de un usuario para que sus permisos se vuelvan a leer de la base en
     * la próxima consulta. UsuarioService la llama al guardar, activar/desactivar o eliminar
     * un usuario, para que el cambio (por ejemplo de rol) rija de inmediato y no recién al
     * vencer el TTL.
     */
    public void invalidateUserCache(int userId) {
        userPermissionCache.remove(userId);
        cacheUpdateTime.remove(userId);
    }

    /** La caché de un usuario vale si existe y se cargó hace menos de {@link #CACHE_TTL}. */
    private boolean isCacheValid(int userId) {
        Long last = cacheUpdateTime.get(userId);
        return last != null && (System.currentTimeMillis() - last) < CACHE_TTL;
    }

}
