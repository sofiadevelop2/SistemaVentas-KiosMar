package com.kiosco.constants;

/**
 * Si un turno de caja está abierto o cerrado. Se guarda en la columna caja_turnos.estado.
 *
 * Un turno es el tiempo que la caja está en uso: empieza al abrirla con un monto inicial y
 * termina al cerrarla contando la plata (arqueo). Puede haber un solo turno ABIERTO a la vez.
 * Ejemplo: Ana abre la caja a las 8 (ABIERTO) y la cierra a las 22 (CERRADO).
 */
public final class EstadoCaja {

    /** Nadie crea objetos de esta clase: solo guarda los dos valores. */
    private EstadoCaja() {}

    /** En uso: se puede vender y mover plata. */
    public static final String ABIERTO = "ABIERTO";

    /** Ya se contó y se cerró: solo se puede consultar. */
    public static final String CERRADO = "CERRADO";
}
