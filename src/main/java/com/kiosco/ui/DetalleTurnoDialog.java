package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.CuadroDeTotales;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana emergente (diálogo) con el detalle de un turno de caja, armada igual que el Detalle de
 * Venta, el Detalle de Compra y el historial del proveedor: mismo tamaño, una línea de datos arriba,
 * una tabla en el medio y un recuadro abajo que termina con dos importes en la misma línea.
 * <ul>
 *   <li>Arriba: operador, apertura, cierre ("En curso" si sigue abierto) y estado en letras de color.</li>
 *   <li>Movimientos del turno: fecha y hora, tipo, descripción, monto y el saldo del cajón después de cada uno
 *       (los mismos que muestra Control de Caja).</li>
 *   <li>Resumen: apertura, ventas en efectivo, ingresos manuales, retiros y egresos y, si ya se
 *       cerró, lo contado. Última línea: la diferencia a la izquierda (sobrante en verde, faltante
 *       en rojo) y el efectivo esperado a la derecha.</li>
 *   <li>Debajo, la nota que escribió el cajero al cerrar, si escribió alguna.</li>
 * </ul>
 * Es de solo lectura y se cierra con la X. Las cifras salen de {@code CajaService} (las mismas
 * del cierre de caja); si la lectura falla, se avisa y la ventana queda vacía.
 */
public class DetalleTurnoDialog extends JDialog {

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    // Con el día: un turno abierto puede seguir al día siguiente.
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private final CajaTurno turno;
    private final CajaService cajaService;
    private DefaultTableModel model;
    /** Recuadro de abajo: se llena en {@link #cargar()} con el resumen del turno. */
    private JPanel pResumen;

    /**
     * Arma la ventana y carga los datos del turno (todavía no la muestra).
     *
     * @param parent      ventana sobre la que se centra y a la que bloquea mientras está abierta
     * @param turno       turno a mostrar
     * @param cajaService service de caja (movimientos y resumen)
     */
    public DetalleTurnoDialog(Window parent, CajaTurno turno, CajaService cajaService) {
        // En el título va la fecha de apertura, no el id del turno: así se sabe cuál es sin tener
        // que recordar números ("Detalle de Caja #22" no le dice nada a quien lo abre).
        super(parent, turno.getFechaApertura() != null
            ? "Detalle de Caja - " + turno.getFechaApertura().format(DF)
            : "Detalle de Caja #" + turno.getId(), ModalityType.APPLICATION_MODAL);
        this.turno = turno;
        this.cajaService = cajaService;
        construirPantalla();
        cargar();
        setSize(900, 640); // mismo tamaño que los otros detalles
        setLocationRelativeTo(parent);
    }

