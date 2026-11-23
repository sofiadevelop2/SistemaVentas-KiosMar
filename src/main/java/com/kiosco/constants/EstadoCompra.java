package com.kiosco.constants;

/**
 * Si la mercadería de una compra ya entró. Se guarda en la columna compras.estado.
 *
 * No dice si la compra está pagada: eso se ve en el saldo pendiente (Cuentas a Pagar).
 * Ejemplo: una compra recién registrada queda RECIBIDA aunque se deba toda.
 */
public final class EstadoCompra {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private EstadoCompra() {}

    /** Valor con el que nace una compra antes de guardarse; al registrarla pasa a RECIBIDA. */
    public static final String PENDIENTE = "PENDIENTE";

    /** La mercadería entró y el stock ya subió. Es el estado de toda compra registrada. */
    public static final String RECIBIDA  = "RECIBIDA";

    /** Anulada: el stock que había subido se vuelve a bajar. */
    public static final String CANCELADA = "CANCELADA";
}
