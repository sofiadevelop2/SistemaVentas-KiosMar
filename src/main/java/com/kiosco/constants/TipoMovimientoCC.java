package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si en el fiado la deuda subió (DEUDA) o bajó (PAGO).
//
// La deuda subió o bajó.
// Ej: Ana se lleva $1.700 fiado (DEUDA) y después paga $1.000 (PAGO) → debe $700.
//
// Cada movimiento guarda cuánto debía antes y cuánto después, para poder seguir la cuenta.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TipoMovimientoCC {

    // Esta clase solo guarda palabras: no se crean objetos.
    private TipoMovimientoCC() {
    }

    // deuda sube
    public static final String DEUDA = "DEUDA";

    // deuda baja
    public static final String PAGO = "PAGO";

    // Un PAGO puede ser 4 cosas distintas, y se reconocen por cómo empieza su texto.
    // Por eso esos comienzos están acá, en un solo lugar. 
    // NO cambiarlos: los mov viejos dejarían de reconocerse.

    // Deuda vieja cobrada junto con una venta.
    public static final String DESC_COBRO_DEUDA_PREVIA = "Cobro deuda previa en Venta #";

    // La deuda baja porque se anuló la venta.
    public static final String DESC_ANULACION = "Anulación - Venta #";

    // La deuda baja porque se devolvió un producto fiado.
    public static final String DESC_DEVOLUCION = "Devolución ítem - Venta #";

    // Cómo se ve un movi en el historial del cliente.
    // 1) Si no es PAGO → "Deuda".
    // 2) Si es PAGO, se mira cómo empieza el texto: "Anulación", "Devolución" o
    // "Cobro".

    public static String paraMostrar(String tipo, String descripcion) {
        // 1) No es PAGO.
        if (!PAGO.equals(tipo))
            return "Deuda";

        // 2) Es PAGO: según cómo empieza el texto.
        String detalle = descripcion == null ? "" : descripcion;
        if (detalle.startsWith(DESC_ANULACION))
            return "Anulación";
        if (detalle.startsWith(DESC_DEVOLUCION))
            return "Devolución";
        return "Cobro";
    }
}
