package com.kiosco.constants;

/**
 * Tipo de movimiento de cuenta corriente (columna cc_movimientos.tipo_movimiento).
 * La cuenta corriente (CC) es el "fiado": lo que cada cliente le debe al kiosco.
 *
 * DEUDA y COMPRA suman a lo que el cliente debe; PAGO lo reduce. Cada movimiento guarda el
 * saldo anterior y el posterior, de modo que el historial de la cuenta se puede reconstruir.
 */
public final class TipoMovimientoCC {
    private TipoMovimientoCC() {}

    public static final String DEUDA  = "DEUDA";   // la venta se dejó fiada, o cargo manual
    public static final String PAGO   = "PAGO";    // el cliente abonó deuda
    public static final String COMPRA = "COMPRA";  // compra a cuenta: suma a la deuda

    // ── Comienzo de la descripción de cada caso que baja la deuda ────────────────────
    // PAGO se usa para cuatro cosas: un cobro, la deuda vieja cobrada junto con una venta, la
    // reversa de una anulación y la de una devolución. Lo único que las distingue es cómo empieza
    // la descripción, así que esos comienzos están acá, en un solo lugar, y los usan tanto
    // VentaService (al escribirlos) como ReporteDAO (al leerlos). Cambiarlos rompe la lectura de
    // los movimientos ya guardados: no se cambian (diagnóstico R2-01).

    /** Deuda vieja cobrada junto con una venta (la suma el punto de venta). */
    public static final String DESC_COBRO_DEUDA_PREVIA = "Cobro deuda previa en Venta #";
    /** Reversa del fiado de una venta anulada. */
    public static final String DESC_ANULACION = "Anulación - Venta #";
    /** Reversa del fiado por un ítem devuelto. */
    public static final String DESC_DEVOLUCION = "Devolución ítem - Venta #";

    /**
     * Cómo se muestra un movimiento en el historial del cliente: un PAGO que es la reversa de
     * una anulación o de una devolución no es un cobro, y no se tiene que leer como tal
     * (diagnóstico R2-02).
     *
     * @return "Deuda", "Cobro", "Anulación" o "Devolución"
     */
    public static String paraMostrar(String tipo, String descripcion) {
        if (!PAGO.equals(tipo)) return "Deuda";
        String detalle = descripcion == null ? "" : descripcion;
        if (detalle.startsWith(DESC_ANULACION)) return "Anulación";
        if (detalle.startsWith(DESC_DEVOLUCION)) return "Devolución";
        return "Cobro";
    }
}
