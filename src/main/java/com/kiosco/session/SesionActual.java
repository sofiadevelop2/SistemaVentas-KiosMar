package com.kiosco.session;

import com.kiosco.model.Usuario;

/**
 * Sesión actual del sistema.
 * Punto único de verdad para el usuario autenticado.
 * Thread-safe para acceso en Swing (single thread).
 */
public final class SesionActual {

    private static Usuario usuario;

    private SesionActual() {
        // Clase utilitaria - no instanciable
    }

    /**
     * Inicia la sesión con el usuario autenticado.
     * @param u Usuario autenticado (no null)
     * @throws IllegalArgumentException si u es null
     */
    public static void iniciar(Usuario u) {
        if (u == null) throw new IllegalArgumentException("Usuario no puede ser null.");
        usuario = u;
    }

    /**
     * Cierra la sesión actual.
     */
    public static void cerrar() {
        usuario = null;
    }

    /**
     * Obtiene el usuario de la sesión actual.
     * @return Usuario autenticado
     * @throws IllegalStateException si no hay sesión activa
     */
    public static Usuario getUsuario() {
        if (usuario == null)
            throw new IllegalStateException("No hay sesión activa.");
        return usuario;
    }

    /**
     * Verifica si hay una sesión activa.
     * @return true si hay usuario autenticado
     */
    public static boolean haySesion() {
        return usuario != null;
    }

    /**
     * Obtiene el ID del usuario actual.
     * @return ID del usuario
     * @throws IllegalStateException si no hay sesión activa
     */
    public static Integer getUsuarioId() {
        return getUsuario().getId();
    }

    /**
     * Obtiene el nombre de usuario actual.
     * @return username
     * @throws IllegalStateException si no hay sesión activa
     */
    public static String getUsername() {
        return getUsuario().getUsername();
    }

    /**
     * Verifica si el usuario actual tiene un rol específico.
     * @param rolNombre nombre del rol a verificar
     * @return true si el usuario tiene ese rol
     * @throws IllegalStateException si no hay sesión activa
     */
    public static boolean tieneRol(String rolNombre) {
        Usuario u = getUsuario();
        return u.getRol() != null && rolNombre.equals(u.getRol().getNombre());
    }
}
