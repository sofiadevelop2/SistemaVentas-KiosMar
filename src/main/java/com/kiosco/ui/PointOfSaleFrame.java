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
import com.kiosco.ui.soporte.ColumnaDeCobro;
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

import static com.kiosco.ui.soporte.ColumnaDeCobro.agregarFila;
import static com.kiosco.ui.soporte.ColumnaDeCobro.alinearIzquierda;
import static com.kiosco.ui.soporte.ColumnaDeCobro.etiquetaDeValor;
import static com.kiosco.ui.soporte.ColumnaDeCobro.filaEtiquetaValor;
import static com.kiosco.ui.soporte.ColumnaDeCobro.separador;
import static com.kiosco.ui.soporte.ColumnaDeCobro.tarjeta;
import static com.kiosco.ui.soporte.ColumnaDeCobro.tituloDeSeccion;


/**
 * POS (siglas de "Point Of Sale", punto de venta): la pantalla de mostrador donde se cobra. Es una
 * ventana interna del escritorio principal.
 * <p>
 * Qué ve el usuario:
 * <ul>
 *   <li>Izquierda: cliente (opcional; sin cliente la venta es a "Consumidor Final"), buscador de
 *       producto por nombre o código de barras (Enter agrega si hay un único resultado), y el
 *       carrito con botones para sumar, restar, escribir la cantidad o quitar cada renglón.</li>
 *   <li>Derecha: la misma columna de cobro que Nueva Compra (ver {@code ColumnaDeCobro}): subtotal,
 *       descuento y deuda anterior (si hay), TOTAL, descuento en porcentaje, formas de pago (Efectivo
 *       ya viene marcado con el total), abonado, vuelto o faltante y un único botón COBRAR.</li>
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
    // Filas de descuento y de deuda anterior: solo se ven cuando hay.
    private JComponent filaDescuento, filaDeuda;
    // Importes vigentes informados por el presenter (BigDecimal para no perder centavos): suma de
    // renglones, total a cobrar (con descuento y deuda anterior aceptada) y descuento en pesos.
    private BigDecimal subtotalActual = BigDecimal.ZERO;
    private BigDecimal totalActual = BigDecimal.ZERO;
    private BigDecimal descuentoActual = BigDecimal.ZERO;

    // --- Descuento ---
    private JTextField txtDescPorcentaje;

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
    // Abajo de las formas: lo abonado, el vuelto o lo que falta (con su título) y una línea de estado.
    private JLabel lblAbonado, lblTituloVuelto, lblVuelto;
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
        split.setResizeWeight(1.0); // al agrandar la ventana crece el carrito; la columna de cobro queda fija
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
     * Zona derecha: la columna de cobro, con el mismo diseño que Nueva Compra. De arriba a abajo:
     * importes y TOTAL, descuento en porcentaje, formas de pago con su monto, lo abonado, el vuelto
     * (o lo que falta), una línea de estado y COBRAR (habilitado solo si el pago cubre el total).
     */
    private JComponent armarPanelDerecho() {
        JPanel right = tarjeta();
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        right.setPreferredSize(new Dimension(400, 10)); // mismo ancho aproximado que en Nueva Compra

        // Importes: las filas de descuento y de deuda anterior arrancan ocultas.
        lblSubtotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Subtotal:"), lblSubtotal));
        lblDescMonto = etiquetaDeValor("", 13, Theme.TEXT_OK);
        filaDescuento = filaEtiquetaValor(tituloDeSeccion("Descuento:"), lblDescMonto);
        filaDescuento.setVisible(false);
        agregarFila(right, filaDescuento);
        lblDeudaMonto = etiquetaDeValor("", 13, Theme.TEXT_DANGER);
        filaDeuda = filaEtiquetaValor(tituloDeSeccion("Pago de deuda:"), lblDeudaMonto);
        filaDeuda.setVisible(false);
        agregarFila(right, filaDeuda);
        right.add(Box.createVerticalStrut(8));
        agregarFila(right, separador());
        right.add(Box.createVerticalStrut(8));

        JLabel capTotal = tituloDeSeccion("TOTAL:");
        capTotal.setFont(Theme.FONT_RESUMEN);
        capTotal.setForeground(Theme.TEXT_PRIMARY);
        lblTotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 24, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(capTotal, lblTotal));
        right.add(Box.createVerticalStrut(12));

        agregarFila(right, alinearIzquierda(tituloDeSeccion("DESCUENTO (%)")));
        right.add(Box.createVerticalStrut(4));
        agregarFila(right, alinearIzquierda(armarDescuento()));
        right.add(Box.createVerticalStrut(12));

        agregarFila(right, alinearIzquierda(tituloDeSeccion("FORMA DE PAGO")));
        right.add(Box.createVerticalStrut(6));
        agregarFila(right, armarBotonesDePago());
        right.add(Box.createVerticalStrut(8));
        pMetodosContainer = new JPanel();
        pMetodosContainer.setOpaque(false);
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        agregarFila(right, pMetodosContainer);
        right.add(Box.createVerticalStrut(10));

        lblAbonado = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("ABONADO:"), lblAbonado));
        right.add(Box.createVerticalStrut(6));
        lblTituloVuelto = tituloDeSeccion("VUELTO");
        lblVuelto = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 22, Theme.TEXT_OK);
        agregarFila(right, filaEtiquetaValor(lblTituloVuelto, lblVuelto));
        right.add(Box.createVerticalStrut(8));

        lblEstadoPago = new JLabel(" ");
        lblEstadoPago.setFont(Theme.FONT_HEADER);
        agregarFila(right, alinearIzquierda(lblEstadoPago));
        right.add(Box.createVerticalStrut(18));

        agregarFila(right, armarBotonCobrar());
        right.add(Box.createVerticalGlue());
        return right;
    }

    /** Descuento en porcentaje: campo, Aplicar y Quitar en una sola fila. */
    private JPanel armarDescuento() {
        JPanel pDesc = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        pDesc.setOpaque(false);
        txtDescPorcentaje = new JTextField(4);
        txtDescPorcentaje.setHorizontalAlignment(JTextField.RIGHT);
        txtDescPorcentaje.addActionListener(e -> pedirDescuento());
        JButton btnAplicarDesc = new JButton("Aplicar");
        btnAplicarDesc.addActionListener(e -> pedirDescuento());
        JButton btnQuitarDesc = new JButton("Quitar");
        btnQuitarDesc.addActionListener(e -> quitarDescuento());
        Accesibilidad.nombreExplicito(txtDescPorcentaje, "Descuento en porcentaje");
        pDesc.add(txtDescPorcentaje); pDesc.add(new JLabel("%"));
        pDesc.add(btnAplicarDesc); pDesc.add(btnQuitarDesc);
        return pDesc;
    }

    /** Un botón por medio de pago que se ofrece al vender (ver {@code MedioPago}), chicos y en una fila. */
    private JComponent armarBotonesDePago() {
        // Un medio nuevo en MedioPago.paraVentas() aparece acá solo, sin tocar esta pantalla.
        List<MedioPago> medios = MedioPago.paraVentas();
        JPanel pToggles = new JPanel(new GridLayout(1, medios.size(), 6, 0));
        pToggles.setOpaque(false);
        for (MedioPago medio : medios) agregarBotonDePago(pToggles, medio);
        sincronizarBotonFiado(); // arranca sin cliente, o sea apagado
        pToggles.setMaximumSize(new Dimension(Integer.MAX_VALUE, pToggles.getPreferredSize().height));
        return pToggles;
    }

    /** COBRAR: mismo estilo que "Registrar compra"; deshabilitado hasta que el pago cubra el total. */
    private JButton armarBotonCobrar() {
        btnCobrar = new JButton("COBRAR");
        Theme.primary(btnCobrar);
        btnCobrar.setFont(Theme.FONT_DESTACADO);
        btnCobrar.setPreferredSize(new Dimension(0, 48));
        btnCobrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        btnCobrar.setEnabled(false);
        btnCobrar.addActionListener(e -> cobrar());
        return btnCobrar;
    }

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
     * Aplica el descuento escrito en porcentaje.
     * Reglas:
     * <ul>
     *   <li>1) Debe ser mayor a cero; se acepta coma o punto decimal.</li>
     *   <li>2) Se convierte a pesos sobre el subtotal, redondeando a 2 decimales (mitad hacia
     *       arriba), con la misma cuenta que usa el service.</li>
     *   <li>3) No puede superar el tope que el administrador configuró para el rol de quien vende
     *       (el administrador no tiene tope).</li>
     *   <li>4) No puede superar el subtotal.</li>
     * </ul>
     * Estas validaciones adelantan el mensaje; {@code VentaService} las vuelve a exigir al cobrar.
     * El descuento queda guardado como un monto fijo en pesos.
     */
    private void pedirDescuento() {
        try {
            String porcentaje = txtDescPorcentaje.getText().trim();
            if (porcentaje.isEmpty()) { mostrarError("Ingresá el porcentaje de descuento."); return; }
            BigDecimal porc = Formato.parsearImporte(porcentaje);
            if (porc.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
            BigDecimal monto = Montos.porcentaje(subtotalActual, porc);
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

    /** Elimina el descuento y limpia el campo. */
    private void quitarDescuento() {
        descuentoActual = BigDecimal.ZERO;
        txtDescPorcentaje.setText("");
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
        activarMedioDePago(forma, on, true);
    }

    /**
     * Efectivo ya marcado al empezar la venta (con el primer producto), con el total sugerido.
     * No toma el foco: el cursor sigue en el buscador para seguir cargando productos.
     */
    private void activarEfectivoPorDefecto() {
        String efectivo = MedioPago.EFECTIVO.getCodigo();
        JToggleButton b = botonesMetodo.get(efectivo);
        if (b == null) return;
        b.setSelected(true);
        activarMedioDePago(efectivo, true, false);
    }

    /** Igual que {@link #activarMedioDePago(String, boolean)}; con {@code tomarFoco} false no mueve el cursor. */
    private void activarMedioDePago(String forma, boolean on, boolean tomarFoco) {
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
            if (tomarFoco) {
                m.txtMonto.requestFocusInWindow();
                m.txtMonto.selectAll();
            }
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
     * Arma la fila de una forma de pago: nombre, monto y X (igual que en Nueva Compra). Transferencia / QR
     * suma debajo, en letra chica, el CBU/alias y el banco de la configuración (si están) y una
     * referencia opcional. El vuelto del efectivo se ve abajo, en la fila VUELTO.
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

        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(ColumnaDeCobro.filaDeFormaDePago(etiqueta(forma), m.txtMonto, btnX));

        // Lo que pide cada medio sale de lo que declara en MedioPago, no de su nombre.
        if (medio.pideReferencia()) {
            // CBU/alias y banco de la configuración, para dictárselos al cliente. Son opcionales:
            // un cobro con QR o Mercado Pago no los necesita.
            String cbuMostrar = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbuMostrar.isEmpty()) panel.add(datoChico("CBU/Alias: " + cbuMostrar));
            if (!bancoConfig.isEmpty()) panel.add(datoChico("Banco: " + bancoConfig));
            m.txtReferencia = new JTextField(10);
            panel.add(filaExtra("Referencia (opcional):", m.txtReferencia));
        }
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        m.panel = panel;
        return m;
    }

    /** Dato de ayuda en letra chica y gris, debajo de una forma de pago. */
    private JLabel datoChico(String texto) {
        JLabel l = new JLabel(texto);
        l.setFont(Theme.FONT_AYUDA);
        l.setForeground(Theme.TEXT_SECONDARY);
        l.setBorder(BorderFactory.createEmptyBorder(2, 101, 0, 0)); // alineado con el campo del monto
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** Fila con una etiqueta y un campo, para los datos extra de cada forma de pago. */
    private JPanel filaExtra(String etiqueta, JComponent campo) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
        p.add(Accesibilidad.etiqueta(etiqueta, campo, 0), BorderLayout.WEST);
        p.add(campo, BorderLayout.CENTER);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Texto visible de una forma de pago (fuente única: {@code FormaPago.etiqueta}). */
    private String etiqueta(String forma) {
        return FormaPago.etiqueta(forma);
    }

    /**
     * Recalcula lo abonado, el vuelto (o lo que falta) y la línea de estado, y habilita o no COBRAR.
     * <ul>
     *   <li>VUELTO en verde si lo tipeado cubre el total (el excedente se entrega en efectivo);
     *       FALTA en rojo si no alcanza.</li>
     *   <li>Estado: "Pago exacto", "Dar vuelto", "Falta cobrar", "Elegí una forma de pago" o, si
     *       sobra plata en una forma que no es efectivo (SOBRA), que esa forma no da vuelto.</li>
     *   <li>COBRAR se habilita si hay carrito, al menos una forma de pago y lo tipeado cubre el
     *       total con la regla de {@link ArmadoPagos} (también con Fiado: se fía lo tipeado).</li>
     * </ul>
     */
    private void actualizarEstadoDelCobro() {
        BigDecimal total = totalActual;
        boolean carritoVacio = carritoActual.isEmpty();
        BigDecimal suma = sumaMetodos();
        BigDecimal diferencia = suma.subtract(total);
        boolean falta = diferencia.signum() < 0;
        ArmadoPagos.Resultado armado = metodosActivos.isEmpty() ? null : armarPagos(total);
        boolean cubierto = armado != null && armado.esValido();

        lblAbonado.setText(Formato.moneda(suma));
        boolean sobraSinEfectivo = !falta && armado != null && !cubierto;
        lblTituloVuelto.setText(falta ? "FALTA" : sobraSinEfectivo ? "SOBRA" : "VUELTO");
        lblVuelto.setText(Formato.moneda(diferencia.abs()));
        lblVuelto.setForeground(falta || sobraSinEfectivo ? Theme.TEXT_DANGER : Theme.TEXT_OK);

        if (carritoVacio) {
            estado(" ", Theme.TEXT_PRIMARY);
        } else if (metodosActivos.isEmpty()) {
            estado("Elegí una forma de pago", Theme.TEXT_DANGER);
        } else if (falta) {
            estado("Falta cobrar " + Formato.moneda(diferencia.abs()), Theme.TEXT_DANGER);
        } else if (!cubierto) {
            // Sobra, pero no en efectivo: no hay vuelto. El detalle completo sale al tocar COBRAR.
            estado("Transferencia o fiado de más: no dan vuelto", Theme.TEXT_DANGER);
        } else if (diferencia.signum() == 0) {
            estado("Pago exacto", Theme.TEXT_OK);
        } else {
            estado("Dar vuelto " + Formato.moneda(diferencia), Theme.TEXT_OK);
        }

        btnCobrar.setText("COBRAR · " + Formato.moneda(total));
        btnCobrar.setEnabled(!carritoVacio && cubierto);
    }

    /** Escribe la línea de estado del cobro con su color. */
    private void estado(String texto, Color color) {
        lblEstadoPago.setText(texto);
        lblEstadoPago.setForeground(color);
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

        if (metodosActivos.isEmpty()) { mostrarError("Elegí una forma de pago."); return; }
        ArmadoPagos.Resultado armado = armarPagos(totalActual);
        if (!armado.esValido()) { mostrarError(armado.getError()); return; }
        List<Pago> aRegistrar = armado.getPagos();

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
        filaDescuento.setVisible(false);
        filaDeuda.setVisible(false);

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
        // Se mira lo dibujado antes de redibujar (el presenter puede pasar la misma lista ya modificada).
        boolean empiezaLaVenta = pCarritoRows.getComponentCount() == 0 && !detalles.isEmpty();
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
        // Con el primer producto, Efectivo queda marcado (el caso más común), salvo que ya haya formas elegidas.
        if (empiezaLaVenta && metodosActivos.isEmpty()) activarEfectivoPorDefecto();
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
        filaDescuento.setVisible(hayDesc);
        if (hayDesc) lblDescMonto.setText("-" + Formato.moneda(descuentoActual));

        boolean hayDeuda = deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0;
        filaDeuda.setVisible(hayDeuda);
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

    // Forma de pago activa en pantalla: su código, el panel visual y sus campos. La referencia es
    // null si esa forma no la usa.
    private static class MetodoPago {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        JTextField txtReferencia;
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
