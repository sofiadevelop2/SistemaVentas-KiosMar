package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;

import com.kiosco.constants.Permisos;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.service.CompraService;
import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ReporteService;
import com.kiosco.util.Formato;
import com.kiosco.util.Theme;

/**
 * Pantalla de inicio: el estado del kiosco de un vistazo.
 *
 * DOS VISTAS, NO UNA RECORTADA. Un vendedor ve caja y stock; un encargado ve
 * además ventas del día, cuentas por cobrar y compras con saldo. La diferencia
 * no se implementa apagándole casilleros al vendedor —una pantalla con huecos
 * parece rota— sino construyendo solo las tarjetas para las que el usuario tiene
 * permiso, igual que {@code MainWindow} arma el menú.
 *
 * NINGUNA CIFRA SE CALCULA ACÁ. Las cinco salen de métodos de Service que ya
 * existen y que otras pantallas usan:
 *
 *  - caja      → {@code CajaService.calcularEfectivoEsperado(turno)}
 *  - stock     → {@code ProductoService.resumenStock()}
 *  - ventas    → {@code ReporteService.ventasPorDia(hoy, hoy, usuario)}
 *  - cobrar    → {@code CuentaCorrienteService.resumenVencidas()}
 *  - compras   → {@code CompraService.resumenSaldosPendientes()}
 *
 * Si el panel hiciera sus propias sumas, cada número tendría dos versiones —el
 * problema que este sistema ya tuvo con la deuda de clientes, con el efectivo
 * esperado y con el stock bajo, las tres veces sin que nadie lo notara hasta que
 * dos pantallas mostraron cifras distintas.
 *
 * NO MUESTRA CASOS LÍMITE. Las cuentas sin fecha de origen y los productos sin
 * dato de stock existen y están contados, pero viven en las pantallas de detalle
 * y en el log. Un panel de inicio es para decidir en cinco segundos qué hacer
 * primero; meterle las excepciones lo convierte en una auditoría que nadie lee.
 *
 * NO SE AUTORREFRESCA. El Observer se sacó del sistema porque no podía funcionar
 * (MainWindow hace dispose() de la pantalla anterior antes de abrir la siguiente),
 * así que acá el refresco es explícito: el botón Actualizar, o volver a entrar.
 */
public class InicioFrame extends JInternalFrame {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(InicioFrame.class);

    private static final DateTimeFormatter HORA  = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM");

    /** Ancho fijo de tarjeta: dos por fila entran cómodas en 1200px. */
    private static final int ANCHO_TARJETA = 330;

    private final Usuario usuario;
    private final MainWindow ventana;

    private final CajaService cajaService = new CajaService();
    private final ProductoService productoService = new ProductoService();
    private final ReporteService reporteService = new ReporteService();
    private final CuentaCorrienteService ccService = new CuentaCorrienteService();
    private final CompraService compraService = new CompraService();

    private JPanel grilla;

    public InicioFrame(Usuario usuario, MainWindow ventana) {
        super("Inicio", false, false, false, false);
        this.usuario = usuario;
        this.ventana = ventana;
        initUI();
        cargar();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        cabecera.setBorder(BorderFactory.createEmptyBorder(16, 20, 6, 20));

        JLabel saludo = new JLabel(saludo() + ", " + primerNombre());
        saludo.setFont(new Font("Segoe UI", Font.BOLD, 20));
        saludo.setForeground(Theme.TEXT_PRIMARY);
        cabecera.add(saludo, BorderLayout.WEST);

        JButton btnActualizar = new JButton("Actualizar");
        btnActualizar.addActionListener(e -> cargar());
        Theme.secondary(btnActualizar);
        cabecera.add(btnActualizar, BorderLayout.EAST);

        add(cabecera, BorderLayout.NORTH);

        grilla = new JPanel(new GridBagLayout());
        grilla.setOpaque(false);
        grilla.setBorder(BorderFactory.createEmptyBorder(6, 20, 20, 20));

        JScrollPane scroll = new JScrollPane(grilla);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.PAGE_BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
    }

    private String primerNombre() {
        String n = usuario.getNombreCompleto();
        if (n == null || n.isBlank()) return usuario.getUsername();
        return n.trim().split("\\s+")[0];
    }

    private String saludo() {
        int h = java.time.LocalTime.now().getHour();
        if (h < 13) return "Buen día";
        if (h < 20) return "Buenas tardes";
        return "Buenas noches";
    }

