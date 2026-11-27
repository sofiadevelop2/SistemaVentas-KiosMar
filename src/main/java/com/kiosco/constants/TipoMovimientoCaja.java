package com.kiosco.constants;

import java.util.List;

// DICE si la plata del cajón entró o salió.
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.

public final class TipoMovimientoCaja {

    private TipoMovimientoCaja() {
    }

    public static final String APERTURA = "APERTURA";

    public static final String CIERRE = "CIERRE";

    public static final String VENTA_EFECTIVO = "VENTA_EFECTIVO";

    public static final String INGRESO = "INGRESO";

    public static final String EGRESO = "EGRESO";

    // Los que entra plata.
    public static final List<String> ENTRAN = List.of(VENTA_EFECTIVO, INGRESO);

    // Los que sacan plata
    public static final List<String> SALEN = List.of(EGRESO);

    // ¿Mete plata? entra("INGRESO") → sí; entra("EGRESO") → no.
    public static boolean entra(String tipo) {
        return tipo != null && ENTRAN.contains(tipo);
    }

    // ¿Saca plata? sale("EGRESO") → sí; sale("APERTURA") → no.
    public static boolean sale(String tipo) {
        return tipo != null && SALEN.contains(tipo);
    }
}
