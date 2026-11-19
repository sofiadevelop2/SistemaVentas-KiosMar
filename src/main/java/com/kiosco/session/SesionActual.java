package com.kiosco.session;

import com.kiosco.model.Usuario;

/**
 * Sesión actual del sistema: recuerda en memoria quién inició sesión y lo pone a disposición de
 * cualquier pantalla sin tener que pasarlo de mano en mano.
 * - LoginFrame llama a iniciar(Usuario) cuando la contraseña es correcta.
 * - MainWindow la consulta al abrirse y la cierra con cerrar() al salir o al
 *   cambiar de usuario.
 * - Es estática porque en la aplicación hay un único usuario operando a la vez (un puesto de
 *   mostrador).
 * Guarda solo el objeto Usuario; no decide permisos. Los permisos se verifican en los
 * services (por ejemplo CajaService o ClienteService) con el usuario que reciben.
 *
 * Está pensada para usarse desde el hilo de eventos de Swing (EDT, Event Dispatch Thread: el único
 * hilo que dibuja y atiende la interfaz), por lo que no sincroniza el acceso al campo.
 */
public final class SesionActual {

    /** Usuario autenticado; null mientras no haya sesión iniciada. */
    private static Usuario usuario;

    private SesionActual() {
        // Clase utilitaria: no se instancia
    }

    /**
     * Inicia la sesión con el usuario autenticado. Si ya había una sesión, la reemplaza.
     * @param usuarioAutenticado Usuario autenticado (no null)
     * @throws IllegalArgumentException si usuarioAutenticado es null
     */
    public static void iniciar(Usuario usuarioAutenticado) {
        if (usuarioAutenticado == null) throw new IllegalArgumentException("Usuario no puede ser null.");
        usuario = usuarioAutenticado;
    }

    /**
     * Cierra la sesión actual: olvida al usuario. Después de esto getUsuario() falla
     * hasta que se vuelva a iniciar sesión. No toca la base ni la caja.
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
     * Verifica si hay una sesión activa. Conviene llamarlo antes de getUsuario() cuando
     * no se sabe si el login ya ocurrió.
     * @return true si hay usuario autenticado
     */
    public static boolean haySesion() {
        return usuario != null;
    }

}
