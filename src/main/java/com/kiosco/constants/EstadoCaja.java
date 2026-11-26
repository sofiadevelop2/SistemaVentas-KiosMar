package com.kiosco.constants;

//¿La caja está abierta o cerrada?
// Un turno es el rato que la caja se usa: empieza al abrirla y termina al cerrarla.
// Solo puede haber UN turno ABIERTO a la vez.

public final class EstadoCaja {

    // Esta clase solo guarda palabras: no se crean objetos.
    private EstadoCaja() {}

    public static final String ABIERTO = "ABIERTO";
    public static final String CERRADO = "CERRADO";
}
