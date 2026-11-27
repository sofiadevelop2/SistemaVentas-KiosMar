package com.kiosco.ui.soporte;

import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.math.BigDecimal;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

// ARMA la línea de totales de abajo de una tabla de detalle.
//
// Ej:  Saldo pendiente: $1.200,00                    Total: $1.500,00
// A la izquierda lo que se debe; a la derecha el total, en negrita y más grande.
//
// Quién lo usa: CuentasPagarFrame, DetalleCompraDialog, DetalleVentaDialog, ProveedorHistorialDialog.
public final class CuadroDeTotales {

    private CuadroDeTotales() { }

    // Saldo pendiente a la izquierda (rojo si se debe algo, gris si es $0) y total a la derecha.
    // Ejemplo: lineas(1200, 1500) → "Saldo pendiente: $1.200,00 ... Total: $1.500,00".
    public static JPanel lineas(BigDecimal saldoPendiente, BigDecimal total) {
        BigDecimal saldo = saldoPendiente == null ? BigDecimal.ZERO : saldoPendiente;
        return linea("Saldo pendiente: " + Formato.moneda(saldo),
            saldo.signum() > 0 ? Theme.TEXT_DANGER : Theme.TEXT_SECONDARY,
            "Total: " + Formato.moneda(total));
    }

    // Una línea con un texto a la izquierda (letra común, del color pedido) y otro a la derecha (en
    // negrita y un poco más grande).
    // Ejemplo (detalle de caja): linea("Diferencia: $0,00", gris, "Efectivo esperado: $12.300,00").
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
