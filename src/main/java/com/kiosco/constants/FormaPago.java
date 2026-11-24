package com.kiosco.constants;

import java.util.Map;

/**
 * Las palabras que se guardan para decir cómo se pagó algo.
 * Ejemplo: "EFECTIVO", "TRANSFERENCIA", "CUENTA_CORRIENTE" (que en pantalla se ve "Fiado").
 *
 * Acá están solo las palabras y cómo se ven. Qué hace cada forma (si entra a la caja, si suma
 * deuda) está en MedioPago.
 *
 * Una venta se puede pagar con varias formas a la vez: cada parte se guarda aparte.
 * Ejemplo: $1.000 en efectivo + $2.000 fiado.
 * Hay dos palabras más, que resumen cómo se pagó todo: CREDITO (no se pagó nada) y MIXTO (se
 * pagó de varias formas).
 */
public final class FormaPago {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private FormaPago() {}

    /** Efectivo: la plata entra (o sale) del cajón. */
    public static final String EFECTIVO         = "EFECTIVO";

    /** Transferencia o QR: no pasa por la caja. */
    public static final String TRANSFERENCIA    = "TRANSFERENCIA";

    /** Fiado: no entra plata; el cliente queda debiendo. */
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE";

    /** Solo en compras: no se pagó nada; se le debe todo al proveedor. */
    public static final String CREDITO          = "CREDITO";

    /**
     * Se pagó con más de una forma. Ejemplo: $1.000 en efectivo + $2.000 fiado → "Mixto".
     * En compras se guarda en la base. En ventas no se guarda: el Historial de Ventas lo
     * muestra cuando ve que la venta tiene pagos de varias formas.
     */
    public static final String MIXTO            = "MIXTO";

    /** Cómo se ven las dos palabras de compras. */
    private static final Map<String, String> ETIQUETAS_DE_COMPRAS = Map.of(
        CREDITO, "Crédito",
        MIXTO,   "Mixto");

    /**
     * Cómo se ve una forma de pago en pantalla.
     * Ejemplo: "CUENTA_CORRIENTE" → "Fiado"; "CREDITO" → "Crédito".
     * 1) Vacío → nada.
     * 2) Si es de MedioPago → su nombre ("Fiado").
     * 3) Si es de compras → "Crédito" o "Mixto".
     * 4) Si no la conoce → la palabra tal cual, así no se rompe nada.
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
