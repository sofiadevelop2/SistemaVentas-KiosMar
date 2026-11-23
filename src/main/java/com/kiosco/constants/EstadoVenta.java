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
}
