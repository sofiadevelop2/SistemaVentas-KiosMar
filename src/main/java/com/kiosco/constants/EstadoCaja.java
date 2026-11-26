package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE si la caja está ABIERTA o CERRADA.
//
// Ej: Ana abre la caja a las 8 (ABIERTO) y la cierra a las 22 (CERRADO).
//
// Un turno es el rato en que la caja se usa: empieza al abrirla y termina al cerrarla.
// Solo puede haber UN turno ABIERTO a la vez.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class EstadoCaja {

    // Esta clase solo guarda palabras: no se crean objetos.
    private EstadoCaja() {}

    public static final String ABIERTO = "ABIERTO";
    public static final String CERRADO = "CERRADO";
}
