package com.kiosco.constants;

/**
 * Si un movimiento de stock sube o baja la cantidad. Se guarda en la columna
 * movimientos_stock.tipo_movimiento.
 *
 * Cada vez que cambia el stock de un producto queda una fila en movimientos_stock, con la
 * cantidad, el stock de antes y el de después. Así se puede explicar por qué hay lo que hay.
 * Ejemplo: se compran 24 → ENTRADA de 24; se venden 2 → SALIDA de 2.
 *
 * Un ajuste a mano también es ENTRADA o SALIDA; que fue un ajuste se ve en referencia_tipo
 * (ReferenciaTipo.AJUSTE).
 */
public final class TipoMovimientoStock {

    /** Nadie crea objetos de esta clase: solo guarda los dos valores. */
    private TipoMovimientoStock() {}

    /** El stock sube. Ejemplo: una compra, una devolución. */
    public static final String ENTRADA = "ENTRADA";

    /** El stock baja. Ejemplo: una venta. */
    public static final String SALIDA  = "SALIDA";
}
