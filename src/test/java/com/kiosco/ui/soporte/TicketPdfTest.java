package com.kiosco.ui.soporte;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

/** Pruebas del PDF del ticket: que tenga la forma de un PDF y que lleve el texto. */
public class TicketPdfTest {

    @Test
    public void armar_esUnPdfConElTexto() {
        byte[] pdf = TicketPdf.armar("KiosMar\nTicket: V-00000001\nTOTAL: $1.500,00 (Señal)");
        String contenido = new String(pdf, StandardCharsets.ISO_8859_1);
        assertTrue(contenido.startsWith("%PDF-1.4"));
        assertTrue(contenido.trim().endsWith("%%EOF"));
        assertTrue(contenido.contains("(Ticket: V-00000001) Tj"));
        // Los paréntesis van con una barra adelante y la ñ queda.
        assertTrue(contenido, contenido.contains("$1.500,00 \\(Señal\\)"));
    }

    @Test
    public void armar_elIndiceApuntaAlComienzoDeCadaParte() {
        byte[] pdf = TicketPdf.armar("Hola");
        String contenido = new String(pdf, StandardCharsets.ISO_8859_1);
        int xref = contenido.indexOf("xref\n");
        String[] filas = contenido.substring(xref).split("\n");
        for (int parte = 1; parte <= 5; parte++) {
            int posicion = Integer.parseInt(filas[2 + parte].substring(0, 10));
            assertTrue(contenido.startsWith(parte + " 0 obj", posicion));
        }
    }
}