    /** Cabecera en una línea, tabla de movimientos en el medio y recuadro de resumen abajo. */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // --- CABECERA --- Rótulos en negrita, dato normal y el estado en letras de color.
        JPanel cabecera = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        String operador = turno.getUsuario() != null ? turno.getUsuario().getNombreCompleto() : "-";
        String apertura = turno.getFechaApertura() != null ? turno.getFechaApertura().format(DF) : "-";
        String cierre = turno.getFechaCierre() != null ? turno.getFechaCierre().format(DF) : "En curso";
        cabecera.add(new JLabel("<html><b>Operador:</b> " + Formato.htmlSeguro(operador)
            + "&nbsp;&nbsp;&nbsp;&nbsp;<b>Apertura:</b> " + apertura
            + "&nbsp;&nbsp;&nbsp;&nbsp;<b>Cierre:</b> " + cierre
            + "&nbsp;&nbsp;&nbsp;&nbsp;<b>Estado:</b></html>"));
        JLabel lblEstado = new JLabel(Theme.textoDeEstado(turno.getEstado()));
        // Igual que en el Historial de Caja: abierto en verde, cerrado en gris (es el estado normal).
        lblEstado.setForeground(EstadoCaja.ABIERTO.equals(turno.getEstado())
            ? Theme.BADGE_ACTIVE_TEXT : Theme.BADGE_NEUTRAL_TEXT);
        cabecera.add(lblEstado);
        cabecera.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 10));
        add(cabecera, BorderLayout.NORTH);

        // --- MOVIMIENTOS --- "Saldo" = lo que queda en el cajón después de esa fila.
        model = new DefaultTableModel(new String[]{"Fecha", "Tipo", "Descripción", "Monto", "Saldo"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getTableHeader().setBackground(Theme.COOL_CREAM); // títulos de columna en crema, como los otros detalles
        table.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int col) {
                Component comp = super.getTableCellRendererComponent(t, v, sel, foc, r, col);
                String tipo = String.valueOf(v);
                setText(Theme.textoDeEstado(tipo.replace('_', ' ')));  // "VENTA_EFECTIVO" -> "Venta efectivo"
                if (!sel) comp.setForeground(Theme.colorDeMovimientoCaja(tipo));
                return comp;
            }
        });
        table.getColumnModel().getColumn(3).setCellRenderer(moneda());
        table.getColumnModel().getColumn(4).setCellRenderer(moneda());
        table.getColumnModel().getColumn(2).setPreferredWidth(320);
        JPanel pMovimientos = new JPanel(new BorderLayout());
        pMovimientos.setBorder(BorderFactory.createTitledBorder("Movimientos del turno"));
        pMovimientos.add(sinMarcaDeFoco(new JScrollPane(table)), BorderLayout.CENTER);

        // --- RESUMEN --- Se llena en cargar().
        pResumen = new JPanel(new BorderLayout());
        pResumen.setBorder(BorderFactory.createTitledBorder("Resumen"));

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        centro.add(pMovimientos, BorderLayout.CENTER);
        centro.add(pResumen, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);
    }

    /** Lee los movimientos y el resumen del turno y llena la tabla y el recuadro de abajo. */
    private void cargar() {
        try {
            model.setRowCount(0);
            for (CajaService.MovimientoConSaldo ms : cajaService.movimientosConSaldo(turno)) {
                CajaMovimiento m = ms.movimiento;
                model.addRow(new Object[]{
                    m.getFechaMovimiento() != null ? m.getFechaMovimiento().format(HORA) : "-",
                    m.getTipoMovimiento(),  // el renderer lo muestra con mayúscula inicial y en color
                    m.getDescripcion() != null ? m.getDescripcion() : "",
                    m.getMonto(),
                    ms.saldo
                });
            }
            armarResumen(cajaService.resumirTurno(turno));
        } catch (Exception e) {
            UiErrores.carga(this, "el detalle del turno", e);
        }
    }

    /**
     * Arma el recuadro de abajo: la cuenta del efectivo en dos líneas y, al final, la diferencia
     * (izquierda) y el efectivo esperado (derecha). Mientras el turno está abierto no hay arqueo:
     * la diferencia se muestra como "Diferencia: en curso".
     */
    private void armarResumen(CajaService.ResumenTurno r) {
        String linea1 = "Apertura " + Formato.moneda(turno.getMontoApertura())
            + "   ·   Ventas en efectivo " + Formato.moneda(r.ventasEfectivo)
            + "   ·   Ingresos manuales " + Formato.moneda(r.ingresosManuales);
        String linea2 = "Retiros y egresos − " + Formato.moneda(r.egresos)
            + (r.tieneArqueo() ? "   ·   Contado al cierre " + Formato.moneda(turno.getMontoCierre()) : "");
        JPanel cuenta = new JPanel(new GridLayout(2, 1, 0, 2));
        cuenta.setOpaque(false);
        cuenta.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 6));
        cuenta.add(new JLabel(linea1));
        cuenta.add(new JLabel(linea2));

        // Diferencia = contado - esperado: positiva es sobrante (verde), negativa faltante (rojo).
        // Se muestra el valor absoluto: el signo ya lo dice la palabra.
        String diferencia;
        Color color;
        if (!r.tieneArqueo()) {
            diferencia = "Diferencia: en curso";
            color = Theme.TEXT_SECONDARY;
        } else if (r.diferencia.signum() > 0) {
            diferencia = "Sobrante: " + Formato.moneda(r.diferencia);
            color = Theme.TEXT_OK;
        } else if (r.diferencia.signum() < 0) {
            diferencia = "Faltante: " + Formato.moneda(r.diferencia.abs());
            color = Theme.TEXT_DANGER;
        } else {
            diferencia = "Diferencia: " + Formato.moneda(BigDecimal.ZERO);
            color = Theme.TEXT_PRIMARY;
        }

        pResumen.removeAll();
        pResumen.add(cuenta, BorderLayout.NORTH);
        pResumen.add(CuadroDeTotales.linea(diferencia, color, "Efectivo esperado: " + Formato.moneda(r.esperado)),
            BorderLayout.CENTER);

        // Observaciones del cierre (p. ej. el motivo de una diferencia), si las tiene.
        // Al cerrar, el sistema le agrega "Diferencia: $..." a la nota del cajero; acá se muestra
        // solo la nota, porque la diferencia ya está en la línea de arriba.
        String obs = turno.getObservaciones();
        if (obs != null) obs = obs.replaceFirst("(\\s*\\|\\s*)?Diferencia:\\s*\\$?\\s*-?[\\d.,]+\\s*$", "");
        if (obs != null && !obs.isBlank()) {
            JLabel lblObs = new JLabel("<html><b>Observaciones:</b> " + Formato.htmlSeguro(obs.trim()) + "</html>");
            lblObs.setBorder(BorderFactory.createEmptyBorder(2, 6, 4, 6));
            pResumen.add(lblObs, BorderLayout.SOUTH);
        }
        pResumen.revalidate();
    }

    /** Muestra un BigDecimal como plata ("$1.400,00"), a la derecha; el modelo guarda el número. */
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
    }

    /**
     * Borde gris fijo para el marco de una tabla: sin esto, el tema resalta con un borde oscuro
     * la tabla que tiene el cursor del teclado (la primera, al abrir la ventana).
     */
    private static JScrollPane sinMarcaDeFoco(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        return scroll;
    }
}
