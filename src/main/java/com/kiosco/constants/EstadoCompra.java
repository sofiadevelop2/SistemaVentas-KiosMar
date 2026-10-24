package com.kiosco.constants;

/**
 * Estado logístico de una compra a proveedor (columna {@code compras.estado}), es decir,
 * si la mercadería ya ingresó. No indica si se pagó: eso se deduce del saldo pendiente de
 * la compra (columna {@code saldo_pendiente}, ver Cuentas a Pagar).
 *
 * <ul>
 *   <li>PENDIENTE: pedida pero sin recibir; todavía no afecta el stock.</li>
 *   <li>RECIBIDA: la mercadería ingresó y el stock ya se sumó. Es el estado con el que
 *       queda toda compra registrada desde la pantalla Nueva Compra.</li>
 *   <li>CANCELADA: anulada; si había sido recibida, se revierte el stock.</li>
 * </ul>
 */
public final class EstadoCompra {
    private EstadoCompra() {}

    // Los valores se guardan como texto en la base; se usan constantes para evitar errores de tipeo.

    public static final String PENDIENTE = "PENDIENTE";
    public static final String RECIBIDA  = "RECIBIDA";
    public static final String CANCELADA = "CANCELADA";
}
