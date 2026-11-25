package com.kiosco.session;

import com.kiosco.model.Usuario;

/**
 * Recuerda quién está usando el sist ahora, para que cualquier pantalla lo sepa sin pasarlo de mano en mano.
 * Ej: Ana entra con su contraseña → LoginFrame llama a iniciar(ana). Al salir, cerrar().
 *
 * SOLO recuerda al usuario: NO decide permisos. Los permisos los controlan los services.
 */
public final class SesionActual {

    /** Quién entró */
    private static Usuario usuario;

    /** Nadie crea objetos de esta clase. */
    private SesionActual() {
    }

    /**
     * Recuerda a quien acaba de entrar. Si ya había alguien, lo reemplaza.
     * Ej: iniciar(ana) → desde ahora getUsuario() devuelve a Ana.
     * Si llega vacío (null), da error: no se puede entrar sin usuario.
     */
    public static void iniciar(Usuario usuarioAutenticado) {
        if (usuarioAutenticado == null) throw new IllegalArgumentException("Usuario no puede ser null.");
        usuario = usuarioAutenticado;
    }

    /**
     * Olvida a quien estaba (al cerrar sesión o salir).
     */
    public static void cerrar() {
        usuario = null;
    }

    /**
     * Quién está usando el sistema. Si no entró nadie, da error "No hay sesión activa".
     */
    public static Usuario getUsuario() {
        if (usuario == null)
            throw new IllegalStateException("No hay sesión activa.");
        return usuario;
    }

    /**
     * true si alguien entró. Sirve para preguntar antes de getUsuario() y no tener un error.
     */
    public static boolean haySesion() {
        return usuario != null;
    }

}
