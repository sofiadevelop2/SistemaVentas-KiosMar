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
 * Las dos líneas de totales, iguales en el Detalle de Venta, el Detalle de Compra y el historial
 * del proveedor. Van dentro del recuadro de la tabla (Pagos o Compras), abajo a la derecha, sin
 * un cuadro aparte.
 * <pre>
 *   Saldo pendiente: $1.200,00   (rojo si es mayor a cero)
 *            Total: $1.500,00    (en negrita)
 * </pre>
 */
public final class CuadroDeTotales {

    private CuadroDeTotales() { }

    /**
     * Arma las dos líneas pegadas a la derecha, sin fondo ni borde propio: las pone la pantalla
     * debajo de su tabla, dentro del mismo recuadro.
     *
     * @param saldoPendiente lo que falta pagar (cero si no se debe nada)
     * @param total          el total
     */
    public static JPanel lineas(BigDecimal saldoPendiente, BigDecimal total) {
        BigDecimal saldo = saldoPendiente == null ? BigDecimal.ZERO : saldoPendiente;
        JLabel lblSaldo = new JLabel("Saldo pendiente: " + Formato.moneda(saldo), SwingConstants.RIGHT);
        lblSaldo.setFont(Theme.FONT_TITULO.deriveFont(Font.PLAIN));
        lblSaldo.setForeground(saldo.signum() > 0 ? Theme.TEXT_DANGER : Theme.TEXT_SECONDARY);
        JLabel lblTotal = new JLabel("Total: " + Formato.moneda(total), SwingConstants.RIGHT);
        lblTotal.setFont(Theme.FONT_TITULO.deriveFont(Font.BOLD, Theme.FONT_TITULO.getSize2D() + 2f));
        lblTotal.setForeground(Theme.TEXT_PRIMARY);

        JPanel dosLineas = new JPanel(new GridLayout(2, 1, 0, 2));
        dosLineas.setOpaque(false);
        dosLineas.add(lblSaldo);
        dosLineas.add(lblTotal);

        JPanel lineas = new JPanel(new BorderLayout());
        lineas.setOpaque(false);
        lineas.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 6));
        lineas.add(dosLineas, BorderLayout.EAST);
        return lineas;
    }
}
