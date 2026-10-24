package com.kiosco.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * Lee las fechas que se tipean en los filtros, como se escriben en Argentina: día, mes y año,
 * con uno o dos dígitos ({@code 1/10/2026} o {@code 01/10/2026}) y con barra o guion. Antes
 * los filtros exigían {@code 01/10/2026} y rechazaban (o, en Cuentas Corrientes, ignoraban
 * sin avisar) la forma habitual.
 *
 * <p>La validación es estricta: una fecha que no existe, como 31/02/2026, no se acepta.</p>
 */
public final class Fechas {

    private Fechas() {}

    // "uuuu" (año) y no "yyyy" (año de la era): con ResolverStyle.STRICT, "yyyy" exige la era.
    private static final DateTimeFormatter FECHA =
        DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FECHA_HORA =
        DateTimeFormatter.ofPattern("d/M/uuuu H:mm").withResolverStyle(ResolverStyle.STRICT);

    /** Ejemplo para los mensajes de error. */
    public static final String EJEMPLO_FECHA = "1/10/2026";
    public static final String EJEMPLO_FECHA_HORA = "1/10/2026 8:30";

    /**
     * @throws IllegalArgumentException si el texto no es una fecha válida (el mensaje trae un ejemplo)
     */
    public static LocalDate leerFecha(String texto) {
        try {
            return LocalDate.parse(normalizar(texto), FECHA);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("Fecha inválida: \"" + (texto == null ? "" : texto.trim())
                + "\". Escribila como " + EJEMPLO_FECHA + ".");
        }
    }

    /**
     * @throws IllegalArgumentException si el texto no es una fecha y hora válida (el mensaje trae un ejemplo)
     */
    public static LocalDateTime leerFechaHora(String texto) {
        try {
            return LocalDateTime.parse(normalizar(texto), FECHA_HORA);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("Fecha y hora inválidas: \"" + (texto == null ? "" : texto.trim())
                + "\". Escribilas como " + EJEMPLO_FECHA_HORA + ".");
        }
    }

    /** Recorta espacios, junta los repetidos y acepta guion como separador de la fecha. */
    private static String normalizar(String texto) {
        return texto.trim().replaceAll("\\s+", " ").replace('-', '/');
    }
}
