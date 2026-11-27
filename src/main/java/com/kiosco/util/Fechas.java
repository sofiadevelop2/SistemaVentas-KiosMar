package com.kiosco.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

// LEE las fechas que se escriben en los filtros, como en Argentina: día/mes/año.
// Quién lo usa: las pantallas con filtros de fecha (historiales, reportes, exportación).

public final class Fechas {

    private Fechas() {}

    // Los moldes de fecha ("d/M/uuuu") y de fecha con hora ("d/M/uuuu H:mm").
    // STRICT = estricto, rechaza fechas que no existen. Se usa "uuuu" (año) porque con STRICT
    // "yyyy" pediría además la era (antes o después de Cristo).
    private static final DateTimeFormatter FECHA =
        DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FECHA_HORA =
        DateTimeFormatter.ofPattern("d/M/uuuu H:mm").withResolverStyle(ResolverStyle.STRICT);

    // Ejemplos que se muestran en los mensajes de error.
    public static final String EJEMPLO_FECHA = "1/10/2026";
    public static final String EJEMPLO_FECHA_HORA = "1/10/2026 8:30";

    // Convierte el texto en una fecha.
    // Ej: leerFecha("1/10/2026") → 1 de octubre de 2026.
    // Si no es una fecha válida: error "Fecha inválida... Escribila como 1/10/2026".
    public static LocalDate leerFecha(String texto) {
        try {
            return LocalDate.parse(normalizar(texto), FECHA);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("Fecha inválida: \"" + (texto == null ? "" : texto.trim())
                + "\". Escribila como " + EJEMPLO_FECHA + ".");
        }
    }

    // Convierte el texto en fecha y hora.
    // Si no es válida: error con el ej "1/10/2026 8:30".
    public static LocalDateTime leerFechaHora(String texto) {
        try {
            return LocalDateTime.parse(normalizar(texto), FECHA_HORA);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("Fecha y hora inválidas: \"" + (texto == null ? "" : texto.trim())
                + "\". Escribilas como " + EJEMPLO_FECHA_HORA + ".");
        }
    }

    // Limpia el texto antes de leerlo: saca espacios de más y cambia "-" por "/".
    private static String normalizar(String texto) {
        return texto.trim().replaceAll("\\s+", " ").replace('-', '/');
    }
}
