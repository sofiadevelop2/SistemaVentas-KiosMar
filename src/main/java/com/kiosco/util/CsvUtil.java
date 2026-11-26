package com.kiosco.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA archivos CSV (tablas en texto, separadas por comas) que se abren con Excel.
// Ej: fila("Coca 500", 1500) → "Coca 500,1500" y un salto de línea.
//
// Cuidados que tiene:
// - Fórmulas: si una celda empieza con = + - @, Excel la ejecuta como fórmula al abrir.
//   Ej: un cliente llamado "=HYPERLINK(...)". A esas se les pone ' adelante y quedan como texto.
//   Pero no se toca un negativo ("-1500,00") ni un teléfono ("+54 376 4123456").
// - Tildes: el archivo se guarda en UTF-8 con una marca al principio (BOM) que Excel necesita.
//
// Quién lo usa: las exportaciones: Reportes, Exportación y Reporte de Stock.
//
// PALABRAS QUE VAS A VER ACÁ
// - CSV: "valores separados por comas": una tabla escrita como texto.
// - celda: un valor de la tabla. fila: una línea entera.
// - comillas: si una celda tiene comas o saltos de línea, va entre comillas "...".
// - UTF-8: la forma de guardar texto con tildes y ñ.
// - BOM: 3 bytes al principio del archivo que le avisan a Excel que es UTF-8.
// - Object... valores: "cualquier cantidad de valores" (fila("a", 1, 2.5) vale).
// ═══════════════════════════════════════════════════════════════════════════════
public final class CsvUtil {

    // El separador de columnas (la coma). Si hiciera falta ";" para Excel en español, se cambia solo acá.
    public static final char SEPARADOR = ',';

    // La marca de 3 bytes al principio del archivo que le dice a Excel "esto es UTF-8".
    private static final byte[] BOM_UTF8 = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    // Reconoce un número negativo de verdad. Ejemplos: -5, -1500.00, -1.234,56.
    // Sirve para no confundirlo con un texto peligroso que empieza con "-".
    private static final Pattern NUMERO_NEGATIVO =
        Pattern.compile("^-(\\d+|\\d{1,3}([.,]\\d{3})+)([.,]\\d+)?$");

    // Reconoce un teléfono con "+". Ejemplo: "+54 376 4123456".
    // Con guiones ("+54-376-412") no entra, porque Excel sí lo calcularía como una resta.
    private static final Pattern TELEFONO_INTERNACIONAL = Pattern.compile("^\\+\\d[\\d\\s().]*$");

    private CsvUtil() {}

    // Prepara un valor para una celda del CSV.
    // Ejemplo: celda("=SUMA(A1)") → "'=SUMA(A1)"; celda("Coca, 500") → "\"Coca, 500\"".
    // 1) null → celda vacía. Los saltos de línea pasan a espacios (no deben partir la fila).
    // 2) Si empieza con = + - @ o tabulación (y no es teléfono ni negativo), le pone ' adelante.
    // 3) Si tiene coma, punto y coma o comillas, la encierra entre comillas y duplica las de adentro.
    public static String celda(Object valor) {
        // 1) Vacío y sin saltos de línea.
        if (valor == null) return "";
        String texto = String.valueOf(valor).replace("\r", " ").replace("\n", " ");
        if (texto.isEmpty()) return "";

        // 2) ¿Empieza como fórmula?
        char primero = texto.charAt(0);
        boolean peligrosa = primero == '=' || (primero == '+' && !TELEFONO_INTERNACIONAL.matcher(texto.trim()).matches())
            || primero == '@' || primero == '\t'
            || (primero == '-' && !NUMERO_NEGATIVO.matcher(texto.trim()).matches());
        if (peligrosa) texto = "'" + texto;

        // 3) ¿Necesita comillas?
        boolean comillas = texto.indexOf(SEPARADOR) >= 0 || texto.indexOf(';') >= 0 || texto.indexOf('"') >= 0;
        texto = texto.replace("\"", "\"\"");
        return comillas ? "\"" + texto + "\"" : texto;
    }

    // Una línea entera del CSV, con sus valores separados por comas y el salto de línea al final.
    // Ejemplo: fila("Coca", 2, 1500) → "Coca,2,1500\n". Cada valor pasa por celda.
    public static String fila(Object... valores) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < valores.length; i++) {
            if (i > 0) sb.append(SEPARADOR);
            sb.append(celda(valores[i]));
        }
        return sb.append('\n').toString();
    }

    // Guarda el texto en el archivo, con la marca BOM adelante para que Excel muestre bien las
    // tildes. Si el archivo ya existía, lo reemplaza.
    // Si no se puede escribir (carpeta que no existe, sin permiso, disco lleno), lanza un error.
    public static void escribir(Path destino, String contenido) throws IOException {
        byte[] cuerpo = contenido.getBytes(StandardCharsets.UTF_8);
        byte[] todo = new byte[BOM_UTF8.length + cuerpo.length];
        System.arraycopy(BOM_UTF8, 0, todo, 0, BOM_UTF8.length);
        System.arraycopy(cuerpo, 0, todo, BOM_UTF8.length, cuerpo.length);
        Files.write(destino, todo);
    }
}
