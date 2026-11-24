package com.kiosco.constants;

/**
 * ¿El stock de un producto subió o bajó?
 * Ejemplo: se compran 24 Coca → ENTRADA de 24; se venden 2 → SALIDA de 2.
 *
 * Cada cambio queda anotado con el stock de antes y el de después: así siempre se sabe por qué
 * hay lo que hay. Un arreglo a mano también es ENTRADA o SALIDA (y se marca como AJUSTE).
 */
public final class TipoMovimientoStock {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private TipoMovimientoStock() {}

    /** El stock sube. Ejemplo: una compra o una devolución. */
    public static final String ENTRADA = "ENTRADA";

    /** El stock baja. Ejemplo: una venta. */
    public static final String SALIDA  = "SALIDA";
}
