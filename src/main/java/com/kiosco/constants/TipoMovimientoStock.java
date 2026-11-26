package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si el stock de un producto subió (ENTRADA) o bajó (SALIDA).
//
// Ej: se compran 24 Coca → ENTRADA de 24; se venden 2 → SALIDA de 2.
//
// Cada cambio queda anotado con el antes y el después: así siempre se sabe por qué hay
// lo que hay.
// Un arreglo a mano también es ENTRADA o SALIDA (y se marca como AJUSTE).
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TipoMovimientoStock {

    // Esta clase solo guarda palabras: no se crean objetos.
    private TipoMovimientoStock() {
    }

    // El stock sube.
    public static final String ENTRADA = "ENTRADA";

    // El stock baja. Ejemplo: una venta.
    public static final String SALIDA = "SALIDA";
}