    // ── Construcción de las tarjetas ────────────────────────────────────────

    /** Las tarjetas posibles, en el orden en que se muestran. */
    public enum Tarjeta { CAJA, STOCK, VENTAS_HOY, CUENTAS_POR_COBRAR, COMPRAS_CON_SALDO }

    /**
     * Qué tarjetas le tocan a un usuario. Separado del armado visual a propósito,
     * igual que {@code DialogoBaja.desdeIndice}: así la regla —que es la que
     * distingue la vista del vendedor de la del encargado— se puede verificar sin
     * abrir una ventana, que es donde no llega ninguna prueba.
     *
     * Cada tarjeta pide el permiso de la información que muestra, no el de la
     * pantalla a la que lleva. Stock acepta cualquiera de los dos permisos de
     * producto porque un vendedor tiene PRODUCTOS_STOCK y necesita saber qué falta
     * tanto como el encargado.
     */
    public static List<Tarjeta> tarjetasPara(Usuario u) {
        List<Tarjeta> out = new ArrayList<>();
        if (u == null) return out;
        if (u.hasPermission(Permisos.CAJA_APERTURA_CIERRE))      out.add(Tarjeta.CAJA);
        if (u.hasPermission(Permisos.PRODUCTOS_STOCK)
         || u.hasPermission(Permisos.PRODUCTOS_GESTION))         out.add(Tarjeta.STOCK);
        if (u.hasPermission(Permisos.REPORTES_VER))              out.add(Tarjeta.VENTAS_HOY);
        if (u.hasPermission(Permisos.CUENTAS_CORRIENTES_GESTION))out.add(Tarjeta.CUENTAS_POR_COBRAR);
        if (u.hasPermission(Permisos.COMPRAS_HISTORIAL))         out.add(Tarjeta.COMPRAS_CON_SALDO);
        return out;
    }

    /**
     * A qué pantalla manda el botón de la tarjeta de stock, o null si a ninguna.
     *
     * No es un detalle estético: Productos exige PRODUCTOS_GESTION y un vendedor no
     * lo tiene. Un botón fijo a Productos le daría por el panel un acceso que el
     * menú le niega — el panel no puede ser la puerta de atrás de los permisos.
     */
    public static String destinoStock(Usuario u) {
        if (u == null) return null;
        if (u.hasPermission(Permisos.PRODUCTOS_GESTION)) return "PRODUCTOS";
        if (u.hasPermission(Permisos.PRODUCTOS_STOCK))   return "MOVIMIENTOS";
        return null;
    }

    /**
     * Arma las tarjetas que le corresponden a este usuario y las acomoda de a dos
     * por fila.
     *
     * Cada tarjeta carga sus datos por separado y atrapa su propio error: son
     * cinco consultas distintas y que falle una no puede dejar el panel entero en
     * blanco. La tarjeta que falla lo dice y las otras cuatro siguen sirviendo.
     */
    private void cargar() {
        grilla.removeAll();

        List<JPanel> tarjetas = new ArrayList<>();
        for (Tarjeta cual : tarjetasPara(usuario)) {
            switch (cual) {
                case CAJA:               tarjetas.add(tarjetaCaja()); break;
                case STOCK:              tarjetas.add(tarjetaStock()); break;
                case VENTAS_HOY:         tarjetas.add(tarjetaVentasHoy()); break;
                case CUENTAS_POR_COBRAR: tarjetas.add(tarjetaCuentasPorCobrar()); break;
                case COMPRAS_CON_SALDO:  tarjetas.add(tarjetaComprasConSaldo()); break;
            }
        }

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(8, 8, 8, 8);
        g.anchor = GridBagConstraints.NORTHWEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 0.5;

        for (int i = 0; i < tarjetas.size(); i++) {
            g.gridx = i % 2;
            g.gridy = i / 2;
            grilla.add(tarjetas.get(i), g);
        }

        // Empuja todo hacia arriba: sin esto las tarjetas se estiran verticalmente.
        g.gridx = 0;
        g.gridy = (tarjetas.size() + 1) / 2;
        g.gridwidth = 2;
        g.weighty = 1.0;
        g.fill = GridBagConstraints.BOTH;
        grilla.add(Box.createGlue(), g);

        grilla.revalidate();
        grilla.repaint();
    }

    private boolean puede(String permiso) {
        return usuario != null && usuario.hasPermission(permiso);
    }

