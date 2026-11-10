package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.controller.ArmadoPagos;
import com.kiosco.controller.VentaPresenter;
import com.kiosco.controller.VentaView;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;
import com.kiosco.util.Montos;

import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;


/**
 * POS (siglas de "Point Of Sale", punto de venta): la pantalla de mostrador donde se cobra. Es una
 * ventana interna del escritorio principal.
 * <p>
 * Qué ve el usuario:
 * <ul>
 *   <li>Izquierda: cliente (opcional; sin cliente la venta es a "Consumidor Final"), buscador de
 *       producto por nombre o código de barras (Enter agrega si hay un único resultado), y el
 *       carrito con botones para sumar, restar, escribir la cantidad o quitar cada renglón.</li>
 *   <li>Derecha: resumen (subtotal, descuento, deuda anterior y total), descuento por porcentaje o
 *       monto, botones de forma de pago y un único botón COBRAR.</li>
 * </ul>
 * <p>
 * Formas de pago: efectivo, débito, transferencia, crédito y Fiado (cuenta corriente, "CC": la deuda
 * queda anotada a nombre del cliente). Se pueden activar varias a la vez (pago mixto) y cada una
 * tiene su monto; el monto se sugiere solo con lo que falta cobrar. Fiado solo se habilita si hay
 * cliente. Si no se activa ninguna forma, se cobra todo en efectivo.
 * <p>
 * Arquitectura: sigue el patrón MVP (Modelo-Vista-Presentador). La clase es la vista: dibuja y
 * recoge datos, e implementa {@code VentaView} para que {@code VentaPresenter} le diga qué mostrar.
 * El presenter conduce la venta en curso y {@code VentaService} aplica las reglas (permiso
 * {@code VENTAS_NUEVA}, caja abierta, stock, tope de descuento) y guarda todo en una transacción.
 * Los pagos se arman en la pantalla y se cargan en la venta recién al COBRAR.
 */
public class PointOfSaleFrame extends JInternalFrame implements VentaView {

    // Presentador que conduce la venta en curso (carrito, cliente, descuento, pagos) y llama al service.
    private final VentaPresenter presenter;
    // Usuario logueado (cajero): responsable de la venta; se usa para permisos y para el tope de descuento.
    private final Usuario usuarioActual;

    /**
     * Tipo con el que se registran todas las ventas de esta pantalla. El campo es un String libre
     * en Venta, por lo que las ventas históricas pueden conservar otros valores ("PUBLICO",
     * "INTERNA") en el historial.
     */
    private static final String TIPO_VENTA = "VENTA";

    // --- Izquierda ---
    // suprimirBusquedaCliente evita que el cambio de texto hecho por el propio código dispare otra búsqueda;
    // clienteSeleccionado indica si hay un cliente real (habilita Fiado).
    // --- Izquierda ---
    private JTextField txtBuscarCli;
    private JLabel lblDatosCliente;
    private Autocomplete<Cliente> autoCli;
    private boolean suprimirBusquedaCliente = false;
    private boolean clienteSeleccionado = false;

    private JTextField txtBuscarProd;
    private Autocomplete<Producto> autoProd;

    // Datos bancarios que se muestran al cobrar por transferencia y se guardan en el pago
    // (CBU: Clave Bancaria Uniforme; alias: nombre corto equivalente). Se leen una vez al abrir la pantalla
    // desde la tabla de configuración.
    private final ConfiguracionService configService = new ConfiguracionService();
    private String cbuConfig = "";
    private String aliasConfig = "";
    private String bancoConfig = "";

    private JPanel pCarritoRows;
    private JLabel lblContadorItems;
    // Copia de los renglones que informó el presenter; sirve para saber si el carrito está vacío y para vaciarlo.
    private List<VentaDetalle> carritoActual = new ArrayList<>();

    // --- Derecha (resumen) ---
    private JLabel lblSubtotal, lblDescMonto, lblDeudaMonto, lblTotal;
    private JLabel lblDescRowLabel, lblDeudaRowLabel;
    // Importes vigentes informados por el presenter (BigDecimal para no perder centavos): suma de
    // renglones, total a cobrar (con descuento y deuda anterior aceptada) y descuento en pesos.
    private BigDecimal subtotalActual = BigDecimal.ZERO;
    private BigDecimal totalActual = BigDecimal.ZERO;
    private BigDecimal descuentoActual = BigDecimal.ZERO;

    // --- Descuento ---
    private JTextField txtDescPorcentaje, txtDescMonto;

    // --- Formas de pago (toggle) ---
    // botonesMetodo: un botón por forma de pago. metodosActivos: las formas hoy elegidas, con su fila de monto
    // y datos extra (se mantienen en el orden en que se activaron).
    private final Map<String, JToggleButton> botonesMetodo = new LinkedHashMap<>();
    private final Map<String, MetodoPago> metodosActivos = new LinkedHashMap<>();
    /** Suprime alCambiarMonto() mientras el propio código pone un valor en txtMonto (sugerencia
     *  inicial o re-sugerencia al cambiar el carrito). Sin esto, el DocumentListener no distingue
     *  "lo escribió el usuario" de "lo puso el sistema" y todo monto sugerido se marcaría como
     *  editado manualmente apenas aparece. */
    private boolean suprimirListenerMonto = false;
    private JPanel pMetodosContainer;
    private JLabel lblEstadoPago;
    private JButton btnCobrar;

    // Permite limpiar los pagos cargados en un intento de cobro anterior antes de volver a cargarlos.
    private int pagoCount = 0; // cantidad de Pago en la venta (sincronizado por actualizarListaPagos)

