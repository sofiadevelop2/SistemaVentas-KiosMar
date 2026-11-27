package com.kiosco.constants;

// DICE si el stock de un producto subió (ENTRADA) o bajó (SALIDA).

// Cada cambio queda anotado con el antes y el después: así siempre se sabe por qué hay lo que hay.
// Un arreglo a mano también es ENTRADA o SALIDA (y se marca como AJUSTE).

// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.

public final class TipoMovimientoStock {

    private TipoMovimientoStock() {
    }
    // El stock sube.
    public static final String ENTRADA = "ENTRADA";
    // El stock baja.
    public static final String SALIDA = "SALIDA";
}
