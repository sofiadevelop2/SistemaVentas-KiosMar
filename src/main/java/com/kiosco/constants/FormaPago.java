package com.kiosco.constants;

import java.util.Map;

/**
 * Códigos de forma de pago tal como se guardan en la columna {@code forma_pago} de
 * {@code venta_pagos}, {@code compra_pagos} y {@code compras}.
 *
 * Los medios que se ofrecen hoy y lo que hace cada uno (caja, deuda, cliente) están en
 * {@link MedioPago}: ahí se agrega uno nuevo. Acá quedan los códigos, incluidos los viejos
 * que pueden figurar en ventas o compras anteriores (DEBITO, TARJETA, OTRO, CONTADO), para
 * que el historial se siga mostrando bien.
 *
 * Una venta puede pagarse con varias formas a la vez (pago mixto): cada parte se guarda
 * como una fila de {@code venta_pagos}. CUENTA_CORRIENTE es el "fiado". En compras, CREDITO
 * es "a crédito" (se le debe al proveedor) y MIXTO una compra pagada con más de una forma.
 *
 * No confundir con los tipos de movimiento de caja (VENTA_EFECTIVO, INGRESO, EGRESO...)
 * ni con {@code referencia_tipo} (ver {@link ReferenciaTipo}).
 */
public final class FormaPago {
    private FormaPago() {}

    public static final String EFECTIVO         = "EFECTIVO";
    public static final String DEBITO           = "DEBITO";           // ya no se ofrece: ventas viejas
    public static final String CREDITO          = "CREDITO";          // compras: "a crédito"; en ventas viejas, tarjeta
    public static final String TRANSFERENCIA    = "TRANSFERENCIA";
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE"; // "Fiado"
    public static final String MIXTO            = "MIXTO";            // compra pagada con más de una forma
    public static final String CONTADO          = "CONTADO";          // puede figurar en compras ya guardadas
    public static final String TARJETA          = "TARJETA";          // ya no se ofrece: pagos viejos a proveedores
    public static final String OTRO             = "OTRO";             // ya no se ofrece: pagos viejos a proveedores

    /** Nombres de los códigos que no son un {@link MedioPago} actual (historial). */
    private static final Map<String, String> ETIQUETAS_HISTORICAS = Map.of(
        DEBITO,  "Débito",
        CREDITO, "Crédito",
        MIXTO,   "Mixto",
        CONTADO, "Contado",
        TARJETA, "Tarjeta",
        OTRO,    "Otro");

    /**
     * Texto con el que se muestra al usuario cada forma de pago, actual o vieja.
     *
     * Es la única traducción para todas las pantallas (por ejemplo CUENTA_CORRIENTE se
     * muestra siempre como "Fiado"). Devuelve el código tal cual si no lo conoce, para que
     * una forma nueva en la base se vea sin formato pero no rompa nada.
     */
    public static String etiqueta(String forma) {
        if (forma == null) return "";
        MedioPago medio = MedioPago.desdeCodigo(forma);
        if (medio != null) return medio.getEtiqueta();
        return ETIQUETAS_HISTORICAS.getOrDefault(forma, forma);
    }
}
