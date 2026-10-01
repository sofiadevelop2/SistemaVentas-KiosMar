package com.kiosco.ui;

import com.kiosco.constants.FormaPago;

import com.kiosco.controller.VentaPresenter;
import com.kiosco.model.*;
import com.kiosco.service.*;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * POS estilo AMELIA: zona izquierda (cliente + producto + carrito), zona derecha
 * (resumen + descuento + formas de pago tipo toggle + un único botón COBRAR).
 *
 * Reusa SOLO el API existente de VentaPresenter (no se toca el presenter ni los services).
 * Los pagos se administran en la UI (métodos activos con su monto) y se confirman
 * recién al COBRAR; durante la edición no se agregan Pago a la venta.
 */
public class PointOfSaleFrame extends JInternalFrame implements VentaView {

    private final VentaPresenter presenter;
    private final Usuario usuarioActual;

    /**
     * Todas las ventas de esta pantalla se registran con el mismo tipo.
     *
     * Había un combo "Tipo" con PUBLICO / INTERNA arriba de todo, que el cajero
     * tenía que mirar en cada venta aunque siempre eligiera lo mismo. El campo es
     * un String libre en Venta, así que las ventas viejas conservan su "PUBLICO" o
     * "INTERNA" en el historial: solo cambia lo que se registra de acá en más.
     */
    private static final String TIPO_VENTA = "VENTA";

    // --- Izquierda ---
    private JTextField txtBuscarCli;
    private JLabel lblDatosCliente;
    private Autocomplete<Cliente> autoCli;
    private boolean suprimirBusquedaCliente = false;
    private boolean clienteSeleccionado = false;

    private JTextField txtBuscarProd;
    private Autocomplete<Producto> autoProd;

    // Configuración de transferencia (leída de la tabla configuracion)
    private final ConfiguracionService configService = new ConfiguracionService();
    private String cbuConfig = "";
    private String aliasConfig = "";
    private String bancoConfig = "";

    private JPanel pCarritoRows;
    private JLabel lblContadorItems;
    private List<VentaDetalle> carritoActual = new ArrayList<>();

    // --- Derecha (resumen) ---
    private JLabel lblSubtotal, lblDescMonto, lblDeudaMonto, lblTotal;
    private JLabel lblDescRowLabel, lblDeudaRowLabel;
    private BigDecimal subtotalActual = BigDecimal.ZERO;
    private BigDecimal totalActual = BigDecimal.ZERO;
    private BigDecimal descuentoActual = BigDecimal.ZERO;

    // --- Descuento ---
    private JTextField txtDescPorcentaje, txtDescMonto;

    // --- Formas de pago (toggle) ---
    private final Map<String, JToggleButton> botonesMetodo = new LinkedHashMap<>();
    private final Map<String, MetodoPago> metodosActivos = new LinkedHashMap<>();
    private JPanel pMetodosContainer;
    private JLabel lblEstadoPago;
    private JButton btnCobrar;

    private int pagoCount = 0; // cantidad de Pago en la venta (sincronizado por actualizarListaPagos)

    public PointOfSaleFrame(Usuario usuarioActual) {
        super("Punto de Venta", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.presenter = new VentaPresenter(
            this, usuarioActual,
            new VentaService(), new ProductoService(),
            new ClienteService(), new CuentaCorrienteService());
        // Datos de transferencia desde Configuración del sistema
        this.cbuConfig = configService.getString("cbu", "");
        this.aliasConfig = configService.getString("alias", "");
        this.bancoConfig = configService.getString("banco_transferencia", "");
        initUI();
        this.presenter.iniciarNuevaVenta();
        this.presenter.setTipoVenta(TIPO_VENTA);
    }

    // ════════════════════════════ LAYOUT ════════════════════════════
    private void initUI() {
        setLayout(new BorderLayout());
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildIzquierda(), buildDerecha());
        split.setResizeWeight(0.6);
        split.setDividerLocation(720);
        add(split, BorderLayout.CENTER);
    }

