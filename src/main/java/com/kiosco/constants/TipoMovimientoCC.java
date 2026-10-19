package com.kiosco.constants;

/**
 * Tipo de movimiento de cuenta corriente (columna {@code cc_movimientos.tipo_movimiento}).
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
}
