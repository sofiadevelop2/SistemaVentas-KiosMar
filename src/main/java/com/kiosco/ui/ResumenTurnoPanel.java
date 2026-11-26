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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El arqueo de un turno, en dos columnas: el concepto a la izquierda y el importe a la derecha.
// Ejemplo:
//   Apertura                $5.000,00
//   Ventas en efectivo     $20.000,00
//   Egresos                 $3.000,00
//   Efectivo esperado      $22.000,00
//   Faltante                  $100,00
// Lo usan el cierre de caja y "Detalles del Turno" del Historial de Caja. No calcula nada: las
// cifras vienen de CajaService.resumirTurno, así las dos pantallas muestran lo mismo.
//
// Mapa del archivo:
// DISEÑO (cómo se ve):
// - construir: Agrega los renglones en orden de lectura (los pasos están marcados abajo).
// - filaDiferencia: La diferencia, con su nombre y color: sobrante en verde, faltante en rojo,
//   cero sin color.
// - filaResumen: Un renglón: el concepto a la izquierda y el importe pegado a la derecha (así se
//   alinean todos).
// - separador: Una línea horizontal para separar los bloques del arqueo.
//
// Quién lo usa: CierreCajaDialog.
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ResumenTurnoPanel extends JPanel {

    // Formato de fecha y hora que se muestra en las líneas de apertura y cierre.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    // Próxima fila libre del GridBagLayout; cada renglón o separador la avanza en uno.
    private int fila = 0;

    // Arma el panel con las cifras del turno.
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

    // Agrega los renglones en orden de lectura (los pasos están marcados abajo).
    // Si falta el turno o el resumen, muestra un solo renglón: "no se pudo cargar".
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

        // 2) Lo que entró y lo que salió. "Ingresos manuales" va aparte de las ventas: es plata
        //    del cajón que no es una venta (sin ese renglón la cuenta no cerraría).
        filaResumen("Ventas en efectivo",  Formato.moneda(resumen.ventasEfectivo), false, false);
        filaResumen("Ingresos manuales",   Formato.moneda(resumen.ingresosManuales), false, false);
        filaResumen("Retiros y egresos", "− " + Formato.moneda(resumen.egresos), false, true);

        // 3) Resultado de la cuenta: apertura + ventas + ingresos - egresos.
        separador();
        filaResumen("Efectivo esperado", Formato.moneda(resumen.esperado), true, false);

        // 4) Lo contado y la diferencia, solo si el turno ya se cerró (lo dice el resumen, que mira
        //    el estado; el monto de cierre arranca en cero y no sirve para saberlo).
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

    // La diferencia, con su nombre y color: sobrante en verde, faltante en rojo, cero sin color.
    // Ejemplo: -100 → "Faltante: $100,00" en rojo (sin el signo: ya lo dice la palabra).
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

        JLabel[] labels = filaResumen(etiqueta,
            signo == 0 ? Formato.moneda(diferencia) : Formato.moneda(diferencia.abs()),
            true, false);
        labels[0].setForeground(color);
        labels[1].setForeground(color);
    }

    // Un renglón: el concepto a la izquierda y el importe pegado a la derecha (así se alinean todos).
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

    // Una línea horizontal para separar los bloques del arqueo.
    private void separador() {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = fila; g.gridx = 0; g.gridwidth = 2;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(4, 0, 4, 0);
        add(new JSeparator(), g);
        fila++;
    }
}
