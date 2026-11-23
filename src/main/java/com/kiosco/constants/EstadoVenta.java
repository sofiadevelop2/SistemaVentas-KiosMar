package com.kiosco.constants;

/**
 * Si una venta está vigente o anulada. Se guarda en la columna ventas.estado_venta.
 *
 * Una venta anulada no se borra: queda en el historial, pero no cuenta en los reportes.
 * Ejemplo: se anula una venta → vuelve el stock, vuelve la plata y queda ANULADA.
 */
public final class EstadoVenta {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private EstadoVenta() {}

    /** Vigente: cuenta en reportes y en la caja. */
    public static final String ACTIVA  = "ACTIVA";

    /** Anulada: queda solo para consultar. */
    public static final String ANULADA = "ANULADA";

    /**
     * Cómo se muestra el estado en pantalla.
     * Ejemplo: "ACTIVA" → "Vigente"; "ANULADA" → "Anulada"; vacío → "-".
     */
    public static String etiqueta(String estado) {
        if (ACTIVA.equalsIgnoreCase(estado)) return "Vigente";
        if (ANULADA.equalsIgnoreCase(estado)) return "Anulada";
        return estado != null ? estado : "-";
    }

    /**
     * Igual, pero con el total de la venta: una venta vigente que quedó en $0 es porque se
     * devolvió todo (una venta no se puede cobrar en $0), y se muestra "Devuelta".
     * Ejemplo: ("ACTIVA", 0) → "Devuelta"; ("ACTIVA", 1500) → "Vigente"; ("ANULADA", 0) → "Anulada".
     */
    public static String etiqueta(String estado, java.math.BigDecimal total) {
        if (ACTIVA.equalsIgnoreCase(estado) && total != null && total.signum() == 0) return "Devuelta";
        return etiqueta(estado);
    }
}
