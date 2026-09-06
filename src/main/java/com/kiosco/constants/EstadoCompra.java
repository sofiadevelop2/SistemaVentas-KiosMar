package com.kiosco.constants;

/**
 * Estados de una compra (columna {@code compras.estado}).
 */
public final class EstadoCompra {
    private EstadoCompra() {}

    public static final String PENDIENTE = "PENDIENTE";
    public static final String RECIBIDA  = "RECIBIDA";
    public static final String PAGADA    = "PAGADA";
    public static final String CANCELADA = "CANCELADA";
}
