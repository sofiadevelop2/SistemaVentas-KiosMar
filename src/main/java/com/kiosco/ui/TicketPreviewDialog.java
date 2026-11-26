package com.kiosco.ui;

import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.TicketPdf;
import com.kiosco.ui.soporte.TicketPrinter;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.*;

import javax.swing.*;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Muestra el ticket en pantalla, con "Imprimir" (para la tickera) y "Guardar PDF".
// Ejemplo: después de cobrar se abre con el ticket de la venta V-00000124 → "Guardar PDF" →
// "Ticket V-00000124.pdf" y se abre para verlo.
// Funciona sin impresora: el ticket se ve y se guarda igual aunque no haya tickera.
//
// Mapa del archivo:
// - TicketPreviewDialog: Arma la ventana: el ticket y los botones Imprimir y Cerrar.
// LÓGICA (lo que hace la pantalla):
// - mostrar: Abre la vista previa del ticket.
//
// Quién lo usa: HistorialVentasFrame, PointOfSaleFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class TicketPreviewDialog extends JDialog {

    // Arma la ventana: el ticket y los botones Guardar PDF, Imprimir y Cerrar. Es privado: se abre
    // con mostrar(texto).
    private TicketPreviewDialog(String texto) {
        super((Frame) null, "Ticket de Venta", false);
        setLayout(new BorderLayout(0, 8));

        JTextArea area = new JTextArea(texto);
        area.setEditable(false);
        area.setFont(Theme.FONT_MONO);
        area.setMargin(new Insets(8, 10, 8, 10));
        add(new JScrollPane(area), BorderLayout.CENTER);

        JButton btnPdf = new JButton("Guardar PDF");
        btnPdf.addActionListener(e -> guardarPdf(texto));
        JButton btnImprimir = new JButton("Imprimir");
        JButton btnCerrar = new JButton("Cerrar");
        // Imprimir manda el mismo texto que se ve. Si la impresora falla, se avisa (la ventana sigue).
        btnImprimir.addActionListener(e -> {
            try {
                if (TicketPrinter.imprimirTexto(texto)) Avisos.exito(this, "Ticket enviado a la impresora.");
            } catch (Exception ex) {
                Avisos.advertencia(this, "No se pudo imprimir.\n¿Hay una impresora configurada?\n\nDetalle: " + ex.getMessage());
            }
        });
        btnCerrar.addActionListener(e -> dispose());

        JPanel pBot = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pBot.add(btnPdf);
        pBot.add(btnImprimir);
        pBot.add(btnCerrar);
        add(pBot, BorderLayout.SOUTH);

        setSize(360, 560);
        setLocationRelativeTo(null);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Botón "Guardar PDF": guarda el ticket como PDF y lo abre para verlo.
    // Ejemplo: → "Ticket V-00001065.pdf" en Documentos, y se abre con el lector de PDF.
    // 1) Pregunta dónde guardarlo (propone "Ticket <número>.pdf"). Si cancela, nada.
    // 2) Lo guarda (TicketPdf), sin usar ninguna impresora.
    // 3) Lo abre con el programa de PDF de la PC; si no se puede abrir, avisa dónde quedó.
    private void guardarPdf(String texto) {
        // 1) Dónde guardarlo.
        JFileChooser elegir = new JFileChooser();
        elegir.setSelectedFile(new java.io.File(nombreSugerido(texto)));
        if (elegir.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File archivo = elegir.getSelectedFile();
        if (!archivo.getName().toLowerCase().endsWith(".pdf")) archivo = new java.io.File(archivo.getPath() + ".pdf");
        try {
            // 2) Guardar.
            TicketPdf.guardar(texto, archivo.toPath());
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el ticket como PDF", ex);
            return;
        }
        // 3) Abrirlo para verlo.
        try {
            Desktop.getDesktop().open(archivo);
        } catch (Exception ex) {
            Avisos.info(this, "El ticket quedó guardado en:\n" + archivo.getAbsolutePath());
        }
    }

    // El nombre que se propone para el PDF. Ejemplo: con "Ticket: V-00001065" → "Ticket V-00001065.pdf".
    private static String nombreSugerido(String texto) {
        for (String linea : texto.split("\n")) {
            if (linea.startsWith("Ticket:")) return "Ticket " + linea.substring(7).trim() + ".pdf";
        }
        return "Ticket.pdf";
    }

    // Abre la vista previa del ticket. Ejemplo: TicketPreviewDialog.mostrar(textoDelTicket).
    public static void mostrar(String texto) {
        new TicketPreviewDialog(texto).setVisible(true);
    }
}
