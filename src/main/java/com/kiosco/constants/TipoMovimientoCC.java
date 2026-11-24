package com.kiosco.constants;

/**
 * Qué pasó en el fiado de un cliente: la deuda subió o bajó.
 * Ejemplo: Ana se lleva $1.700 fiado (DEUDA) y después paga $1.000 (PAGO) → debe $700.
 *
 * Cada movimiento guarda cuánto debía antes y cuánto después, para poder seguir la cuenta.
 */
public final class TipoMovimientoCC {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private TipoMovimientoCC() {}

    /** La deuda sube: una venta fiada. */
    public static final String DEUDA  = "DEUDA";

    /** La deuda baja: un cobro, o la devolución de algo que se había fiado. */
    public static final String PAGO   = "PAGO";

    // ── Cómo empieza el texto de cada PAGO ──
    // Un PAGO puede ser 4 cosas distintas, y se reconocen por cómo empieza su texto.
    // Por eso esos comienzos están acá, en un solo lugar. No cambiarlos: los movimientos
    // viejos dejarían de reconocerse.

    /** Deuda vieja cobrada junto con una venta. Ejemplo: "Cobro deuda previa en Venta #V-00000012". */
    public static final String DESC_COBRO_DEUDA_PREVIA = "Cobro deuda previa en Venta #";

    /** La deuda baja porque se anuló la venta. Ejemplo: "Anulación - Venta #V-00000012". */
    public static final String DESC_ANULACION = "Anulación - Venta #";

    /** La deuda baja porque se devolvió un producto fiado. Ejemplo: "Devolución ítem - Venta #V-00000012". */
    public static final String DESC_DEVOLUCION = "Devolución ítem - Venta #";

    /**
     * Cómo se ve un movimiento en el historial del cliente.
     * Ejemplo: PAGO con "Anulación - Venta #V-00000012" → "Anulación" (no fue un cobro de verdad).
     * 1) Si no es PAGO → "Deuda".
     * 2) Si es PAGO, se mira cómo empieza el texto: "Anulación", "Devolución" o, si no, "Cobro".
     */
    public static String paraMostrar(String tipo, String descripcion) {
        // 1) No es PAGO.
        if (!PAGO.equals(tipo)) return "Deuda";
        // 2) Es PAGO: según cómo empieza el texto.
        String detalle = descripcion == null ? "" : descripcion;
        if (detalle.startsWith(DESC_ANULACION)) return "Anulación";
        if (detalle.startsWith(DESC_DEVOLUCION)) return "Devolución";
        return "Cobro";
    }
}
