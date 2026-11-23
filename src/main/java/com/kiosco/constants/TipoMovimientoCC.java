package com.kiosco.constants;

/**
 * Qué pasó en la cuenta de fiado de un cliente. Se guarda en la columna
 * cc_movimientos.tipo_movimiento.
 * Ejemplo: Ana se lleva $1.700 fiado (DEUDA) y después paga $1.000 (PAGO): debe $700.
 *
 * Cada movimiento guarda el saldo de antes y el de después, así se puede seguir la cuenta.
 */
public final class TipoMovimientoCC {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private TipoMovimientoCC() {}

    /** La deuda sube: una venta fiada. */
    public static final String DEUDA  = "DEUDA";

    /** La deuda baja: un cobro, o la devolución de algo que se había fiado. */
    public static final String PAGO   = "PAGO";

    // ── Cómo empieza la descripción de cada PAGO ──
    // PAGO se usa para cuatro cosas distintas, y solo se distinguen por cómo empieza la
    // descripción. Por eso esos comienzos están acá, en un solo lugar: los usan VentaService
    // (al guardarlos) y ReporteDAO (al leerlos). No se cambian: se dejarían de reconocer los
    // movimientos ya guardados.

    /** Deuda vieja cobrada junto con una venta. Ejemplo: "Cobro deuda previa en Venta #V-00000012". */
    public static final String DESC_COBRO_DEUDA_PREVIA = "Cobro deuda previa en Venta #";

    /** La deuda baja porque se anuló la venta fiada. Ejemplo: "Anulación - Venta #V-00000012". */
    public static final String DESC_ANULACION = "Anulación - Venta #";

    /** La deuda baja porque se devolvió un producto fiado. Ejemplo: "Devolución ítem - Venta #V-00000012". */
    public static final String DESC_DEVOLUCION = "Devolución ítem - Venta #";

    /**
     * Cómo se muestra un movimiento en el historial del cliente.
     * 1) Si no es PAGO, es "Deuda".
     * 2) Si es PAGO, se mira cómo empieza la descripción: "Anulación", "Devolución" o, si no es
     *    ninguna de esas, "Cobro".
     * Ejemplo: PAGO con "Anulación - Venta #V-00000012" → "Anulación" (no es un cobro de verdad).
     */
    public static String paraMostrar(String tipo, String descripcion) {
        // 1) No es PAGO.
        if (!PAGO.equals(tipo)) return "Deuda";
        // 2) Es PAGO: según cómo empieza la descripción.
        String detalle = descripcion == null ? "" : descripcion;
        if (detalle.startsWith(DESC_ANULACION)) return "Anulación";
        if (detalle.startsWith(DESC_DEVOLUCION)) return "Devolución";
        return "Cobro";
    }
}
