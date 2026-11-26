package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si una venta vale (ACTIVA) o se anuló (ANULADA), y cómo se ve en pantalla.
//
// Ej: se anula una venta → vuelve el stock, vuelve la plata y queda ANULADA.
//
// Una venta anulada NO se borra: se sigue viendo en el historial, pero NO cuenta en los reportes.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class EstadoVenta {

    // Esta clase solo guarda palabras: no se crean objetos.
    private EstadoVenta() {}

    // Vale: cuenta en los reportes y en la caja.
    public static final String ACTIVA  = "ACTIVA";

    // Anulada: queda solo para mirar.
    public static final String ANULADA = "ANULADA";

    // Cómo se ve el estado en pantalla:
    public static String etiqueta(String estado) {
        if (ACTIVA.equalsIgnoreCase(estado)) return "Vigente";
        if (ANULADA.equalsIgnoreCase(estado)) return "Anulada";
        return estado != null ? estado : "-";
    }

    // Igual, mirando también el total: si la venta vale pero quedó en $0, es porque se devolvió
    // todo, y se ve "Devuelta".
    // Ej: ("ACTIVA", $0) → "Devuelta"; ("ACTIVA", $1.500) → "Vigente".
    public static String etiqueta(String estado, java.math.BigDecimal total) {
        if (ACTIVA.equalsIgnoreCase(estado) && total != null && total.signum() == 0) return "Devuelta";
        return etiqueta(estado);
    }
}
