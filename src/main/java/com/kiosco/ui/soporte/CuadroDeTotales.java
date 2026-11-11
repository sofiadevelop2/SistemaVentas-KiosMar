package com.kiosco.ui.soporte;

import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.math.BigDecimal;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * El cuadro de totales del pie, igual en el Detalle de Venta, el Detalle de Compra y el historial
 * del proveedor: un recuadro abajo a la derecha con dos líneas alineadas a la derecha.
 * <pre>
 *   Saldo pendiente: $1.200,00   (rojo si es mayor a cero)
 *            Total: $1.500,00    (en negrita)
 * </pre>
 */
public final class CuadroDeTotales {

    private CuadroDeTotales() { }

    /**
     * Arma el pie con el cuadro pegado a la derecha.
     *
     * @param saldoPendiente lo que falta pagar (cero si no se debe nada)
     * @param total          el total
     */
    public static JPanel pie(BigDecimal saldoPendiente, BigDecimal total) {
        BigDecimal saldo = saldoPendiente == null ? BigDecimal.ZERO : saldoPendiente;
        JLabel lblSaldo = new JLabel("Saldo pendiente: " + Formato.moneda(saldo), SwingConstants.RIGHT);
        lblSaldo.setFont(Theme.FONT_TITULO.deriveFont(Font.PLAIN));
        lblSaldo.setForeground(saldo.signum() > 0 ? Theme.TEXT_DANGER : Theme.TEXT_SECONDARY);
        JLabel lblTotal = new JLabel("Total: " + Formato.moneda(total), SwingConstants.RIGHT);
        lblTotal.setFont(Theme.FONT_TITULO.deriveFont(Font.BOLD, Theme.FONT_TITULO.getSize2D() + 2f));
        lblTotal.setForeground(Theme.TEXT_PRIMARY);

        JPanel cuadro = new JPanel(new GridLayout(2, 1, 0, 4));
        cuadro.setBackground(Theme.CARD_WHITE);
        cuadro.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(8, 24, 8, 14)));
        cuadro.add(lblSaldo);
        cuadro.add(lblTotal);

        JPanel pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        pie.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pie.add(cuadro, BorderLayout.EAST);
        return pie;
    }
}
