package com.kiosco.constants;

/**
 * Formas de pago (columna {@code forma_pago} de {@code venta_pagos}, {@code compra_pagos}
 * y {@code compras}). Se usan constantes en lugar de textos sueltos para evitar errores de
 * tipeo.
 *
 * Una venta puede pagarse con varias formas a la vez (pago mixto): cada parte se guarda
 * como una fila de {@code venta_pagos}. CUENTA_CORRIENTE es el "fiado": no entra dinero,
 * se registra la deuda del cliente. MIXTO se usa solo en compras, cuando se pagaron con
 * más de una forma. CONTADO es un valor que puede figurar en compras ya guardadas; el
 * sistema no lo asigna al registrar. TARJETA y OTRO se ofrecen al pagar a un proveedor
 * (pantalla Cuentas a Pagar).
 *
 * No confundir con los tipos de movimiento de caja (VENTA_EFECTIVO, INGRESO, EGRESO...)
 * ni con {@code referencia_tipo} (ver {@link ReferenciaTipo}).
 */
public final class FormaPago {
    private FormaPago() {}

    public static final String EFECTIVO         = "EFECTIVO";
    public static final String DEBITO           = "DEBITO";
    public static final String CREDITO          = "CREDITO";
    public static final String TRANSFERENCIA    = "TRANSFERENCIA";
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE"; // "Fiado"
    public static final String MIXTO            = "MIXTO";            // compra pagada con más de una forma
    public static final String CONTADO          = "CONTADO";          // puede figurar en compras ya guardadas
    public static final String TARJETA          = "TARJETA";
    public static final String OTRO             = "OTRO";

    /**
     * Texto con el que se muestra al usuario cada forma de pago.
     *
     * Está junto a las constantes para que haya una única traducción para todas las
     * pantallas (por ejemplo CUENTA_CORRIENTE se muestra siempre como "Fiado").
     *
     * Devuelve el código tal cual si no lo conoce, para que una forma nueva en
     * la base se vea sin formato pero no rompa nada.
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