    // ── Las cinco tarjetas ──────────────────────────────────────────────────

    private JPanel tarjetaCaja() {
        JPanel t = tarjeta("Caja");
        try {
            CajaTurno turno = cajaService.getTurnoActivo();
            if (turno == null) {
                t.add(estado("CERRADA", Theme.BADGE_NEUTRAL_TEXT));
                t.add(detalle("Sin turno abierto"));
            } else {
                t.add(estado("ABIERTA", Theme.BADGE_ACTIVE_TEXT));

                // Si el turno no es de hoy se dice la fecha, no solo la hora: una
                // caja que quedó abierta de ayer es justo lo que un panel tiene que
                // hacer visible, no disimular mostrando "desde 09:15".
                LocalDate dia = turno.getFechaApertura().toLocalDate();
                String desde = dia.equals(LocalDate.now())
                    ? "desde las " + turno.getFechaApertura().format(HORA)
                    : "abierta desde el " + dia.format(FECHA)
                      + " a las " + turno.getFechaApertura().format(HORA);
                t.add(detalle(desde));

                t.add(Box.createVerticalStrut(6));
                t.add(cifra(Formato.moneda(cajaService.calcularEfectivoEsperado(turno))));
                t.add(detalle("efectivo esperado en el cajón"));
            }
            t.add(Box.createVerticalStrut(10));
            t.add(boton("Control de Caja", () -> ventana.abrirControlCaja()));
        } catch (Exception e) {
            falla(t, "el estado de la caja", e);
        }
        return t;
    }

    private JPanel tarjetaStock() {
        JPanel t = tarjeta("Stock");
        try {
            ProductoService.ResumenStock r = productoService.resumenStock();

            t.add(renglon("Sin stock", String.valueOf(r.sinStock),
                r.sinStock > 0 ? Theme.BADGE_DANGER_TEXT : Theme.TEXT_SECONDARY));
            t.add(renglon("Bajo mínimo", String.valueOf(r.bajoMinimo),
                r.bajoMinimo > 0 ? Theme.BADGE_WARNING_TEXT : Theme.TEXT_SECONDARY));

            if (r.totalAReponer() == 0) {
                t.add(Box.createVerticalStrut(4));
                t.add(detalle("Nada para reponer."));
            }

            t.add(Box.createVerticalStrut(10));
            String destino = destinoStock(usuario);
            if ("PRODUCTOS".equals(destino)) {
                t.add(boton("Ver Productos", () -> ventana.abrirProductos()));
            } else if ("MOVIMIENTOS".equals(destino)) {
                t.add(boton("Movimientos de Stock", () -> ventana.abrirMovimientosStock()));
            }
        } catch (Exception e) {
            falla(t, "el resumen de stock", e);
        }
        return t;
    }

    private JPanel tarjetaVentasHoy() {
        JPanel t = tarjeta("Ventas de hoy");
        try {
            LocalDate hoy = LocalDate.now();
            List<ReporteVentaItem> dia = reporteService.ventasPorDia(hoy, hoy, usuario);

            // Un día sin ventas devuelve lista VACÍA, no una fila en cero: el GROUP BY
            // no produce fila. Sin este caso, un lunes tranquilo dejaría la tarjeta en
            // blanco y parecería rota.
            if (dia.isEmpty()) {
                t.add(cifra(Formato.moneda(java.math.BigDecimal.ZERO)));
                t.add(detalle("todavía no se vendió nada hoy"));
            } else {
                ReporteVentaItem v = dia.get(0);
                t.add(cifra(Formato.moneda(v.getTotal())));
                t.add(detalle(v.getCantidad() == 1 ? "1 venta" : v.getCantidad() + " ventas"));
            }

            t.add(Box.createVerticalStrut(10));
            if (puede(Permisos.VENTAS_HISTORIAL)) {
                t.add(boton("Ver Ventas", () -> ventana.abrirHistorialVentas()));
            }
        } catch (Exception e) {
            falla(t, "las ventas de hoy", e);
        }
        return t;
    }

