package com.kiosco.util;

/**
 * Constantes de roles del sistema. Coinciden con la tabla {@code roles} de la BD.
 * Usar estas constantes en lugar de strings hardcodeados para evitar errores.
 */
public final class Roles {

    public static final String ADMINISTRADOR = "ADMINISTRADOR";
    public static final String VENDEDOR      = "VENDEDOR";

    private Roles() {
        // Utility class - no instanciar
    }

    /** Verifica si el nombre de rol corresponde a administrador. */
    public static boolean esAdministrador(String nombreRol) {
        return nombreRol != null &&
               (nombreRol.equalsIgnoreCase(ADMINISTRADOR) ||
                nombreRol.toUpperCase().contains("ADMIN"));
    }
}
