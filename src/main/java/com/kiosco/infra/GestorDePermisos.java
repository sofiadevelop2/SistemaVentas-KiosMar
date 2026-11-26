package com.kiosco.infra;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El que responde "¿este usuario puede hacer esto?", según su rol.
// Ej: ¿Lucía (vendedora) puede anular una venta? → NO: su rol no tiene el permiso VENTAS_ANULAR.
//
// Cómo funciona:
// - Cada usuario tiene un ROL (Administrador, Encargado o Vendedor).
// - Cada rol tiene una lista de PERMISOS. Esa lista está en la base (tablas roles, permisos y
//   roles_permisos), no escrita en el código.
// - Para no preguntarle a la base en cada clic, los permisos de cada usuario se recuerdan
//   5 minutos (esa "memoria" se llama CACHÉ).
//
// Quién lo usa: los services, antes de cada operación (a través de UsuarioService).
//
// PALABRAS QUE VAS A VER ACÁ
// - singleton: hay UN solo gestor para todo el programa; se pide con instancia().
// - Set: una lista sin repetidos. Ej: {VENTAS_NUEVA, CAJA_MOVIMIENTOS}
// - Map: pares "clave → valor". Ej: usuario 3 → sus permisos.
// - ConcurrentHashMap: un Map que se puede usar desde dos pantallas a la vez sin romperse.
// - synchronized: hace pasar de a uno (si dos piden el gestor a la vez, se crea uno solo).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - log.error / log.warn: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - JOIN: unir tablas. "usuario JOIN rol JOIN permisos" = de cada usuario, su rol y sus permisos.
// - DISTINCT: sin repetidos.
// ═══════════════════════════════════════════════════════════════════════════════
public class GestorDePermisos {
    // Para anotar errores en el registro del sistema (kiosco.log).
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(GestorDePermisos.class);

    // ─── El gestor (uno solo) ───

    // El único gestor de todo el programa. Se crea la primera vez que alguien lo pide.
    private static GestorDePermisos unica;

    // La memoria (caché): para cada usuario (su número), sus permisos. Ej: 3 → {VENTAS_NUEVA, ...}
    private final Map<Integer, Set<String>> permisosPorUsuario;

    // Cuánto dura la memoria: 5 minutos (en milisegundos). Si alguien cambia los permisos directo
    // en la base, el cambio se nota a más tardar en 5 minutos.
    private static final long VIGENCIA_CACHE_MS = 5 * 60 * 1000;

    // Cuándo se leyeron los permisos de cada usuario (para saber si ya pasaron los 5 minutos).
    private final Map<Integer, Long> horaDeCarga;

    // Privado: solo lo crea instancia(). Usa mapas "concurrentes" porque dos pantallas pueden
    // preguntar a la vez.
    private GestorDePermisos() {
        this.permisosPorUsuario  = new ConcurrentHashMap<>();
        this.horaDeCarga      = new ConcurrentHashMap<>();
    }

    // Devuelve el único gestor; la primera vez lo crea.
    public static synchronized GestorDePermisos instancia() {
        if (unica == null) {
            unica = new GestorDePermisos();
        }
        return unica;
    }

    // ─── Preguntar y exigir ───

    // ¿El usuario tiene este permiso? Responde sí o no.
    // Ej: tienePermiso(lucia, "VENTAS_ANULAR") → no.
    // Si falla la base → no. Es más seguro NO dejar hacer algo por un error que dejar pasar algo
    // que no corresponde.
    public boolean tienePermiso(Usuario usuario, String permiso) {
        // 1) Sin usuario o sin permiso.
        if (usuario == null || permiso == null || permiso.trim().isEmpty()) return false;
        try {
            // 2) ¿Está entre sus permisos?
            return permisosDe(usuario.getId()).contains(permiso.toUpperCase());
        } catch (Exception e) {
            // Si falla la base: se anota en el registro (así se sabe que fue una falla y no falta
            // de permiso) y se responde "no".
            log.error("Fallo al verificar el permiso '{}'; se deniega por seguridad: {}",
                    permiso, e.getMessage(), e);
            return false;
        }
    }

    // Si el usuario NO tiene el permiso, corta la operación con un error.
    // Es lo primero que hace cada operación protegida.
    // Ej: exigir(lucia, "VENTAS_ANULAR", "No tiene permiso para anular ventas.") → error y no se anula.
    public void exigir(Usuario usuario, String permiso, String mensaje) {
        // 1) ¿Lo tiene?
        if (!tienePermiso(usuario, permiso)) {
            // 2) No: queda en Logs y se corta.
            registrarIntentoSinPermiso(usuario, permiso, mensaje);
            throw new SinPermisoException(permiso, mensaje);
        }
    }

    // Deja en Logs el intento: quién, qué permiso le faltó y el mensaje.
    // Ej: "rocio · intentó algo que su rol no permite · Permiso: VENTAS_ANULAR".
    // Si no se puede guardar en Logs, solo se anota en el registro del sistema (el "no" sigue igual).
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

    // ─── Los permisos de cada usuario (con memoria) ───

    // Todos los permisos de un usuario (los de su rol), en MAYÚSCULAS.
    // 1) Si los leyó hace menos de 5 minutos, devuelve los que recuerda.
    // 2) Si no, los lee de la base.
    // 3) Los recuerda, con la hora, para la próxima vez.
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

    // Lee de la base los permisos del rol del usuario.
    // Solo si el usuario está ACTIVO: uno dado de baja no tiene ningún permiso, aunque siga con la
    // sesión abierta.
    private Set<String> leerPermisosDelRol(int usuarioId) throws SQLException {
        return BaseDeDatos.leer("Error consultando permisos/roles", em -> {
            // 1) La consulta.
            List<String> nombres = em.createQuery(
                "SELECT DISTINCT p.nombre FROM Usuario u JOIN u.rol r JOIN r.permisos p " +  // los nombres de los permisos del rol del usuario (sin repetir)...
                "WHERE u.id = :id AND u.activo = true", String.class)  // ...de ese usuario, solo si está activo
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

    // Borra lo que recordaba de un usuario: la próxima vez se leen de la base.
    // Ej: se le cambia el rol a Lucía → se llama a esto y el cambio rige enseguida (sin esperar
    // los 5 minutos). Lo usa UsuarioService al guardar, activar, desactivar o borrar usuarios.
    public void olvidarPermisosDe(int usuarioId) {
        permisosPorUsuario.remove(usuarioId);
        horaDeCarga.remove(usuarioId);
    }

    // ¿Recuerda los permisos del usuario y los leyó hace menos de 5 minutos?
    private boolean cacheVigente(int usuarioId) {
        Long last = horaDeCarga.get(usuarioId);
        return last != null && (System.currentTimeMillis() - last) < VIGENCIA_CACHE_MS;
    }

}
