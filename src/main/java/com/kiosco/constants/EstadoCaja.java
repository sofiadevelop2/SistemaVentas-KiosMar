package com.kiosco.constants;

/**
 * Estado de un turno de caja (columna {@code caja_turnos.estado}).
 *
 * Un turno es el período en que la caja está en uso: se abre con un monto inicial y se
 * cierra al final de la jornada o al cambiar de cajero, contando el dinero (arqueo). Hay
 * como máximo UN turno ABIERTO a la vez en todo el local; mientras exista, se pueden
 * registrar ventas en efectivo y movimientos de caja. Al pasar a CERRADO el turno queda
 * como registro histórico y ya no admite cambios.
 */
public final class EstadoCaja {
    private EstadoCaja() {}

    public static final String ABIERTO = "ABIERTO";   // en uso: admite ventas y movimientos
    public static final String CERRADO = "CERRADO";   // arqueado y finalizado: solo consulta
}
