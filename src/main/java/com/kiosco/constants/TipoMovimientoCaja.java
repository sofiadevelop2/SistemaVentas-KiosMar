package com.kiosco.constants;

import java.util.List;

/**
 * Tipo de movimiento de caja (columna {@code caja_movimientos.tipo_movimiento}): cada
 * entrada o salida de dinero dentro de un turno. El saldo esperado del turno es la suma de
 * los que entran menos los que salen.
 *
 * Entran: APERTURA (monto inicial), VENTA_EFECTIVO (cobros en efectivo) e INGRESO
 * (dinero que se agrega a mano). Salen: EGRESO (gasto manual), RETIRO (se saca efectivo de
 * la caja, p. ej. para depositar) y PAGO_PROVEEDOR (pago en efectivo a un proveedor).
 * CIERRE deja constancia del arqueo final.
 *
 * No confundir con los tipos de movimiento de STOCK (ENTRADA/SALIDA) ni con los de cuenta
 * corriente (DEUDA/PAGO/COMPRA).
 */
public final class TipoMovimientoCaja {
    private TipoMovimientoCaja() {}

    public static final String APERTURA       = "APERTURA";
    public static final String CIERRE         = "CIERRE";
    public static final String VENTA_EFECTIVO = "VENTA_EFECTIVO";
    public static final String INGRESO        = "INGRESO";
    public static final String EGRESO         = "EGRESO";
    public static final String RETIRO         = "RETIRO";
    public static final String PAGO_PROVEEDOR = "PAGO_PROVEEDOR";

    /**
     * Los tipos que meten plata en el cajón durante el turno. Es la única definición: la usan el
     * efectivo esperado del cierre, la grilla de movimientos, el reporte de caja y el color de
     * cada fila. La APERTURA es el punto de partida del saldo y se suma aparte; el CIERRE solo
     * deja constancia del arqueo.
     */
    public static final List<String> ENTRAN = List.of(VENTA_EFECTIVO, INGRESO);

    /** Los tipos que sacan plata del cajón (ver {@link #ENTRAN}). */
    public static final List<String> SALEN = List.of(RETIRO, EGRESO, PAGO_PROVEEDOR);

    /** true si el movimiento mete plata en el cajón (false si el tipo es null). */
    public static boolean entra(String tipo) { return tipo != null && ENTRAN.contains(tipo); }

    /** true si el movimiento saca plata del cajón (false si el tipo es null). */
    public static boolean sale(String tipo) { return tipo != null && SALEN.contains(tipo); }
}
