package com.kiosco.constants;

import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si la plata del cajón entró o salió (APERTURA, VENTA_EFECTIVO, INGRESO, EGRESO, CIERRE).
//
// Entró o salió.
// Ej: abre con $5.000 + vende $3.400 en efectivo − retira $500 = tendría que haber $7.900.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - List: una lista de cosas, en orden.
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TipoMovimientoCaja {

    // Esta clase solo guarda palabras: no se crean objetos.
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
