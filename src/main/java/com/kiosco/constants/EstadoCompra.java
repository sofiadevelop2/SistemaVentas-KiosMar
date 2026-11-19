package com.kiosco.constants;

/**
 * Estado logístico de una compra a proveedor (columna compras.estado), es decir,
 * si la mercadería ya ingresó. No indica si se pagó: eso se deduce del saldo pendiente de
 * la compra (columna saldo_pendiente, ver Cuentas a Pagar).
 *
 * - PENDIENTE: pedida pero sin recibir; todavía no afecta el stock.
 * - RECIBIDA: la mercadería ingresó y el stock ya se sumó. Es el estado con el que
 *   queda toda compra registrada desde la pantalla Nueva Compra.
 * - CANCELADA: anulada; si había sido recibida, se revierte el stock.
 */
public final class EstadoCompra {
    private EstadoCompra() {}

    // Los valores se guardan como texto en la base; se usan constantes para evitar errores de tipeo.

    public static final String PENDIENTE = "PENDIENTE";
    public static final String RECIBIDA  = "RECIBIDA";
    public static final String CANCELADA = "CANCELADA";
}
