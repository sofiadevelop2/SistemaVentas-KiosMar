package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.TipoMovimientoCaja;

public class ControlCajaPanel extends JPanel {

    private final Usuario usuarioActual;
    private final CajaService cajaService;

    // UI
    private JLabel lblEstado;
    private JLabel lblMontoInicial;
    private JLabel lblTotalVentas;
    private JLabel lblSaldoTeorico;
    private JButton btnAbrir;
    private JButton btnCerrar;
    private JButton btnIngreso;
    private JButton btnEgreso;
    private JTable tablaMovimientos;
    private DefaultTableModel modeloTabla;

    public ControlCajaPanel(Usuario usuario) {
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();
        
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        initComponents();
        refrescarDatos();
    }

    private void initComponents() {
        // --- PANEL SUPERIOR: ESTADO Y TOTALES ---
        JPanel pTop = new JPanel(new GridLayout(1, 4, 10, 0));
        pTop.setBorder(BorderFactory.createTitledBorder("Estado de Caja"));
        pTop.setPreferredSize(new Dimension(0, 80));

        lblEstado = crearLabelInfo("ESTADO", EstadoCaja.CERRADO, Color.GRAY);
        lblMontoInicial = crearLabelInfo("Inicio", com.kiosco.util.Formato.moneda(java.math.BigDecimal.ZERO), Color.BLACK);
        lblTotalVentas = crearLabelInfo("Ventas del turno", "0", new Color(0, 100, 0));
        lblSaldoTeorico = crearLabelInfo("En Caja", com.kiosco.util.Formato.moneda(java.math.BigDecimal.ZERO), Color.BLUE);

        pTop.add(lblEstado);
        pTop.add(lblMontoInicial);
        pTop.add(lblTotalVentas);
        pTop.add(lblSaldoTeorico);

        add(pTop, BorderLayout.NORTH);

        // --- PANEL CENTRAL: TABLA MOVIMIENTOS ---
        // "Saldo" = cuánta plata queda en el cajón DESPUÉS de esa fila. Sin esa
        // columna, cada movimiento es un dato suelto y el cajero suma de memoria
        // para saber con cuánto quedó después de un retiro.
        modeloTabla = new DefaultTableModel(
                new String[]{"Hora", "Tipo", "Monto", "Saldo", "Descripción", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        tablaMovimientos = new JTable(modeloTabla);
        tablaMovimientos.setRowHeight(25);
        tablaMovimientos.getColumnModel().getColumn(2).setCellRenderer(new DineroRenderer());
        tablaMovimientos.getColumnModel().getColumn(3).setCellRenderer(new SaldoRenderer());
        
        add(new JScrollPane(tablaMovimientos), BorderLayout.CENTER);

        // --- PANEL INFERIOR: BOTONES ---
        JPanel pBotones = new JPanel(new FlowLayout(FlowLayout.CENTER, 20, 10));
        
        // Sin setBackground a mano: los cuatro botones los pinta el tema por su
        // texto (Theme.variantForText), que corre después —MainWindow llama a
        // styleButtonsByText al abrir el frame— y pisa cualquier color puesto acá.
        // Los que había eran código muerto: prometían un verde y un rojo intensos
        // que nunca llegaban a la pantalla, y hacían pensar que el problema de que
        // "Cerrar Caja" y "Registrar Retiro" se vieran iguales estaba en este
        // archivo. Estaba en el tema, que los tenía en la misma variante.
        //
        //   ABRIR CAJA            → positive     (verde)
        //   Registrar Ingreso (+) → primary      (oscuro)
        //   Registrar Retiro (-)  → warning      (ámbar)
        //   CERRAR CAJA           → destructive  (rojo, y con borde)
        btnAbrir   = new JButton("ABRIR CAJA");
        btnCerrar  = new JButton("CERRAR CAJA");
        btnIngreso = new JButton("Registrar Ingreso (+)");
        btnEgreso  = new JButton("Registrar Retiro (-)");

        // Padding vertical uniforme para que el texto quede centrado y no se vea cortado abajo
        java.awt.Insets m = new java.awt.Insets(12, 18, 12, 18);
        for (JButton b : new JButton[]{btnAbrir, btnIngreso, btnEgreso, btnCerrar}) {
            b.setMargin(m);
            b.setVerticalAlignment(javax.swing.SwingConstants.CENTER);
        }

        pBotones.add(btnAbrir);
        pBotones.add(btnIngreso);
        pBotones.add(btnEgreso);
        pBotones.add(btnCerrar);

        add(pBotones, BorderLayout.SOUTH);

        // --- LISTENERS ---
        btnAbrir.addActionListener(e -> abrirCajaUI());
        btnCerrar.addActionListener(e -> cerrarCajaUI());
        btnIngreso.addActionListener(e -> nuevoMovimientoUI(true));
        btnEgreso.addActionListener(e -> nuevoMovimientoUI(false));
    }

    private JLabel crearLabelInfo(String titulo, String valor, Color colorValor) {
        JLabel l = new JLabel(recuadro(titulo, valor, colorValor));
        l.setHorizontalAlignment(SwingConstants.CENTER);
        return l;
    }

    /**
     * El HTML de un recuadro de arriba: título chico, valor grande debajo.
     *
     * Estaba escrito a mano en los seis lugares que actualizan estos labels, y en
     * cuatro de ellos el importe se concatenaba crudo ({@code "$" + saldo}), que
     * imprime el toString() del BigDecimal: "1000.00" en vez de "$1.000,00", sin
     * separador de miles y con punto decimal. En la pantalla donde se cuenta la
     * plata del cajón, un monto sin separador de miles es exactamente donde se
     * lee mal un cero de más.
     *
     * @param color null para el color de texto por defecto
     */
    private String recuadro(String titulo, String valor, Color color) {
        return recuadro(titulo, valor, color, null);
    }

    /** @param pie línea chica debajo del valor, o null */
    private String recuadro(String titulo, String valor, Color color, String pie) {
        String tag = color == null ? "" :
            " color='" + String.format("#%06x", color.getRGB() & 0xFFFFFF) + "'";
        return "<html><center>" + titulo
             + "<br><font size='5'" + tag + ">" + valor + "</font>"
             + (pie == null ? "" : "<br><font size='2' color='#5A6375'>" + pie + "</font>")
             + "</center></html>";
    }

    public void refrescarDatos() {
        try {
            CajaTurno turno = cajaService.getTurnoActivo();
            boolean abierta = (turno != null);

            btnAbrir.setEnabled(!abierta);
            btnCerrar.setEnabled(abierta);
            btnIngreso.setEnabled(abierta);
            btnEgreso.setEnabled(abierta);

            modeloTabla.setRowCount(0);

            if (abierta) {
                lblEstado.setText(recuadro("ESTADO", "ABIERTO", new Color(0, 128, 0)));
                lblMontoInicial.setText(recuadro("Inicio",
                    com.kiosco.util.Formato.moneda(turno.getMontoApertura()), null));

                // Movimientos con el saldo acumulado, en ORDEN CRONOLÓGICO. La
                // consulta suelta los devuelve del más nuevo al más viejo, y una
                // columna que acumula leída de arriba para abajo tiene que ir en
                // el sentido en que pasaron las cosas. El acumulado lo hace el
                // service: es la fórmula del efectivo esperado paso a paso, y si
                // se calculara acá serían dos maneras de contar la misma plata.
                DateTimeFormatter df = DateTimeFormatter.ofPattern("HH:mm:ss");

                for (CajaService.MovimientoConSaldo ms : cajaService.movimientosConSaldo(turno)) {
                    CajaMovimiento m = ms.movimiento;
                    modeloTabla.addRow(new Object[]{
                        m.getFechaMovimiento().format(df),
                        m.getTipoMovimiento(),
                        m.getMonto(),
                        ms.saldo,
                        m.getDescripcion(),
                        m.getUsuario() != null ? m.getUsuario().getUsername()
                                               : usuarioActual.getUsername()
                    });
                }

                // Ventas en efectivo: MISMA fuente que el arqueo de cierre
                // (calcularTotalesPorMetodo → sumarPorFormaPagoPorTurno, que EXCLUYE las
                // ventas ANULADA). Antes se sumaban a mano los CajaMovimiento VENTA_EFECTIVO,
                // que contaban las anuladas → doble fuente de verdad divergente.
                BigDecimal ventas = cajaService.calcularTotalesPorMetodo(turno.getId())
                        .getOrDefault(FormaPago.EFECTIVO, BigDecimal.ZERO);

                // Saldo: fuente única en el service (mismo número que el cierre)
                BigDecimal saldo = cajaService.calcularEfectivoEsperado(turno);

                // El número grande es la CANTIDAD, no el importe: "¿cuántas ventas
                // llevo?" es lo primero que se mira para saber si el turno viene
                // cargado, y el efectivo del cajón ya lo contesta el recuadro "En
                // Caja". El importe queda abajo, y dice "en efectivo" con todas las
                // letras — si no, un turno con 12 ventas y 3 pagadas con tarjeta
                // deja el número arriba sin relación con el de abajo.
                long cantidad = cajaService.contarVentasDelTurno(turno);
                lblTotalVentas.setText(recuadro("Ventas del turno",
                    String.valueOf(cantidad), new Color(0, 128, 0),
                    com.kiosco.util.Formato.moneda(ventas) + " en efectivo"));
                // Mismo criterio que SaldoRenderer en la tabla de abajo: un saldo
                // negativo no deberia pasar nunca, y si pasa hay que verlo. El azul
                // fijo lo dejaba con el mismo aspecto que un turno sano.
                lblSaldoTeorico.setText(recuadro("En Caja",
                    com.kiosco.util.Formato.moneda(saldo),
                    saldo.signum() < 0 ? new Color(200, 0, 0) : Color.BLUE));

            } else {
                lblEstado.setText(recuadro("ESTADO", "CERRADO", Color.RED));
                lblMontoInicial.setText(recuadro("Inicio", "-", null));
                lblTotalVentas.setText(recuadro("Ventas del turno", "-", null));
                lblSaldoTeorico.setText(recuadro("En Caja", "-", null));
            }
        } catch (Exception e) {
            com.kiosco.util.UiErrores.carga(this, "los datos de caja", e);
        }
    }

    private void abrirCajaUI() {
        AperturaCajaDialog d = new AperturaCajaDialog((Frame) SwingUtilities.getWindowAncestor(this), usuarioActual);
        d.setVisible(true); // El diálogo ya llama al service internamente si usas el original
        // Si el diálogo original llama a CajaTurnoService, debes actualizarlo para llamar a CajaService
        // O mejor: haz que el diálogo solo retorne el valor y este panel llame al service.
        refrescarDatos();
    }

    private void cerrarCajaUI() {
        try {
            // Obtener saldo actual calculado
            CajaTurno turno = cajaService.getTurnoActivo();
            if (turno == null) {
                JOptionPane.showMessageDialog(this, "No hay caja abierta");
                return;
            }
            
            // El esperado lo calcula el propio diálogo, contra el turno activo en
            // el momento de abrirlo: entre que se dibujó este panel y se apretó
            // "Cerrar Caja" puede haber entrado una venta.
            CierreCajaDialog d = new CierreCajaDialog((Frame)SwingUtilities.getWindowAncestor(this), usuarioActual);
            d.setVisible(true);
            if (d.isTurnoCerrado()) {
                refrescarDatos();
            }
        } catch (Exception e) {
             // ERROR (lo aplica UiErrores.operacion): el cierre de caja mueve dinero.
             com.kiosco.util.UiErrores.operacion(this, "cerrar la caja", e);
        }
    }

    private void nuevoMovimientoUI(boolean esIngreso) {
        MovimientoManualDialog d = new MovimientoManualDialog((Frame)SwingUtilities.getWindowAncestor(this), 
            esIngreso ? "Registrar Ingreso" : "Registrar Retiro", esIngreso, usuarioActual);
        d.setVisible(true);
        if(d.isAceptado()) refrescarDatos();
    }
    
    // Renderer simple para dinero
    class DineroRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if(value instanceof BigDecimal) {
                setText(com.kiosco.util.Formato.moneda((BigDecimal)value));
                setHorizontalAlignment(RIGHT);
                setForeground(isSelected ? Color.WHITE : new Color(0, 100, 0));
            }
            return c;
        }
    }

    /**
     * El saldo acumulado: en negrita y en negro, no en verde.
     *
     * La columna Monto va en verde porque es "lo que entró o salió en este
     * movimiento"; el saldo es otra cosa —cuánto hay en el cajón— y si las dos
     * columnas se pintan igual se leen como si fueran la misma clase de número.
     * En rojo si quedó negativo: no debería pasar nunca, y si pasa hay que verlo.
     */
    class SaldoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (value instanceof BigDecimal) {
                BigDecimal saldo = (BigDecimal) value;
                setText(com.kiosco.util.Formato.moneda(saldo));
                setHorizontalAlignment(RIGHT);
                setFont(getFont().deriveFont(java.awt.Font.BOLD));
                if (!isSelected) {
                    setForeground(saldo.signum() < 0 ? new Color(200, 0, 0)
                                                     : com.kiosco.util.Theme.TEXT_PRIMARY);
                }
            }
            return c;
        }
    }
}