package com.kiosco.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Muestra los importes siempre igual en todas las pantallas, como en Argentina.
 * Ejemplo: 1234.5 → "$1.234,50" (punto en los miles, coma en los decimales, siempre 2 decimales).
 *
 * Mapa del archivo:
 * - moneda: el importe con "$". numero: sin "$".
 * - parsearImporte / importeOCero: al revés, de lo que escribió el usuario a número.
 * - htmlSeguro: un texto del usuario listo para mostrar en una etiqueta con HTML.
 *
 * Es solo para mostrar: las cuentas se hacen con BigDecimal (decimales exactos), nunca con el
 * texto. Se fija "es-AR" a mano para que se vea igual en cualquier PC.
 */
public final class Formato {

    /**
     * El molde "#,##0.00" con los símbolos de Argentina. Ejemplo: 1234.5 → "1.234,50".
     * Conviene usarlo solo desde la pantalla (no es seguro si dos hilos lo usan a la vez).
     */
    private static final DecimalFormat MONEDA =
        new DecimalFormat("#,##0.00", new DecimalFormatSymbols(Locale.forLanguageTag("es-AR")));

    private Formato() {}

    /**
     * El importe con "$". Ejemplos: 1234.5 → "$1.234,50"; -500 → "-$500,00"; null → "$0,00".
     * null se muestra como cero porque hay columnas vacías hasta que se cierra el turno, y es
     * mejor ver $0,00 que "null".
     */
    public static String moneda(BigDecimal valor) {
        BigDecimal importe = valor == null ? BigDecimal.ZERO : valor;
        return (importe.signum() < 0 ? "-$" : "$") + MONEDA.format(importe.abs());
    }

    /**
     * Lo mismo, para un número que viene como double (por ejemplo, una suma de la base).
     * Para hacer cuentas, mejor BigDecimal.
     */
    public static String moneda(double valor) {
        return (valor < 0 ? "-$" : "$") + MONEDA.format(Math.abs(valor));
    }

    /**
     * Pasa a número lo que escribió el usuario.
     * Ejemplos: "1500,50" → 1500.50; "1500.50" → 1500.50; "1.500,50" → 1500.50; "1.500" → 1500;
     * "1.5" → 1.5.
     * 1) Vacío → error.
     * 2) Con coma: los puntos son de miles y la coma es el decimal.
     * 3) Sin coma: si los puntos separan grupos de 3 cifras, son de miles; si no, es el decimal.
     * Así, si alguien borra el ",00" de "1.500,00", sigue siendo mil quinientos.
     * Si no es un número, lanza NumberFormatException.
     */
    public static BigDecimal parsearImporte(String texto) {
        // 1) Vacío.
        if (texto == null) throw new NumberFormatException("importe vacío");
        String limpio = texto.trim().replace(" ", "");
        if (limpio.isEmpty()) throw new NumberFormatException("importe vacío");
        // 2) y 3) ¿Con coma o sin coma?
        if (limpio.contains(",")) {
            limpio = limpio.replace(".", "").replace(",", ".");   // 1.500,50 -> 1500.50
        } else if (limpio.matches("-?\\d{1,3}(\\.\\d{3})+")) {
            limpio = limpio.replace(".", "");                     // 1.500 -> 1500 (punto de miles)
        }
        return new BigDecimal(limpio);
    }

    /**
     * Igual que parsearImporte, pero si el texto está vacío o no es un número, da cero.
     * Ejemplo: importeOCero("abc") → 0. Lo usan las pantallas de cobro mientras se tipea.
     */
    public static BigDecimal importeOCero(String texto) {
        try {
            return parsearImporte(texto);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** Solo el número, sin "$". Ejemplo: 1234.5 → "1.234,50". */
    public static String numero(BigDecimal valor) {
        return MONEDA.format(valor == null ? BigDecimal.ZERO : valor);
    }

    /**
     * Deja un texto del usuario listo para mostrarlo dentro de una etiqueta con HTML.
     * Ejemplo: "Kiosco <Juan>" → "Kiosco &lt;Juan&gt;"; null → "".
     * ¿Por qué? Swing lee como HTML una etiqueta que empieza con <html>. Si un cliente se llamara
     * "<img src=...>", Swing intentaría bajar esa imagen de internet o se rompería el diseño.
     * Se cambian los 5 caracteres especiales (& < > " '), primero el &, para no cambiarlo dos veces.
     */
    public static String htmlSeguro(String texto) {
        if (texto == null) return "";
        return texto
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }
}