    private JComponent buildIzquierda() {
        JPanel p = new JPanel(new BorderLayout(5, 5));

        JPanel pTop = new JPanel();
        pTop.setLayout(new BoxLayout(pTop, BoxLayout.Y_AXIS));

        // Cliente
        JPanel pCli = new JPanel(new BorderLayout(5, 2));
        pCli.setBorder(new TitledBorder("Cliente (opcional)"));
        JPanel pCliSearch = new JPanel(new BorderLayout(5, 0));
        txtBuscarCli = new JTextField();
        autoCli = new Autocomplete<>(txtBuscarCli,
            (c) -> c.getNombreCompleto() + (c.getDocumento() != null && !c.getDocumento().isEmpty() ? "  (DNI " + c.getDocumento() + ")" : ""),
            this::seleccionarClienteDelPopup);
        txtBuscarCli.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { onBuscarClienteIncremental(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { onBuscarClienteIncremental(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { onBuscarClienteIncremental(); }
        });
        JButton btnLimpiarCli = new JButton("X");
        btnLimpiarCli.setToolTipText("Quitar cliente (Consumidor Final)");
        btnLimpiarCli.addActionListener(e -> { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; autoCli.ocultar(); presenter.quitarCliente(); });
        JButton btnNuevoCli = new JButton("Nuevo (+)");
        btnNuevoCli.addActionListener(e -> abrirNuevoCliente());
        JPanel pCliBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        pCliBtns.add(btnLimpiarCli); pCliBtns.add(btnNuevoCli);
        pCliSearch.add(new JLabel("Buscar: "), BorderLayout.WEST);
        pCliSearch.add(txtBuscarCli, BorderLayout.CENTER);
        pCliSearch.add(pCliBtns, BorderLayout.EAST);
        lblDatosCliente = new JLabel("Consumidor Final");
        lblDatosCliente.setFont(new Font("SansSerif", Font.BOLD, 13));
        pCli.add(pCliSearch, BorderLayout.NORTH);
        pCli.add(lblDatosCliente, BorderLayout.CENTER);
        pCli.setAlignmentX(Component.LEFT_ALIGNMENT);
        pTop.add(pCli);

        // Producto
        JPanel pProd = new JPanel(new BorderLayout(5, 0));
        pProd.setBorder(new TitledBorder("Buscar Producto"));
        txtBuscarProd = new JTextField();
        txtBuscarProd.setFont(new Font("SansSerif", Font.PLAIN, 16));
        txtBuscarProd.addActionListener(e -> buscarProductoUI(true));
        autoProd = new Autocomplete<>(txtBuscarProd,
            (pr) -> pr.getNombre() + "   —   " + com.kiosco.util.Formato.moneda(pr.getPrecioVenta()) + "   (stock " + pr.getStockActual() + ")",
            (pr) -> presenter.agregarProductoSeleccionado(pr));
        txtBuscarProd.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { buscarProductoUI(false); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { buscarProductoUI(false); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { buscarProductoUI(false); }
        });
        JButton btnNuevoProd = new JButton("Nuevo (+)");
        btnNuevoProd.addActionListener(e -> abrirNuevoProducto());
        pProd.add(txtBuscarProd, BorderLayout.CENTER);
        pProd.add(btnNuevoProd, BorderLayout.EAST);
        pProd.setAlignmentX(Component.LEFT_ALIGNMENT);
        pTop.add(pProd);

        p.add(pTop, BorderLayout.NORTH);

        // Carrito
        JPanel pCarrito = new JPanel(new BorderLayout(5, 5));
        pCarrito.setBorder(new TitledBorder("Carrito"));
        JPanel pCarritoHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton btnVaciar = new JButton("Vaciar");
        btnVaciar.addActionListener(e -> vaciarCarrito());
        pCarritoHeader.add(btnVaciar);
        pCarrito.add(pCarritoHeader, BorderLayout.NORTH);
        pCarritoRows = new JPanel();
        pCarritoRows.setLayout(new BoxLayout(pCarritoRows, BoxLayout.Y_AXIS));
        pCarrito.add(new JScrollPane(pCarritoRows), BorderLayout.CENTER);
        p.add(pCarrito, BorderLayout.CENTER);

        // Pie izquierda
        JPanel pBot = new JPanel(new BorderLayout());
        lblContadorItems = new JLabel("Items: 0");
        JButton btnCancelar = new JButton("Cancelar Venta");
        com.kiosco.util.Theme.applyButtonStyle(btnCancelar, "secondary");
        btnCancelar.addActionListener(e -> presenter.cancelarVenta());
        pBot.add(lblContadorItems, BorderLayout.WEST);
        pBot.add(btnCancelar, BorderLayout.EAST);
        p.add(pBot, BorderLayout.SOUTH);

        return p;
    }

    private JComponent buildDerecha() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Color.GRAY));

        // Resumen
        JPanel pRes = new JPanel(new GridLayout(4, 2, 5, 4));
        pRes.setBorder(new TitledBorder("Resumen"));
        pRes.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
        lblSubtotal = der("$0.00");
        lblDescMonto = der("-$0.00"); lblDescMonto.setForeground(new Color(0, 128, 0));
        lblDeudaMonto = der("+$0.00"); lblDeudaMonto.setForeground(Color.RED);
        lblTotal = der("$0.00"); lblTotal.setFont(new Font("SansSerif", Font.BOLD, 20));
        lblDescRowLabel = new JLabel("Descuento:");
        lblDeudaRowLabel = new JLabel("Pago de Deuda:");
        pRes.add(new JLabel("Subtotal:")); pRes.add(lblSubtotal);
        pRes.add(lblDescRowLabel); pRes.add(lblDescMonto);
        pRes.add(lblDeudaRowLabel); pRes.add(lblDeudaMonto);
        pRes.add(new JLabel("TOTAL:")); pRes.add(lblTotal);
        lblDescRowLabel.setVisible(false); lblDescMonto.setVisible(false);
        lblDeudaRowLabel.setVisible(false); lblDeudaMonto.setVisible(false);
        p.add(pRes);

        // Descuento
        JPanel pDesc = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
        pDesc.setBorder(new TitledBorder("Descuento"));
        pDesc.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        txtDescPorcentaje = new JTextField(4);
        txtDescMonto = new JTextField(6);
        JButton btnAplicarDesc = new JButton("Aplicar");
        btnAplicarDesc.addActionListener(e -> aplicarDescuentoUI());
        JButton btnQuitarDesc = new JButton("Quitar");
        btnQuitarDesc.addActionListener(e -> quitarDescuentoUI());
        pDesc.add(txtDescPorcentaje); pDesc.add(new JLabel("%"));
        pDesc.add(new JLabel("o $")); pDesc.add(txtDescMonto);
        pDesc.add(btnAplicarDesc); pDesc.add(btnQuitarDesc);
        p.add(pDesc);

