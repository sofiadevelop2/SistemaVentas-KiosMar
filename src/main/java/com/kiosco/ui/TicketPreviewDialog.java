package com.kiosco.ui;

import com.kiosco.util.TicketPrinter;

import javax.swing.*;
import java.awt.*;

/**
 * Vista previa del ticket de venta en pantalla. Funciona sin impresora:
 * muestra el texto del ticket y un botón "Imprimir" que manda a la tickera
 * (si hay una configurada). Así el ticket "existe" aunque no haya impresora.
 */
public class TicketPreviewDialog extends JDialog {

    public static void mostrar(String texto) {
        new TicketPreviewDialog(texto).setVisible(true);
    }

    private TicketPreviewDialog(String texto) {
        super((Frame) null, "Ticket de Venta", false);
        setLayout(new BorderLayout(0, 8));

        JTextArea area = new JTextArea(texto);
        area.setEditable(false);
        area.setFont(new Font("Monospaced", Font.PLAIN, 12));
        area.setMargin(new Insets(8, 10, 8, 10));
        add(new JScrollPane(area), BorderLayout.CENTER);

        JButton btnImprimir = new JButton("Imprimir");
        JButton btnCerrar = new JButton("Cerrar");
        btnImprimir.addActionListener(e -> {
            try {
                TicketPrinter.imprimirTexto(texto);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                    "No se pudo imprimir.\n¿Hay una impresora configurada?\n\nDetalle: " + ex.getMessage(),
                    "Imprimir", JOptionPane.WARNING_MESSAGE);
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
}
