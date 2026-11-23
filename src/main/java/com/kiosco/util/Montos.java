package com.kiosco.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Revisa que un importe sea válido antes de guardarlo.
 * Ejemplo: validar(new BigDecimal("10.555"), "El monto", false) → error "El monto admite hasta 2 decimales."
 *
 * Mapa del archivo:
 * - validar: obligatorio, no negativo, no cero (si se pide), 2 decimales y no más del máximo.
 * - validarEscalaYMaximo: solo los decimales y el máximo.
 * - porcentaje: el % de un monto, redondeado a centavos.
 *
 * Los máximos salen de las columnas de la base: DECIMAL(12,2) para importes (hasta
 * 9.999.999.999,99) y DECIMAL(10,2) para precios. Si no se revisara, la base redondearía en
 * silencio o daría un error técnico.
 * Los importes son BigDecimal y no double porque double se equivoca con los decimales
 * (0,1 + 0,2 no da 0,3 exacto). Lo usan los services; los mensajes se muestran tal cual.
 */
public final class Montos {

    /** El importe más grande que entra en la base: 9.999.999.999,99. */
    public static final BigDecimal MAXIMO = new BigDecimal("9999999999.99");
    /** El precio más grande de un producto: 99.999.999,99. */
    public static final BigDecimal MAXIMO_PRECIO = new BigDecimal("99999999.99");

    private static final BigDecimal CIEN = new BigDecimal("100");

    private Montos() {}

    /**
     * El porcentaje de un monto, redondeado a centavos (0,5 sube).
     * Ejemplo: porcentaje(1234.56, 10) → 123.46.
     */
    public static BigDecimal porcentaje(BigDecimal monto, BigDecimal porcentaje) {
        return monto.multiply(porcentaje).divide(CIEN, 2, RoundingMode.HALF_UP);
    }

    /**
     * Revisa un importe. Si algo está mal, lanza un error con el motivo, listo para mostrar.
     * Ejemplo: validar(null, "El monto", false) → "El monto es obligatorio."
     * 1) Obligatorio.
     * 2) No negativo.
     * 3) Si permiteCero es false, tampoco cero (un pago de $0 no tiene sentido).
     * 4) Hasta 2 decimales y no más del máximo.
     */
    public static void validar(BigDecimal monto, String nombre, boolean permiteCero) {
        // 1) Obligatorio.
        if (monto == null)
            throw new IllegalArgumentException(nombre + " es obligatorio.");
        // 2) No negativo.
        if (monto.signum() < 0)
            throw new IllegalArgumentException(nombre + " no puede ser negativo.");
        // 3) ¿Puede ser cero?
        if (!permiteCero && monto.signum() == 0)
            throw new IllegalArgumentException(nombre + " debe ser mayor a $0.");
        // 4) Decimales y máximo.
        validarEscalaYMaximo(monto, nombre, MAXIMO);
    }

    /**
     * Revisa solo los decimales y el máximo. Ejemplo: 0.001 → error; 10.50 → bien.
     * 1) null se deja pasar (eso lo revisa "obligatorio").
     * 2) Hasta 2 decimales (10.5000 vale, porque los ceros del final no cuentan).
     * 3) No más del máximo (MAXIMO para importes, MAXIMO_PRECIO para precios).
     */
    public static void validarEscalaYMaximo(BigDecimal monto, String nombre, BigDecimal maximo) {
        // 1) null pasa.
        if (monto == null) return;
        // 2) Decimales (los ceros del final no cuentan).
        if (monto.signum() != 0 && monto.stripTrailingZeros().scale() > 2)
            throw new IllegalArgumentException(nombre + " admite hasta 2 decimales.");
        // 3) Máximo.
        if (monto.compareTo(maximo) > 0)
            throw new IllegalArgumentException(
                nombre + " supera el máximo permitido ($" + Formato.numero(maximo) + ").");
    }
}