        // Formas de pago
        JPanel pPago = new JPanel(new BorderLayout(5, 5));
        pPago.setBorder(new TitledBorder("Forma de Pago"));
        JPanel pToggles = new JPanel(new GridLayout(1, 5, 3, 0));
        addToggle(pToggles, FormaPago.EFECTIVO);
        addToggle(pToggles, FormaPago.DEBITO);
        // "Transf." abreviado a propósito: son 5 botones en una grilla de una
        // fila y la etiqueta completa no entra. Es ancho, no otra traducción.
        addToggle(pToggles, FormaPago.TRANSFERENCIA, "Transf.");
        addToggle(pToggles, FormaPago.CREDITO);
        addToggle(pToggles, FormaPago.CUENTA_CORRIENTE);
        sincronizarBotonFiado(); // arranca sin cliente, o sea apagado
        pMetodosContainer = new JPanel();
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        lblEstadoPago = new JLabel(" ");
        lblEstadoPago.setFont(new Font("SansSerif", Font.BOLD, 14));
        lblEstadoPago.setBorder(BorderFactory.createEmptyBorder(5, 4, 5, 4));
        JPanel pPagoCenter = new JPanel(new BorderLayout());
        pPagoCenter.add(pMetodosContainer, BorderLayout.NORTH);
        pPagoCenter.add(lblEstadoPago, BorderLayout.SOUTH);
        // Los toggles son 5 botones que se pueden prender a la vez, pero eso no lo
        // dice nada en pantalla: se leen como opciones excluyentes. El aviso va
        // dentro de un contenedor propio porque pToggles es un GridLayout de una
        // fila -meterlo ahí lo pondría como sexto botón al lado, no debajo-.
        JLabel lblAvisoCombinar = new JLabel("Podés combinar varios medios de pago");
        lblAvisoCombinar.setFont(lblAvisoCombinar.getFont().deriveFont(Font.ITALIC, 11f));
        lblAvisoCombinar.setForeground(Color.GRAY);
        lblAvisoCombinar.setBorder(BorderFactory.createEmptyBorder(3, 2, 0, 0));

        JPanel pTogglesCont = new JPanel(new BorderLayout());
        pTogglesCont.add(pToggles, BorderLayout.CENTER);
        pTogglesCont.add(lblAvisoCombinar, BorderLayout.SOUTH);
        pPago.add(pTogglesCont, BorderLayout.NORTH);
        pPago.add(pPagoCenter, BorderLayout.CENTER);
        p.add(pPago);

        p.add(Box.createVerticalGlue());

        // COBRAR
        btnCobrar = new JButton("COBRAR");
        com.kiosco.util.Theme.applyButtonStyle(btnCobrar, "primary");
        btnCobrar.setFont(new Font("Segoe UI", Font.BOLD, 18));
        btnCobrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        btnCobrar.setPreferredSize(new Dimension(0, 60));
        btnCobrar.setEnabled(false);
        btnCobrar.addActionListener(e -> cobrar());
        p.add(btnCobrar);

