package com.kiosco.constants;

// DICE si una venta vale (ACTIVA) o se anuló (ANULADA), y cómo se ve en pantalla.
// Ej: se anula una venta → vuelve el stock, vuelve la plata y queda ANULADA.
// Una venta anulada NO se borra: se sigue viendo en el historial, pero NO cuenta en los reportes.

// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.

public final class EstadoVenta {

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

    // Lo que se ve en la columna "Estado", mirando también el total de la venta.
    // Si la venta sigue ACTIVA pero su total quedó en $0, es porque se devolvieron TODOS
    // sus productos: en pantalla se ve "Devuelta" (y no "Vigente").
    public static String etiqueta(String estado, java.math.BigDecimal total) {
        if (ACTIVA.equalsIgnoreCase(estado) && total != null && total.signum() == 0) return "Devuelta";
        return etiqueta(estado);
    }
}
