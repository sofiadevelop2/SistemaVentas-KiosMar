package com.kiosco.constants;

/**
 * Se lanza cuando un usuario intenta una operación para la que no tiene permiso.
 *
 * Existe para que la UI pueda distinguir "no está autorizado" de "no se puede hacer
 * ahora" (regla de negocio, IllegalStateException) o "falló la base" (SQLException),
 * y mostrar cada caso con su propio mensaje.
 *
 * Es RuntimeException a propósito: los Services ya declaran throws SQLException /
 * throws Exception, y agregar una checked más obligaría a tocar cada firma de la
 * cadena sin que ningún caller pueda hacer nada útil salvo mostrarla.
 *
 * IMPORTANTE: el chequeo va como PRIMERA línea del método, antes de abrir cualquier
 * EntityManager. Varios Services envuelven las RuntimeException que ocurren dentro de
 * su transacción en un SQLException con un prefijo ("Error al anular la venta: ..."),
 * así que un chequeo hecho adentro del try le llegaría al usuario disfrazado de error
 * técnico, justo lo que esta clase busca evitar.
 *
 * @see Permisos para los nombres válidos de permiso.
 */
public class SinPermisoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Nombre del permiso que faltó, tal como está en la tabla {@code permisos}. */
    private final String permiso;

    /**
     * @param permiso nombre del permiso exigido (ver {@link Permisos})
     * @param mensaje texto que la pantalla muestra tal cual al usuario
     */
    public SinPermisoException(String permiso, String mensaje) {
        super(mensaje);
        this.permiso = permiso;
    }

    /** El permiso que faltó, p. ej. {@code "VENTAS_ANULAR"}. Útil para auditar el rechazo. */
    public String getPermiso() {
        return permiso;
    }
}
