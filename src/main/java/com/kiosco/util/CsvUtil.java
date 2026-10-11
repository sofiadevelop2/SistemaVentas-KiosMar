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
 * <ul>
 *   <li><b>Inyección de fórmulas</b>: Excel ejecuta una celda que empieza con
 *       {@code = + - @} (o tabulación) al abrir el archivo; por ejemplo, un cliente o
 *       producto llamado {@code =HYPERLINK(...)}. Esas celdas se prefijan con
 *       {@code '} para que se lean como texto.</li>
 *   <li><b>Codificación</b>: UTF-8 <b>con BOM</b> (marca de orden de bytes), que Excel
 *       necesita para mostrar bien las tildes al abrir el archivo con doble clic.</li>
 *   <li><b>Escapado</b>: comillas, separadores, saltos de línea y valores null se
 *       tratan de forma consistente.</li>
 * </ul>
 *
 * Los números negativos legítimos ({@code -1500.00}, {@code -1.234,56}) y los teléfonos
 * internacionales ({@code +54 376 4123456}) NO se prefijan, para que Excel los siga leyendo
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
     * saltos de línea y entre comillas si hace falta. {@code null} es celda vacía.
     *
     * Pasos: 1) convierte el valor a texto y cambia los saltos de línea por espacios (una celda
     * no debe partir la fila); 2) si empieza con {@code = @} o tabulación, con {@code +} sin ser un
     * teléfono internacional, o con {@code -} sin ser un número, le antepone {@code '}; 3) si contiene coma, punto y coma o comillas, la
     * encierra entre comillas y duplica las comillas internas, que es la forma de escaparlas en CSV.
     */
    public static String celda(Object valor) {
        if (valor == null) return "";
        String s = String.valueOf(valor).replace("\r", " ").replace("\n", " ");
        if (s.isEmpty()) return "";

        char primero = s.charAt(0);
        boolean peligrosa = primero == '=' || (primero == '+' && !TELEFONO_INTERNACIONAL.matcher(s.trim()).matches())
            || primero == '@' || primero == '\t'
            || (primero == '-' && !NUMERO_NEGATIVO.matcher(s.trim()).matches());
        if (peligrosa) s = "'" + s;

        boolean comillas = s.indexOf(SEPARADOR) >= 0 || s.indexOf(';') >= 0 || s.indexOf('"') >= 0;
        s = s.replace("\"", "\"\"");
        return comillas ? "\"" + s + "\"" : s;
    }

    /**
     * Una línea completa (con salto de línea final) a partir de sus valores, separados por
     * {@link #SEPARADOR}; cada valor pasa por {@link #celda(Object)}.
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
