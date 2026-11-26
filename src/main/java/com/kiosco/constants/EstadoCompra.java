package com.kiosco.constants;

// ¿La mercadería de una compra ya llegó?
// Ej: se registra una compra de 24 Coca → queda RECIBIDA y el stock sube 24.
// pero...no dice si está pagada. 
// Eso se ve en Cuentas a Pagar (lo que falta pagar).

public final class EstadoCompra {

    // Esta clase solo guarda palabras: no se crean objetos.
    private EstadoCompra() {}

    // armada pero sin guardar, al registrar pasa a RECIBIDA.
    public static final String PENDIENTE = "PENDIENTE";

    // Llegó y el stock subió, toda compra guardada queda así. 
    public static final String RECIBIDA  = "RECIBIDA";

    // Anulada: el stock que había subido vuelve a bajar.
    public static final String CANCELADA = "CANCELADA";
}
