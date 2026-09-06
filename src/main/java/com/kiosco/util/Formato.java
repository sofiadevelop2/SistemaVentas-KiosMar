package com.kiosco.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Cómo se escribe un importe en todo el sistema.
 *
 * Antes había cinco formas conviviendo: {@code String.format("%.2f")} ×22,
 * {@code ("$%.2f")} ×9, {@code ("%,.2f")} ×3, {@code ("$%,.2f")} ×1 y
 * concatenación {@code "$ " +} ×4. El mismo importe se veía {@code $1234.50}
 * en caja y {@code $1.234,50} en compras: sólo una pantalla usaba separador de
 * miles.
 *
 * La configuración regional se fija explícitamente en es-AR en vez de usar la
 * del sistema operativo. {@code String.format("%,.2f")} toma la del equipo, así
 * que el mismo build mostraba separadores distintos según dónde corriera —y la
 * máquina de este kiosco justamente tiene la zona horaria mal configurada, que
 * es el mismo tipo de dependencia del entorno.
 */
public final class Formato {

    private static final DecimalFormat MONEDA =
        new DecimalFormat("#,##0.00", new DecimalFormatSymbols(new Locale("es", "AR")));

    private Formato() {}

    /**
     * Importe con símbolo y separador de miles: {@code $1.234,50}.
     *
     * Un null se escribe como {@code $0,00}: en las pantallas de caja y cuenta
     * corriente hay columnas que vienen vacías hasta que el turno se cierra, y
     * mostrar "null" donde va plata es peor que mostrar cero.
     */
    public static String moneda(BigDecimal valor) {
        return "$" + MONEDA.format(valor == null ? BigDecimal.ZERO : valor);
    }

    /** Igual que {@link #moneda(BigDecimal)} para los importes que llegan como double. */
    public static String moneda(double valor) {
        return "$" + MONEDA.format(valor);
    }

    /** Sólo el número, sin símbolo: para cuando el "$" ya está puesto aparte. */
    public static String numero(BigDecimal valor) {
        return MONEDA.format(valor == null ? BigDecimal.ZERO : valor);
    }
}
