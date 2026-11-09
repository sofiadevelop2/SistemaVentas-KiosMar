package com.kiosco.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Validación común de importes que llegan a los services (capa de lógica de negocio):
 * rechaza más de 2 decimales (que se redondearían en silencio al guardar) y valores que
 * no entran en la columna de la base, evitando mostrar al usuario un error técnico de Hibernate.
 *
 * Los topes salen de las columnas: DECIMAL(12,2) para importes (saldos, pagos, totales) y
 * DECIMAL(10,2) para precios de producto. {@code DECIMAL(12,2)} significa 12 dígitos en total,
 * 2 de ellos decimales: el mayor valor posible es 9.999.999.999,99.
 *
 * Los importes son {@code BigDecimal} (decimal exacto) y no {@code double}, porque este último
 * comete errores de representación (0,1 + 0,2 no da exactamente 0,3) que en plata no se aceptan.
 * La validación vive en el service y no sólo en la pantalla, para que valga sin importar desde dónde
 * se llame. La usan los services de caja, compras, cuenta corriente, cuentas a pagar, productos y ventas.
 * Los mensajes de error están pensados para mostrarse tal cual al usuario.
 */
public final class Montos {

    /** Techo de un importe: DECIMAL(12,2). */
    public static final BigDecimal MAXIMO = new BigDecimal("9999999999.99");
    /** Techo de un precio de producto: DECIMAL(10,2). */
    public static final BigDecimal MAXIMO_PRECIO = new BigDecimal("99999999.99");

    private static final BigDecimal CIEN = new BigDecimal("100");

    private Montos() {}

    /**
     * El porcentaje de un monto, redondeado a centavos como cualquier importe ("de escuela":
     * 0,5 sube). Ejemplo: el 10 % de $1.234,56 es $123,46.
     */
    public static BigDecimal porcentaje(BigDecimal monto, BigDecimal porcentaje) {
        return monto.multiply(porcentaje).divide(CIEN, 2, RoundingMode.HALF_UP);
    }

    /**
     * Obligatorio, no negativo, (opcionalmente) mayor a cero, hasta 2 decimales y dentro del techo.
     *
     * @param nombre      cómo se llama el dato en el mensaje de error (p. ej. "El monto")
     * @param permiteCero si es {@code false}, el cero también se rechaza (un pago o ingreso de $0 no tiene sentido)
     * @throws IllegalArgumentException con el motivo, listo para mostrar al usuario
     */
    public static void validar(BigDecimal monto, String nombre, boolean permiteCero) {
        if (monto == null)
            throw new IllegalArgumentException(nombre + " es obligatorio.");
        if (monto.signum() < 0)
            throw new IllegalArgumentException(nombre + " no puede ser negativo.");
        if (!permiteCero && monto.signum() == 0)
            throw new IllegalArgumentException(nombre + " debe ser mayor a $0.");
        validarEscalaYMaximo(monto, nombre, MAXIMO);
    }

    /**
     * Sólo la escala y el techo, para sumarlo a validaciones de signo que el service ya tiene (y
     * cuyos mensajes no conviene cambiar). Un null se ignora: lo atrapa la validación de obligatorio.
     *
     * @param maximo techo permitido: {@link #MAXIMO} para importes o {@link #MAXIMO_PRECIO} para precios
     * @throws IllegalArgumentException si tiene más de 2 decimales o supera el máximo
     */
    public static void validarEscalaYMaximo(BigDecimal monto, String nombre, BigDecimal maximo) {
        if (monto == null) return;
        // stripTrailingZeros: "10.50" y "10.5000" son válidos; "0.001" no (se redondearía).
        if (monto.signum() != 0 && monto.stripTrailingZeros().scale() > 2)
            throw new IllegalArgumentException(nombre + " admite hasta 2 decimales.");
        if (monto.compareTo(maximo) > 0)
            throw new IllegalArgumentException(
                nombre + " supera el máximo permitido ($" + Formato.numero(maximo) + ").");
    }
}
