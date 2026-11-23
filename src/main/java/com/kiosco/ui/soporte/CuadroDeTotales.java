package com.kiosco.ui.soporte;

import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.math.BigDecimal;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * La línea de totales de abajo de una tabla de detalle (venta, compra, proveedor, caja).
 * Ejemplo:  Saldo pendiente: $1.200,00                    Total: $1.500,00
 * A la izquierda lo que se debe; a la derecha el total, en negrita y más grande.
 */
public final class CuadroDeTotales {

    private CuadroDeTotales() { }

    /**
     * Saldo pendiente a la izquierda (rojo si es mayor a cero, gris si es cero) y total a la derecha.
     *
     * @param saldoPendiente lo que falta pagar (cero si no se debe nada)
     * @param total el total
     */
    public static JPanel lineas(BigDecimal saldoPendiente, BigDecimal total) {
        BigDecimal saldo = saldoPendiente == null ? BigDecimal.ZERO : saldoPendiente;
        return linea("Saldo pendiente: " + Formato.moneda(saldo),
            saldo.signum() > 0 ? Theme.TEXT_DANGER : Theme.TEXT_SECONDARY,
            "Total: " + Formato.moneda(total));
    }

    /**
     * Una línea con un texto a la izquierda, en la letra común y del color pedido, y otro a la
     * derecha, en negrita y 2 puntos más grande. La usa también el detalle de caja (Diferencia y
     * Efectivo esperado).
     */
    public static JPanel linea(String izquierda, Color colorIzquierda, String derecha) {
        JLabel lblIzq = new JLabel(izquierda);
        lblIzq.setFont(Theme.FONT_BASE);
        lblIzq.setForeground(colorIzquierda);
        JLabel lblDer = new JLabel(derecha);
        lblDer.setFont(Theme.FONT_BASE.deriveFont(Font.BOLD, Theme.FONT_BASE.getSize2D() + 2f));
        lblDer.setForeground(Theme.TEXT_PRIMARY);

        JPanel linea = new JPanel(new BorderLayout(12, 0));
        linea.setOpaque(false);
        linea.setBorder(BorderFactory.createEmptyBorder(8, 6, 4, 6));
        linea.add(lblIzq, BorderLayout.WEST);
        linea.add(lblDer, BorderLayout.EAST);
        return linea;
    }
}
