package com.kiosco.ui;

import com.kiosco.constants.EstadoCaja;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA el Control de Caja: abrir, cerrar y meter o sacar efectivo del turno.
//
// Ejemplo: arriba se lee "Abierta · Inicio $5.000 + Entradas $20.000 − Salidas $3.000 = En Caja
// $22.000"; abajo, cada movimiento con la plata que quedó después.
// Solo se prenden los botones que tienen sentido: con la caja cerrada, solo "Abrir"; abierta,
// todos menos "Abrir". Cada acción se hace en su ventana (AperturaCajaDialog, CierreCajaDialog,
// MovimientoManualDialog) y la revisa CajaService (CAJA_APERTURA_CIERRE para abrir y cerrar;
// CAJA_MOVIMIENTOS para ingresos y retiros).
//
// Mapa del archivo:
// - ControlCajaPanel: Arma el panel y lo llena con el estado actual de la caja.
// LÓGICA (lo que hace la pantalla):
// - refrescarDatos: Vuelve a leer la caja y redibuja todo el panel; se llama al abrir la pantalla
//   y después de cada acción que pudo cambiar el turno.
// - abrirCajaUI: Abre el diálogo de apertura de caja y, al volver, refresca el panel.
// - cerrarCajaUI: Inicia el cierre de caja.
// - nuevoMovimientoUI: Abre el diálogo para registrar un movimiento manual de efectivo en el turno
//   abierto (plata que entra o sale del cajón sin ser una venta, por ejemplo el dueño que deja
//   cambio).
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el panel de Caja.
// - agregarTarjeta: Agrega un recuadro al resumen, ocupando por igual el ancho que sobra.
// - agregarOperador: Agrega el signo (+, −, =) entre dos recuadros, sin ocupar ancho.
// - crearLabelInfo: Crea un recuadro del panel superior ya centrado, con su título y su valor
//   inicial.
// - recuadro: Un recuadro de arriba: el título chico y el valor grande debajo, del color pedido
//   (null = el común).
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JButton: un botón.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ControlCajaPanel extends JPanel {

    // Usuario con la sesión abierta; se pasa a los diálogos para que el service verifique sus permisos y registre quién operó.
    private final Usuario usuarioActual;
    // Fuente única de datos y reglas de caja (turno activo, saldos, aperturas, cierres, movimientos).
    private final CajaService cajaService;

    // UI
    private JLabel lblEstado;
    private JLabel lblInicio;
    // Todo lo que sumó efectivo en el turno: ventas en efectivo + ingresos manuales.
    private JLabel lblEntradas;
    // Todo lo que salió: retiros, gastos y pagos a proveedor en efectivo.
    private JLabel lblSalidas;
    // Efectivo que debería haber en el cajón según el sistema ("En Caja"), antes de contarlo físicamente.
    private JLabel lblEnCaja;
    private JButton btnAbrir;
    private JButton btnCerrar;
    private JButton btnIngreso;
    private JButton btnEgreso;
    private JTable tablaMovimientos;
    private DefaultTableModel modeloTabla;

    // Arma el panel y lo llena con el estado actual de la caja.
    //
    // usuario = usuario logueado, quien figura en las operaciones que se hagan desde el panel
    public ControlCajaPanel(Usuario usuario) {
        this.usuarioActual = usuario;
        this.cajaService = new CajaService();
        
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        construirPantalla();
        refrescarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Vuelve a leer la caja y redibuja todo el panel; se llama al abrir la pantalla y después de
    // cada acción que pudo cambiar el turno.
    // 1) Busca el turno activo. Si hay uno, la caja está abierta: se habilitan cerrar,
    //    ingreso y retiro, y se deshabilita abrir. Si no hay, ocurre lo contrario.
    // 2) Con caja abierta: carga la tabla de movimientos con su saldo acumulado y arma el
    //    resumen: inicio, entradas (ventas + ingresos), salidas (egresos) y el efectivo esperado.
    // 3) Con caja cerrada: los recuadros muestran un guion.
    // Si la lectura falla: muestra el aviso estándar de error de carga.
    // Solo lee: no modifica la base.
    public void refrescarDatos() {
        try {
            // 1) ¿Hay turno abierto? Según eso, qué botones se pueden usar.
            CajaTurno turno = cajaService.getTurnoActivo();
            boolean abierta = (turno != null);

            btnAbrir.setEnabled(!abierta);
            btnCerrar.setEnabled(abierta);
            btnIngreso.setEnabled(abierta);
            btnEgreso.setEnabled(abierta);

            modeloTabla.setRowCount(0);

            if (abierta) {
                // 2) Caja abierta: estado, inicio, tabla de movimientos y la cuenta de la caja.
                lblEstado.setText(recuadro("Estado", "Abierto", Theme.TEXT_OK));
                lblInicio.setText(recuadro("Inicio",
                    Formato.moneda(turno.getMontoApertura()), null));

                // Movimientos con el saldo acumulado, en ORDEN CRONOLÓGICO: una columna que
                // acumula debe leerse de arriba hacia abajo en el orden en que ocurrieron
                // los hechos. El acumulado lo calcula el service (es la fórmula del efectivo
                // esperado paso a paso), para tener una sola manera de contar la plata.
                // Con la fecha: un turno puede cruzar la medianoche (una venta a las 23:58 y la
                // siguiente a las 00:00 del otro día), y solo con la hora no se entendería el orden.
                DateTimeFormatter formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

                for (CajaService.MovimientoConSaldo movimiento : cajaService.movimientosConSaldo(turno)) {
                    CajaMovimiento cajaMovimiento = movimiento.movimiento;
                    modeloTabla.addRow(new Object[]{
                        cajaMovimiento.getFechaMovimiento().format(formato),
                        cajaMovimiento.getTipoMovimiento(),
                        cajaMovimiento.getMonto(),
                        movimiento.saldo,
                        cajaMovimiento.getDescripcion(),
                        cajaMovimiento.getUsuario().getNombreCompleto()
                    });
                }

                // Efectivo esperado: inicio + entradas − salidas, en un único lugar del service (el
                // mismo número que usa el cierre). Las tarjetas de abajo son sus mismos sumandos,
                // así la cuenta cierra sola en pantalla.
                BigDecimal saldo = cajaService.calcularEfectivoEsperado(turno);

                // Entradas = lo que sumó efectivo en el cajón: ventas en efectivo + ingresos
                // manuales. Se usa calcularVentasEfectivo (los movimientos VENTA_EFECTIVO, los
                // mismos que suma el efectivo esperado), NO el total por método (que descuenta las
                // ventas anuladas): si no, no cerraría contra Salidas, que incluye la anulación.
                BigDecimal ingresos = cajaService.calcularIngresosManuales(turno);
                BigDecimal entradas = cajaService.calcularVentasEfectivo(turno).add(ingresos);
                lblEntradas.setText(recuadro("Entradas", Formato.moneda(entradas), Theme.TEXT_OK));

                // Salidas = retiros, gastos y pagos a proveedor en efectivo.
                BigDecimal salidas = cajaService.calcularEgresos(turno);
                lblSalidas.setText(recuadro("Salidas", Formato.moneda(salidas), Theme.TEXT_DANGER));

                // Con la cuenta inicio + entradas − salidas = en caja, los tres de arriba explican
                // este número. Un saldo negativo no debería ocurrir; si ocurre, se resalta en rojo.
                lblEnCaja.setText(recuadro("En Caja",
                    Formato.moneda(saldo),
                    saldo.signum() < 0 ? Theme.TEXT_DANGER : Theme.TEXT_INFO));

            } else {
                // 3) Caja cerrada: un guion en cada recuadro.
                lblEstado.setText(recuadro("Estado", "Cerrado", Theme.TEXT_DANGER));
                lblInicio.setText(recuadro("Inicio", "-", null));
                lblEntradas.setText(recuadro("Entradas", "-", null));
                lblSalidas.setText(recuadro("Salidas", "-", null));
                lblEnCaja.setText(recuadro("En Caja", "-", null));
            }
        } catch (Exception e) {
            // Si la lectura falla: aviso de error de carga.
            UiErrores.carga(this, "los datos de caja", e);
        }
    }

    // Abre el diálogo de apertura de caja y, al volver, refresca el panel.
    // El turno lo crea el propio diálogo mediante CajaService.abrirCaja (que exige
    // CAJA_APERTURA_CIERRE); se refresca siempre porque el panel no sabe si el usuario aceptó o canceló.
    private void abrirCajaUI() {
        AperturaCajaDialog dialogo = new AperturaCajaDialog((Frame) SwingUtilities.getWindowAncestor(this), usuarioActual);
        dialogo.setVisible(true); // modal: el diálogo abre el turno por sí mismo mediante CajaService
        refrescarDatos();
    }

    // Inicia el cierre de caja.
    // 1) Comprobar que haya un turno abierto; si no, avisar.
    // 2) Abrir el diálogo de cierre, donde se ingresa el efectivo contado (arqueo).
    // 3) Si el turno quedó cerrado, refrescar el panel.
    // Si algo falla: se informa como error de operación, porque cerrar la caja mueve dinero.
    private void cerrarCajaUI() {
        try {
            // 1) ¿Hay turno abierto?
            CajaTurno turno = cajaService.getTurnoActivo();
            if (turno == null) {
                Avisos.advertencia(this, "No hay caja abierta");
                return;
            }
            
            // 2) Diálogo de cierre. El monto esperado lo calcula el propio diálogo contra el turno activo al
            // abrirlo: entre que se dibujó este panel y se apretó "Cerrar Caja" puede
            // haber entrado una venta.
            CierreCajaDialog dialogo = new CierreCajaDialog((Frame)SwingUtilities.getWindowAncestor(this), usuarioActual);
            dialogo.setVisible(true);
            // 3) Si se cerró, refrescar.
            if (dialogo.isTurnoCerrado()) {
                refrescarDatos();
            }
        } catch (Exception e) {
             // Si algo falla: error de operación (UiErrores.operacion), porque el cierre mueve dinero.
             UiErrores.operacion(this, "cerrar la caja", e);
        }
    }

    // Abre el diálogo para registrar un movimiento manual de efectivo en el turno abierto
    // (plata que entra o sale del cajón sin ser una venta, por ejemplo el dueño que deja cambio).
    //
    // esIngreso = true para un ingreso (entra plata al cajón), false para un retiro (sale plata)
    private void nuevoMovimientoUI(boolean esIngreso) {
        MovimientoManualDialog dialogo = new MovimientoManualDialog((Frame)SwingUtilities.getWindowAncestor(this), 
            esIngreso ? "Registrar Ingreso" : "Registrar Retiro", esIngreso, usuarioActual);
        dialogo.setVisible(true);
        if(dialogo.isAceptado()) refrescarDatos();
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma el panel de Caja.
    // Ejemplo: Estado ABIERTO · Inicio $5.000 + Entradas $12.300 − Salidas $800 = En Caja $16.500
    // 1) Arriba: el resumen, que se lee como una cuenta (inicio + entradas − salidas = en caja).
    // 2) En el medio: la tabla de movimientos del turno. "Saldo" es lo que queda en el cajón después
    //    de cada fila (así se ve con cuánto quedó tras un retiro, sin sumar a mano).
    // 3) Abajo: los cuatro botones.
    // 4) Qué hace cada botón.
    private void construirPantalla() {
        // 1) Resumen: Estado · Inicio + Entradas − Salidas = En Caja.
        JPanel pTop = new JPanel(new GridBagLayout());
        pTop.setBorder(BorderFactory.createTitledBorder("Estado de Caja"));
        pTop.setPreferredSize(new Dimension(0, 80));

        lblEstado = crearLabelInfo("Estado", EstadoCaja.CERRADO, Theme.TEXT_INACTIVE);
        lblInicio = crearLabelInfo("Inicio", Formato.moneda(BigDecimal.ZERO), Theme.TEXT_PRIMARY);
        lblEntradas = crearLabelInfo("Entradas", Formato.moneda(BigDecimal.ZERO), Theme.TEXT_OK);
        lblSalidas = crearLabelInfo("Salidas", Formato.moneda(BigDecimal.ZERO), Theme.TEXT_DANGER);
        lblEnCaja = crearLabelInfo("En Caja", Formato.moneda(BigDecimal.ZERO), Theme.TEXT_INFO);

        agregarTarjeta(pTop, lblEstado);
        agregarTarjeta(pTop, lblInicio);
        agregarOperador(pTop, "+");
        agregarTarjeta(pTop, lblEntradas);
        agregarOperador(pTop, "\u2212"); // signo menos
        agregarTarjeta(pTop, lblSalidas);
        agregarOperador(pTop, "=");
        agregarTarjeta(pTop, lblEnCaja);

        add(pTop, BorderLayout.NORTH);

        // 2) Tabla de movimientos.
        modeloTabla = new DefaultTableModel(
                new String[]{"Fecha y hora", "Tipo", "Monto", "Saldo", "Descripción", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        tablaMovimientos = new JTable(modeloTabla);
        tablaMovimientos.setRowHeight(25);
        tablaMovimientos.getColumnModel().getColumn(1).setCellRenderer(new TipoRenderer());
        tablaMovimientos.getColumnModel().getColumn(2).setCellRenderer(new DineroRenderer());
        tablaMovimientos.getColumnModel().getColumn(3).setCellRenderer(new SaldoRenderer());
        
        add(Theme.tablaConEstadoVacio(tablaMovimientos,
            "Sin movimientos en este turno",
            "Van a aparecer acá a medida que vendas, cobres o registres retiros"), BorderLayout.CENTER);

        // 3) Botones.
        JPanel pBotones = new JPanel(new FlowLayout(FlowLayout.CENTER, 20, 10));
        
        // Los colores no se ponen acá: Theme los pinta según el texto al abrir la pantalla.
        //   ABRIR CAJA            → azul oscuro
        //   Registrar Ingreso (+) → verde
        //   Registrar Retiro (-)  → amarillo
        //   CERRAR CAJA           → rojo, con borde
        btnAbrir   = new JButton("ABRIR CAJA");
        btnCerrar  = new JButton("CERRAR CAJA");
        btnIngreso = new JButton("Registrar Ingreso (+)");
        btnEgreso  = new JButton("Registrar Retiro (-)");

        // Mismo margen en los cuatro, para que el texto quede centrado y no se corte abajo.
        Insets margenes = new Insets(12, 18, 12, 18);
        for (JButton boton : new JButton[]{btnAbrir, btnIngreso, btnEgreso, btnCerrar}) {
            boton.setMargin(margenes);
            boton.setVerticalAlignment(SwingConstants.CENTER);
        }

        pBotones.add(btnAbrir);
        pBotones.add(btnIngreso);
        pBotones.add(btnEgreso);
        pBotones.add(btnCerrar);

        add(pBotones, BorderLayout.SOUTH);

        // 4) Qué hace cada botón.
        btnAbrir.addActionListener(e -> abrirCajaUI());
        btnCerrar.addActionListener(e -> cerrarCajaUI());
        btnIngreso.addActionListener(e -> nuevoMovimientoUI(true));
        btnEgreso.addActionListener(e -> nuevoMovimientoUI(false));
    }

    // Agrega un recuadro al resumen, ocupando por igual el ancho que sobra.
    private static void agregarTarjeta(JPanel panel, JLabel tarjeta) {
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.fill = GridBagConstraints.HORIZONTAL;
        ubicacion.weightx = 1;
        panel.add(tarjeta, ubicacion);
    }

    // Agrega el signo (+, −, =) entre dos recuadros, sin ocupar ancho.
    private static void agregarOperador(JPanel panel, String signo) {
        JLabel etiqueta = new JLabel(signo);
        etiqueta.setForeground(Theme.TEXT_SECONDARY);
        etiqueta.setFont(etiqueta.getFont().deriveFont(18f));
        etiqueta.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        GridBagConstraints ubicacion = new GridBagConstraints();
        ubicacion.weightx = 0;
        panel.add(etiqueta, ubicacion);
    }

    // Crea un recuadro del panel superior ya centrado, con su título y su valor inicial.
    private JLabel crearLabelInfo(String titulo, String valor, Color colorValor) {
        JLabel etiqueta = new JLabel(recuadro(titulo, valor, colorValor));
        etiqueta.setHorizontalAlignment(SwingConstants.CENTER);
        return etiqueta;
    }

    // Un recuadro de arriba: el título chico y el valor grande debajo, del color pedido (null = el común).
    // Ejemplo: recuadro("En Caja", "$16.500,00", azul).
    // El valor llega ya con formato ("$1.000,00", no "1000.00"): donde se cuenta efectivo, sin el
    // punto de los miles es fácil leer mal un cero.
    private String recuadro(String titulo, String valor, Color color) {
        return recuadro(titulo, valor, color, null);
    }

    // Igual, con una línea chica debajo del valor (pie), o sin ella si es null.
    private String recuadro(String titulo, String valor, Color color, String pie) {
        String tag = color == null ? "" :
            " color='" + String.format("#%06x", color.getRGB() & 0xFFFFFF) + "'";
        return "<html><center>" + titulo
             + "<br><font size='5'" + tag + ">" + valor + "</font>"
             + (pie == null ? "" : "<br><font size='2' color='#5A6375'>" + pie + "</font>")
             + "</center></html>";
    }
    
    // La columna Tipo: el código escrito normal ("VENTA_EFECTIVO" → "Venta efectivo") y en color:
    // verde lo que entra, rojo lo que sale, azul la apertura y el cierre.
    class TipoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String tipo = String.valueOf(value);
            setText(Theme.textoDeEstado(tipo.replace('_', ' ')));
            if (!isSelected) setForeground(Theme.colorDeMovimientoCaja(tipo));
            return componente;
        }
    }

    // La columna Monto: con formato de plata ("$1.500,00"), a la derecha.
    class DineroRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if(value instanceof BigDecimal) {
                setText(Formato.moneda((BigDecimal)value));
                setHorizontalAlignment(RIGHT);
                setForeground(isSelected ? Theme.TEXTO_SOBRE_OSCURO : Theme.TEXT_PRIMARY);
            }
            return componente;
        }
    }

    // La columna Saldo: lo que queda en el cajón después de ese movimiento, a la derecha. En rojo si
    // quedó negativo (no debería pasar).
    class SaldoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (value instanceof BigDecimal) {
                BigDecimal saldo = (BigDecimal) value;
                setText(Formato.moneda(saldo));
                setHorizontalAlignment(RIGHT);
                if (!isSelected) {
                    setForeground(saldo.signum() < 0 ? Theme.TEXT_DANGER
                                                     : Theme.TEXT_PRIMARY);
                }
            }
            return componente;
        }
    }
}