    /**
     * Crea la pantalla: arma el presenter con los services que necesita, lee los datos bancarios de
     * la configuración, dibuja la interfaz y deja lista una venta nueva.
     *
     * @param usuarioActual usuario logueado que va a vender
     */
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
        construirPantalla();
        this.presenter.iniciarNuevaVenta();
        this.presenter.setTipoVenta(TIPO_VENTA);
    }

    // ════════════════════════════ LAYOUT ════════════════════════════
    /** Divide la ventana en dos zonas: izquierda (cliente, producto, carrito) y derecha (resumen y cobro). */
    private void construirPantalla() {
        setLayout(new BorderLayout());
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, armarPanelIzquierdo(), armarPanelDerecho());
        split.setResizeWeight(0.6);
        split.setDividerLocation(720);
        add(split, BorderLayout.CENTER);
    }

    /**
     * Zona izquierda: cliente con autocompletado, buscador de producto con autocompletado y carrito.
     * El pie muestra la cantidad de unidades y el botón para cancelar la venta completa.
     */
    private JComponent armarPanelIzquierdo() {
        JPanel p = new JPanel(new BorderLayout(5, 5));

        JPanel pTop = new JPanel();
        pTop.setLayout(new BoxLayout(pTop, BoxLayout.Y_AXIS));
        pTop.add(armarPanelCliente());
        pTop.add(armarPanelProducto());
        p.add(pTop, BorderLayout.NORTH);

        p.add(armarCarrito(), BorderLayout.CENTER);
        p.add(armarPieIzquierdo(), BorderLayout.SOUTH);
        return p;
    }

    /** Cliente (opcional): buscador con autocompletado, quitar, nuevo y sus datos. */
    private JPanel armarPanelCliente() {
        JPanel pCli = new JPanel(new BorderLayout(5, 2));
        pCli.setBorder(new TitledBorder("Cliente (opcional)"));
        JPanel pCliSearch = new JPanel(new BorderLayout(5, 0));
        txtBuscarCli = new JTextField();
        autoCli = new Autocomplete<>(txtBuscarCli,
            (c) -> c.getNombreCompleto() + (c.getDocumento() != null && !c.getDocumento().isEmpty() ? "  (DNI " + c.getDocumento() + ")" : ""),
            this::seleccionarClienteDelPopup);
        txtBuscarCli.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
            public void removeUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
            public void changedUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
        });
        JButton btnLimpiarCli = new JButton("X");
        btnLimpiarCli.setToolTipText("Quitar cliente (Consumidor Final)");
        btnLimpiarCli.addActionListener(e -> { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; autoCli.ocultar(); presenter.quitarCliente(); });
        JButton btnNuevoCli = new JButton("Nuevo (+)");
        btnNuevoCli.addActionListener(e -> abrirNuevoCliente());
        JPanel pCliBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        pCliBtns.add(btnLimpiarCli); pCliBtns.add(btnNuevoCli);
        pCliSearch.add(Accesibilidad.etiqueta("Buscar: ", txtBuscarCli, 0), BorderLayout.WEST);
        Accesibilidad.nombreExplicito(txtBuscarCli, "Buscar cliente por nombre o documento");
        Accesibilidad.nombreExplicito(btnLimpiarCli, "Quitar cliente (Consumidor Final)");
        Accesibilidad.nombreExplicito(btnNuevoCli, "Nuevo cliente");
        pCliSearch.add(txtBuscarCli, BorderLayout.CENTER);
        pCliSearch.add(pCliBtns, BorderLayout.EAST);
        lblDatosCliente = new JLabel("Consumidor Final");
        lblDatosCliente.setFont(Theme.FONT_RESUMEN);
        pCli.add(pCliSearch, BorderLayout.NORTH);
        pCli.add(lblDatosCliente, BorderLayout.CENTER);
        pCli.setAlignmentX(Component.LEFT_ALIGNMENT);
        return pCli;
    }

    /** Buscador de producto por nombre o código, con autocompletado, y alta rápida. */
    private JPanel armarPanelProducto() {
        JPanel pProd = new JPanel(new BorderLayout(5, 0));
        pProd.setBorder(new TitledBorder("Buscar Producto"));
        txtBuscarProd = new JTextField();
        txtBuscarProd.setFont(Theme.FONT_ENTRADA_GRANDE);
        txtBuscarProd.addActionListener(e -> buscarProductoEscrito(true));
        autoProd = new Autocomplete<>(txtBuscarProd,
            (pr) -> pr.getNombre() + "   —   " + Formato.moneda(pr.getPrecioVenta()) + "   (stock " + pr.getStockActual() + ")",
            (pr) -> presenter.agregarProductoSeleccionado(pr));
        txtBuscarProd.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void removeUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void changedUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
        });
        JButton btnNuevoProd = new JButton("Nuevo (+)");
        btnNuevoProd.addActionListener(e -> abrirNuevoProducto());
        Accesibilidad.nombreExplicito(txtBuscarProd, "Buscar producto por nombre o código de barras");
        Accesibilidad.nombreExplicito(btnNuevoProd, "Nuevo producto");
        pProd.add(txtBuscarProd, BorderLayout.CENTER);
        pProd.add(btnNuevoProd, BorderLayout.EAST);
        pProd.setAlignmentX(Component.LEFT_ALIGNMENT);
        return pProd;
    }

    /** Carrito: un renglón por producto, con el botón Vaciar arriba. */
    private JPanel armarCarrito() {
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
        return pCarrito;
    }

    /** Pie: cantidad de unidades y Cancelar Venta. */
    private JPanel armarPieIzquierdo() {
        JPanel pBot = new JPanel(new BorderLayout());
        lblContadorItems = new JLabel("Items: 0");
        JButton btnCancelar = new JButton("Cancelar Venta");
        Theme.applyButtonStyle(btnCancelar, "secondary");
        btnCancelar.addActionListener(e -> presenter.cancelarVenta());
        pBot.add(lblContadorItems, BorderLayout.WEST);
        pBot.add(btnCancelar, BorderLayout.EAST);
        return pBot;
    }

    /**
     * Zona derecha: resumen de importes, descuento, formas de pago y botón COBRAR (deshabilitado hasta
     * que haya carrito y el pago cubra el total). Las filas de descuento y de deuda anterior solo se
     * ven cuando corresponde.
     */
    private JComponent armarPanelDerecho() {
        // Arriba (CENTER) se apilan resumen, descuento y pago; COBRAR va abajo (SOUTH), a todo
        // el ancho. Dentro de un BoxLayout el botón quedaba alineado distinto que los paneles y
        // se dibujaba desde la mitad, cortando el total ("COBRAR · $...").
        JPanel derecha = new JPanel(new BorderLayout());
        derecha.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Theme.BORDER_INPUT));
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));

        p.add(armarResumen());
        p.add(armarDescuento());
        p.add(armarFormasDePago());
        p.add(Box.createVerticalGlue());

        derecha.add(p, BorderLayout.CENTER);
        derecha.add(armarBotonCobrar(), BorderLayout.SOUTH);
        return derecha;
    }

    /** Resumen: subtotal, descuento y deuda (solo si hay) y TOTAL. */
    private JPanel armarResumen() {
        JPanel pRes = new JPanel(new GridLayout(4, 2, 5, 4));
        pRes.setBorder(new TitledBorder("Resumen"));
        pRes.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
        lblSubtotal = etiquetaDerecha(Formato.moneda(BigDecimal.ZERO));
        lblDescMonto = etiquetaDerecha("-" + Formato.moneda(BigDecimal.ZERO)); lblDescMonto.setForeground(Theme.TEXT_OK);
        lblDeudaMonto = etiquetaDerecha("+" + Formato.moneda(BigDecimal.ZERO)); lblDeudaMonto.setForeground(Theme.TEXT_DANGER);
        lblTotal = etiquetaDerecha(Formato.moneda(BigDecimal.ZERO)); lblTotal.setFont(Theme.FONT_TOTAL);
        lblDescRowLabel = new JLabel("Descuento:");
        lblDeudaRowLabel = new JLabel("Pago de Deuda:");
        pRes.add(new JLabel("Subtotal:")); pRes.add(lblSubtotal);
        pRes.add(lblDescRowLabel); pRes.add(lblDescMonto);
        pRes.add(lblDeudaRowLabel); pRes.add(lblDeudaMonto);
        pRes.add(new JLabel("TOTAL:")); pRes.add(lblTotal);
        lblDescRowLabel.setVisible(false); lblDescMonto.setVisible(false);
        lblDeudaRowLabel.setVisible(false); lblDeudaMonto.setVisible(false);
        return pRes;
    }

    /** Descuento en porcentaje o en pesos, con Aplicar y Quitar. */
    private JPanel armarDescuento() {
        JPanel pDesc = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 4));
        pDesc.setBorder(new TitledBorder("Descuento"));
        pDesc.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        txtDescPorcentaje = new JTextField(4);
        txtDescMonto = new JTextField(6);
        JButton btnAplicarDesc = new JButton("Aplicar");
        btnAplicarDesc.addActionListener(e -> pedirDescuento());
        JButton btnQuitarDesc = new JButton("Quitar");
        btnQuitarDesc.addActionListener(e -> quitarDescuento());
        Accesibilidad.nombreExplicito(txtDescPorcentaje, "Descuento en porcentaje");
        Accesibilidad.nombreExplicito(txtDescMonto, "Descuento en pesos");
        pDesc.add(txtDescPorcentaje); pDesc.add(new JLabel("%"));
        pDesc.add(new JLabel("o $")); pDesc.add(txtDescMonto);
        pDesc.add(btnAplicarDesc); pDesc.add(btnQuitarDesc);
        return pDesc;
    }

    /** Un botón por medio de pago (se pueden combinar) y los montos de cada uno. */
    private JPanel armarFormasDePago() {
        JPanel pPago = new JPanel(new BorderLayout(5, 5));
        pPago.setBorder(new TitledBorder("Forma de Pago"));
        // Un botón por cada medio que se ofrece al vender (ver MedioPago): un medio nuevo
        // aparece acá solo, sin tocar esta pantalla.
        List<MedioPago> medios = MedioPago.paraVentas();
        JPanel pToggles = new JPanel(new GridLayout(1, medios.size(), 3, 0));
        for (MedioPago medio : medios) agregarBotonDePago(pToggles, medio);
        sincronizarBotonFiado(); // arranca sin cliente, o sea apagado
        pMetodosContainer = new JPanel();
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        lblEstadoPago = new JLabel(" ");
        lblEstadoPago.setFont(Theme.FONT_DESTACADO);
        lblEstadoPago.setBorder(BorderFactory.createEmptyBorder(5, 4, 5, 4));
        JPanel pPagoCenter = new JPanel(new BorderLayout());
        pPagoCenter.add(pMetodosContainer, BorderLayout.NORTH);
        pPagoCenter.add(lblEstadoPago, BorderLayout.SOUTH);
        // Los toggles son botones que se pueden activar a la vez (pago mixto), pero eso no se
        // ve en pantalla y parecen opciones excluyentes: por eso se agrega un aviso. Va en un
        // contenedor propio porque pToggles es un GridLayout de una fila; dentro de él el aviso
        // quedaría como un botón más al lado, no debajo.
        JLabel lblAvisoCombinar = new JLabel("Podés combinar varios medios de pago");
        lblAvisoCombinar.setFont(Theme.FONT_AYUDA);
        lblAvisoCombinar.setForeground(Theme.TEXT_SECONDARY);
        lblAvisoCombinar.setBorder(BorderFactory.createEmptyBorder(3, 2, 0, 0));

        JPanel pTogglesCont = new JPanel(new BorderLayout());
        pTogglesCont.add(pToggles, BorderLayout.CENTER);
        pTogglesCont.add(lblAvisoCombinar, BorderLayout.SOUTH);
        pPago.add(pTogglesCont, BorderLayout.NORTH);
        pPago.add(pPagoCenter, BorderLayout.CENTER);
        return pPago;
    }

    /** COBRAR: deshabilitado hasta que haya carrito y el pago cubra el total. */
    private JButton armarBotonCobrar() {
        btnCobrar = new JButton("COBRAR");
        Theme.applyButtonStyle(btnCobrar, "primary");
        btnCobrar.setFont(Theme.FONT_TITULO_GRANDE);
        btnCobrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        btnCobrar.setPreferredSize(new Dimension(0, 60));
        btnCobrar.setEnabled(false);
        btnCobrar.addActionListener(e -> cobrar());
        return btnCobrar;
    }

    /** Rótulo alineado a la derecha, para los importes del resumen. */
    private JLabel etiquetaDerecha(String t) { JLabel l = new JLabel(t, SwingConstants.RIGHT); return l; }

    /** Botón de un medio de pago, con su etiqueta. */
    private void agregarBotonDePago(JPanel cont, MedioPago medio) {
        String forma = medio.getCodigo();
        JToggleButton b = new JToggleButton(medio.getEtiqueta());
        b.addActionListener(e -> activarMedioDePago(forma, b.isSelected()));
        botonesMetodo.put(forma, b);
        cont.add(b);
    }

    /**
     * Fiado sigue al cliente: sin cliente no hay cuenta corriente (CC) donde anotar la deuda.
     *
     * El estado del botón avisa antes de tocarlo; el chequeo de activarMedioDePago() queda como red de
     * seguridad. Un solo lugar concentra los tres momentos en que esto cambia (al construir la
     * pantalla, al elegir cliente y al limpiar la venta) para que no puedan quedar en desacuerdo.
     * Si se apaga con el Fiado activo, también se baja el toggle y se saca su fila de monto, para
     * no dejar un pago a cuenta corriente sin cliente a quien cobrarle.
     */
    private void sincronizarBotonFiado() {
        JToggleButton btnFiado = botonesMetodo.get(MedioPago.FIADO.getCodigo());
        if (btnFiado == null) return;
        btnFiado.setEnabled(clienteSeleccionado);
        if (!clienteSeleccionado && btnFiado.isSelected()) {
            btnFiado.setSelected(false);
            activarMedioDePago(MedioPago.FIADO.getCodigo(), false);
        }
    }

    // ════════════════════════════ CLIENTE ════════════════════════════
    /**
     * Se ejecuta con cada cambio del texto de cliente. Texto vacío: se quita el cliente (vuelve a
     * Consumidor Final). Menos de 2 caracteres: no se busca todavía. Desde 2: se muestra la lista
     * de coincidencias que devuelve el presenter.
     */
    private void buscarClienteMientrasEscribe() {
        if (suprimirBusquedaCliente) return;
        String texto = txtBuscarCli.getText().trim();
        if (texto.isEmpty()) { autoCli.ocultar(); presenter.quitarCliente(); return; }
        if (texto.length() < 2) { autoCli.ocultar(); return; }
        autoCli.mostrar(presenter.buscarClientes(texto));
    }

    /** Cliente elegido de la lista: se escribe su nombre en el campo (sin disparar otra búsqueda) y se asigna a la venta. */
    private void seleccionarClienteDelPopup(Cliente c) {
        suprimirBusquedaCliente = true;
        txtBuscarCli.setText(c.getNombreCompleto());
        suprimirBusquedaCliente = false;
        autoCli.ocultar();
        presenter.setClienteEnVenta(c);
    }

    /** Alta rápida de cliente en un diálogo; si se confirma, el presenter lo guarda y lo asigna a la venta. */
    private void abrirNuevoCliente() {
        Cliente nuevo = new Cliente();
        ClienteDialog d = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        d.setVisible(true);
        if (d.isConfirmed()) presenter.guardarNuevoClienteYSetear(d.getCliente());
    }

    // ════════════════════════════ PRODUCTO ════════════════════════════
    /**
     * Busca productos con lo escrito y muestra la lista de coincidencias. Se llama con cada tecla
     * (sugerencias) y con Enter, que es lo que hace el lector de código de barras al terminar de leer.
     *
     * @param enterDirecto {@code true} si vino de Enter: si hay un único resultado se agrega al carrito
     *                     directamente, sin pasar por la lista
     */
    private void buscarProductoEscrito(boolean enterDirecto) {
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
     * Alta rápida de producto desde el mostrador, con el mismo diálogo corto que usa Compras
     * (ProductoRapidoDialog). Va en modo suelto, así que pide el stock inicial: sin él el producto
     * entraría con stock 0 y VentaService rechazaría la venta por stock insuficiente a todo el que
     * no sea administrador.
     */
    private void abrirNuevoProducto() {
        ProductoRapidoDialog dialog =
            ProductoRapidoDialog.suelto(SwingUtilities.getWindowAncestor(this));
        dialog.setVisible(true);
        if (!dialog.isConfirmado()) return;
        try {
            Producto guardado = new ProductoService()
                .save(dialog.getProducto(), usuarioActual);
            presenter.agregarProductoDirecto(guardado);
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    // ════════════════════════════ CARRITO ════════════════════════════
    /** Refresca a través del API público (re-aplica el mismo descuento → dispara actualizarVista). */
    private void recalcularTotales() { presenter.aplicarDescuento(descuentoActual); }

    /** Quita todos los renglones del carrito, uno por uno a través del presenter. */
    private void vaciarCarrito() {
        // Quita todas las filas usando el API público (no toca cliente ni descuento).
        while (!carritoActual.isEmpty()) {
            presenter.quitarArticulo(0);
        }
    }

    // ════════════════════════════ DESCUENTO ════════════════════════════
    /**
     * Aplica el descuento escrito, por porcentaje o por monto en pesos (si ambos están, rige el porcentaje).
     * Reglas:
     * <ul>
     *   <li>1) Debe ser mayor a cero; se acepta coma o punto decimal.</li>
     *   <li>2) El porcentaje se convierte a pesos sobre el subtotal, redondeando a 2 decimales
     *       (mitad hacia arriba), con la misma cuenta que usa el service.</li>
     *   <li>3) No puede superar el tope que el administrador configuró para el rol de quien vende
     *       (el administrador no tiene tope).</li>
     *   <li>4) No puede superar el subtotal.</li>
     * </ul>
     * Estas validaciones adelantan el mensaje; {@code VentaService} las vuelve a exigir al cobrar.
     * El descuento queda guardado como un monto fijo en pesos.
     */
    private void pedirDescuento() {
        try {
            BigDecimal monto;
            String porcentaje = txtDescPorcentaje.getText().trim();
            String importe = txtDescMonto.getText().trim();
            if (!porcentaje.isEmpty()) {
                BigDecimal porc = Formato.parsearImporte(porcentaje);
                if (porc.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
                monto = Montos.porcentaje(subtotalActual, porc);
            } else if (!importe.isEmpty()) {
                monto = Formato.parsearImporte(importe).setScale(2, RoundingMode.HALF_UP);
                if (monto.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
            } else {
                mostrarError("Ingresá un porcentaje o un monto de descuento."); return;
            }
            BigDecimal maximo = new VentaService().descuentoMaximoPermitido(usuarioActual, subtotalActual);
            if (maximo != null && monto.compareTo(maximo) > 0) {
                mostrarError("El descuento máximo permitido es " + new VentaService().porcentajeTopeParaMostrar(usuarioActual)
                    + " % (" + Formato.moneda(maximo) + "). Para un descuento mayor, "
                    + "que lo autorice un administrador.");
                return;
            }
            if (monto.compareTo(subtotalActual) > 0) { mostrarError("El descuento no puede superar el subtotal."); return; }
            descuentoActual = monto;
            presenter.aplicarDescuento(monto);
        } catch (Exception e) {
            mostrarError("Descuento inválido");
        }
    }

    /** Elimina el descuento y limpia los campos. */
    private void quitarDescuento() {
        descuentoActual = BigDecimal.ZERO;
        txtDescPorcentaje.setText(""); txtDescMonto.setText("");
        presenter.aplicarDescuento(BigDecimal.ZERO);
    }

    // ════════════════════════════ PAGOS (toggle) ════════════════════════════
    /**
     * Activa o desactiva una forma de pago.
     * Al activarla: Fiado exige tener un cliente (si no, avisa y deja el botón apagado); se crea su
     * fila con el monto sugerido (lo que todavía falta cobrar) y se deja seleccionado el campo.
     * Al desactivarla: se quita su fila. En ambos casos se recalcula el estado del pago.
     *
     * @param forma código del medio de pago (ver {@code MedioPago})
     * @param on    {@code true} si el botón quedó activado
     */
    private void activarMedioDePago(String forma, boolean on) {
        if (on) {
            if (MedioPago.requiereCliente(forma) && !clienteSeleccionado) {
                Avisos.advertencia(this, "Seleccioná un cliente para usar Fiado.");
                botonesMetodo.get(forma).setSelected(false);
                return;
            }
            MetodoPago m = construirMedioDePago(forma);
            metodosActivos.put(forma, m);
            pMetodosContainer.add(m.panel);
            // Sugerir el restante (o el total si es el primero)
            suprimirListenerMonto = true;
            m.txtMonto.setText(restanteSugerido().toPlainString());
            suprimirListenerMonto = false;
            m.editadoManualmente = false;
            // Se deja el monto seleccionado (no solo enfocado): el monto sugerido casi siempre
            // sirve; si no, tipear lo reemplaza directamente sin tener que borrarlo antes.
            m.txtMonto.requestFocusInWindow();
            m.txtMonto.selectAll();
        } else {
            MetodoPago m = metodosActivos.remove(forma);
            if (m != null) pMetodosContainer.remove(m.panel);
            // Lo que cubría la forma quitada lo vuelven a cubrir las sugeridas (no tipeadas a mano).
            actualizarMontosAutomaticos();
        }
        pMetodosContainer.revalidate(); pMetodosContainer.repaint();
        actualizarEstadoDelCobro();
    }

    /**
     * Cambio en el monto de una forma. Si lo tipeó el usuario (y no el sistema), se marca como
     * editado a mano y las demás formas sugeridas se reajustan para cubrir el resto del total.
     */
    private void alCambiarMonto(MetodoPago m) {
        if (!suprimirListenerMonto) {
            m.editadoManualmente = true;
            actualizarMontosAutomaticos();
        }
        actualizarEstadoDelCobro();
    }

    /**
     * Re-sugiere el monto de cada método de pago que el usuario todavía no tocó a mano, cada vez
     * que cambia el total del carrito. Así el campo no queda con un monto viejo que llevaría a
     * cobrar de menos si no se mira con atención.
     */
    private void actualizarMontosAutomaticos() {
        for (MetodoPago m : metodosActivos.values()) {
            if (m.editadoManualmente) continue;
            BigDecimal otros = BigDecimal.ZERO;
            for (MetodoPago otro : metodosActivos.values()) {
                if (otro != m) otros = otros.add(Formato.importeOCero(otro.txtMonto.getText()));
            }
            BigDecimal sugerido = totalActual.subtract(otros);
            if (sugerido.compareTo(BigDecimal.ZERO) < 0) sugerido = BigDecimal.ZERO;
            String texto = sugerido.setScale(2, RoundingMode.HALF_UP).toPlainString();
            if (!texto.equals(m.txtMonto.getText())) {
                suprimirListenerMonto = true;
                m.txtMonto.setText(texto);
                suprimirListenerMonto = false;
            }
        }
    }

    /** Lo que falta cobrar según los montos cargados (nunca negativo), redondeado a 2 decimales. */
    private BigDecimal restanteSugerido() {
        BigDecimal suma = sumaMetodos();
        BigDecimal r = totalActual.subtract(suma);
        return r.compareTo(BigDecimal.ZERO) > 0 ? r.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    /** Suma de los montos escritos en todas las formas activas; un campo vacío o inválido cuenta como cero. */
    private BigDecimal sumaMetodos() {
        BigDecimal s = BigDecimal.ZERO;
        for (MetodoPago m : metodosActivos.values()) s = s.add(Formato.importeOCero(m.txtMonto.getText()));
        return s;
    }

    /**
     * Arma la fila de una forma de pago con su monto, el botón X para quitarla y los datos propios de cada una:
     * <ul>
     *   <li>Efectivo: muestra el vuelto en vivo.</li>
     *   <li>Transferencia / QR: muestra CBU/alias y banco de la configuración, si están, y un campo
     *       de referencia opcional.</li>
     * </ul>
     */
    private MetodoPago construirMedioDePago(String forma) {
        MetodoPago m = new MetodoPago();
        m.forma = forma;
        MedioPago medio = MedioPago.desdeCodigo(forma);
        m.txtMonto = new JTextField(8);
        m.txtMonto.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { alCambiarMonto(m); }
            public void removeUpdate(DocumentEvent e) { alCambiarMonto(m); }
            public void changedUpdate(DocumentEvent e) { alCambiarMonto(m); }
        });
        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> { botonesMetodo.get(forma).setSelected(false); activarMedioDePago(forma, false); });

        JPanel fila = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        fila.add(Accesibilidad.etiqueta("Monto " + etiqueta(forma) + ":", m.txtMonto, 0));
        Accesibilidad.nombreExplicito(btnX, "Quitar forma de pago " + etiqueta(forma));
        fila.add(m.txtMonto);
        fila.add(btnX);

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEtchedBorder());
        fila.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(fila);

        // Lo que pide cada medio sale de lo que declara en MedioPago, no de su nombre.
        if (medio.afectaCaja()) {
            // El que paga con billetes puede entregar de más: se muestra el vuelto.
            m.lblVuelto = new JLabel("Vuelto: " + Formato.moneda(BigDecimal.ZERO));
            m.lblVuelto.setForeground(Theme.TEXT_OK);
            m.lblVuelto.setAlignmentX(Component.LEFT_ALIGNMENT);
            panel.add(m.lblVuelto);
        }
        if (medio.pideReferencia()) {
            // CBU/alias y banco de la configuración, para dictárselos al cliente. Son opcionales:
            // un cobro con QR o Mercado Pago no los necesita.
            String cbuMostrar = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbuMostrar.isEmpty()) {
                JLabel lblCbu = new JLabel("CBU/Alias: " + cbuMostrar);
                lblCbu.setAlignmentX(Component.LEFT_ALIGNMENT);
                panel.add(lblCbu);
            }
            if (!bancoConfig.isEmpty()) {
                JLabel lblBanco = new JLabel("Banco: " + bancoConfig);
                lblBanco.setAlignmentX(Component.LEFT_ALIGNMENT);
                panel.add(lblBanco);
            }
            m.txtReferencia = new JTextField(10);
            panel.add(filaExtra("Referencia (opcional):", m.txtReferencia));
        }
        m.panel = panel;
        return m;
    }

    /** Fila con una etiqueta y un campo, para los datos extra de cada forma de pago. */
    private JPanel filaExtra(String etiqueta, JComponent campo) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 1));
        p.add(Accesibilidad.etiqueta(etiqueta, campo, 0)); p.add(campo);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Texto visible de una forma de pago (fuente única: {@code FormaPago.etiqueta}). */
    private String etiqueta(String forma) {
        return FormaPago.etiqueta(forma);
    }

    /**
     * Recalcula el estado del pago y habilita o no el botón COBRAR.
     * <ul>
     *   <li>Sin formas activas: informa que se cobrará todo en efectivo.</li>
     *   <li>Con formas activas: compara la suma con el total y muestra "Monto exacto", "Faltante" o "Vuelto"
     *       (el vuelto es el excedente, que se entrega en efectivo).</li>
     *   <li>COBRAR se habilita si hay carrito y el pago está cubierto: sin formas activas, o si lo
     *       tipeado cubre el total con la regla de {@link ArmadoPagos} (también con Fiado: se fía
     *       lo tipeado, no "lo que falte").</li>
     * </ul>
     */
    private void actualizarEstadoDelCobro() {
        BigDecimal total = totalActual;
        boolean carritoVacio = carritoActual.isEmpty();
        if (metodosActivos.isEmpty()) {
            lblEstadoPago.setText("Se cobrará " + Formato.moneda(total) + " en Efectivo");
            lblEstadoPago.setForeground(Theme.TEXT_SECONDARY);
        } else {
            BigDecimal suma = sumaMetodos();
            int cmp = suma.compareTo(total);
            if (cmp == 0) {
                lblEstadoPago.setText(Theme.OK + " Monto exacto " + Formato.moneda(total)); lblEstadoPago.setForeground(Theme.TEXT_OK);
            } else if (cmp < 0) {
                lblEstadoPago.setText("Faltante " + Formato.moneda(total.subtract(suma))); lblEstadoPago.setForeground(Theme.TEXT_DANGER);
            } else if (!armarPagos(total).esValido()) {
                // Sobra, pero no en efectivo (una transferencia o un fiado de más): no hay vuelto.
                lblEstadoPago.setText(armarPagos(total).getError()); lblEstadoPago.setForeground(Theme.TEXT_DANGER);
            } else {
                lblEstadoPago.setText("Vuelto " + Formato.moneda(suma.subtract(total))); lblEstadoPago.setForeground(Theme.TEXT_OK);
            }
            // Vuelto en vivo del efectivo
            BigDecimal vuelto = suma.subtract(total).max(BigDecimal.ZERO);
            for (MetodoPago m : metodosActivos.values()) {
                if (m.lblVuelto != null) m.lblVuelto.setText("Vuelto: " + Formato.moneda(vuelto));
            }
        }

        // Se puede cobrar si lo tipeado cubre el total, con la misma regla que al guardar
        // (ArmadoPagos). El fiado ya no habilita COBRAR por sí solo: se fía lo que se tipea.
        boolean cubierto = metodosActivos.isEmpty() || armarPagos(total).esValido();
        btnCobrar.setText("COBRAR · " + Formato.moneda(total));
        btnCobrar.setEnabled(!carritoVacio && cubierto);
    }

    /** Pagos que se guardarían con lo tipeado ahora (ver {@link ArmadoPagos}). */
    private ArmadoPagos.Resultado armarPagos(BigDecimal total) {
        List<Pago> tipeados = new ArrayList<>();
        for (MetodoPago m : metodosActivos.values()) tipeados.add(construirPago(m, Formato.importeOCero(m.txtMonto.getText())));
        return ArmadoPagos.armar(total, tipeados);
    }

    // ════════════════════════════ COBRAR ════════════════════════════
    /**
     * Confirma la venta (botón COBRAR). Pasos:
     * <ul>
     *   <li>1) Sin formas de pago activas, se registra un único pago en efectivo por el total.</li>
     *   <li>2) Con formas activas, {@link ArmadoPagos} convierte lo tipeado en pagos: transferencia y
     *       fiado por lo tipeado; efectivo solo por lo que falta (el vuelto no entra a la caja).</li>
     *   <li>3) Si lo tipeado no cubre el total (con o sin fiado), se rechaza y se informa el faltante.</li>
     *   <li>4) Se cargan los pagos en la venta y se pide al presenter que la finalice; el service guarda
     *       todo en una transacción y, si algo falla, la venta sigue abierta para reintentar.</li>
     * </ul>
     */
    private void cobrar() {
        if (carritoActual.isEmpty()) return;
        presenter.setTipoVenta(TIPO_VENTA);

        BigDecimal total = totalActual;
        List<Pago> aRegistrar = new ArrayList<>();

        if (metodosActivos.isEmpty()) {
            aRegistrar.add(new Pago(MedioPago.EFECTIVO.getCodigo(), total)); // sin método → efectivo por el total
        } else {
            ArmadoPagos.Resultado armado = armarPagos(total);
            if (!armado.esValido()) { mostrarError(armado.getError()); return; }
            aRegistrar.addAll(armado.getPagos());
        }

        // Limpiar pagos de un intento previo (un cobro rechazado deja la venta abierta) y registrar los actuales.
        while (pagoCount > 0) presenter.quitarPago(0);
        for (Pago p : aRegistrar) presenter.agregarPago(p);
        // Mientras se guarda: cursor de espera y COBRAR apagado (sin doble cobro por doble clic).
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        btnCobrar.setEnabled(false);
        try {
            presenter.finalizarVenta();
        } finally {
            setCursor(Cursor.getDefaultCursor());
            actualizarEstadoDelCobro(); // vuelve a habilitar COBRAR si corresponde
        }
    }

    /**
     * Construye el {@code Pago} de una forma no efectiva. Si el medio pide referencia, guarda la
     * que se haya escrito (opcional) y el CBU/alias y banco configurados, si los hay.
     *
     * @return el pago listo
     */
    private Pago construirPago(MetodoPago m, BigDecimal monto) {
        Pago p = new Pago(m.forma, monto);
        if (m.txtReferencia != null) {
            String ref = m.txtReferencia.getText().trim();
            if (!ref.isEmpty()) p.setReferencia(ref);
            String cbu = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbu.isEmpty()) p.setCbu(cbu);
            if (!bancoConfig.isEmpty()) p.setBanco(bancoConfig);
        }
        return p;
    }

    // ════════════════════════════ VentaView ════════════════════════════
    // Métodos que el presenter invoca para que la pantalla muestre algo (contrato de VentaView).

    /**
     * Deja la pantalla como al comenzar una venta: carrito, cliente (Consumidor Final), importes,
     * descuento y formas de pago en blanco, y el cursor en el buscador de producto.
     */
    @Override
    public void resetearVista() {
        carritoActual = new ArrayList<>();
        if (pCarritoRows != null) { pCarritoRows.removeAll(); pCarritoRows.revalidate(); pCarritoRows.repaint(); }
        if (lblContadorItems != null) lblContadorItems.setText("Items: 0");

        lblDatosCliente.setText("Consumidor Final");
        lblDatosCliente.setForeground(Theme.TEXT_PRIMARY);
        clienteSeleccionado = false;
        if (txtBuscarCli != null) { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; }
        if (txtBuscarProd != null) txtBuscarProd.setText("");

        lblSubtotal.setText(Formato.moneda(BigDecimal.ZERO)); lblTotal.setText(Formato.moneda(BigDecimal.ZERO));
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
        actualizarEstadoDelCobro();

        if (autoCli != null) autoCli.ocultar();
        if (autoProd != null) autoProd.ocultar();
        if (txtBuscarProd != null) txtBuscarProd.requestFocus();
    }

    // Cuadros de diálogo estándar: información, error, advertencia y confirmación sí/no.
    /** Con invokeLater, igual que el ticket: la venta ya terminó y el aviso no frena el botón Cobrar. */
    @Override public void mostrarMensaje(String m) { SwingUtilities.invokeLater(() -> Avisos.exito(this, m)); }
    @Override public void mostrarError(String e) {
        // Si el error llega mientras se cobra, el cursor de espera no tiene que quedar puesto
        // mientras el aviso está abierto.
        setCursor(Cursor.getDefaultCursor());
        Avisos.error(this, e);
    }
    @Override public void mostrarAdvertencia(String a) { Avisos.advertencia(this, a); }
    @Override public boolean confirmarAccion(String m) {
        return JOptionPane.showConfirmDialog(this, m, "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    /**
     * El preview del ticket se abre con invokeLater (se ejecuta en el hilo de eventos de Swing,
     * EDT): la venta ya está confirmada y no conviene bloquear el hilo que la terminó.
     */
    @Override public void mostrarTicket(String textoTicket) {
        if (textoTicket == null) return;   // la venta se guardó igual; solo no hay ticket
        SwingUtilities.invokeLater(() -> TicketPreviewDialog.mostrar(textoTicket));
    }

    /** Redibuja el carrito con los renglones indicados, actualiza el contador de unidades y re-evalúa el cobro. */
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
        actualizarEstadoDelCobro(); // habilita/inhabilita COBRAR según carrito
    }

    /**
     * Dibuja un renglón del carrito: nombre, controles de cantidad, subtotal y botón de quitar.
     * "−" con una sola unidad quita el renglón; "+" pasa por el presenter, que valida stock; al
     * escribir la cantidad y pulsar Enter, 0 o menos quita el renglón y, si el producto controla
     * stock, no se acepta una cantidad mayor a la existencia (el service vuelve a verificar al cobrar).
     */
    private JPanel filaCarrito(int index, VentaDetalle d) {
        JPanel fila = new JPanel(new BorderLayout(5, 0));
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));

        JLabel lblNom = new JLabel(d.getProducto() != null ? d.getProducto().getNombre() : "Producto");

        JPanel pCant = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        String nombreProd = lblNom.getText();
        JButton btnMenos = new JButton("−");
        JTextField txtCant = new JTextField(String.valueOf(d.getCantidad()), 3);
        txtCant.setHorizontalAlignment(SwingConstants.CENTER);
        JButton btnMas = new JButton("+");
        Accesibilidad.nombreExplicito(btnMenos, "Restar una unidad de " + nombreProd);
        Accesibilidad.nombreExplicito(btnMas, "Sumar una unidad de " + nombreProd);
        Accesibilidad.nombreExplicito(txtCant, "Cantidad de " + nombreProd);
        btnMenos.addActionListener(e -> {
            if (d.getCantidad() <= 1) presenter.quitarArticulo(index);
            else { d.setCantidad(d.getCantidad() - 1); recalcularTotales(); }
        });
        btnMas.addActionListener(e -> presenter.agregarProductoSeleccionado(d.getProducto()));
        txtCant.addActionListener(e -> {
            try {
                int n = Integer.parseInt(txtCant.getText().trim());
                if (n <= 0) { presenter.quitarArticulo(index); return; }
                if (Boolean.TRUE.equals(d.getProducto().getControlaStock()) && n > d.getProducto().getStockActual()) {
                    mostrarError("Stock insuficiente (disponible " + d.getProducto().getStockActual() + ")."); txtCant.setText(String.valueOf(d.getCantidad())); return;
                }
                d.setCantidad(n); recalcularTotales();
            } catch (NumberFormatException ex) { txtCant.setText(String.valueOf(d.getCantidad())); }
        });
        pCant.add(btnMenos); pCant.add(txtCant); pCant.add(btnMas);

        JLabel lblSub = new JLabel(Formato.moneda(d.getSubtotal()));
        JButton btnX = new JButton("X");
        Accesibilidad.nombreExplicito(btnX, "Quitar " + nombreProd + " del carrito");
        btnX.addActionListener(e -> presenter.quitarArticulo(index));

        JPanel pRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        pRight.add(pCant); pRight.add(lblSub); pRight.add(btnX);

        fila.add(lblNom, BorderLayout.CENTER);
        fila.add(pRight, BorderLayout.EAST);
        return fila;
    }

    // Deja el buscador de producto vacío y con el cursor, listo para el próximo artículo o lectura de código.
    @Override public void enfocarBusquedaProducto() { txtBuscarProd.setText(""); txtBuscarProd.requestFocus(); }

    /**
     * Muestra el cliente de la venta. Si tiene deuda en cuenta corriente, el texto se pone en rojo con
     * el monto. También habilita o deshabilita Fiado según haya un cliente real.
     */
    @Override
    public void mostrarInfoCliente(String nombre, BigDecimal deudaActual) {
        clienteSeleccionado = !"Consumidor Final".equals(nombre);
        sincronizarBotonFiado();
        String texto = nombre;
        if (deudaActual != null && deudaActual.compareTo(BigDecimal.ZERO) > 0) {
            lblDatosCliente.setForeground(Theme.TEXT_DANGER);
            texto += "  [DEUDA: " + Formato.moneda(deudaActual) + "]";
        } else {
            lblDatosCliente.setForeground(Theme.TEXT_PRIMARY);
        }
        lblDatosCliente.setText(texto);
    }

    /** Pregunta si se suma al total la deuda anterior del cliente (vencida o no) para cobrarla junto con esta venta. */
    @Override
    public boolean preguntarPagarDeudaAnterior(BigDecimal deuda) {
        int r = JOptionPane.showConfirmDialog(this,
            "El cliente tiene una deuda pendiente de " + Formato.moneda(deuda)
          + ".\n¿Desea incluirla en el total a pagar ahora?",
            "Deuda pendiente", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return r == JOptionPane.YES_OPTION;
    }

    /**
     * Refresca el resumen (subtotal, descuento, deuda anterior y total) y re-sugiere los montos de las
     * formas de pago que el usuario no editó. Los parámetros {@code pagado} y {@code faltante} no se usan:
     * esta pantalla calcula su propio estado de pago a partir de lo que hay en los campos de monto.
     */
    @Override
    public void actualizarTotales(BigDecimal sub, BigDecimal deuda, BigDecimal total, BigDecimal pagado, BigDecimal faltante) {
        this.subtotalActual = sub;
        this.totalActual = total;
        lblSubtotal.setText(Formato.moneda(sub));
        lblTotal.setText(Formato.moneda(total));

        boolean hayDesc = descuentoActual != null && descuentoActual.compareTo(BigDecimal.ZERO) > 0;
        lblDescRowLabel.setVisible(hayDesc); lblDescMonto.setVisible(hayDesc);
        if (hayDesc) lblDescMonto.setText("-" + Formato.moneda(descuentoActual));

        boolean hayDeuda = deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0;
        lblDeudaRowLabel.setVisible(hayDeuda); lblDeudaMonto.setVisible(hayDeuda);
        if (hayDeuda) lblDeudaMonto.setText("+" + Formato.moneda(deuda));

        actualizarMontosAutomaticos();
        actualizarEstadoDelCobro();
    }

    /** Guarda cuántos pagos tiene la venta, para poder descartarlos antes de un nuevo intento de cobro. */
    @Override
    public void actualizarListaPagos(List<Pago> pagos) {
        this.pagoCount = (pagos != null) ? pagos.size() : 0;
    }

    /** No hay un campo único de monto en esta pantalla; solo se recalcula el estado del pago. */
    @Override
    public void limpiarCampoMontoPago() {
        // Sin lista de pagos en esta UI: el estado se recomputa solo.
        actualizarEstadoDelCobro();
    }

    // Forma de pago activa en pantalla: su código, el panel visual y sus campos. Los campos opcionales
    // (referencia, vuelto) son null si esa forma no los usa.
    private static class MetodoPago {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        JTextField txtReferencia;
        JLabel lblVuelto;
        /** false mientras el monto sea el sugerido automáticamente (recién tocado el botón, o el
         *  carrito cambió y se re-sugirió); true en cuanto el usuario escribe algo distinto a mano.
         *  Solo se re-sugiere un monto mientras siga en false: una vez que el usuario lo tocó,
         *  es suyo y el sistema no lo vuelve a pisar. */
        boolean editadoManualmente = false;
    }

    /**
     * Lista de sugerencias que aparece debajo de un campo de texto mientras se escribe.
     * Es una ventana flotante que no toma el foco: así el cursor sigue en el campo y se puede seguir
     * tipeando, y el clic sobre un elemento igual funciona. Se cierra con Escape o al salir del campo.
     * Muestra hasta 8 filas. Es genérica: sirve para clientes y productos.
     *
     * @param <T> tipo de elemento sugerido
     */
    private class Autocomplete<T> {
        private final JWindow win;
        private final DefaultListModel<T> model = new DefaultListModel<>();
        private final JList<T> list = new JList<>(model);
        private final JTextField field;
        private final Function<T, String> render;
        private final Consumer<T> onSelect;

        Autocomplete(JTextField field, Function<T, String> render, Consumer<T> onSelect) {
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
            list.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i >= 0) { T item = model.get(i); ocultar(); onSelect.accept(item); }
                }
            });
            win.add(new JScrollPane(list));
            field.addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE) ocultar();
                }
            });
            field.addFocusListener(new FocusAdapter() {
                @Override public void focusLost(FocusEvent e) { ocultar(); }
            });
        }

        /** Muestra la lista con los elementos dados, ubicada bajo el campo; si no hay elementos, la oculta. */
        void mostrar(List<T> items) {
            if (items == null || items.isEmpty() || !field.isShowing()) { ocultar(); return; }
            model.clear();
            for (T it : items) model.addElement(it);
            list.setSelectedIndex(0);
            try {
                Point loc = field.getLocationOnScreen();
                int filas = Math.min(items.size(), 8);
                win.setSize(Math.max(field.getWidth(), 200), filas * 22 + 6);
                win.setLocation(loc.x, loc.y + field.getHeight());
                win.setVisible(true);
            } catch (IllegalComponentStateException ex) {
                ocultar();
            }
        }

        /** Oculta la lista de sugerencias. */
        void ocultar() { if (win != null) win.setVisible(false); }
    }
}