        return p;
    }

    private JLabel der(String t) { JLabel l = new JLabel(t, SwingConstants.RIGHT); return l; }

    /** Botón con la etiqueta canónica de la forma de pago. */
    private void addToggle(JPanel cont, String forma) {
        addToggle(cont, forma, FormaPago.etiqueta(forma));
    }

    /**
     * Fiado sigue al cliente: sin cliente no hay cuenta corriente donde anotar.
     *
     * El botón se podía apretar siempre y recién ahí saltaba un cartel diciendo
     * que faltaba el cliente. Ahora el estado del botón lo dice antes de tocarlo.
     * El chequeo de toggleMetodo() se queda igual como red de seguridad.
     *
     * Un solo lugar para los tres momentos en que esto cambia -al construir la
     * pantalla, al elegir cliente y al limpiar la venta- para que no puedan
     * quedar en desacuerdo. Si se apaga con el Fiado activo, también se baja el
     * toggle y se saca su fila de monto: si no, quedaba un pago a cuenta
     * corriente sin cliente a quien cobrarle.
     */
    private void sincronizarBotonFiado() {
        JToggleButton btnFiado = botonesMetodo.get(FormaPago.CUENTA_CORRIENTE);
        if (btnFiado == null) return;
        btnFiado.setEnabled(clienteSeleccionado);
        if (!clienteSeleccionado && btnFiado.isSelected()) {
            btnFiado.setSelected(false);
            toggleMetodo(FormaPago.CUENTA_CORRIENTE, false);
        }
    }

    /** Variante con texto propio, solo para cuando no entra el canónico. */
    private void addToggle(JPanel cont, String forma, String texto) {
        JToggleButton b = new JToggleButton(texto);
        b.addActionListener(e -> toggleMetodo(forma, b.isSelected()));
        botonesMetodo.put(forma, b);
        cont.add(b);
    }

    // ════════════════════════════ CLIENTE ════════════════════════════
    private void onBuscarClienteIncremental() {
        if (suprimirBusquedaCliente) return;
        String texto = txtBuscarCli.getText().trim();
        if (texto.isEmpty()) { autoCli.ocultar(); presenter.quitarCliente(); return; }
        if (texto.length() < 2) { autoCli.ocultar(); return; }
        autoCli.mostrar(presenter.buscarClientes(texto));
    }

    private void seleccionarClienteDelPopup(Cliente c) {
        suprimirBusquedaCliente = true;
        txtBuscarCli.setText(c.getNombreCompleto());
        suprimirBusquedaCliente = false;
        autoCli.ocultar();
        presenter.setClienteEnVenta(c);
    }

    private void abrirNuevoCliente() {
        Cliente nuevo = new Cliente();
        ClienteDialog d = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        d.setVisible(true);
        if (d.isConfirmed()) presenter.guardarNuevoClienteYSetear(d.getCliente());
    }

    // ════════════════════════════ PRODUCTO ════════════════════════════
    /** enterDirecto=true → vino de Enter: si hay 1 resultado lo agrega. */
    private void buscarProductoUI(boolean enterDirecto) {
        String texto = txtBuscarProd.getText().trim();
        if (texto.isEmpty()) { autoProd.ocultar(); return; }
        List<Producto> cand = presenter.buscarProductos(texto);
        if (enterDirecto && cand.size() == 1) {
            autoProd.ocultar();
            presenter.agregarProductoSeleccionado(cand.get(0));
            return;
        }
        autoProd.mostrar(cand);
    }

    /**
     * Alta rápida de producto desde el mostrador, con el mismo diálogo corto que
     * usa Compras. Antes abría ProductoEditFrame, el formulario de nueve campos:
     * el botón decía "Nuevo (+)" en las dos pantallas y hacía cosas distintas.
     *
     * Acá el diálogo va en modo suelto, así que pide el stock inicial: sin él el
     * producto entraría en 0 y VentaService rechazaría la venta por stock
     * insuficiente a todo el que no sea administrador.
     */
    private void abrirNuevoProducto() {
        ProductoRapidoDialog dialog =
            ProductoRapidoDialog.suelto(SwingUtilities.getWindowAncestor(this));
        dialog.setVisible(true);
        if (!dialog.isConfirmado()) return;
        try {
            Producto guardado = new com.kiosco.service.ProductoService()
                .save(dialog.getProducto(), usuarioActual);
            presenter.agregarProductoDirecto(guardado);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                "Validación", JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    // ════════════════════════════ CARRITO ════════════════════════════
    /** Refresca a través del API público (re-aplica el mismo descuento → dispara actualizarVista). */
    private void refrescar() { presenter.aplicarDescuento(descuentoActual); }

    private void vaciarCarrito() {
        // Quita todas las filas usando el API público (no toca cliente ni descuento).
        while (!carritoActual.isEmpty()) {
            presenter.quitarArticulo(0);
        }
    }

    // ════════════════════════════ DESCUENTO ════════════════════════════
    private void aplicarDescuentoUI() {
        try {
            BigDecimal monto;
            String pct = txtDescPorcentaje.getText().trim().replace(",", ".");
            String mnt = txtDescMonto.getText().trim().replace(",", ".");
            if (!pct.isEmpty()) {
                BigDecimal porc = new BigDecimal(pct);
                if (porc.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
                monto = subtotalActual.multiply(porc).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            } else if (!mnt.isEmpty()) {
                monto = new BigDecimal(mnt).setScale(2, RoundingMode.HALF_UP);
                if (monto.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
            } else {
                mostrarError("Ingresá un porcentaje o un monto de descuento."); return;
            }
            descuentoActual = monto;
            presenter.aplicarDescuento(monto);
        } catch (Exception e) {
            mostrarError("Descuento inválido");
        }
    }

    private void quitarDescuentoUI() {
        descuentoActual = BigDecimal.ZERO;
        txtDescPorcentaje.setText(""); txtDescMonto.setText("");
        presenter.aplicarDescuento(BigDecimal.ZERO);
    }

    // ════════════════════════════ PAGOS (toggle) ════════════════════════════
    private void toggleMetodo(String forma, boolean on) {
        if (on) {
            if (FormaPago.CUENTA_CORRIENTE.equals(forma) && !clienteSeleccionado) {
                JOptionPane.showMessageDialog(this, "Seleccioná un cliente para usar Fiado.", "Fiado", JOptionPane.WARNING_MESSAGE);
                botonesMetodo.get(forma).setSelected(false);
                return;
            }
            MetodoPago m = construirMetodo(forma);
            metodosActivos.put(forma, m);
            pMetodosContainer.add(m.panel);
            // Sugerir el restante (o el total si es el primero)
            m.txtMonto.setText(restanteSugerido().toPlainString());
            // Seleccionado, no solo enfocado: el monto sugerido casi siempre sirve,
            // pero cuando no, había que ir al campo y borrarlo antes de escribir.
            // Con todo seleccionado, tipear lo reemplaza y no tipear lo acepta.
            m.txtMonto.requestFocusInWindow();
            m.txtMonto.selectAll();
        } else {
            MetodoPago m = metodosActivos.remove(forma);
            if (m != null) pMetodosContainer.remove(m.panel);
        }
        pMetodosContainer.revalidate(); pMetodosContainer.repaint();
        recomputarEstado();
    }

    private BigDecimal restanteSugerido() {
        BigDecimal suma = sumaMetodos();
        BigDecimal r = totalActual.subtract(suma);
        return r.compareTo(BigDecimal.ZERO) > 0 ? r.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    private BigDecimal sumaMetodos() {
        BigDecimal s = BigDecimal.ZERO;
        for (MetodoPago m : metodosActivos.values()) s = s.add(parse(m.txtMonto.getText()));
        return s;
    }

    private MetodoPago construirMetodo(String forma) {
        MetodoPago m = new MetodoPago();
        m.forma = forma;
        m.txtMonto = new JTextField(8);
        m.txtMonto.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { recomputarEstado(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { recomputarEstado(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { recomputarEstado(); }
        });
        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> { botonesMetodo.get(forma).setSelected(false); toggleMetodo(forma, false); });

        JPanel fila = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        fila.add(new JLabel(etiqueta(forma) + ":"));
        fila.add(m.txtMonto);
        fila.add(btnX);

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEtchedBorder());
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(fila);

        if (FormaPago.EFECTIVO.equals(forma)) {
            m.lblVuelto = new JLabel("Vuelto: $0.00");
            m.lblVuelto.setForeground(new Color(0, 128, 0));
            m.lblVuelto.setAlignmentX(Component.LEFT_ALIGNMENT);
            panel.add(m.lblVuelto);
        } else if (FormaPago.DEBITO.equals(forma) || FormaPago.CREDITO.equals(forma)) {
            m.txtDigitos = new JTextField(6);
            panel.add(filaExtra("Últimos 4 díg.:", m.txtDigitos));
            if (FormaPago.CREDITO.equals(forma)) {
                String[] cuotas = new String[18];
                for (int i = 0; i < 18; i++) cuotas[i] = String.valueOf(i + 1);
                m.cmbCuotas = new JComboBox<>(cuotas);
                panel.add(filaExtra("Cuotas:", m.cmbCuotas));
                m.lblCuota = new JLabel(" ");
                m.lblCuota.setForeground(new Color(0x1D4ED8));
                m.lblCuota.setAlignmentX(Component.LEFT_ALIGNMENT);
                panel.add(m.lblCuota);
                m.cmbCuotas.addActionListener(e -> actualizarCuota(m));
            }
        } else if (FormaPago.TRANSFERENCIA.equals(forma)) {
            String cbuMostrar = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (cbuMostrar.isEmpty()) {
                JLabel aviso = new JLabel(com.kiosco.util.Theme.AVISO + " Configurar CBU en Configuración del sistema");
                aviso.setForeground(Color.RED);
                aviso.setAlignmentX(Component.LEFT_ALIGNMENT);
                panel.add(aviso);
            } else {
                JLabel lblCbu = new JLabel("CBU/Alias: " + cbuMostrar);
                lblCbu.setAlignmentX(Component.LEFT_ALIGNMENT);
                panel.add(lblCbu);
                if (!bancoConfig.isEmpty()) {
                    JLabel lblBanco = new JLabel("Banco: " + bancoConfig);
                    lblBanco.setAlignmentX(Component.LEFT_ALIGNMENT);
                    panel.add(lblBanco);
                }
            }
            m.txtReferencia = new JTextField(10);
            panel.add(filaExtra("Referencia:", m.txtReferencia));
        }
        m.panel = panel;
        return m;
    }

    private JPanel filaExtra(String etiqueta, JComponent campo) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        p.add(new JLabel(etiqueta)); p.add(campo);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private String etiqueta(String forma) {
        return FormaPago.etiqueta(forma);
    }

    /** Recalcula estado de pago (exacto/faltante/vuelto), vuelto de efectivo y habilita COBRAR. */
    private void recomputarEstado() {
        BigDecimal total = totalActual;
        boolean carritoVacio = carritoActual.isEmpty();
        boolean fiado = metodosActivos.containsKey(FormaPago.CUENTA_CORRIENTE);

        if (metodosActivos.isEmpty()) {
            lblEstadoPago.setText("Se cobrará " + com.kiosco.util.Formato.moneda(total) + " en Efectivo");
            lblEstadoPago.setForeground(Color.DARK_GRAY);
        } else {
            BigDecimal suma = sumaMetodos();
            int cmp = suma.compareTo(total);
            if (cmp == 0) {
                lblEstadoPago.setText(com.kiosco.util.Theme.OK + " Monto exacto " + com.kiosco.util.Formato.moneda(total)); lblEstadoPago.setForeground(new Color(0, 128, 0));
            } else if (cmp < 0) {
                lblEstadoPago.setText("Faltante " + com.kiosco.util.Formato.moneda(total.subtract(suma))); lblEstadoPago.setForeground(Color.RED);
            } else {
                lblEstadoPago.setText("Vuelto " + com.kiosco.util.Formato.moneda(suma.subtract(total))); lblEstadoPago.setForeground(new Color(0, 128, 0));
            }
            // Vuelto en vivo del efectivo
            MetodoPago ef = metodosActivos.get(FormaPago.EFECTIVO);
            if (ef != null && ef.lblVuelto != null) {
                BigDecimal vuelto = suma.subtract(total);
                if (vuelto.compareTo(BigDecimal.ZERO) < 0) vuelto = BigDecimal.ZERO;
                ef.lblVuelto.setText("Vuelto: " + com.kiosco.util.Formato.moneda(vuelto));
            }
        }

        // Refrescar el desglose de cuotas de los métodos a crédito
        for (MetodoPago m : metodosActivos.values()) {
            if (FormaPago.CREDITO.equals(m.forma)) actualizarCuota(m);
        }

        boolean cubierto = metodosActivos.isEmpty() || fiado || sumaMetodos().compareTo(total) >= 0;
        btnCobrar.setText("COBRAR · " + com.kiosco.util.Formato.moneda(total));
        btnCobrar.setEnabled(!carritoVacio && cubierto);
    }

    /** Muestra cuánto queda cada cuota para un pago a crédito. */
    private void actualizarCuota(MetodoPago m) {
        if (m.lblCuota == null || m.cmbCuotas == null) return;
        BigDecimal monto = parse(m.txtMonto.getText());
        int n;
        try { n = Integer.parseInt((String) m.cmbCuotas.getSelectedItem()); }
        catch (Exception e) { n = 1; }
        if (monto.compareTo(BigDecimal.ZERO) > 0 && n > 0) {
            BigDecimal cuota = monto.divide(new BigDecimal(n), 2, RoundingMode.HALF_UP);
            m.lblCuota.setText(n + (n > 1 ? " cuotas de $" : " cuota de $") + com.kiosco.util.Formato.numero(cuota));
        } else {
            m.lblCuota.setText(" ");
        }
    }

    // ════════════════════════════ COBRAR ════════════════════════════
    private void cobrar() {
        if (carritoActual.isEmpty()) return;
        presenter.setTipoVenta(TIPO_VENTA);

        BigDecimal total = totalActual;
        List<Pago> aRegistrar = new ArrayList<>();

        if (metodosActivos.isEmpty()) {
            aRegistrar.add(new Pago(FormaPago.EFECTIVO, total)); // sin método → efectivo por el total
        } else {
            BigDecimal sumaNoEfectivo = BigDecimal.ZERO;
            boolean efectivoActivo = false;
            for (MetodoPago m : metodosActivos.values()) {
                if (FormaPago.EFECTIVO.equals(m.forma)) { efectivoActivo = true; continue; }
                BigDecimal monto = parse(m.txtMonto.getText());
                if (monto.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("Ingresá el monto de " + etiqueta(m.forma) + "."); return; }
                Pago p = construirPago(m, monto);
                if (p == null) return; // validación de extras falló
                aRegistrar.add(p);
                sumaNoEfectivo = sumaNoEfectivo.add(monto);
            }
            if (efectivoActivo) {
                BigDecimal efe = total.subtract(sumaNoEfectivo);
                if (efe.compareTo(BigDecimal.ZERO) < 0) efe = BigDecimal.ZERO;
                if (efe.compareTo(BigDecimal.ZERO) > 0) aRegistrar.add(new Pago(FormaPago.EFECTIVO, efe));
            }
            BigDecimal cubierto = BigDecimal.ZERO;
            for (Pago p : aRegistrar) cubierto = cubierto.add(p.getMonto());
            boolean fiado = metodosActivos.containsKey(FormaPago.CUENTA_CORRIENTE);
            if (!fiado && cubierto.compareTo(total) < 0) {
                mostrarError("Faltan " + com.kiosco.util.Formato.moneda(total.subtract(cubierto)) + " para cubrir el total.");
                return;
            }
        }

        // Limpiar pagos de un intento previo y registrar los actuales (API público).
        while (pagoCount > 0) presenter.quitarPago(0);
        for (Pago p : aRegistrar) presenter.agregarPago(p);
        presenter.finalizarVenta();
    }

    /** Construye el Pago con extras validados; null + aviso si falla. */
    private Pago construirPago(MetodoPago m, BigDecimal monto) {
        Pago p = new Pago(m.forma, monto);
        switch (m.forma) {
            case FormaPago.DEBITO:
            case FormaPago.CREDITO: {
                String dig = m.txtDigitos != null ? m.txtDigitos.getText().trim() : "";
                if (!dig.matches("\\d{4}")) {
                    mostrarError("Ingresá los últimos 4 dígitos de la tarjeta (" + etiqueta(m.forma) + ").");
                    return null;
                }
                p.setTipoTarjeta(m.forma);
                p.setReferencia("****" + dig);
                if (FormaPago.CREDITO.equals(m.forma) && m.cmbCuotas != null) {
                    p.setCuotas(Integer.valueOf((String) m.cmbCuotas.getSelectedItem()));
                }
                break;
            }
            case FormaPago.TRANSFERENCIA: {
                String cbu = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
                if (cbu.isEmpty()) {
                    mostrarError("Configurá el CBU/alias en Configuración del sistema antes de cobrar por transferencia.");
                    return null;
                }
                p.setCbu(cbu);
                if (!bancoConfig.isEmpty()) p.setBanco(bancoConfig);
                if (m.txtReferencia != null && !m.txtReferencia.getText().trim().isEmpty()) p.setReferencia(m.txtReferencia.getText().trim());
                break;
            }
            default: break;
        }
        return p;
    }

    private BigDecimal parse(String s) {
        try { return new BigDecimal(s.trim().replace(",", ".")); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }

    // ════════════════════════════ VentaView ════════════════════════════
    @Override
    public void resetearVista() {
        carritoActual = new ArrayList<>();
        if (pCarritoRows != null) { pCarritoRows.removeAll(); pCarritoRows.revalidate(); pCarritoRows.repaint(); }
        if (lblContadorItems != null) lblContadorItems.setText("Items: 0");

        lblDatosCliente.setText("Consumidor Final");
        lblDatosCliente.setForeground(Color.BLACK);
        clienteSeleccionado = false;
        if (txtBuscarCli != null) { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; }
        if (txtBuscarProd != null) txtBuscarProd.setText("");

        lblSubtotal.setText("$0.00"); lblTotal.setText("$0.00");
        subtotalActual = BigDecimal.ZERO; totalActual = BigDecimal.ZERO; descuentoActual = BigDecimal.ZERO;
        if (txtDescPorcentaje != null) txtDescPorcentaje.setText("");
        if (txtDescMonto != null) txtDescMonto.setText("");
        lblDescRowLabel.setVisible(false); lblDescMonto.setVisible(false);
        lblDeudaRowLabel.setVisible(false); lblDeudaMonto.setVisible(false);

        // Reset de métodos de pago
        for (String forma : new ArrayList<>(metodosActivos.keySet())) {
            JToggleButton b = botonesMetodo.get(forma);
            if (b != null) b.setSelected(false);
        }
        metodosActivos.clear();
        if (pMetodosContainer != null) { pMetodosContainer.removeAll(); pMetodosContainer.revalidate(); pMetodosContainer.repaint(); }
        sincronizarBotonFiado(); // la venta nueva arranca sin cliente
        recomputarEstado();

        if (autoCli != null) autoCli.ocultar();
        if (autoProd != null) autoProd.ocultar();
        if (txtBuscarProd != null) txtBuscarProd.requestFocus();
    }

    @Override public void mostrarMensaje(String m) { JOptionPane.showMessageDialog(this, m); }
    @Override public void mostrarError(String e) { JOptionPane.showMessageDialog(this, e, "Error", JOptionPane.ERROR_MESSAGE); }
    @Override public boolean confirmarAccion(String m) {
        return JOptionPane.showConfirmDialog(this, m, "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    /**
     * El preview se abre con invokeLater porque antes lo hacía el Service: la
     * venta ya está confirmada y no conviene bloquear el hilo que la terminó.
     */
    @Override public void mostrarTicket(String textoTicket) {
        if (textoTicket == null) return;   // la venta se guardó igual; solo no hay ticket
        SwingUtilities.invokeLater(() -> TicketPreviewDialog.mostrar(textoTicket));
    }

    @Override
    public void actualizarCarrito(List<VentaDetalle> detalles) {
        this.carritoActual = detalles;
        pCarritoRows.removeAll();
        int items = 0;
        for (int i = 0; i < detalles.size(); i++) {
            final int index = i;
            final VentaDetalle d = detalles.get(i);
            items += d.getCantidad();
            pCarritoRows.add(filaCarrito(index, d));
        }
        pCarritoRows.revalidate();
        pCarritoRows.repaint();
        lblContadorItems.setText("Items: " + items);
        recomputarEstado(); // habilita/inhabilita COBRAR según carrito
    }

    private JPanel filaCarrito(int index, VentaDetalle d) {
        JPanel fila = new JPanel(new BorderLayout(5, 0));
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));

        JLabel lblNom = new JLabel(d.getProducto() != null ? d.getProducto().getNombre() : "Producto");

        JPanel pCant = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        JButton btnMenos = new JButton("−");
        JTextField txtCant = new JTextField(String.valueOf(d.getCantidad()), 3);
        txtCant.setHorizontalAlignment(SwingConstants.CENTER);
        JButton btnMas = new JButton("+");
        btnMenos.addActionListener(e -> {
            if (d.getCantidad() <= 1) presenter.quitarArticulo(index);
            else { d.setCantidad(d.getCantidad() - 1); refrescar(); }
        });
        btnMas.addActionListener(e -> presenter.agregarProductoSeleccionado(d.getProducto()));
        txtCant.addActionListener(e -> {
            try {
                int n = Integer.parseInt(txtCant.getText().trim());
                if (n <= 0) { presenter.quitarArticulo(index); return; }
                if (Boolean.TRUE.equals(d.getProducto().getControlaStock()) && n > d.getProducto().getStockActual()) {
                    mostrarError("Stock insuficiente (disponible " + d.getProducto().getStockActual() + ")."); txtCant.setText(String.valueOf(d.getCantidad())); return;
                }
                d.setCantidad(n); refrescar();
            } catch (NumberFormatException ex) { txtCant.setText(String.valueOf(d.getCantidad())); }
        });
        pCant.add(btnMenos); pCant.add(txtCant); pCant.add(btnMas);

        JLabel lblSub = new JLabel(com.kiosco.util.Formato.moneda(d.getSubtotal()));
        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> presenter.quitarArticulo(index));

        JPanel pRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        pRight.add(pCant); pRight.add(lblSub); pRight.add(btnX);

        fila.add(lblNom, BorderLayout.CENTER);
        fila.add(pRight, BorderLayout.EAST);
        return fila;
    }

    @Override public void enfocarBusquedaProducto() { txtBuscarProd.setText(""); txtBuscarProd.requestFocus(); }

    @Override
    public void mostrarInfoCliente(String nombre, BigDecimal deudaActual) {
        clienteSeleccionado = !"Consumidor Final".equals(nombre);
        sincronizarBotonFiado();
        String texto = nombre;
        if (deudaActual != null && deudaActual.compareTo(BigDecimal.ZERO) > 0) {
            lblDatosCliente.setForeground(Color.RED);
            texto += "  [DEUDA: " + com.kiosco.util.Formato.moneda(deudaActual) + "]";
        } else {
            lblDatosCliente.setForeground(Color.BLACK);
        }
        lblDatosCliente.setText(texto);
    }

    @Override
    public boolean preguntarPagarDeudaAnterior(BigDecimal deuda) {
        int r = JOptionPane.showConfirmDialog(this,
            "El cliente tiene una deuda vencida de " + com.kiosco.util.Formato.moneda(deuda)
          + ".\n¿Desea incluirla en el total a pagar ahora?",
            "Deuda Detectada", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return r == JOptionPane.YES_OPTION;
    }

    @Override
    public void actualizarTotales(BigDecimal sub, BigDecimal deuda, BigDecimal total, BigDecimal pagado, BigDecimal faltante) {
        this.subtotalActual = sub;
        this.totalActual = total;
        lblSubtotal.setText(com.kiosco.util.Formato.moneda(sub));
        lblTotal.setText(com.kiosco.util.Formato.moneda(total));

        boolean hayDesc = descuentoActual != null && descuentoActual.compareTo(BigDecimal.ZERO) > 0;
        lblDescRowLabel.setVisible(hayDesc); lblDescMonto.setVisible(hayDesc);
        if (hayDesc) lblDescMonto.setText("-" + com.kiosco.util.Formato.moneda(descuentoActual));

        boolean hayDeuda = deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0;
        lblDeudaRowLabel.setVisible(hayDeuda); lblDeudaMonto.setVisible(hayDeuda);
        if (hayDeuda) lblDeudaMonto.setText("+" + com.kiosco.util.Formato.moneda(deuda));

        recomputarEstado();
    }

    @Override
    public void actualizarListaPagos(List<Pago> pagos) {
        this.pagoCount = (pagos != null) ? pagos.size() : 0;
    }

    @Override
    public void limpiarCampoMontoPago() {
        // Sin lista de pagos en esta UI: el estado se recomputa solo.
        recomputarEstado();
    }

    public void limpiarInterfazVenta() { resetearVista(); }

    // Estructura de un método de pago activo (UI)
    private static class MetodoPago {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        JTextField txtDigitos;
        JComboBox<String> cmbCuotas;
        JTextField txtReferencia;
        JLabel lblVuelto;
        JLabel lblCuota;
    }

    /** Autocompletado seleccionable: JWindow no-focusable con JList (no roba foco → el click funciona). */
    private class Autocomplete<T> {
        private final JWindow win;
        private final DefaultListModel<T> model = new DefaultListModel<>();
        private final JList<T> list = new JList<>(model);
        private final JTextField field;
        private final java.util.function.Function<T, String> render;
        private final java.util.function.Consumer<T> onSelect;

        Autocomplete(JTextField field, java.util.function.Function<T, String> render, java.util.function.Consumer<T> onSelect) {
            this.field = field; this.render = render; this.onSelect = onSelect;
            win = new JWindow(SwingUtilities.getWindowAncestor(PointOfSaleFrame.this));
            win.setFocusableWindowState(false);
            win.setAlwaysOnTop(true);
            list.setCellRenderer(new DefaultListCellRenderer() {
                @Override @SuppressWarnings("unchecked")
                public Component getListCellRendererComponent(JList<?> l, Object value, int idx, boolean sel, boolean foc) {
                    Component c = super.getListCellRendererComponent(l, value, idx, sel, foc);
                    if (value != null) setText(render.apply((T) value));
                    return c;
                }
            });
            list.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i >= 0) { T item = model.get(i); ocultar(); onSelect.accept(item); }
                }
            });
            win.add(new JScrollPane(list));
            field.addKeyListener(new java.awt.event.KeyAdapter() {
                @Override public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ESCAPE) ocultar();
                }
            });
            field.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusLost(java.awt.event.FocusEvent e) { ocultar(); }
            });
        }

        void mostrar(java.util.List<T> items) {
            if (items == null || items.isEmpty() || !field.isShowing()) { ocultar(); return; }
            model.clear();
            for (T it : items) model.addElement(it);
            list.setSelectedIndex(0);
            try {
                java.awt.Point loc = field.getLocationOnScreen();
                int filas = Math.min(items.size(), 8);
                win.setSize(Math.max(field.getWidth(), 200), filas * 22 + 6);
                win.setLocation(loc.x, loc.y + field.getHeight());
                win.setVisible(true);
            } catch (IllegalComponentStateException ex) {
                ocultar();
            }
        }

        void ocultar() { if (win != null) win.setVisible(false); }
    }
}
