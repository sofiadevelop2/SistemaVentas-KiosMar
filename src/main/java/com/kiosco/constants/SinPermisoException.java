package com.kiosco.constants;

/**
 * El error que se lanza cuando alguien intenta algo que su rol no permite.
 * Ejemplo: una vendedora quiere anular una venta → "No tiene permiso para anular ventas."
 *
 * Es un error propio para que la pantalla lo distinga de los otros y muestre el mensaje justo:
 * - SinPermisoException: no tiene permiso.
 * - IllegalStateException: no se puede hacer ahora (por ejemplo, la caja está cerrada).
 * - SQLException: falló la base de datos.
 *
 * Es RuntimeException para no tener que agregar "throws" en cada método por el que pasa.
 * El control del permiso va siempre en la primera línea del método del service.
 */
public class SinPermisoException extends RuntimeException {

    /** Número de versión que Java pide en los errores; no se usa para nada más. */
    private static final long serialVersionUID = 1L;

    /** El permiso que faltó. Ejemplo: "VENTAS_ANULAR". */
    private final String permiso;

    /**
     * Crea el error con el permiso que faltó y el mensaje para el usuario.
     * Ejemplo: new SinPermisoException("VENTAS_ANULAR", "No tiene permiso para anular ventas.")
     */
    public SinPermisoException(String permiso, String mensaje) {
        super(mensaje);
        this.permiso = permiso;
    }

    /** El permiso que faltó. Ejemplo: "VENTAS_ANULAR". Se guarda en Logs como intento sin permiso. */
    public String getPermiso() {
        return permiso;
    }
}
