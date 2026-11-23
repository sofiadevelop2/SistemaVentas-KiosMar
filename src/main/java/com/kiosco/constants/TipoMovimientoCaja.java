package com.kiosco.constants;

import java.util.List;

/**
 * Qué pasó con la plata del cajón. Se guarda en la columna caja_movimientos.tipo_movimiento.
 *
 * El efectivo esperado de un turno es: lo de la APERTURA + lo que entra − lo que sale.
 * Ejemplo: apertura $5.000 + venta en efectivo $3.400 − retiro $500 = $7.900 esperados.
 */
public final class TipoMovimientoCaja {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private TipoMovimientoCaja() {}

    /** La plata con la que se abre la caja. Es el punto de partida. */
    public static final String APERTURA       = "APERTURA";

    /** Constancia del cierre: lo que se contó. No suma ni resta. */
    public static final String CIERRE         = "CIERRE";

    /** Entra: una venta cobrada en efectivo. */
    public static final String VENTA_EFECTIVO = "VENTA_EFECTIVO";

    /** Entra: plata que se agrega a mano (por ejemplo, dejar cambio) o un cobro de fiado. */
    public static final String INGRESO        = "INGRESO";

    /** Sale: un retiro, un gasto, un pago a proveedor en efectivo o una devolución. */
    public static final String EGRESO         = "EGRESO";

    /** Los que meten plata en el cajón. La APERTURA se suma aparte y el CIERRE no cuenta. */
    public static final List<String> ENTRAN = List.of(VENTA_EFECTIVO, INGRESO);

    /** Los que sacan plata del cajón. */
    public static final List<String> SALEN = List.of(EGRESO);

    /** true si el movimiento mete plata. Ejemplo: entra("INGRESO") → true; entra("EGRESO") → false. */
    public static boolean entra(String tipo) { return tipo != null && ENTRAN.contains(tipo); }

    /** true si el movimiento saca plata. Ejemplo: sale("EGRESO") → true; sale("APERTURA") → false. */
    public static boolean sale(String tipo) { return tipo != null && SALEN.contains(tipo); }
}
