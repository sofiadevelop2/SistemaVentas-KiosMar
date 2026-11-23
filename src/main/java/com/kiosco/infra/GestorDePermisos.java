package com.kiosco.infra;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Responde si un usuario puede hacer algo, según su rol.
 * Ejemplo: ¿Lucía (vendedora) puede anular una venta? → no, porque su rol no tiene VENTAS_ANULAR.
 *
 * Qué permisos tiene cada rol está en la base (tablas roles, permisos y roles_permisos), no en
 * el código. Cada usuario tiene un rol.
 *
 * Mapa del archivo:
 * - instancia(): el único gestor que hay en todo el programa.
 * - tienePermiso: responde sí o no.
 * - exigir: si no tiene el permiso, corta con un error y lo deja en Logs.
 * - permisosDe: los permisos de un usuario (con memoria de 5 minutos, ver abajo).
 * - olvidarPermisosDe: borra esa memoria cuando cambia el usuario.
 *
 * Para no preguntarle a la base en cada clic, los permisos de cada usuario se recuerdan
 * 5 minutos (esa memoria se llama caché).
 * Hay un solo gestor para todo el programa (patrón singleton): se pide con instancia().
 */
public class GestorDePermisos {
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(GestorDePermisos.class);

    /** El único gestor de todo el programa. Se crea la primera vez que alguien lo pide. */
    private static GestorDePermisos unica;

    /** La memoria (caché): para cada usuario (su id), sus permisos. Ejemplo: 3 → {VENTAS_NUEVA, ...}. */
    private final Map<Integer, Set<String>> permisosPorUsuario;

    /**
     * Cuánto dura la memoria: 5 minutos, en milisegundos. Si alguien cambia los permisos
     * directo en la base, el cambio se nota a más tardar en 5 minutos.
     */
    private static final long VIGENCIA_CACHE_MS = 5 * 60 * 1000;

    /** Cuándo se leyeron de la base los permisos de cada usuario, para saber si ya pasaron los 5 minutos. */
    private final Map<Integer, Long> horaDeCarga;

    /**
     * Privado: el gestor solo lo crea instancia(). Usa mapas "concurrentes" porque dos pantallas
     * pueden preguntar a la vez.
     */
    private GestorDePermisos() {
        this.permisosPorUsuario  = new ConcurrentHashMap<>();
        this.horaDeCarga      = new ConcurrentHashMap<>();
    }

    /**
     * Devuelve el único gestor; la primera vez lo crea.
     * synchronized = si dos partes del programa lo piden a la vez, igual se crea uno solo.
     */
    public static synchronized GestorDePermisos instancia() {
        if (unica == null) {
            unica = new GestorDePermisos();
        }
        return unica;
    }

