package com.kiosco.constants;

/**
 * Tipos de movimiento de caja (columna {@code caja_movimientos.tipo_movimiento}).
 * No confundir con los tipos de movimiento de STOCK (ENTRADA/SALIDA).
 */
public final class TipoMovimientoCaja {
    private TipoMovimientoCaja() {}

    public static final String APERTURA       = "APERTURA";
    public static final String CIERRE         = "CIERRE";
    public static final String VENTA_EFECTIVO = "VENTA_EFECTIVO";
    public static final String INGRESO        = "INGRESO";
    public static final String EGRESO         = "EGRESO";
    public static final String RETIRO         = "RETIRO";
    public static final String PAGO_PROVEEDOR = "PAGO_PROVEEDOR";
}
