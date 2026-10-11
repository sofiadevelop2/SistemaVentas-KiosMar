package com.kiosco.constants;

/**
 * Tipos de movimiento de stock (columna {@code movimientos_stock.tipo_movimiento}).
 *
 * Cada vez que cambia la cantidad de un producto (venta, compra, devolución, ajuste manual)
 * se guarda una fila en {@code movimientos_stock}: es el historial que permite explicar por
 * qué el stock tiene el valor que tiene. Esta clase define las dos direcciones posibles:
 * <ul>
 *   <li>{@code ENTRADA}: el stock sube (por ejemplo, al recibir una compra).</li>
 *   <li>{@code SALIDA}: el stock baja (por ejemplo, al vender).</li>
 * </ul>
 *
 * Son constantes de texto y no un {@code enum} porque la columna es un VARCHAR y el valor
 * se guarda tal cual. La clase es {@code final} y con constructor privado: no se instancia,
 * solo agrupa los valores.
 *
 * No confundir con los tipos de movimiento de CAJA (VENTA_EFECTIVO, INGRESO, EGRESO…)
 * ni con los de CUENTA CORRIENTE (DEUDA, PAGO, COMPRA): son tres vocabularios distintos
 * sobre columnas distintas, aunque algunos nombres se parezcan.
 *
 * La columna es VARCHAR(50) y solo admite ENTRADA y SALIDA. Un ajuste manual no es
 * un tipo aparte: se registra como ENTRADA o SALIDA según suba o baje el stock, y el
 * motivo queda en la columna {@code motivo} y en {@code referencia_tipo}
 * (ver {@link ReferenciaTipo#AJUSTE}).
 */
public final class TipoMovimientoStock {
    private TipoMovimientoStock() {}

    /** El stock del producto aumenta. */
    public static final String ENTRADA = "ENTRADA";
    /** El stock del producto disminuye. */
    public static final String SALIDA  = "SALIDA";
}
