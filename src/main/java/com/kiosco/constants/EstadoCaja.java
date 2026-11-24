package com.kiosco.constants;

/**
 * ¿La caja está abierta o cerrada?
 * Ejemplo: Ana abre la caja a las 8 (ABIERTO) y la cierra a las 22 (CERRADO).
 *
 * Un turno es el rato en que la caja se usa: empieza al abrirla con plata para el cambio y
 * termina al cerrarla contando la plata. Solo puede haber un turno ABIERTO a la vez.
 */
public final class EstadoCaja {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private EstadoCaja() {}

    /** Abierta: se puede vender y mover plata. */
    public static final String ABIERTO = "ABIERTO";

    /** Cerrada: ya se contó la plata; solo se puede mirar. */
    public static final String CERRADO = "CERRADO";
}
