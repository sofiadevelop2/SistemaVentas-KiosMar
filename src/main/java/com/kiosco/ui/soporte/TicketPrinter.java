package com.kiosco.ui.soporte;

import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MANDA el ticket a la impresora (80 mm de ancho): primero abre la ventana de Windows para elegirla.
// El texto lo arma TicketTexto; esta clase solo imprime. La letra y el alto de renglón pueden
// necesitar un ajuste según la impresora real.
//
// Quién lo usa: TicketPreviewDialog.
//
// PALABRAS QUE VAS A VER ACÁ
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TicketPrinter {

    private static final Font FUENTE = new Font("Monospaced", Font.PLAIN, 9);
    // Alto de cada renglón, en puntos de impresión (1 punto = 1/72 de pulgada).
    private static final int ALTO_RENGLON = 11;

    private TicketPrinter() {}

    // Imprime el ticket en una hoja de 80 mm de ancho; el alto depende de las líneas (el rollo no
    // tiene largo fijo), con márgenes de 2 mm: todo entra en una página.
    // Ejemplo: un ticket de 30 líneas → una hoja de 80 mm × unos 140 mm.
    // 1) Armar la hoja del tamaño del ticket y cómo se dibuja cada línea.
    // 2) Abrir la ventana de Windows para elegir la impresora. Si se cancela, no imprime.
    // 3) Imprimir.
    // Devuelve true si imprimió y false si se canceló. Si no hay impresora o falla, da error.
    // Para tenerlo como archivo está "Guardar PDF" (TicketPdf), sin pasar por una impresora.
    public static boolean imprimirTexto(String texto) throws PrinterException {
        // 1) La hoja: 80 mm de ancho y el alto según las líneas.
        String[] lineas = texto.split("\n", -1);

        PrinterJob trabajo = PrinterJob.getPrinterJob();
        PageFormat formato = trabajo.defaultPage();
        Paper hoja = new Paper();
        double ancho = milimetrosAPuntos(80);
        double alto = milimetrosAPuntos(20) + lineas.length * ALTO_RENGLON;
        hoja.setSize(ancho, alto);
        hoja.setImageableArea(milimetrosAPuntos(2), milimetrosAPuntos(2),
            ancho - milimetrosAPuntos(4), alto - milimetrosAPuntos(4));
        formato.setPaper(hoja);

        trabajo.setPrintable((Graphics g, PageFormat pagina, int numeroDePagina) -> {
            if (numeroDePagina > 0) return Printable.NO_SUCH_PAGE;
            Graphics2D lienzo = (Graphics2D) g;
            lienzo.translate(pagina.getImageableX(), pagina.getImageableY());
            lienzo.setFont(FUENTE);
            int y = FUENTE.getSize();
            for (String linea : lineas) {
                lienzo.drawString(linea, 0, y);
                y += ALTO_RENGLON;
            }
            return Printable.PAGE_EXISTS;
        }, formato);

        // 2) Elegir la impresora.
        if (!trabajo.printDialog()) return false;
        // 3) Imprimir.
        trabajo.print();
        return true;
    }

    // 25,4 mm por pulgada y 72 puntos por pulgada.
    private static double milimetrosAPuntos(double milimetros) {
        return milimetros / 25.4 * 72.0;
    }
}
