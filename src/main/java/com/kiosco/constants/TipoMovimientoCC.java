package com.kiosco.constants;

/**
 * Tipos de movimiento de cuenta corriente (columna {@code cc_movimientos.tipo_movimiento}).
 * DEUDA y COMPRA incrementan la deuda; PAGO la reduce.
 */
public final class TipoMovimientoCC {
    private TipoMovimientoCC() {}

    public static final String DEUDA  = "DEUDA";   // venta fiada / cargo
    public static final String PAGO   = "PAGO";    // pago del cliente
    public static final String COMPRA = "COMPRA";  // compra a cuenta (incrementa deuda)
}
