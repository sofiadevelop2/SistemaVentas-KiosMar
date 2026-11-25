package com.kiosco.constants;

/**
 * ¿stock subió o bajó?
 * 
 * Cada cambio queda anotado el antes y después: así siempre se sabe por qué hay
 * lo que hay.
 * Un arreglo a mano también es ENTRADA o SALIDA (y se marca como AJUSTE).
 */
public final class TipoMovimientoStock {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private TipoMovimientoStock() {
    }

    // El stock sube.
    public static final String ENTRADA = "ENTRADA";

    // El stock baja. Ejemplo: una venta.
    public static final String SALIDA = "SALIDA";
}
