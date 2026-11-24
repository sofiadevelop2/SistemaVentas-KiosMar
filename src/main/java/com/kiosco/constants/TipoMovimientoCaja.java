package com.kiosco.constants;

import java.util.List;

/**
 * Qué pasó con la plata del cajón: entró o salió.
 * Ejemplo: abre con $5.000 + vende $3.400 en efectivo − retira $500 = tendría que haber $7.900.
 */
public final class TipoMovimientoCaja {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private TipoMovimientoCaja() {}

    /** La plata con la que se abre la caja: el punto de partida. */
    public static final String APERTURA       = "APERTURA";

    /** El cierre: lo que se contó. No suma ni resta. */
    public static final String CIERRE         = "CIERRE";

    /** Entra: una venta cobrada en efectivo. */
    public static final String VENTA_EFECTIVO = "VENTA_EFECTIVO";

    /** Entra: plata que se pone a mano (por ejemplo, cambio) o un cobro de fiado. */
    public static final String INGRESO        = "INGRESO";

    /** Sale: un retiro, un gasto, un pago a proveedor en efectivo o una devolución. */
    public static final String EGRESO         = "EGRESO";

    /** Los que meten plata. (La APERTURA se suma aparte y el CIERRE no cuenta.) */
    public static final List<String> ENTRAN = List.of(VENTA_EFECTIVO, INGRESO);

    /** Los que sacan plata del cajón. */
    public static final List<String> SALEN = List.of(EGRESO);

    /** ¿Mete plata? Ejemplo: entra("INGRESO") → sí; entra("EGRESO") → no. */
    public static boolean entra(String tipo) { return tipo != null && ENTRAN.contains(tipo); }

    /** ¿Saca plata? Ejemplo: sale("EGRESO") → sí; sale("APERTURA") → no. */
    public static boolean sale(String tipo) { return tipo != null && SALEN.contains(tipo); }
}
