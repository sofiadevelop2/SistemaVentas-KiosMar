package com.kiosco.constants;

/**
 * El aviso de "no tenés permiso".
 * Ejemplo: una vendedora quiere anular una venta → "No tiene permiso para anular ventas."
 *
 * Es un aviso propio para que la pantalla sepa qué pasó y muestre el mensaje justo:
 * - SinPermisoException: no tiene permiso.
 * - IllegalStateException: ahora no se puede (por ejemplo, la caja está cerrada).
 * - SQLException: falló la base de datos.
 *
 * El permiso se revisa siempre al principio, antes de hacer nada.
 */
public class SinPermisoException extends RuntimeException {

    /** Un número que Java pide en los errores. No se usa para nada más. */
    private static final long serialVersionUID = 1L;

    /** El permiso que faltó. Ejemplo: "VENTAS_ANULAR". */
    private final String permiso;

    /**
     * Arma el aviso: qué permiso faltó y qué mensaje se muestra.
     * Ejemplo: new SinPermisoException("VENTAS_ANULAR", "No tiene permiso para anular ventas.")
     */
    public SinPermisoException(String permiso, String mensaje) {
        super(mensaje);
        this.permiso = permiso;
    }

    /** El permiso que faltó. Ejemplo: "VENTAS_ANULAR". Queda anotado en Logs. */
    public String getPermiso() {
        return permiso;
    }
}