    /**
     * ¿El usuario tiene este permiso? Responde true o false.
     * Ejemplo: tienePermiso(lucia, "VENTAS_ANULAR") → false.
     * 1) Sin usuario o sin permiso → false.
     * 2) Busca los permisos del usuario y se fija si está (sin importar mayúsculas).
     * Si falla la base → false. Es más seguro no dejar hacer algo por un error que dejar pasar
     * algo que no corresponde.
     */
    public boolean tienePermiso(Usuario usuario, String permiso) {
        // 1) Sin usuario o sin permiso.
        if (usuario == null || permiso == null || permiso.trim().isEmpty()) return false;
        try {
            // 2) ¿Está entre sus permisos?
            return permisosDe(usuario.getId()).contains(permiso.toUpperCase());
        } catch (Exception e) {
            // Si falla la base: se anota el error (para que el técnico sepa que no fue falta de
            // permiso, sino una falla) y se responde false.
            log.error("Fallo al verificar el permiso '{}'; se deniega por seguridad: {}",
                    permiso, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Si el usuario no tiene el permiso, corta todo con un error. Es la primera línea de cada
     * operación protegida de los services.
     * Ejemplo: exigir(lucia, "VENTAS_ANULAR", "No tiene permiso para anular ventas.") → error.
     * 1) Se fija si tiene el permiso.
     * 2) Si no lo tiene: deja el intento en Logs ("Intento sin permiso") y lanza el error con el
     *    mensaje para el usuario.
     */
    public void exigir(Usuario usuario, String permiso, String mensaje) {
        // 1) ¿Lo tiene?
        if (!tienePermiso(usuario, permiso)) {
            // 2) No: queda en Logs y se corta.
            registrarIntentoSinPermiso(usuario, permiso, mensaje);
            throw new SinPermisoException(permiso, mensaje);
        }
    }

    /**
     * Deja en Logs el intento sin permiso: quién, qué permiso le faltó y el mensaje.
     * Si no se puede guardar (falla la base), solo se anota en el registro del sistema; el
     * rechazo sigue igual.
     */
    private void registrarIntentoSinPermiso(Usuario usuario, String permiso, String mensaje) {
        if (usuario == null || usuario.getId() == null) return;
        try {
            new com.kiosco.dao.AuditoriaDAO().insert(usuario.getId(), "permisos", 0,
                com.kiosco.constants.AccionAuditoria.ACCESO_DENEGADO.name(), null,
                "Usuario: " + usuario.getUsername() + " | Permiso: " + permiso + " | " + mensaje, null);
        } catch (Exception e) {
            log.warn("No se pudo registrar en Logs el intento sin permiso de {}", usuario.getUsername(), e);
        }
    }

    /**
     * Todos los permisos de un usuario (los de su rol), en MAYÚSCULAS.
     * 1) Si los leyó hace menos de 5 minutos, devuelve los que recuerda.
     * 2) Si no, los lee de la base.
     * 3) Los recuerda, con la hora, para la próxima vez.
     */
    public Set<String> permisosDe(int usuarioId) throws SQLException {
        // 1) ¿Los recuerda todavía?
        if (cacheVigente(usuarioId)) return permisosPorUsuario.get(usuarioId);

        // 2) Leerlos de la base.
        Set<String> permisos = leerPermisosDelRol(usuarioId);

        // 3) Recordarlos con la hora.
        permisosPorUsuario.put(usuarioId, permisos);
        horaDeCarga.put(usuarioId, System.currentTimeMillis());
        return permisos;
    }

    /**
     * Lee de la base los permisos del rol del usuario.
     * 1) Consulta: usuario → su rol → los permisos de ese rol. Solo si el usuario está activo:
     *    uno dado de baja no tiene ningún permiso, aunque siga con la sesión abierta.
     * 2) Los pasa a MAYÚSCULAS, para comparar sin errores de escritura.
     */
    private Set<String> leerPermisosDelRol(int usuarioId) throws SQLException {
        return BaseDeDatos.leer("Error consultando permisos/roles", em -> {
            // 1) La consulta.
            List<String> nombres = em.createQuery(
                "SELECT DISTINCT p.nombre FROM Usuario u JOIN u.rol r JOIN r.permisos p " +
                "WHERE u.id = :id AND u.activo = true", String.class)
                .setParameter("id", usuarioId)
                .getResultList();
            // 2) En mayúsculas.
            Set<String> enMayusculas = new HashSet<>();
            for (String nombre : nombres) {
                if (nombre != null) enMayusculas.add(nombre.toUpperCase());
            }
            return enMayusculas;
        });
    }

    /**
     * Olvida los permisos que recordaba de un usuario, así la próxima vez se leen de la base.
     * Ejemplo: se le cambia el rol a Lucía → se llama a esto y el cambio rige enseguida, sin
     * esperar los 5 minutos. Lo usa UsuarioService al guardar, activar, desactivar o eliminar.
     */
    public void olvidarPermisosDe(int usuarioId) {
        permisosPorUsuario.remove(usuarioId);
        horaDeCarga.remove(usuarioId);
    }

    /** true si recuerda los permisos del usuario y los leyó hace menos de 5 minutos. */
    private boolean cacheVigente(int usuarioId) {
        Long last = horaDeCarga.get(usuarioId);
        return last != null && (System.currentTimeMillis() - last) < VIGENCIA_CACHE_MS;
    }

}
