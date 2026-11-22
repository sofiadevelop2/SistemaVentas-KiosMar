package com.kiosco.ui;

import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.util.Formato;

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

/**
 * Panel con el arqueo (resumen de caja) de un turno, en dos columnas: concepto a
 * la izquierda e importe a la derecha. Lo comparten CierreCajaDialog
 * (al cerrar el turno) y el cuadro "Detalles del Turno" de
 * HistorialCajaFrame (al consultar un turno anterior).
 *
 * Se presenta en columna porque un arqueo se lee verticalmente: apertura, más lo
 * que entró, menos lo que salió, igual al monto esperado; con los importes
 * alineados a la derecha la cuenta se sigue de un vistazo.
 *
 * El panel no calcula nada: los datos vienen de CajaService.resumirTurno,
 * de modo que ambas pantallas muestran siempre las mismas cifras para un turno.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ResumenTurnoPanel: Arma el panel completo con las cifras recibidas.
 * DISEÑO (cómo se ve):
 * - construir: Agrega los renglones del arqueo en orden de lectura: - Operador y monto de apertura
 *   (el efectivo con el que arrancó el turno).
 * - filaDiferencia: La diferencia del arqueo, rotulada como faltante o sobrante y coloreada según
 *   el signo.
 * - filaResumen: Una fila: concepto a la izquierda, importe a la derecha.
 * - separador: Agrega una línea horizontal que ocupa las dos columnas, para separar los bloques
 *   del arqueo.
 */
public class ResumenTurnoPanel extends JPanel {

    /** Formato de fecha y hora que se muestra en las líneas de apertura y cierre. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Próxima fila libre del GridBagLayout; cada renglón o separador la avanza en uno. */
    private int fila = 0;

    /**
     * Arma el panel completo con las cifras recibidas.
     *
     * @param turno el turno a mostrar
     * @param resumen sus cifras, ya calculadas por el service
     * @param titulo título del borde, o null para que no lo tenga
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

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Agrega los renglones del arqueo en orden de lectura:
     * - Operador y monto de apertura (el efectivo con el que arrancó el turno).
     * - Lo que entró (ventas en efectivo e ingresos manuales) y lo que salió
     *   (retiros y egresos).
     * - El efectivo esperado: lo que debería haber en el cajón según los movimientos.
     * - Solo si el turno ya se cerró: lo contado y la diferencia contra lo esperado.
     * Si falta el turno o el resumen (por ejemplo, no hay caja abierta o falló la carga),
     * muestra un único renglón avisando que no se pudo cargar.
     */
    private void construir(CajaTurno turno, CajaService.ResumenTurno resumen) {
        if (turno == null || resumen == null) {
            filaResumen("No se pudo cargar el resumen del turno", "", false, true);
            return;
        }

        // 1) Encabezado: quién operó la caja y con cuánto efectivo abrió.
        filaResumen("Operador", turno.getUsuario().getNombreCompleto(), false, false);
        filaResumen("Apertura   " + turno.getFechaApertura().format(DF),
            Formato.moneda(turno.getMontoApertura()), false, false);

        separador();

        // 2) Movimientos de efectivo del turno. "Ingresos manuales" es una línea propia y no se suma a Ventas: es dinero
        // real en el cajón que no proviene de una venta. Sin ese renglón, la cuenta
        // del arqueo no cerraría, porque el importe forma parte del monto esperado.
        filaResumen("Ventas en efectivo",  Formato.moneda(resumen.ventasEfectivo), false, false);
        filaResumen("Ingresos manuales",   Formato.moneda(resumen.ingresosManuales), false, false);
        filaResumen("Retiros y egresos", "− " + Formato.moneda(resumen.egresos), false, true);

        // 3) Resultado de la cuenta: apertura + ventas + ingresos - egresos.
        separador();
        filaResumen("Efectivo esperado", Formato.moneda(resumen.esperado), true, false);

        // 4) El bloque del cierre se muestra sólo si el turno ya se cerró. Se decide con
        // el resumen del service (que mira el estado) y no con monto_cierre != null,
        // porque esa columna arranca en cero y nunca es NULL.
        if (resumen.tieneArqueo()) {
            separador();
            if (turno.getFechaCierre() != null) {
                filaResumen("Cierre   " + turno.getFechaCierre().format(DF),
                    Formato.moneda(turno.getMontoCierre()), false, false);
            } else {
                filaResumen("Contado al cierre",
                    Formato.moneda(turno.getMontoCierre()), false, false);
            }
            filaDiferencia(resumen.diferencia);
        }
    }

    /**
     * La diferencia del arqueo, rotulada como faltante o sobrante y coloreada según el signo.
     * La diferencia es lo contado al cerrar menos lo esperado: positiva es sobrante (verde),
     * negativa es faltante (rojo) y cero se muestra como "Diferencia" sin color especial.
     * Se usa BigDecimal.signum() para decidir porque compara con cero sin
     * depender de la escala (0 y 0,00 son lo mismo).
     *
     * @param diferencia contado menos esperado, nunca null (el llamador ya verificó que hay arqueo)
     */
    private void filaDiferencia(BigDecimal diferencia) {
        String etiqueta;
        Color color;
        int signo = diferencia.signum();
        if (signo > 0) {
            etiqueta = "Sobrante";
            color = Theme.TEXT_OK;
        } else if (signo < 0) {
            etiqueta = "Faltante";
            color = Theme.TEXT_DANGER;
        } else {
            etiqueta = "Diferencia";
            color = Theme.TEXT_PRIMARY;
        }

        // Se muestra el valor absoluto: el signo ya lo expresa la palabra
        // (evita rótulos como "Faltante: $-500,00", doblemente negativos).
        JLabel[] labels = filaResumen(etiqueta,
            signo == 0 ? Formato.moneda(diferencia) : Formato.moneda(diferencia.abs()),
            true, false);
        labels[0].setForeground(color);
        labels[1].setForeground(color);
    }

    /**
     * Una fila: concepto a la izquierda, importe a la derecha.
     * El concepto se estira para ocupar el ancho disponible y el importe queda pegado
     * al borde derecho, así los importes se alinean en una misma columna.
     *
     * @param destacado el renglón va en negrita y más grande (totales y diferencia)
     * @param atenuado el renglón va en gris oscuro (lo que resta, como los egresos)
     * @return {etiqueta, importe}, para poder cambiarles el color desde afuera.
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
            lblConcepto.setForeground(Theme.TEXT_SECONDARY);
            lblImporte.setForeground(Theme.TEXT_SECONDARY);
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

    /** Agrega una línea horizontal que ocupa las dos columnas, para separar los bloques del arqueo. */
    private void separador() {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = fila; g.gridx = 0; g.gridwidth = 2;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(4, 0, 4, 0);
        add(new JSeparator(), g);
        fila++;
    }
}
