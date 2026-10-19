package com.kiosco.util;

/**
 * Constantes de roles del sistema. Coinciden con la tabla {@code roles} de la base de datos.
 * Conviene usarlas en lugar de textos escritos a mano para evitar errores de tipeo.
 * <p>
 * Un rol agrupa permisos (qué puede hacer quien lo tiene); cada usuario tiene un solo rol.
 * Esta clase sólo da nombres; quién puede qué lo resuelve {@link PermissionManager} con las
 * tablas de la base.
 */
public final class Roles {

    /** Rol de administración (gestión de usuarios y tareas de control). */
    public static final String ADMINISTRADOR = "ADMINISTRADOR";
    /** Rol de operación diaria: vender y atender el mostrador. */
    public static final String VENDEDOR      = "VENDEDOR";

    private Roles() {
        // Clase de utilidades: no se instancia
    }

    /**
     * Verifica si el nombre de rol corresponde a administrador.
     *
     * La comparación es EXACTA (sin distinguir mayúsculas) y no por "contiene ADMIN": un
     * rol llamado "ADMINISTRATIVO", con permisos de vendedor, no debe tratarse como
     * administrador (por ejemplo, para poder vender sin stock).
     *
     * @param nombreRol nombre del rol del usuario; se ignoran espacios en los extremos
     * @return true sólo si es exactamente {@code ADMINISTRADOR}; false si es otro rol o null
     */
    public static boolean esAdministrador(String nombreRol) {
        return nombreRol != null && nombreRol.trim().equalsIgnoreCase(ADMINISTRADOR);
    }
}
