package com.kiosco.constants;

/**
 * Formas de pago del sistema (columna {@code forma_pago} de venta_pagos / compra_pagos
 * / compras). Constantes String para usar en vez de literales sueltos.
 *
 * Nota: "CONTADO" queda solo por compatibilidad con compras viejas en la BD; el flujo
 * actual deriva EFECTIVO / MIXTO / CREDITO. No confundir con tipos de movimiento de
 * caja (VENTA_EFECTIVO, INGRESO, EGRESO…) ni con referencia_tipo (CUENTA_CORRIENTE).
 */
public final class FormaPago {
    private FormaPago() {}

    public static final String EFECTIVO         = "EFECTIVO";
    public static final String DEBITO           = "DEBITO";
    public static final String CREDITO          = "CREDITO";
    public static final String TRANSFERENCIA    = "TRANSFERENCIA";
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE"; // "Fiado"
    public static final String MIXTO            = "MIXTO";            // compra con >1 forma
    public static final String CONTADO          = "CONTADO";          // legacy (compras viejas)
    public static final String TARJETA          = "TARJETA";
    public static final String OTRO             = "OTRO";

    /**
     * Cómo se le muestra al usuario cada forma de pago.
     *
     * Vive acá, al lado de las constantes, porque antes el mismo mapeo estaba
     * escrito tres veces (dos {@code switch} con nombres distintos y una tabla
     * literal) y ya habían divergido: el del punto de venta traducía
     * CUENTA_CORRIENTE como "Fiado" y el de compras no lo contemplaba.
     *
     * Devuelve el código tal cual si no lo conoce, para que una forma nueva en
     * la base se vea fea pero no rompa nada.
     */
    public static String etiqueta(String forma) {
        if (forma == null) return "";
        switch (forma) {
            case EFECTIVO:         return "Efectivo";
            case DEBITO:           return "Débito";
            case CREDITO:          return "Crédito";
            case TRANSFERENCIA:    return "Transferencia";
            case CUENTA_CORRIENTE: return "Fiado";
            case MIXTO:            return "Mixto";
            case CONTADO:          return "Contado";
            case TARJETA:          return "Tarjeta";
            case OTRO:             return "Otro";
            default:               return forma;
        }
    }
}
