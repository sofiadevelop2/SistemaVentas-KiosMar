package com.kiosco.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Revisa que un importe esté bien ANTES de guardarlo, y calcula porcentajes.
// Ej: validar(10.555, "El monto", false) → error "El monto admite hasta 2 decimales."
// Ej: porcentaje(1234.56, 10) → 123.46
//
// Los máximos salen del tamaño de las columnas de la base: importes hasta 9.999.999.999,99 y
// precios hasta 99.999.999,99. Si no se revisara, la base redondearía en silencio o daría un
// error técnico.
//
// Quién lo usa: los services (ventas, compras, caja, fiado...). Los mensajes se muestran tal cual.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: número exacto para la plata. (double no sirve: 0,1 + 0,2 no da 0,3 exacto.)
// - signum(): el signo del número: -1 negativo, 0 cero, 1 positivo.
// - scale(): cuántos decimales tiene. Ej: 10.55 → 2.
// - stripTrailingZeros(): saca los ceros del final. Ej: 10.50 → 10.5.
// - compareTo: comparar dos BigDecimal. a.compareTo(b) > 0 = "a es mayor que b".
// - RoundingMode.HALF_UP: redondeo común (0,5 sube).
// - throw new IllegalArgumentException("..."): cortar con un mensaje para el usuario ("dato mal cargado").
// ═══════════════════════════════════════════════════════════════════════════════
public final class Montos {

    // ─── Los máximos ───

    // El importe más grande que entra en la base: 9.999.999.999,99.
    public static final BigDecimal MAXIMO = new BigDecimal("9999999999.99");
    // El precio más grande de un producto: 99.999.999,99.
    public static final BigDecimal MAXIMO_PRECIO = new BigDecimal("99999999.99");

    private static final BigDecimal CIEN = new BigDecimal("100");

    // Nadie crea objetos de esta clase: se usa directo, Montos.validar(...).
    private Montos() {}

    // ─── Cuentas ───

    // El porcentaje de un monto, redondeado a centavos (0,5 sube).
    // Ejemplo: porcentaje(1234.56, 10) → 123.46.
    public static BigDecimal porcentaje(BigDecimal monto, BigDecimal porcentaje) {
        return monto.multiply(porcentaje).divide(CIEN, 2, RoundingMode.HALF_UP);
    }

    // ─── Revisar un importe ───

    // Revisa un importe. Si algo está mal, lanza un error con el motivo, listo para mostrar.
    // Ejemplo: validar(null, "El monto", false) → "El monto es obligatorio."
    // 1) Obligatorio.
    // 2) No negativo.
    // 3) Si permiteCero es false, tampoco cero (un pago de $0 no tiene sentido).
    // 4) Hasta 2 decimales y no más del máximo.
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

    // Revisa solo los decimales y el máximo. Ejemplo: 0.001 → error; 10.50 → bien.
    // 1) null se deja pasar (eso lo revisa "obligatorio").
    // 2) Hasta 2 decimales (10.5000 vale, porque los ceros del final no cuentan).
    // 3) No más del máximo (MAXIMO para importes, MAXIMO_PRECIO para precios).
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
