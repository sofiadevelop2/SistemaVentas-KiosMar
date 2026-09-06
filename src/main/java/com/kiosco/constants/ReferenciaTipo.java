package com.kiosco.constants;

/**
 * Origen de un movimiento, en la columna {@code referencia_tipo} de
 * {@code caja_movimientos} y {@code movimientos_stock}. Junto con
 * {@code referencia_id} dice de dónde salió el movimiento: qué venta, qué compra,
 * qué cuenta corriente.
 *
 * No es lo mismo que el TIPO del movimiento (ver {@link TipoMovimientoCaja} y
 * {@link TipoMovimientoStock}): un EGRESO de caja puede venir de una ANULACION, de una
 * DEVOLUCION o de una COMPRA, y el tipo por sí solo no lo distingue.
 *
 * Ojo con {@link #CUENTA_CORRIENTE}: acá significa "este movimiento vino de un cobro de
 * cuenta corriente", mientras que en {@link FormaPago#CUENTA_CORRIENTE} significa "esta
 * venta se pagó fiada". Mismo texto, dos columnas y dos sentidos distintos.
 */
public final class ReferenciaTipo {
    private ReferenciaTipo() {}

    /** Movimiento de caja generado por una venta. */
    public static final String VENTA             = "VENTA";
    /** Reembolso por anular una venta completa. */
    public static final String ANULACION         = "ANULACION";
    /** Reembolso por devolver un ítem de una venta. */
    public static final String DEVOLUCION        = "DEVOLUCION";
    /** Pago a proveedor, o ingreso de stock por una compra. */
    public static final String COMPRA            = "COMPRA";
    /** Reversión de stock al cancelar una compra ya recibida. */
    public static final String COMPRA_CANCELADA  = "COMPRA_CANCELADA";
    /** Cobro de deuda de una cuenta corriente. */
    public static final String CUENTA_CORRIENTE  = "CUENTA_CORRIENTE";
    /** Ajuste manual de stock (inventario o edición de producto), sin documento detrás. */
    public static final String AJUSTE            = "AJUSTE";
}
