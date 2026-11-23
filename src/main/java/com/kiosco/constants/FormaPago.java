package com.kiosco.constants;

import java.util.Map;

/**
 * Cómo se pagó algo, tal como se guarda en la columna forma_pago (de ventas, compras y sus
 * pagos). Ejemplo: "EFECTIVO", "CUENTA_CORRIENTE" (fiado).
 *
 * Qué hace cada forma de pago (si entra a la caja, si suma deuda...) está en MedioPago.
 * Acá están los códigos y cómo se muestran.
 *
 * Una venta puede pagarse con varias formas a la vez (pago mixto): cada parte es una fila.
 * En compras hay además dos códigos que resumen cómo se pagó la compra entera: CREDITO (no se
 * pagó nada, se le debe al proveedor) y MIXTO (se pagó con más de una forma).
 */
public final class FormaPago {

    /** Nadie crea objetos de esta clase: solo guarda los valores. */
    private FormaPago() {}

    /** Efectivo: entra (o sale) de la caja. */
    public static final String EFECTIVO         = "EFECTIVO";

    /** Transferencia o QR: no pasa por la caja. */
    public static final String TRANSFERENCIA    = "TRANSFERENCIA";

    /** Fiado: no entra plata, suma a la deuda del cliente. */
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE";

    /** Solo en compras: no se pagó nada, se le debe todo al proveedor. */
    public static final String CREDITO          = "CREDITO";

    /** Solo en compras: se pagó con más de una forma. */
    public static final String MIXTO            = "MIXTO";

    /** Cómo se muestran los dos códigos de compras, que no son formas de pago de MedioPago. */
    private static final Map<String, String> ETIQUETAS_DE_COMPRAS = Map.of(
        CREDITO, "Crédito",
        MIXTO,   "Mixto");

    /**
     * Cómo se muestra una forma de pago en pantalla. Es el único lugar que la traduce.
     * 1) Vacío → nada.
     * 2) Si es un medio de pago (MedioPago) → su nombre. Ejemplo: "CUENTA_CORRIENTE" → "Fiado".
     * 3) Si es CREDITO o MIXTO → "Crédito" o "Mixto".
     * 4) Si no lo conoce → el código tal cual, para que no se rompa nada.
     */
    public static String etiqueta(String forma) {
        // 1) Vacío.
        if (forma == null) return "";
        // 2) Medio de pago.
        MedioPago medio = MedioPago.desdeCodigo(forma);
        if (medio != null) return medio.getEtiqueta();
        // 3) y 4) Código de compras, o desconocido tal cual.
        return ETIQUETAS_DE_COMPRAS.getOrDefault(forma, forma);
    }
}
