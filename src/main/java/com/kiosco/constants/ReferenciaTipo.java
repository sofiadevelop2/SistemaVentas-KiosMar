package com.kiosco.constants;

/**
 * ¿De dónde vino un movimiento de caja o de stock? Se guarda junto con el número de esa
 * venta o compra.
 * Ejemplo: salen $1.500 del cajón → ¿por qué? DEVOLUCION de la venta V-00000124.
 *
 * Ojo: CUENTA_CORRIENTE acá quiere decir "vino de un cobro de fiado". En FormaPago, la misma
 * palabra quiere decir "se pagó fiado". Misma palabra, dos sentidos.
 */
public final class ReferenciaTipo {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private ReferenciaTipo() {}

    /** Vino de una venta. Ejemplo: el efectivo de la venta V-00000012. */
    public static final String VENTA             = "VENTA";

    /** Vino de anular una venta entera (vuelve la plata y el stock). */
    public static final String ANULACION         = "ANULACION";

    /** Vino de devolver un producto de una venta. */
    public static final String DEVOLUCION        = "DEVOLUCION";

    /** Vino de una compra: el pago al proveedor o el stock que entró. */
    public static final String COMPRA            = "COMPRA";

    /** Vino de anular una compra (el stock que había entrado vuelve a bajar). */
    public static final String COMPRA_CANCELADA  = "COMPRA_CANCELADA";

    /** Vino de un cobro de fiado. */
    public static final String CUENTA_CORRIENTE  = "CUENTA_CORRIENTE";

    /** Un arreglo a mano del stock (por ejemplo, al contar la mercadería). */
    public static final String AJUSTE            = "AJUSTE";
}
