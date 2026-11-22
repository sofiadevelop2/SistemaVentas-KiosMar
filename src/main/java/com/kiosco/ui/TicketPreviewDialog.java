package com.kiosco.ui;

import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.TicketPrinter;

import java.awt.*;

import javax.swing.*;

/**
 * Vista previa del ticket de venta en pantalla. Funciona sin impresora:
 * muestra el texto del ticket y un botón "Imprimir" que manda a la tickera
 * (si hay una configurada). Así el ticket "existe" aunque no haya impresora.
 *
 * - Recibe el ticket ya armado como texto plano (lo construye
 *   TicketTexto.armar); el diálogo no calcula ni consulta nada.
 * - Lo abren la pantalla de venta (PointOfSaleFrame) al terminar una venta y
 *   el historial de ventas (HistorialVentasFrame) para volver a ver un ticket.
 * - El texto se muestra en una fuente de ancho fijo ("Monospaced") para que las
 *   columnas e importes queden alineados como en el papel.
 * - El área es de solo lectura. "Imprimir" usa TicketPrinter.imprimirTexto;
 *   si falla (por ejemplo, no hay impresora configurada) avisa con un mensaje y
 *   el diálogo sigue abierto. "Cerrar" libera la ventana.
 * - No es modal: no bloquea el resto de la aplicación, de modo que se puede seguir
 *   operando mientras el ticket está a la vista.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - TicketPreviewDialog: Arma la ventana: el área de texto con el ticket y los botones Imprimir y
 *   Cerrar.
 * LÓGICA (lo que hace la pantalla):
 * - mostrar: Abre la vista previa con el texto del ticket.
 */
public class TicketPreviewDialog extends JDialog {

    /**
     * Arma la ventana: el área de texto con el ticket y los botones Imprimir y Cerrar.
     * El constructor es privado: se usa siempre mostrar(String).
     * No tiene ventana padre (null) y se centra en la pantalla.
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
        // Imprimir manda el mismo texto que se ve en pantalla. Cualquier falla del
        // dispositivo se informa al usuario en lugar de cerrar o romper la ventana.
        btnImprimir.addActionListener(e -> {
            try {
                TicketPrinter.imprimirTexto(texto);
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

    /**
     * Abre la vista previa con el texto del ticket.
     *
     * @param texto ticket completo, en texto plano, tal como saldría en la tickera
     */
    public static void mostrar(String texto) {
        new TicketPreviewDialog(texto).setVisible(true);
    }
}
