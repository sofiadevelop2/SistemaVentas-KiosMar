package com.kiosco.constants;

/**
 * ¿La mercadería de una compra ya llegó?
 * Ejemplo: se registra una compra de 24 Coca → queda RECIBIDA y el stock sube 24.
 *
 * Ojo: no dice si está pagada. Eso se ve en Cuentas a Pagar (lo que falta pagar).
 */
public final class EstadoCompra {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private EstadoCompra() {}

    /** Recién armada, todavía sin guardar. Al registrarla pasa a RECIBIDA. */
    public static final String PENDIENTE = "PENDIENTE";

    /** Llegó: el stock ya subió. Toda compra guardada queda así. */
    public static final String RECIBIDA  = "RECIBIDA";

    /** Anulada: el stock que había subido vuelve a bajar. */
    public static final String CANCELADA = "CANCELADA";
}
