package com.kiosco.constants;

/**
 * Estado de una venta (columna {@code ventas.estado_venta}).
 *
 * ACTIVA: venta vigente, cuenta para reportes y caja. ANULADA: venta dejada sin efecto
 * (se hace desde el historial con el permiso VENTAS_ANULAR); al anular se devuelve el
 * stock, se reintegra el efectivo a la caja y se revierte la deuda si fue fiada. La venta
 * anulada no se borra: queda en el historial para poder auditarla.
 */
public final class EstadoVenta {
    private EstadoVenta() {}

    public static final String ACTIVA  = "ACTIVA";   // vigente: suma a reportes y caja
    public static final String ANULADA = "ANULADA";  // sin efecto: se conserva solo para consulta y auditoria

    /**
     * Texto para el usuario: "Vigente" (ACTIVA) o "Anulada". En la base se sigue guardando el
     * código; esto es solo lo que se muestra, en un único lugar (como {@code FormaPago.etiqueta}).
     */
    public static String etiqueta(String estado) {
        if (ACTIVA.equalsIgnoreCase(estado)) return "Vigente";
        if (ANULADA.equalsIgnoreCase(estado)) return "Anulada";
        return estado != null ? estado : "-";
    }
}
