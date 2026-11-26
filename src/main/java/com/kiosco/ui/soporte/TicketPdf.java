package com.kiosco.ui.soporte;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Guarda el ticket como un archivo PDF, sin pasar por ninguna impresora.
// Ejemplo: guardar(textoDelTicket, "Ticket V-00001065.pdf") → un PDF de 80 mm de ancho con el
// mismo texto que se ve en pantalla.
//
// El PDF se arma a mano (es un formato de texto con reglas fijas), así no hace falta otra
// librería: una página del ancho del rollo, letra Courier (de ancho fijo, para que las columnas
// queden alineadas) y una línea del PDF por cada línea del ticket.
//
// Quién lo usa: TicketPreviewDialog.
//
// PALABRAS QUE VAS A VER ACÁ
// - List: una lista de cosas, en orden.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TicketPdf {

    // Tamaño de la letra, en puntos: con 8, entran las 42 letras de una línea en 80 mm.
    private static final int LETRA = 8;
    // Alto de cada renglón, en puntos.
    private static final int RENGLON = 10;
    // Margen de cada lado: 3 mm.
    private static final double MARGEN = milimetrosAPuntos(3);

    private TicketPdf() {}

    // Guarda el ticket como PDF en ese archivo (si ya existía, lo reemplaza).
    // 1) Arma el PDF con el texto.
    // 2) Lo escribe en el archivo.
    // Si no se puede escribir (carpeta sin permiso, disco lleno), lanza un error.
    public static void guardar(String texto, Path destino) throws IOException {
        // 1) Armar el PDF.
        byte[] pdf = armar(texto);
        // 2) Escribirlo.
        Files.write(destino, pdf);
    }

    // Arma el PDF del ticket.
    // 1) La página: 80 mm de ancho y el alto según la cantidad de líneas.
    // 2) El contenido: cada línea del ticket, de arriba hacia abajo.
    // 3) Las partes del PDF (catálogo, páginas, página, letra y contenido) y, al final, el índice
    //    con dónde empieza cada parte (el lector de PDF lo necesita para abrirlo).
    static byte[] armar(String texto) {
        String[] lineas = texto.split("\n", -1);

        // 1) La página.
        double ancho = milimetrosAPuntos(80);
        double alto = 2 * MARGEN + (lineas.length + 1) * RENGLON;

        // 2) El contenido: "BT" empieza el texto, "Tf" elige la letra, "Td" baja un renglón y
        //    "Tj" escribe la línea; "ET" termina el texto.
        StringBuilder contenido = new StringBuilder();
        contenido.append("BT\n/F1 ").append(LETRA).append(" Tf\n")
            .append(numero(MARGEN)).append(' ').append(numero(alto - MARGEN - LETRA)).append(" Td\n");
        for (int i = 0; i < lineas.length; i++) {
            if (i > 0) contenido.append("0 -").append(RENGLON).append(" Td\n");
            contenido.append('(').append(escapar(lineas[i])).append(") Tj\n");
        }
        contenido.append("ET\n");
        byte[] bytesContenido = contenido.toString().getBytes(StandardCharsets.ISO_8859_1);

        // 3) Las partes del PDF, numeradas del 1 al 5.
        List<String> partes = new ArrayList<>();
        partes.add("<< /Type /Catalog /Pages 2 0 R >>");
        partes.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>");
        partes.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + numero(ancho) + " " + numero(alto) + "]"
            + " /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>");
        partes.add("<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>");

        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        List<Integer> dondeEmpieza = new ArrayList<>();
        escribir(salida, "%PDF-1.4\n");
        for (int i = 0; i < partes.size(); i++) {
            dondeEmpieza.add(salida.size());
            escribir(salida, (i + 1) + " 0 obj\n" + partes.get(i) + "\nendobj\n");
        }
        dondeEmpieza.add(salida.size());
        escribir(salida, "5 0 obj\n<< /Length " + bytesContenido.length + " >>\nstream\n");
        salida.write(bytesContenido, 0, bytesContenido.length);
        escribir(salida, "endstream\nendobj\n");

        // El índice: dónde empieza cada parte, contado en bytes desde el principio del archivo.
        int inicioIndice = salida.size();
        StringBuilder indice = new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
        for (int posicion : dondeEmpieza) indice.append(String.format("%010d 00000 n \n", posicion));
        indice.append("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n").append(inicioIndice).append("\n%%EOF\n");
        escribir(salida, indice.toString());
        return salida.toByteArray();
    }

    // Deja una línea lista para el PDF: los paréntesis y la barra invertida llevan una barra
    // adelante, y las letras que la fuente no tiene se cambian por "?". Las tildes y la ñ sí van.
    // Ejemplo: "Total (con IVA)" → "Total \(con IVA\)".
    private static String escapar(String linea) {
        StringBuilder resultado = new StringBuilder();
        for (char letra : linea.toCharArray()) {
            if (letra == '(' || letra == ')' || letra == '\\') resultado.append('\\').append(letra);
            else if (letra == '\r') continue;
            else if (letra < 32 || letra > 255) resultado.append('?');
            else resultado.append(letra);
        }
        return resultado.toString();
    }

    // Escribe el texto en el PDF, letra por letra (un byte cada una).
    private static void escribir(ByteArrayOutputStream salida, String texto) {
        byte[] bytes = texto.getBytes(StandardCharsets.ISO_8859_1);
        salida.write(bytes, 0, bytes.length);
    }

    // Un número con 2 decimales y punto (como lo pide el PDF). Ejemplo: 226.771 → "226.77".
    private static String numero(double valor) {
        return String.format(java.util.Locale.ROOT, "%.2f", valor);
    }

    // 25,4 mm por pulgada y 72 puntos por pulgada.
    private static double milimetrosAPuntos(double milimetros) {
        return milimetros / 25.4 * 72.0;
    }
}
