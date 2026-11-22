package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.Permisos;
import com.kiosco.controller.ArmadoPagos;
import com.kiosco.controller.VentaPresenter;
import com.kiosco.controller.VentaView;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.CarritoDeProductos;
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
 *
 * Qué ve el usuario:
 * - Izquierda: cliente (opcional; sin cliente la venta es a "Consumidor Final"), buscador de
 *   producto por nombre o código de barras (Enter agrega si hay un único resultado), y el
 *   carrito con botones para sumar, restar, escribir la cantidad o quitar cada renglón.
 * - Derecha: la misma columna de cobro que Nueva Compra (ver ColumnaDeCobro): subtotal,
 *   descuento, deuda anterior (si hay), TOTAL, descuento en porcentaje y formas de pago; al pie,
 *   fijos, lo abonado, el vuelto o faltante y un único botón COBRAR.
 * - El carrito muestra arriba el último producto agregado.
 *
 * Formas de pago: efectivo, débito, transferencia, crédito y Fiado (cuenta corriente, "CC": la deuda
 * queda anotada a nombre del cliente). Se pueden activar varias a la vez (pago mixto) y cada una
 * tiene su monto; el monto se sugiere solo con lo que falta cobrar. Fiado solo se habilita si hay
 * cliente. Si no se activa ninguna forma, se cobra todo en efectivo.
 *
 * Arquitectura: sigue el patrón MVP (Modelo-Vista-Presentador). La clase es la vista: dibuja y
 * recoge datos, e implementa VentaView para que VentaPresenter le diga qué mostrar.
 * El presenter conduce la venta en curso y VentaService aplica las reglas (permiso
 * VENTAS_NUEVA, caja abierta, stock, tope de descuento) y guarda todo en una transacción.
 * Los pagos se arman en la pantalla y se cargan en la venta recién al COBRAR.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - PointOfSaleFrame: Crea la pantalla: arma el presenter con los services que necesita, lee los
 *   datos bancarios de la configuración, dibuja la interfaz y deja lista una venta nueva.
 * LÓGICA (lo que hace la pantalla):
 * - sincronizarBotonFiado: Fiado sigue al cliente: sin cliente no hay cuenta corriente (CC) donde
 *   anotar la deuda.
 * - buscarClienteMientrasEscribe: Se ejecuta con cada cambio del texto de cliente.
 * - seleccionarClienteDelPopup: Cliente elegido de la lista: se escribe su nombre en el campo (sin
 *   disparar otra búsqueda) y se asigna a la venta.
 * - abrirNuevoCliente: Alta rápida de cliente en un diálogo; si se confirma, el presenter lo
 *   guarda y lo asigna a la venta.
 * - buscarProductoEscrito: Busca productos con lo escrito y muestra la lista de coincidencias.
 * - abrirNuevoProducto: Alta rápida de producto desde el mostrador, con el mismo diálogo corto que
 *   usa Compras (ProductoRapidoDialog).
 * - recalcularTotales: Refresca los totales a través del presenter (el descuento por porcentaje se
 *   recalcula ahí).
 * - vaciarCarrito: Quita todos los renglones del carrito, uno por uno a través del presenter.
 * - pedirDescuento: Aplica el descuento escrito en porcentaje.
 * - quitarDescuento: Elimina el descuento y limpia el campo.
 * - activarMedioDePago: Activa o desactiva una forma de pago.
 * - alCambiarMonto: Cambio en el monto de una forma.
 * - actualizarMontosAutomaticos: Re-sugiere el monto de cada método de pago que el usuario todavía
 *   no tocó a mano, cada vez que cambia el total del carrito.
 * - restanteSugerido: Lo que falta cobrar según los montos cargados (nunca negativo), redondeado a
 *   2 decimales.
 * - sumaMetodos: Suma de los montos escritos en todas las formas activas; un campo vacío o
 *   inválido cuenta como cero.
 * - actualizarEstadoDelCobro: Recalcula lo abonado y el vuelto (o lo que falta), y habilita o no
 *   COBRAR.
 * - cobrar: Confirma la venta (botón COBRAR).
 * - construirPago: Construye el Pago de una forma no efectiva.
 * - resetearVista: Deja la pantalla como al comenzar una venta: carrito, cliente (Consumidor
 *   Final), importes, descuento y formas de pago en blanco, y el cursor en el buscador de
 *   producto.
 * - mostrarMensaje: Con invokeLater, igual que el ticket: la venta ya terminó y el aviso no frena
 *   el botón Cobrar.
 * - mostrarError: Pedido del presenter (VentaView): muestra un error.
 * - mostrarAdvertencia: Pedido del presenter (VentaView): muestra una advertencia.
 * - confirmarAccion: Pedido del presenter (VentaView): pregunta Sí / No y devuelve la respuesta.
 * - mostrarTicket: El preview del ticket se abre con invokeLater (se ejecuta en el hilo de eventos
 *   de Swing, EDT): la venta ya está confirmada y no conviene bloquear el hilo que la terminó.
 * - actualizarCarrito: Redibuja el carrito con los renglones indicados, actualiza el contador de
 *   unidades y re-evalúa el cobro.
 * - enfocarBusquedaProducto: Pedido del presenter (VentaView): deja el cursor en el buscador de
 *   productos.
 * - mostrarInfoCliente: Muestra el cliente de la venta.
 * - preguntarPagarDeudaAnterior: Pregunta si se suma al total la deuda anterior del cliente
 *   (vencida o no) para cobrarla junto con esta venta.
 * - actualizarTotales: Refresca el resumen (subtotal, descuento, deuda anterior y total) y re-
 *   sugiere los montos de las formas de pago que el usuario no editó.
 * - actualizarListaPagos: Guarda cuántos pagos tiene la venta, para poder descartarlos antes de un
 *   nuevo intento de cobro.
 * - limpiarCampoMontoPago: No hay un campo único de monto en esta pantalla; solo se recalcula el
 *   estado del pago.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Divide la ventana en dos zonas: izquierda (cliente, producto, carrito) y
 *   derecha (resumen y cobro).
 * - armarPanelIzquierdo: Zona izquierda: cliente con autocompletado, buscador de producto con
 *   autocompletado y carrito.
 * - armarPanelCliente: Cliente (opcional): buscador con autocompletado, quitar, nuevo y sus datos.
 * - armarProductos: Tarjeta PRODUCTOS, igual que en Nueva Compra (ver CarritoDeProductos):
 *   buscador por nombre o código con autocompletado, alta rápida, "Limpiar carrito", encabezado de
 *   columnas y un renglón por producto.
 * - armarPieIzquierdo: Pie: cantidad de unidades.
 * - armarPanelDerecho: Zona derecha: la columna de cobro, con el mismo diseño que Nueva Compra.
 * - armarDescuento: Descuento en porcentaje: campo, Aplicar y Quitar en una sola fila.
 * - armarBotonesDePago: Un botón por medio de pago que se ofrece al vender (ver MedioPago), chicos
 *   y en una fila.
 * - armarBotonCobrar: COBRAR: el mismo botón que "Registrar compra"; deshabilitado hasta que el
 *   pago cubra el total.
 * - agregarBotonDePago: Botón de un medio de pago, con su etiqueta.
 * - construirMedioDePago: Arma la fila de una forma de pago: nombre, monto y X (igual que en Nueva
 *   Compra).
 * - datoChico: Dato de ayuda en letra chica y gris, debajo de una forma de pago.
 * - filaExtra: Fila con una etiqueta y un campo, para los datos extra de cada forma de pago.
 * - etiqueta: Texto visible de una forma de pago (fuente única: FormaPago.etiqueta).
 * - armarPagos: Pagos que se guardarían con lo tipeado ahora (ver ArmadoPagos).
 * - filaCarrito: Dibuja un renglón del carrito: nombre, controles de cantidad, precio unitario,
 *   subtotal y X (ver CarritoDeProductos).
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
    // Fila de deuda anterior: solo se ve si el cliente acepta sumarla al total.
    private JComponent filaDeuda;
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
     * inicial o re-sugerencia al cambiar el carrito). Sin esto, el DocumentListener no distingue
     * "lo escribió el usuario" de "lo puso el sistema" y todo monto sugerido se marcaría como
     * editado manualmente apenas aparece.
     */
    private boolean suprimirListenerMonto = false;
    private JPanel pMetodosContainer;
    // Abajo de las formas: lo abonado y el vuelto o lo que falta (con su título).
    private JLabel lblAbonado, lblTituloVuelto, lblVuelto;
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

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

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
    private void seleccionarClienteDelPopup(Cliente cliente) {
        suprimirBusquedaCliente = true;
        txtBuscarCli.setText(cliente.getNombreCompleto());
        suprimirBusquedaCliente = false;
        autoCli.ocultar();
        presenter.setClienteEnVenta(cliente);
    }

    /** Alta rápida de cliente en un diálogo; si se confirma, el presenter lo guarda y lo asigna a la venta. */
    private void abrirNuevoCliente() {
        Cliente nuevo = new Cliente();
        ClienteDialog dialogo = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        dialogo.setVisible(true);
        if (dialogo.isConfirmed()) presenter.guardarNuevoClienteYSetear(dialogo.getCliente());
    }

    // ════════════════════════════ PRODUCTO ════════════════════════════
    /**
     * Busca productos con lo escrito y muestra la lista de coincidencias. Se llama con cada tecla
     * (sugerencias) y con Enter, que es lo que hace el lector de código de barras al terminar de leer.
     *
     * @param enterDirecto true si vino de Enter: si hay un único resultado se agrega al carrito
     * directamente, sin pasar por la lista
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
    /** Refresca los totales a través del presenter (el descuento por porcentaje se recalcula ahí). */
    private void recalcularTotales() { presenter.refrescarTotales(); }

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
     * - 1) Debe ser mayor a cero; se acepta coma o punto decimal.
     * - 2) Se convierte a pesos sobre el subtotal, redondeando a 2 decimales (mitad hacia
     *   arriba), con la misma cuenta que usa el service.
     * - 3) No puede superar el tope que el administrador configuró para el rol de quien vende
     *   (el administrador no tiene tope).
     * - 4) No puede superar el subtotal.
     * Estas validaciones adelantan el mensaje; VentaService las vuelve a exigir al cobrar.
     * Se guarda el porcentaje: si después cambia el carrito, el presenter recalcula el monto sobre
     * el nuevo subtotal, así el descuento sigue dentro del tope y nunca supera el subtotal.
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
            presenter.aplicarDescuentoPorcentaje(porc);
        } catch (Exception e) {
            mostrarError("Descuento inválido");
        }
    }

    /** Elimina el descuento y limpia el campo. */
    private void quitarDescuento() {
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
     * @param forma código del medio de pago (ver MedioPago)
     * @param on true si el botón quedó activado
     */
    private void activarMedioDePago(String forma, boolean on) {
        if (on) {
            if (MedioPago.requiereCliente(forma) && !clienteSeleccionado) {
                Avisos.advertencia(this, "Seleccioná un cliente para usar Fiado.");
                botonesMetodo.get(forma).setSelected(false);
                return;
            }
            MetodoPago metodo = construirMedioDePago(forma);
            metodosActivos.put(forma, metodo);
            pMetodosContainer.add(metodo.panel);
            // Sugerir el restante (o el total si es el primero)
            suprimirListenerMonto = true;
            metodo.txtMonto.setText(Formato.numero(restanteSugerido()));
            suprimirListenerMonto = false;
            metodo.editadoManualmente = false;
            // Se deja el monto seleccionado (no solo enfocado): el monto sugerido casi siempre
            // sirve; si no, tipear lo reemplaza directamente sin tener que borrarlo antes.
            metodo.txtMonto.requestFocusInWindow();
            metodo.txtMonto.selectAll();
        } else {
            MetodoPago quitado = metodosActivos.remove(forma);
            if (quitado != null) pMetodosContainer.remove(quitado.panel);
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
    private void alCambiarMonto(MetodoPago metodo) {
        if (!suprimirListenerMonto) {
            metodo.editadoManualmente = true;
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
        for (MetodoPago metodo : metodosActivos.values()) {
            if (metodo.editadoManualmente) continue;
            BigDecimal otros = BigDecimal.ZERO;
            for (MetodoPago otro : metodosActivos.values()) {
                if (otro != metodo) otros = otros.add(Formato.importeOCero(otro.txtMonto.getText()));
            }
            BigDecimal sugerido = totalActual.subtract(otros);
            if (sugerido.compareTo(BigDecimal.ZERO) < 0) sugerido = BigDecimal.ZERO;
            String texto = Formato.numero(sugerido.setScale(2, RoundingMode.HALF_UP));
            if (!texto.equals(metodo.txtMonto.getText())) {
                suprimirListenerMonto = true;
                metodo.txtMonto.setText(texto);
                suprimirListenerMonto = false;
            }
        }
    }

    /** Lo que falta cobrar según los montos cargados (nunca negativo), redondeado a 2 decimales. */
    private BigDecimal restanteSugerido() {
        BigDecimal suma = sumaMetodos();
        BigDecimal restante = totalActual.subtract(suma);
        return restante.compareTo(BigDecimal.ZERO) > 0 ? restante.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    /** Suma de los montos escritos en todas las formas activas; un campo vacío o inválido cuenta como cero. */
    private BigDecimal sumaMetodos() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoPago metodo : metodosActivos.values()) suma = suma.add(Formato.importeOCero(metodo.txtMonto.getText()));
        return suma;
    }

    /**
     * Recalcula lo abonado y el vuelto (o lo que falta), y habilita o no COBRAR.
     * - VUELTO en verde si lo tipeado cubre el total (el excedente se entrega en efectivo);
     *   FALTA en rojo si no alcanza; SOBRA en rojo si sobra en una forma que no da vuelto
     *   (transferencia o fiado).
     * - COBRAR se habilita si hay carrito, al menos una forma de pago y lo tipeado cubre el
     *   total con la regla de ArmadoPagos (también con Fiado: se fía lo tipeado).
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

        btnCobrar.setText("COBRAR · " + Formato.moneda(total));
        btnCobrar.setEnabled(!carritoVacio && cubierto);
    }

    // ════════════════════════════ COBRAR ════════════════════════════
    /**
     * Confirma la venta (botón COBRAR). Pasos:
     * - 1) Sin formas de pago activas, se registra un único pago en efectivo por el total.
     * - 2) Con formas activas, ArmadoPagos convierte lo tipeado en pagos: transferencia y
     *   fiado por lo tipeado; efectivo solo por lo que falta (el vuelto no entra a la caja).
     * - 3) Si lo tipeado no cubre el total (con o sin fiado), se rechaza y se informa el faltante.
     * - 4) Se cargan los pagos en la venta y se pide al presenter que la finalice; el service guarda
     *   todo en una transacción y, si algo falla, la venta sigue abierta para reintentar.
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
        for (Pago pago : aRegistrar) presenter.agregarPago(pago);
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
     * Construye el Pago de una forma no efectiva. Si el medio pide referencia, guarda la
     * que se haya escrito (opcional) y el CBU/alias y banco configurados, si los hay.
     *
     * @return el pago listo
     */
    private Pago construirPago(MetodoPago metodo, BigDecimal monto) {
        Pago pago = new Pago(metodo.forma, monto);
        if (metodo.txtReferencia != null) {
            String ref = metodo.txtReferencia.getText().trim();
            if (!ref.isEmpty()) pago.setReferencia(ref);
            String cbu = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbu.isEmpty()) pago.setCbu(cbu);
            if (!bancoConfig.isEmpty()) pago.setBanco(bancoConfig);
        }
        return pago;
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
        lblDescMonto.setText("-" + Formato.moneda(BigDecimal.ZERO));
        filaDeuda.setVisible(false);

        // Reset de métodos de pago
        for (String forma : new ArrayList<>(metodosActivos.keySet())) {
            JToggleButton boton = botonesMetodo.get(forma);
            if (boton != null) boton.setSelected(false);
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
    @Override public void mostrarMensaje(String mensaje) { SwingUtilities.invokeLater(() -> Avisos.exito(this, mensaje)); }
    /** Pedido del presenter (VentaView): muestra un error. */
    @Override public void mostrarError(String e) {
        // Si el error llega mientras se cobra, el cursor de espera no tiene que quedar puesto
        // mientras el aviso está abierto.
        setCursor(Cursor.getDefaultCursor());
        Avisos.error(this, e);
    }
    /** Pedido del presenter (VentaView): muestra una advertencia. */
    @Override public void mostrarAdvertencia(String mensaje) { Avisos.advertencia(this, mensaje); }
    /** Pedido del presenter (VentaView): pregunta Sí / No y devuelve la respuesta. */
    @Override public boolean confirmarAccion(String mensaje) {
        return JOptionPane.showConfirmDialog(this, mensaje, "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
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
        // Lo último agregado arriba: se recorre al revés, y cada fila guarda su índice real en la venta.
        for (int i = detalles.size() - 1; i >= 0; i--) {
            final int index = i;
            final VentaDetalle detalle = detalles.get(i);
            items += detalle.getCantidad();
            pCarritoRows.add(filaCarrito(index, detalle));
        }
        CarritoDeProductos.mostrarDesdeArriba(pCarritoRows);
        lblContadorItems.setText("Items: " + items);
        actualizarEstadoDelCobro(); // habilita/inhabilita COBRAR según carrito
    }

    // Deja el buscador de producto vacío y con el cursor, listo para el próximo artículo o lectura de código.
    /** Pedido del presenter (VentaView): deja el cursor en el buscador de productos. */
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
        int respuesta = JOptionPane.showConfirmDialog(this,
            "El cliente tiene una deuda pendiente de " + Formato.moneda(deuda)
          + ".\n¿Desea incluirla en el total a pagar ahora?",
            "Deuda pendiente", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return respuesta == JOptionPane.YES_OPTION;
    }

    /**
     * Refresca el resumen (subtotal, descuento, deuda anterior y total) y re-sugiere los montos de las
     * formas de pago que el usuario no editó. Los parámetros pagado y faltante no se usan:
     * esta pantalla calcula su propio estado de pago a partir de lo que hay en los campos de monto.
     */
    @Override
    public void actualizarTotales(BigDecimal sub, BigDecimal deuda, BigDecimal total, BigDecimal pagado, BigDecimal faltante) {
        this.subtotalActual = sub;
        this.totalActual = total;
        this.descuentoActual = presenter != null ? presenter.getDescuentoAplicado() : BigDecimal.ZERO;
        lblSubtotal.setText(Formato.moneda(sub));
        lblTotal.setText(Formato.moneda(total));

        boolean hayDesc = descuentoActual != null && descuentoActual.compareTo(BigDecimal.ZERO) > 0;
        lblDescMonto.setText("-" + Formato.moneda(hayDesc ? descuentoActual : BigDecimal.ZERO));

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

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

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
     * El pie muestra la cantidad de unidades.
     */
    private JComponent armarPanelIzquierdo() {
        JPanel panel = new JPanel(new BorderLayout(5, 5));

        JPanel pTop = new JPanel();
        pTop.setLayout(new BoxLayout(pTop, BoxLayout.Y_AXIS));
        pTop.add(armarPanelCliente());
        panel.add(pTop, BorderLayout.NORTH);

        panel.add(armarProductos(), BorderLayout.CENTER);
        panel.add(armarPieIzquierdo(), BorderLayout.SOUTH);
        return panel;
    }

    /** Cliente (opcional): buscador con autocompletado, quitar, nuevo y sus datos. */
    private JPanel armarPanelCliente() {
        JPanel pCli = new JPanel(new BorderLayout(5, 2));
        pCli.setBorder(new TitledBorder("Cliente (opcional)"));
        JPanel pCliSearch = new JPanel(new BorderLayout(5, 0));
        txtBuscarCli = new JTextField();
        autoCli = new Autocomplete<>(txtBuscarCli,
            (cliente) -> cliente.getNombreCompleto() + (cliente.getDocumento() != null && !cliente.getDocumento().isEmpty() ? "  (DNI " + cliente.getDocumento() + ")" : ""),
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

    /**
     * Tarjeta PRODUCTOS, igual que en Nueva Compra (ver CarritoDeProductos): buscador por
     * nombre o código con autocompletado, alta rápida, "Limpiar carrito", encabezado de columnas y
     * un renglón por producto.
     */
    private JPanel armarProductos() {
        txtBuscarProd = new JTextField();
        txtBuscarProd.addActionListener(e -> buscarProductoEscrito(true));
        autoProd = new Autocomplete<>(txtBuscarProd,
            (producto) -> producto.getNombre() + "   —   " + Formato.moneda(producto.getPrecioVenta()) + "   (stock " + producto.getStockActual() + ")",
            (producto) -> presenter.agregarProductoSeleccionado(producto));
        txtBuscarProd.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void removeUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void changedUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
        });
        JButton btnNuevoProd = new JButton("Nuevo (+)");
        btnNuevoProd.addActionListener(e -> abrirNuevoProducto());
        // El alta rápida pide permiso para crear productos: sin él, el botón no aparece (R2-06).
        btnNuevoProd.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.PRODUCTOS_GESTION));
        JButton btnLimpiar = new JButton("Limpiar carrito");
        btnLimpiar.addActionListener(e -> vaciarCarrito());
        Accesibilidad.nombreExplicito(txtBuscarProd, "Buscar producto por nombre o código de barras");
        Accesibilidad.nombreExplicito(btnNuevoProd, "Nuevo producto");
        Accesibilidad.nombreExplicito(btnLimpiar, "Quitar todos los productos del carrito");
        pCarritoRows = new JPanel();
        return CarritoDeProductos.tarjeta(txtBuscarProd, btnNuevoProd, btnLimpiar, pCarritoRows);
    }

    /** Pie: cantidad de unidades. (Sin "Cancelar Venta": hacía lo mismo que "Limpiar carrito".) */
    private JPanel armarPieIzquierdo() {
        JPanel pBot = new JPanel(new BorderLayout());
        lblContadorItems = new JLabel("Items: 0");
        pBot.add(lblContadorItems, BorderLayout.WEST);
        return pBot;
    }

    /**
     * Zona derecha: la columna de cobro, con el mismo diseño que Nueva Compra. De arriba a abajo:
     * importes y TOTAL, descuento en porcentaje, formas de pago con su monto, lo abonado, el vuelto
     * (o lo que falta), una línea de estado y COBRAR (habilitado solo si el pago cubre el total).
     */
    private JComponent armarPanelDerecho() {
        JPanel right = ColumnaDeCobro.pila();

        // Importes: el descuento siempre a la vista ($0,00 si no hay); la deuda anterior, solo si se suma.
        lblSubtotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Subtotal:"), lblSubtotal));
        lblDescMonto = etiquetaDeValor("-" + Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_OK);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Descuento:"), lblDescMonto));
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

        // Pie fijo: abonado, vuelto, estado y COBRAR (igual que en Nueva Compra).
        JPanel pie = ColumnaDeCobro.pila();
        lblAbonado = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("ABONADO:"), lblAbonado));
        pie.add(Box.createVerticalStrut(6));
        lblTituloVuelto = tituloDeSeccion("VUELTO");
        lblVuelto = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 22, Theme.TEXT_OK);
        agregarFila(pie, filaEtiquetaValor(lblTituloVuelto, lblVuelto));
        pie.add(Box.createVerticalStrut(12));
        agregarFila(pie, armarBotonCobrar());

        JPanel columna = ColumnaDeCobro.columna(right, pie);
        columna.setPreferredSize(new Dimension(450, 10)); // mismo ancho que en Nueva Compra
        return columna;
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

    /** Un botón por medio de pago que se ofrece al vender (ver MedioPago), chicos y en una fila. */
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

    /** COBRAR: el mismo botón que "Registrar compra"; deshabilitado hasta que el pago cubra el total. */
    private JButton armarBotonCobrar() {
        btnCobrar = ColumnaDeCobro.botonPrincipal("COBRAR");
        btnCobrar.addActionListener(e -> cobrar());
        return btnCobrar;
    }

    /** Botón de un medio de pago, con su etiqueta. */
    private void agregarBotonDePago(JPanel cont, MedioPago medio) {
        String forma = medio.getCodigo();
        JToggleButton boton = ColumnaDeCobro.botonDeFormaDePago(medio.getEtiqueta());
        boton.addActionListener(e -> activarMedioDePago(forma, boton.isSelected()));
        botonesMetodo.put(forma, boton);
        cont.add(boton);
    }

    /**
     * Arma la fila de una forma de pago: nombre, monto y X (igual que en Nueva Compra). Transferencia / QR
     * suma debajo, en letra chica, el CBU/alias y el banco de la configuración (si están) y una
     * referencia opcional. El vuelto del efectivo se ve abajo, en la fila VUELTO.
     */
    private MetodoPago construirMedioDePago(String forma) {
        MetodoPago metodo = new MetodoPago();
        metodo.forma = forma;
        MedioPago medio = MedioPago.desdeCodigo(forma);
        metodo.txtMonto = new JTextField(8);
        metodo.txtMonto.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
            public void removeUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
            public void changedUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
        });
        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> { botonesMetodo.get(forma).setSelected(false); activarMedioDePago(forma, false); });

        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(ColumnaDeCobro.filaDeFormaDePago(etiqueta(forma), metodo.txtMonto, btnX));

        // Lo que pide cada medio sale de lo que declara en MedioPago, no de su nombre.
        if (medio.pideReferencia()) {
            // CBU/alias y banco de la configuración, para dictárselos al cliente. Son opcionales:
            // un cobro con QR o Mercado Pago no los necesita.
            String cbuMostrar = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbuMostrar.isEmpty()) panel.add(datoChico("CBU/Alias: " + cbuMostrar));
            if (!bancoConfig.isEmpty()) panel.add(datoChico("Banco: " + bancoConfig));
            metodo.txtReferencia = new JTextField(10);
            panel.add(filaExtra("Referencia (opcional):", metodo.txtReferencia));
        }
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        metodo.panel = panel;
        return metodo;
    }

    /** Dato de ayuda en letra chica y gris, debajo de una forma de pago. */
    private JLabel datoChico(String texto) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(Theme.FONT_AYUDA);
        etiqueta.setForeground(Theme.TEXT_SECONDARY);
        etiqueta.setBorder(BorderFactory.createEmptyBorder(2, 101, 0, 0)); // alineado con el campo del monto
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);
        return etiqueta;
    }

    /** Fila con una etiqueta y un campo, para los datos extra de cada forma de pago. */
    private JPanel filaExtra(String etiqueta, JComponent campo) {
        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
        panel.add(Accesibilidad.etiqueta(etiqueta, campo, 0), BorderLayout.WEST);
        panel.add(campo, BorderLayout.CENTER);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return panel;
    }

    /** Texto visible de una forma de pago (fuente única: FormaPago.etiqueta). */
    private String etiqueta(String forma) {
        return FormaPago.etiqueta(forma);
    }

    /** Pagos que se guardarían con lo tipeado ahora (ver ArmadoPagos). */
    private ArmadoPagos.Resultado armarPagos(BigDecimal total) {
        List<Pago> tipeados = new ArrayList<>();
        for (MetodoPago metodo : metodosActivos.values()) tipeados.add(construirPago(metodo, Formato.importeOCero(metodo.txtMonto.getText())));
        return ArmadoPagos.armar(total, tipeados);
    }

    /**
     * Dibuja un renglón del carrito: nombre, controles de cantidad, precio unitario, subtotal y X (ver CarritoDeProductos).
     * "−" con una sola unidad quita el renglón; "+" pasa por el presenter, que valida stock; al
     * escribir la cantidad y pulsar Enter, 0 o menos quita el renglón y, si el producto controla
     * stock, no se acepta una cantidad mayor a la existencia (el service vuelve a verificar al cobrar).
     */
    private JPanel filaCarrito(int index, VentaDetalle detalle) {
        Producto producto = detalle.getProducto();
        String nombre = producto != null ? producto.getNombre() : "Producto";
        return CarritoDeProductos.renglon(nombre, detalle.getCantidad(), detalle.getPrecioUnitario(), detalle.getSubtotal(),
            () -> {
                if (detalle.getCantidad() <= 1) presenter.quitarArticulo(index);
                else { detalle.setCantidad(detalle.getCantidad() - 1); recalcularTotales(); }
            },
            () -> presenter.agregarProductoSeleccionado(producto),
            cantidad -> {
                if (cantidad <= 0) { presenter.quitarArticulo(index); return; }
                if (Boolean.TRUE.equals(producto.getControlaStock()) && cantidad > producto.getStockActual()) {
                    mostrarError("Stock insuficiente (disponible " + producto.getStockActual() + ").");
                    return;
                }
                detalle.setCantidad(cantidad); recalcularTotales();
            },
            () -> presenter.quitarArticulo(index));
    }

    // Forma de pago activa en pantalla: su código, el panel visual y sus campos. La referencia es
    // null si esa forma no la usa.
    private static class MetodoPago {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        JTextField txtReferencia;
        /** false mientras el monto sea el sugerido automáticamente (recién tocado el botón, o el
         * carrito cambió y se re-sugirió); true en cuanto el usuario escribe algo distinto a mano.
         * Solo se re-sugiere un monto mientras siga en false: una vez que el usuario lo tocó,
         * es suyo y el sistema no lo vuelve a pisar.
         */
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
                public Component getListCellRendererComponent(JList<?> lista, Object value, int idx, boolean sel, boolean foc) {
                    Component componente = super.getListCellRendererComponent(lista, value, idx, sel, foc);
                    if (value != null) setText(render.apply((T) value));
                    return componente;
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
            for (T item : items) model.addElement(item);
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
