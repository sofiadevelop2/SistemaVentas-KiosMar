package com.kiosco.constants;

// DICE si la caja está ABIERTA o CERRADA.
// Ej: Ana abre la caja a las 8 (ABIERTO) y la cierra a las 22 (CERRADO).

// Un turno es el rato en que la caja se usa: empieza al abrirla y termina al cerrarla.
// Solo puede haber UN turno ABIERTO a la vez.

// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.

public final class EstadoCaja {

    private EstadoCaja() {}

    public static final String ABIERTO = "ABIERTO";
    public static final String CERRADO = "CERRADO";
}