    private JPanel tarjetaCuentasPorCobrar() {
        JPanel t = tarjeta("Cuentas por cobrar");
        try {
            CuentaCorrienteService.ResumenVencidas r = ccService.resumenVencidas();

            if (r.cantidad == 0) {
                t.add(cifra(Formato.moneda(java.math.BigDecimal.ZERO)));
                t.add(detalle("nada vencido"));
            } else {
                t.add(cifraColor(Formato.moneda(r.total), Theme.BADGE_DANGER_TEXT));
                t.add(detalle((r.cantidad == 1 ? "1 cuenta vencida" : r.cantidad + " cuentas vencidas")
                    + " · más de " + r.diasPlazo + " días"));
            }

            t.add(Box.createVerticalStrut(10));
            t.add(boton("Ver Cuentas Ctes.", () -> ventana.abrirCuentasCorrientes()));
        } catch (Exception e) {
            falla(t, "las cuentas por cobrar", e);
        }
        return t;
    }

    private JPanel tarjetaComprasConSaldo() {
        JPanel t = tarjeta("Compras con saldo");
        try {
            CompraService.ResumenSaldos r = compraService.resumenSaldosPendientes();

            if (r.cantidad == 0) {
                t.add(cifra(Formato.moneda(java.math.BigDecimal.ZERO)));
                t.add(detalle("no se le debe nada a proveedores"));
            } else {
                t.add(cifra(Formato.moneda(r.total)));
                t.add(detalle(r.cantidad == 1 ? "1 compra impaga" : r.cantidad + " compras impagas"));
            }

            t.add(Box.createVerticalStrut(10));
            t.add(boton("Ver Compras", () -> ventana.abrirHistorialCompras()));
        } catch (Exception e) {
            falla(t, "las compras con saldo", e);
        }
        return t;
    }

    // ── Piezas visuales ─────────────────────────────────────────────────────

    private JPanel tarjeta(String titulo) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Theme.CARD_WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER_LIGHT),
            BorderFactory.createEmptyBorder(14, 16, 14, 16)));
        p.setPreferredSize(new java.awt.Dimension(ANCHO_TARJETA, 165));

        JLabel l = new JLabel(titulo.toUpperCase());
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setForeground(Theme.TEXT_SECONDARY);
        l.setAlignmentX(LEFT_ALIGNMENT);
        p.add(l);
        p.add(Box.createVerticalStrut(8));
        return p;
    }

    /** El número grande de la tarjeta. */
    private JLabel cifra(String texto) {
        return cifraColor(texto, Theme.TEXT_PRIMARY);
    }

    private JLabel cifraColor(String texto, Color color) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("Segoe UI", Font.BOLD, 22));
        l.setForeground(color);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private JLabel estado(String texto, Color color) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("Segoe UI", Font.BOLD, 16));
        l.setForeground(color);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private JLabel detalle(String texto) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        l.setForeground(Theme.TEXT_SECONDARY);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    /** Renglón "etiqueta ....... valor", para la tarjeta de stock. */
    private JPanel renglon(String etiqueta, String valor, Color colorValor) {
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.setAlignmentX(LEFT_ALIGNMENT);
        fila.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 26));

        JLabel e = new JLabel(etiqueta);
        e.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        e.setForeground(Theme.TEXT_SECONDARY);

        JLabel v = new JLabel(valor, SwingConstants.RIGHT);
        v.setFont(new Font("Segoe UI", Font.BOLD, 17));
        v.setForeground(colorValor);

        fila.add(e, BorderLayout.WEST);
        fila.add(v, BorderLayout.EAST);
        return fila;
    }

    private JButton boton(String texto, Runnable accion) {
        JButton b = new JButton(texto);
        b.setAlignmentX(LEFT_ALIGNMENT);
        b.addActionListener(e -> accion.run());
        Theme.secondary(b);
        return b;
    }

    /**
     * Una tarjeta que no pudo cargar lo dice y no molesta más.
     *
     * A propósito NO usa {@code UiErrores}: son cinco consultas independientes y
     * cinco diálogos modales encadenados al abrir el inicio sería insoportable —
     * y peor, taparían la pantalla justo cuando el usuario recién entra. El error
     * queda en el log completo; en la tarjeta queda el aviso.
     */
    private void falla(JPanel t, String queSeCargaba, Exception e) {
        log.warn("No se pudo cargar {} en la pantalla de inicio: {}", queSeCargaba, e.getMessage(), e);
        JLabel l = new JLabel("No se pudo cargar.");
        l.setFont(new Font("Segoe UI", Font.ITALIC, 13));
        l.setForeground(Theme.TEXT_INACTIVE);
        l.setAlignmentX(LEFT_ALIGNMENT);
        t.add(l);
    }
}
