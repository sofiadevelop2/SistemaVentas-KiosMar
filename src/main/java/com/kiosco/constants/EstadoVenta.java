package com.kiosco.constants;

/**
 * ¿La venta vale o se anuló?
 * Ejemplo: se anula una venta → vuelve el stock, vuelve la plata y queda ANULADA.
 *
 * Una venta anulada no se borra: se sigue viendo en el historial, pero no cuenta en los reportes.
 */
public final class EstadoVenta {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private EstadoVenta() {}

    /** Vale: cuenta en los reportes y en la caja. */
    public static final String ACTIVA  = "ACTIVA";

    /** Anulada: queda solo para mirar. */
    public static final String ANULADA = "ANULADA";

    /**
     * Cómo se ve el estado en pantalla.
     * Ejemplo: "ACTIVA" → "Vigente"; "ANULADA" → "Anulada"; vacío → "-".
     */
    public static String etiqueta(String estado) {
        if (ACTIVA.equalsIgnoreCase(estado)) return "Vigente";
        if (ANULADA.equalsIgnoreCase(estado)) return "Anulada";
        return estado != null ? estado : "-";
    }

    /**
     * Igual, pero mirando también el total.
     * Si la venta vale pero quedó en $0, es porque se devolvió todo: se ve "Devuelta".
     * Ejemplo: ("ACTIVA", $0) → "Devuelta"; ("ACTIVA", $1.500) → "Vigente".
     */
    public static String etiqueta(String estado, java.math.BigDecimal total) {
        if (ACTIVA.equalsIgnoreCase(estado) && total != null && total.signum() == 0) return "Devuelta";
        return etiqueta(estado);
    }
}
