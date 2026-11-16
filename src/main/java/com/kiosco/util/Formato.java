package com.kiosco.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Formato único para escribir importes en todo el sistema, de modo que el mismo monto
 * se vea igual en todas las pantallas (por ejemplo {@code $1.234,50}): punto para los miles,
 * coma para los decimales y siempre dos decimales, como se escribe en Argentina.
 *
 * Es sólo presentación: convierte un importe en texto para mostrarlo. Los cálculos se hacen con
 * {@code BigDecimal} (números decimales exactos, sin los errores de redondeo de {@code double}) y
 * nunca sobre el texto formateado.
 *
 * La configuración regional se fija explícitamente en es-AR en vez de usar la del
 * sistema operativo, porque {@code String.format("%,.2f")} toma la del equipo y los
 * separadores cambiarían según dónde corra el programa.
 */
public final class Formato {

    // Patrón "#,##0.00" con símbolos es-AR. DecimalFormat no es seguro para uso simultáneo desde varios
    // hilos: esta instancia compartida conviene usarla sólo desde el hilo de la interfaz.
    private static final DecimalFormat MONEDA =
        new DecimalFormat("#,##0.00", new DecimalFormatSymbols(new Locale("es", "AR")));

    private Formato() {}

    /**
     * Importe con símbolo y separador de miles: {@code $1.234,50}.
     *
     * Un null se escribe como {@code $0,00}: en las pantallas de caja y cuenta corriente
     * hay columnas que vienen vacías hasta que el turno se cierra, y mostrar "null"
     * donde va plata es peor que mostrar cero.
     * <p>Un negativo lleva el signo antes del símbolo, como se escribe en Argentina:
     * {@code -$500,00} y no {@code $-500,00} (diagnóstico R2-03).
     */
    public static String moneda(BigDecimal valor) {
        BigDecimal v = valor == null ? BigDecimal.ZERO : valor;
        return (v.signum() < 0 ? "-$" : "$") + MONEDA.format(v.abs());
    }

    /**
     * Igual que {@link #moneda(BigDecimal)} para los importes que llegan como double (por ejemplo,
     * valores que devuelve una consulta de suma). Prefiera {@code BigDecimal} para calcular.
     */
    public static String moneda(double valor) {
        return (valor < 0 ? "-$" : "$") + MONEDA.format(Math.abs(valor));
    }

    /**
     * Convierte un importe escrito por el usuario en un {@code BigDecimal}. Acepta coma o punto
     * como separador decimal ("1500,50" y "1500.50"), y el formato argentino con punto de miles
     * ("1.500,50"). Sin coma, los puntos son de miles si separan grupos de 3 cifras ("1.500" =
     * 1500, "12.500.000"), como se escribe en Argentina; si no, el punto es decimal ("1.5" = 1,5
     * y "1500.50" = 1500,50). Así, si a un "1.500,00" que completó el sistema se le borra el ",00",
     * sigue siendo mil quinientos y no un peso con cincuenta.
     *
     * @throws NumberFormatException si el texto está vacío o no es un número
     */
    public static BigDecimal parsearImporte(String texto) {
        if (texto == null) throw new NumberFormatException("importe vacío");
        String t = texto.trim().replace(" ", "");
        if (t.isEmpty()) throw new NumberFormatException("importe vacío");
        if (t.contains(",")) {
            t = t.replace(".", "").replace(",", ".");   // 1.500,50 -> 1500.50
        } else if (t.matches("-?\\d{1,3}(\\.\\d{3})+")) {
            t = t.replace(".", "");                     // 1.500 -> 1500 (punto de miles)
        }
        return new BigDecimal(t);
    }

    /**
     * Igual que {@link #parsearImporte}, pero un texto vacío o que no es un número da cero.
     * Lo usan las pantallas de cobro para recalcular los totales mientras se tipea.
     */
    public static BigDecimal importeOCero(String texto) {
        try {
            return parsearImporte(texto);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** Sólo el número, sin símbolo: para cuando el "$" ya está puesto aparte. */
    public static String numero(BigDecimal valor) {
        return MONEDA.format(valor == null ? BigDecimal.ZERO : valor);
    }

    /**
     * Texto de usuario (nombre de cliente, producto, etc.) listo para meter dentro de un
     * {@code <html>...</html>} de un JLabel, sin que rompa el markup. Un null se devuelve como texto vacío.
     *
     * Swing renderiza cualquier JLabel que empiece con {@code <html>} con su propio
     * HTMLEditorKit (HTML 3.2, sin JavaScript), por lo que no se ejecuta script. Pero un
     * nombre con {@code <img src=...>} sigue siendo HTML real para ese kit: dispara una
     * petición de red a la URL indicada y cualquier otra etiqueta rompe el diseño. Por eso
     * se escapan los 5 caracteres de las entidades HTML estándar, en el orden que evita
     * escapar dos veces el {@code &} de las entidades que este método mismo genera.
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
