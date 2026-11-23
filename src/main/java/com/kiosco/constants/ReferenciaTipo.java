package com.kiosco.constants;

/**
 * De dónde salió un movimiento de caja o de stock. Se guarda en la columna referencia_tipo,
 * junto con referencia_id (el número de esa venta, compra, etc.).
 *
 * Sirve para saber el porqué de un movimiento, que el tipo solo no dice.
 * Ejemplo: un EGRESO de caja puede ser por una ANULACION, una DEVOLUCION o una COMPRA.
 *
 * Ojo: CUENTA_CORRIENTE acá quiere decir "vino de un cobro de fiado". En FormaPago, el mismo
 * texto quiere decir "se pagó fiado". Mismo texto, dos sentidos.
 */
public final class ReferenciaTipo {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private ReferenciaTipo() {}

    /** Vino de una venta. Ejemplo: el efectivo de la venta V-00000012. */
    public static final String VENTA             = "VENTA";

    /** Vino de anular una venta entera (devolver la plata y el stock). */
    public static final String ANULACION         = "ANULACION";

    /** Vino de devolver un producto de una venta. */
    public static final String DEVOLUCION        = "DEVOLUCION";

    /** Vino de una compra: el pago al proveedor o el stock que entró. */
    public static final String COMPRA            = "COMPRA";

    /** Vino de cancelar una compra (el stock que había entrado vuelve a bajar). */
    public static final String COMPRA_CANCELADA  = "COMPRA_CANCELADA";

    /** Vino de un cobro de fiado. */
    public static final String CUENTA_CORRIENTE  = "CUENTA_CORRIENTE";

    /** Ajuste manual de stock (por ejemplo, al contar la mercadería), sin venta ni compra. */
    public static final String AJUSTE            = "AJUSTE";
}
