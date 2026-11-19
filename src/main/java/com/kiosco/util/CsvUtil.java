package com.kiosco.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Armado y escritura de archivos CSV (valores separados por comas, legibles en Excel).
 * Punto único para las tres exportaciones (Reportes, Exportación / Backup y Reporte de
 * Stock), de modo que todas escapan igual:
 *
 * - Inyección de fórmulas: Excel ejecuta una celda que empieza con
 *   = + - @ (o tabulación) al abrir el archivo; por ejemplo, un cliente o
 *   producto llamado =HYPERLINK(...). Esas celdas se prefijan con
 *   ' para que se lean como texto.
 * - Codificación: UTF-8 con BOM (marca de orden de bytes), que Excel
 *   necesita para mostrar bien las tildes al abrir el archivo con doble clic.
 * - Escapado: comillas, separadores, saltos de línea y valores null se
 *   tratan de forma consistente.
 *
 * Los números negativos legítimos (-1500.00, -1.234,56) y los teléfonos
 * internacionales (+54 376 4123456) NO se prefijan, para que Excel los siga leyendo
 * como número o como teléfono.
 */
public final class CsvUtil {

    /** Separador de columnas. Un solo lugar para cambiarlo (p. ej. a ';' para Excel en español, que usa la coma como decimal). */
    public static final char SEPARADOR = ',';

    /** Los tres bytes iniciales que identifican al archivo como UTF-8 para Excel. */
    private static final byte[] BOM_UTF8 = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /**
     * Número con signo menos, con o sin separador de miles y decimales: -5, -1500.00, -1.234,56.
     * Sirve para distinguir un importe negativo legítimo de un texto que empieza con "-".
     */
    private static final Pattern NUMERO_NEGATIVO =
        Pattern.compile("^-(\\d+|\\d{1,3}([.,]\\d{3})+)([.,]\\d+)?$");

    /**
     * Teléfono internacional: "+" seguido de dígitos, espacios, paréntesis y puntos ("+54 376 4123456",
     * "+54 (376) 412-3456" no entra por el guion). Excel no lo interpreta como fórmula, así que se
     * deja sin el apóstrofe. El guion queda afuera a propósito: "+54-376-412" sí lo calcula como resta.
     */
    private static final Pattern TELEFONO_INTERNACIONAL = Pattern.compile("^\\+\\d[\\d\\s().]*$");

    private CsvUtil() {}

    /**
     * Una celda lista para insertar en una línea: sin fórmulas ejecutables, sin
     * saltos de línea y entre comillas si hace falta. null es celda vacía.
     *
     * Pasos: 1) convierte el valor a texto y cambia los saltos de línea por espacios (una celda
     * no debe partir la fila); 2) si empieza con = @ o tabulación, con + sin ser un
     * teléfono internacional, o con - sin ser un número, le antepone '; 3) si contiene coma, punto y coma o comillas, la
     * encierra entre comillas y duplica las comillas internas, que es la forma de escaparlas en CSV.
     */
    public static String celda(Object valor) {
        if (valor == null) return "";
        String texto = String.valueOf(valor).replace("\r", " ").replace("\n", " ");
        if (texto.isEmpty()) return "";

        char primero = texto.charAt(0);
        boolean peligrosa = primero == '=' || (primero == '+' && !TELEFONO_INTERNACIONAL.matcher(texto.trim()).matches())
            || primero == '@' || primero == '\t'
            || (primero == '-' && !NUMERO_NEGATIVO.matcher(texto.trim()).matches());
        if (peligrosa) texto = "'" + texto;

        boolean comillas = texto.indexOf(SEPARADOR) >= 0 || texto.indexOf(';') >= 0 || texto.indexOf('"') >= 0;
        texto = texto.replace("\"", "\"\"");
        return comillas ? "\"" + texto + "\"" : texto;
    }

    /**
     * Una línea completa (con salto de línea final) a partir de sus valores, separados por
     * SEPARADOR; cada valor pasa por celda(Object).
     */
    public static String fila(Object... valores) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < valores.length; i++) {
            if (i > 0) sb.append(SEPARADOR);
            sb.append(celda(valores[i]));
        }
        return sb.append('\n').toString();
    }

    /**
     * Escribe el contenido en UTF-8 con BOM (para que Excel respete las tildes). Reemplaza el
     * archivo si ya existía.
     *
     * @throws IOException si no se puede escribir en el destino (carpeta inexistente, sin permisos, disco lleno)
     */
    public static void escribir(Path destino, String contenido) throws IOException {
        byte[] cuerpo = contenido.getBytes(StandardCharsets.UTF_8);
        byte[] todo = new byte[BOM_UTF8.length + cuerpo.length];
        System.arraycopy(BOM_UTF8, 0, todo, 0, BOM_UTF8.length);
        System.arraycopy(cuerpo, 0, todo, BOM_UTF8.length, cuerpo.length);
        Files.write(destino, todo);
    }
}
