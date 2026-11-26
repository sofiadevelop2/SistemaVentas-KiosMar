package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// AVISA "no tenés permiso" cuando alguien intenta algo que su rol no deja.
//
// Ej: una vendedora quiere anular una venta → "No tiene permiso para anular ventas."
//
// Es un aviso propio para que la pantalla sepa qué pasó y muestre el mensaje justo:
// - SinPermisoException: no tiene permiso.
// - IllegalStateException: ahora no se puede (por ejemplo, la caja está cerrada).
// - SQLException: falló la base de datos.
//
// El permiso se revisa siempre al principio, antes de hacer nada.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class SinPermisoException extends RuntimeException {

    // Un número que Java pide en los errores. No se usa para nada más.
    private static final long serialVersionUID = 1L;

    // El permiso que faltó. Ej: "VENTAS_ANULAR".
    private final String permiso;

    // Arma el aviso: qué permiso faltó y qué mensaje se muestra.
    // Ej: "VENTAS_ANULAR", "No tiene permiso para anular ventas.")
    public SinPermisoException(String permiso, String mensaje) {
        super(mensaje);
        this.permiso = permiso;
    }

    // El permiso que faltó. Ej: "VENTAS_ANULAR". Queda anotado en Logs.
    public String getPermiso() {
        return permiso;
    }
}
