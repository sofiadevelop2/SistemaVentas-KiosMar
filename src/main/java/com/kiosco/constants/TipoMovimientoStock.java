package com.kiosco.constants;

/**
 * Tipos de movimiento de stock (columna {@code movimientos_stock.tipo_movimiento}).
 *
 * No confundir con los tipos de movimiento de CAJA (VENTA_EFECTIVO, INGRESO, EGRESO…)
 * ni con los de CUENTA CORRIENTE (DEUDA, PAGO, COMPRA): son tres vocabularios distintos
 * sobre columnas distintas, y el parecido de nombres ya causó confusiones.
 *
 * La columna era {@code ENUM(ENTRADA, SALIDA, AJUSTE)} y fue migrada a VARCHAR(50);
 * los valores reales en la base hoy son solo ENTRADA y SALIDA. Un ajuste manual no es
 * un tipo aparte: se registra como ENTRADA o SALIDA según suba o baje el stock, y el
 * motivo queda en la columna {@code motivo} y en {@code referencia_tipo}
 * (ver {@link ReferenciaTipo#AJUSTE}).
 */
public final class TipoMovimientoStock {
    private TipoMovimientoStock() {}

    public static final String ENTRADA = "ENTRADA";
    public static final String SALIDA  = "SALIDA";
}
