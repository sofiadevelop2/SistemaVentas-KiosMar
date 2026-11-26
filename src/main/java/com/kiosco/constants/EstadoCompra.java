package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si la mercadería de una compra ya llegó (RECIBIDA) o se anuló.
//
// Ej: se registra una compra de 24 Coca → queda RECIBIDA y el stock sube 24.
// Pero NO dice si está pagada. Eso se ve en Cuentas a Pagar (lo que falta pagar).
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class EstadoCompra {

    // Esta clase solo guarda palabras: no se crean objetos.
    private EstadoCompra() {}

    // Recién armada, todavía sin guardar. Al registrarla pasa a RECIBIDA.
    public static final String PENDIENTE = "PENDIENTE";

    // Llegó: el stock ya subió. Toda compra guardada queda así.
    public static final String RECIBIDA  = "RECIBIDA";

    // Anulada: el stock que había subido vuelve a bajar.
    public static final String CANCELADA = "CANCELADA";
}
