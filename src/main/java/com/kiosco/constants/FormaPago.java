package com.kiosco.constants;

import java.util.Map;

/**
 * Acá están SOLO las palabras EFEC", "TRANS", "CC" ("Fiado"), CREDITO (deuda al
 * prov) y MIXTO.
 * Qué HACE está en MedioPago.
 */

public final class FormaPago {

    /** Esta clase solo guarda palabras: no se crean objetos. */
    private FormaPago() {
    }

    /** entra (o sale) del cajón. */
    public static final String EFECTIVO = "EFECTIVO";

    /** NO pasa por la caja. */
    public static final String TRANSFERENCIA = "TRANSFERENCIA";

    /** el cliente queda debiendo. */
    public static final String CUENTA_CORRIENTE = "CUENTA_CORRIENTE";

    /** no se pagó, debe al proveedor. */
    public static final String CREDITO = "CREDITO";

    /** se pagó con más de una forma. */
    public static final String MIXTO = "MIXTO";

    /** Cómo se ven las dos palabras de compras. */
    private static final Map<String, String> ETIQUETAS_DE_COMPRAS = Map.of(
            CREDITO, "Crédito",
            MIXTO, "Mixto");

    /**
     * Cómo se ve una forma de pago en pantalla.
     * Ej: "CUENTA_CORRIENTE" → "Fiado"; "CREDITO" → "Crédito".
     * 1) Vacío → nada.
     * 2) Si es de MedioPago → su nombre ("Fiado").
     * 3) Si es de compras → "Crédito" o "Mixto".
     * 4) Si no la conoce → la palabra tal cual, así no se rompe nada.
     */
    public static String etiqueta(String forma) {
        // 1) Vacío.
        if (forma == null)
            return "";
        // 2) Medio de pago.
        MedioPago medio = MedioPago.desdeCodigo(forma);
        if (medio != null)
            return medio.getEtiqueta();
        // 3) y 4) Código de compras, o desconocido tal cual.
        return ETIQUETAS_DE_COMPRAS.getOrDefault(forma, forma);
    }
}