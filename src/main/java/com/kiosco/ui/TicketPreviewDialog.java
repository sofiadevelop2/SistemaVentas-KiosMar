package com.kiosco.ui;

import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.TicketPrinter;

import java.awt.*;

import javax.swing.*;

/**
 * Muestra el ticket en pantalla, con un botón "Imprimir" para la tickera.
 * Ejemplo: después de cobrar se abre con el ticket de la venta V-000124.
 * Funciona sin impresora: el ticket se ve igual aunque no haya tickera.
 *
 * Mapa del archivo:
 * - TicketPreviewDialog: Arma la ventana: el ticket y los botones Imprimir y Cerrar.
 * LÓGICA (lo que hace la pantalla):
 * - mostrar: Abre la vista previa del ticket.
 */
public class TicketPreviewDialog extends JDialog {

    /**
     * Arma la ventana: el ticket y los botones Imprimir y Cerrar. Es privado: se abre con mostrar(texto).
     */
    private TicketPreviewDialog(String texto) {
        super((Frame) null, "Ticket de Venta", false);
        setLayout(new BorderLayout(0, 8));

        JTextArea area = new JTextArea(texto);
        area.setEditable(false);
        area.setFont(Theme.FONT_MONO);
        area.setMargin(new Insets(8, 10, 8, 10));
        add(new JScrollPane(area), BorderLayout.CENTER);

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
        pBot.add(btnImprimir);
        pBot.add(btnCerrar);
        add(pBot, BorderLayout.SOUTH);

        setSize(360, 560);
        setLocationRelativeTo(null);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Abre la vista previa del ticket. Ejemplo: TicketPreviewDialog.mostrar(textoDelTicket). */
    public static void mostrar(String texto) {
        new TicketPreviewDialog(texto).setVisible(true);
    }
}
