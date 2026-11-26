package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La ventana con el detalle de un turno de caja. Solo para mirar.
// Ejemplo: turno de rocio del 23/11 → resumen (apertura $5.000, ventas $20.000, egresos $3.000),
// cada movimiento con la plata que quedó, y abajo "Faltante $100 · nota · Esperado $22.000".
// Las cifras salen de CajaService (las mismas del cierre). Si falla la lectura, avisa y queda vacía.
//
// Mapa del archivo:
// - DetalleTurnoDialog: Arma la ventana y carga los datos del turno (todavía no la muestra).
// LÓGICA (lo que hace la pantalla):
// - cargar: Lee los datos del turno y llena la pantalla.
// - seg: Un dato de la cuenta: rótulo en negrita (con dos puntos) y el importe sin negrita; todo
//   en negro.
// - moneda: Muestra un BigDecimal como plata ("$1.400,00"), a la derecha; el modelo guarda el
//   número.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana del detalle del turno.
// - armarResumen: Llena la cuenta de arriba y la línea de abajo.
// - sinMarcaDeFoco: Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al
//   abrir sale con borde oscuro, como si estuviera elegida.
//
// Quién lo usa: HistorialCajaFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JDialog: una ventanita que se abre encima de otra (ej. un formulario).
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class DetalleTurnoDialog extends JDialog {

    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    // Con el día: un turno abierto puede seguir al día siguiente.
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private final CajaTurno turno;
    private final CajaService cajaService;
    private DefaultTableModel model;
    // Renglón de arriba con la cuenta del efectivo; se llena en cargar().
    private JLabel lblCuenta;
    // Línea del pie (diferencia · observaciones · efectivo esperado); se llena en cargar().
    private JPanel pPie;

    // Arma la ventana y carga los datos del turno (todavía no la muestra).
    // 1) Ventana modal con la fecha de apertura en el título.
    // 2) Guardar el turno y el service.
    // 3) Armar la pantalla, cargar los datos, y fijar tamaño y posición.
    //
    // parent = ventana sobre la que se centra y a la que bloquea mientras está abierta
    // turno = turno a mostrar
    // cajaService = service de caja (movimientos y resumen)
    public DetalleTurnoDialog(Window parent, CajaTurno turno, CajaService cajaService) {
        // 1) Título con la fecha de apertura, no el id del turno: así se sabe cuál es sin tener
        // que recordar números ("Detalle de Caja #22" no le dice nada a quien lo abre).
        super(parent, turno.getFechaApertura() != null
            ? "Detalle de Caja - " + turno.getFechaApertura().format(DF)
            : "Detalle de Caja #" + turno.getId(), ModalityType.APPLICATION_MODAL);
        // 2) Turno y service.
        this.turno = turno;
        this.cajaService = cajaService;
        // 3) Armar, cargar, tamaño y posición.
        construirPantalla();
        cargar();
        setSize(900, 640); // mismo tamaño que los otros detalles
        setLocationRelativeTo(parent);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Lee los datos del turno y llena la pantalla.
    // 1) Vaciar la tabla y cargar los movimientos con el saldo después de cada uno.
    // 2) Armar el resumen del efectivo y el pie (diferencia, nota y esperado).
    // Si falla la lectura: aviso de error de carga.
    private void cargar() {
        try {
            // 1) Movimientos con su saldo.
            model.setRowCount(0);
            for (CajaService.MovimientoConSaldo movimiento : cajaService.movimientosConSaldo(turno)) {
                CajaMovimiento cajaMovimiento = movimiento.movimiento;
                model.addRow(new Object[]{
                    cajaMovimiento.getFechaMovimiento() != null ? cajaMovimiento.getFechaMovimiento().format(HORA) : "-",
                    cajaMovimiento.getTipoMovimiento(),  // el renderer lo muestra con mayúscula inicial y en color
                    cajaMovimiento.getDescripcion() != null ? cajaMovimiento.getDescripcion() : "",
                    cajaMovimiento.getMonto(),
                    movimiento.saldo
                });
            }
            // 2) Resumen y pie.
            armarResumen(cajaService.resumirTurno(turno));
        } catch (Exception e) {
            // Si falla la lectura: aviso.
            UiErrores.carga(this, "el detalle del turno", e);
        }
    }

    // Un dato de la cuenta: rótulo en negrita (con dos puntos) y el importe sin negrita; todo en negro.
    private static String seg(String rotulo, java.math.BigDecimal valor) {
        return "<b>" + rotulo + ":</b> " + Formato.moneda(valor);
    }

    // Muestra un BigDecimal como plata ("$1.400,00"), a la derecha; el modelo guarda el número.
    private static DefaultTableCellRenderer moneda() {
        return new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) {
                setHorizontalAlignment(RIGHT);
                setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : String.valueOf(valor));
            }
        };
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la ventana del detalle del turno.
    // Ejemplo:
    //   Operador: Lucía Gómez  Apertura: 23/11/2026 08:00  Cierre: 23/11/2026 20:00  Estado: Cerrado
    //   Monto Inicio: $5.000  Ventas en efectivo: $12.300  Ingresos manuales: $0  Egresos: $800  Monto Cierre: $16.500
    //   (movimientos del turno)
    //   Diferencia: $0,00            (nota del cajero)            Efectivo esperado: $16.500,00
    // 1) Arriba: los datos del turno (Abierto en verde, Cerrado en gris).
    // 2) La cuenta del efectivo, en un renglón (se llena en cargar()).
    // 3) Los movimientos, con "Saldo" = lo que queda en el cajón después de cada fila.
    // 4) Abajo: diferencia, nota y efectivo esperado (se llena en cargar()).
    private void construirPantalla() {
        setLayout(new BorderLayout());

        // 1) Datos del turno.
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

        cabecera.setBorder(BorderFactory.createEmptyBorder(8, 4, 4, 10));
        add(cabecera, BorderLayout.NORTH);

        // 2) La cuenta del efectivo.
        lblCuenta = new JLabel(" ");
        lblCuenta.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JPanel pResumen = new JPanel(new BorderLayout());
        pResumen.setBorder(BorderFactory.createTitledBorder("Resumen"));
        pResumen.add(lblCuenta, BorderLayout.CENTER);

        // 3) Movimientos.
        model = new DefaultTableModel(new String[]{"Fecha", "Tipo", "Descripción", "Monto", "Saldo"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getTableHeader().setBackground(Theme.COOL_CREAM); // títulos de columna en crema, como los otros detalles
        table.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean sel, boolean foc, int fila, int col) {
                Component comp = super.getTableCellRendererComponent(tabla, valor, sel, foc, fila, col);
                String tipo = String.valueOf(valor);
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

        // 4) Pie: diferencia, nota y esperado.
        pPie = new JPanel(new BorderLayout(12, 0));
        pPie.setBorder(BorderFactory.createEmptyBorder(8, 6, 4, 6));

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        centro.add(pResumen, BorderLayout.NORTH);
        centro.add(pMovimientos, BorderLayout.CENTER);
        centro.add(pPie, BorderLayout.SOUTH);
        add(centro, BorderLayout.CENTER);
    }

    // Llena la cuenta de arriba y la línea de abajo.
    // Ejemplo: contó $16.000 y se esperaban $16.500 → "Faltante: $500,00" en rojo.
    // 1) La cuenta del efectivo, en un renglón (rótulos en negrita).
    // 2) La diferencia (contado − esperado): sobrante en verde, faltante en rojo; con el turno abierto,
    //    "en curso".
    // 3) La nota del cajero, en el medio, sin el "Diferencia: $..." que el cierre le agrega (ya está a
    //    la izquierda).
    // 4) El efectivo esperado, a la derecha.
    private void armarResumen(CajaService.ResumenTurno resumen) {
        // 1) La cuenta.
        String sep = "&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;"; // aire entre datos, sin puntos
        // Todo en negro: el título en negrita (con dos puntos) y el importe sin negrita.
        lblCuenta.setText("<html>"
            + seg("Monto Inicio", turno.getMontoApertura()) + sep
            + seg("Ventas en efectivo", resumen.ventasEfectivo) + sep
            + seg("Ingresos manuales", resumen.ingresosManuales) + sep
            + seg("Egresos", resumen.egresos)
            + (resumen.tieneArqueo() ? sep + seg("Monto Cierre", turno.getMontoCierre()) : "")
            + "</html>");

        // 2) Diferencia, sin signo (la palabra ya dice si sobra o falta).
        String diferencia;
        Color color;
        if (!resumen.tieneArqueo()) {
            diferencia = "Diferencia: en curso";
            color = Theme.TEXT_SECONDARY;
        } else if (resumen.diferencia.signum() > 0) {
            diferencia = "Sobrante: " + Formato.moneda(resumen.diferencia);
            color = Theme.TEXT_OK;
        } else if (resumen.diferencia.signum() < 0) {
            diferencia = "Faltante: " + Formato.moneda(resumen.diferencia.abs());
            color = Theme.TEXT_DANGER;
        } else {
            diferencia = "Diferencia: " + Formato.moneda(BigDecimal.ZERO);
            color = Theme.TEXT_PRIMARY;
        }

        JLabel lblDif = new JLabel(diferencia);
        lblDif.setFont(Theme.FONT_BASE);
        lblDif.setForeground(color);

        JLabel lblEsperado = new JLabel("Efectivo esperado: " + Formato.moneda(resumen.esperado));
        lblEsperado.setFont(Theme.FONT_BASE.deriveFont(Font.BOLD, Theme.FONT_BASE.getSize2D() + 2f));

        pPie.removeAll();
        pPie.add(lblDif, BorderLayout.WEST);
        pPie.add(lblEsperado, BorderLayout.EAST);

        // 3) La nota, sin el "Diferencia: $..." del final.
        String obs = turno.getObservaciones();
        // Sirve para los dos formatos: "$-500,00" (turnos viejos) y "-$500,00" (los de ahora).
        if (obs != null) obs = obs.replaceFirst("(\\s*\\|\\s*)?Diferencia:\\s*-?\\s*\\$?\\s*-?[\\d.,]+\\s*$", "");
        if (obs != null && !obs.isBlank()) {
            JLabel lblObs = new JLabel("<html><b>Observaciones:</b> " + Formato.htmlSeguro(obs.trim()) + "</html>",
                SwingConstants.CENTER);
            lblObs.setForeground(Theme.TEXT_SECONDARY);
            pPie.add(lblObs, BorderLayout.CENTER);
        }
        pPie.revalidate();
        pPie.repaint();
    }

    // Deja el marco de la tabla siempre gris: si no, la tabla que tiene el cursor al abrir sale con
    // borde oscuro, como si estuviera elegida.
    private static JScrollPane sinMarcaDeFoco(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_LIGHT));
        return scroll;
    }
}
