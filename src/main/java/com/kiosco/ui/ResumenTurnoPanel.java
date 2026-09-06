package com.kiosco.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;

import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;
import com.kiosco.util.Formato;

/**
 * El arqueo de un turno, en columnas. Un solo componente para los dos lugares
 * donde se muestra.
 *
 * POR QUÉ EXISTE. Estas mismas líneas se armaban en dos archivos distintos:
 * {@link CierreCajaDialog} (para cerrar el turno) y el cuadro "Detalles del
 * Turno" de {@link HistorialCajaFrame} (para mirar uno viejo). No se parecían:
 * eran las MISMAS cinco cifras, con las mismas llamadas al service, escritas dos
 * veces. La de Detalles además las escupía como un bloque de texto con {@code \n},
 * donde cada importe arrancaba donde terminaba su etiqueta y no había forma de
 * comparar las cifras de un vistazo.
 *
 * LA COLUMNA NO ES DECORACIÓN. Un arqueo se lee verticalmente: apertura, más lo
 * que entró, menos lo que salió, igual al esperado. Con los importes alineados a
 * la derecha esa cuenta se sigue con el ojo; en un párrafo, no.
 *
 * LOS DATOS NO SE CALCULAN ACÁ. Vienen de {@link CajaService#resumirTurno},
 * que es lo que hace que las dos pantallas no puedan mostrar números distintos
 * sobre el mismo turno.
 */
public class ResumenTurnoPanel extends JPanel {

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private int fila = 0;

    /**
     * @param turno    el turno a mostrar
     * @param resumen  sus cifras, ya calculadas por el service
     * @param titulo   título del borde, o null para que no lo tenga
     */
    public ResumenTurnoPanel(CajaTurno turno, CajaService.ResumenTurno resumen, String titulo) {
        super(new GridBagLayout());
        if (titulo != null) {
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(titulo),
                BorderFactory.createEmptyBorder(4, 8, 6, 8)));
        }
        construir(turno, resumen);
    }

    private void construir(CajaTurno turno, CajaService.ResumenTurno r) {
        if (turno == null || r == null) {
            filaResumen("No se pudo cargar el resumen del turno", "", false, true);
            return;
        }

        filaResumen("Operador",
            turno.getUsuario() != null ? turno.getUsuario().getNombreCompleto() : "N/A",
            false, false);
        filaResumen("Apertura   " + turno.getFechaApertura().format(DF),
            Formato.moneda(turno.getMontoApertura()), false, false);

        separador();

        // "Ingresos manuales" es una línea propia y no se suma a Ventas: es plata
        // real en el cajón que no viene de una venta. Sin ella, la cuenta no cierra
        // —el importe estaba dentro del esperado pero no figuraba en ningún renglón—
        // y quien arqueaba no entendía de dónde salía la diferencia.
        filaResumen("Ventas en efectivo",  Formato.moneda(r.ventasEfectivo), false, false);
        filaResumen("Ingresos manuales",   Formato.moneda(r.ingresosManuales), false, false);
        filaResumen("Retiros y egresos", "− " + Formato.moneda(r.egresos), false, true);

        separador();
        filaResumen("Efectivo esperado", Formato.moneda(r.esperado), true, false);

        // El bloque del cierre solo si el turno YA se cerró. Se decide por el
        // resumen del service (que mira el estado), no por monto_cierre != null:
        // esa columna arranca en cero y nunca es NULL, así que preguntarle nunca
        // distinguió un turno abierto de uno cerrado.
        if (r.tieneArqueo()) {
            separador();
            if (turno.getFechaCierre() != null) {
                filaResumen("Cierre   " + turno.getFechaCierre().format(DF),
                    Formato.moneda(turno.getMontoCierre()), false, false);
            } else {
                filaResumen("Contado al cierre",
                    Formato.moneda(turno.getMontoCierre()), false, false);
            }
            filaDiferencia(r.diferencia);
        }
    }

    /** La diferencia, con su nombre en criollo y el color del signo. */
    private void filaDiferencia(BigDecimal diferencia) {
        String etiqueta;
        Color color;
        int signo = diferencia.signum();
        if (signo > 0) {
            etiqueta = "Sobrante";
            color = new Color(0, 128, 0);
        } else if (signo < 0) {
            etiqueta = "Faltante";
            color = new Color(200, 0, 0);
        } else {
            etiqueta = "Diferencia";
            color = Color.BLACK;
        }

        // El importe en valor absoluto: el signo ya lo dice la palabra, y
        // "Faltante: $-500,00" se lee dos veces en negativo.
        JLabel[] labels = filaResumen(etiqueta,
            signo == 0 ? Formato.moneda(diferencia) : Formato.moneda(diferencia.abs()),
            true, false);
        labels[0].setForeground(color);
        labels[1].setForeground(color);
    }

    /**
     * Una fila: concepto a la izquierda, importe a la derecha.
     *
     * @return {etiqueta, importe}, para poder retocarles el color desde afuera.
     */
    private JLabel[] filaResumen(String concepto, String importe,
                                 boolean destacado, boolean atenuado) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = fila;
        g.insets = new Insets(2, 0, 2, 0);

        JLabel lblConcepto = new JLabel(concepto);
        JLabel lblImporte = new JLabel(importe);
        lblImporte.setHorizontalAlignment(SwingConstants.RIGHT);

        Font base = new Font("Segoe UI", destacado ? Font.BOLD : Font.PLAIN, destacado ? 14 : 12);
        lblConcepto.setFont(base);
        lblImporte.setFont(base);
        if (atenuado) {
            lblConcepto.setForeground(Color.DARK_GRAY);
            lblImporte.setForeground(Color.DARK_GRAY);
        }

        g.gridx = 0; g.weightx = 1.0; g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        add(lblConcepto, g);

        g.gridx = 1; g.weightx = 0; g.anchor = GridBagConstraints.EAST;
        g.fill = GridBagConstraints.NONE;
        g.insets = new Insets(2, 24, 2, 0);
        add(lblImporte, g);

        fila++;
        return new JLabel[]{lblConcepto, lblImporte};
    }

    private void separador() {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = fila; g.gridx = 0; g.gridwidth = 2;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(4, 0, 4, 0);
        add(new JSeparator(), g);
        fila++;
    }
}
