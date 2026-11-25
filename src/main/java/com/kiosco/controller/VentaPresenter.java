package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.util.MensajesDeError;
import com.kiosco.util.Montos;

import java.math.BigDecimal;
import java.sql.SQLException;

/**
 * El que maneja la venta que se está armando en el Punto de Venta.
 * Ejemplo: se escanea una Coca → la pantalla le avisa a esta clase → la suma al carrito → le pide
 * a la pantalla que se actualice.
 *
 * Se reparte el trabajo así (patrón MVP):
 * - la pantalla (PointOfSaleFrame) muestra y avisa qué tocó el usuario;
 * - esta clase lleva la venta que se está armando: carrito, cliente, pagos y descuento;
 * - VentaService revisa las reglas y la guarda.
 * No usa ventanas, así se puede probar sola.
 *
 * Mapa del archivo:
 * - Empezar: iniciarNuevaVenta.
 * - Productos: buscarProductos, agregarProductoSeleccionado, quitarArticulo.
 * - Cliente: setClienteEnVenta, guardarNuevoClienteYSetear, buscarClientes, quitarCliente.
 * - Pagos: agregarPago, quitarPago.
 * - Descuento: aplicarDescuento, aplicarDescuentoPorcentaje.
 * - Cobrar: finalizarVenta.
 * - Si se cae la base: enPausaPorFalloDeConexion, mostrarErrorDeBase.
 * - actualizarVista: le pasa todo a la pantalla.
 */
public class VentaPresenter {

    /** Para anotar errores en el registro del sistema (kiosco.log). */
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(VentaPresenter.class);

    /** La pantalla, a la que se le pide qué mostrar. */
    private final VentaView view;
    /** El cajero que está vendiendo (queda en la venta y se usa para los permisos). */
    private final Usuario usuarioActual;
    
    /** Guarda la venta (descuenta stock, mueve la caja y el fiado). */
    private final VentaService ventaService;
    /** Busca productos por código de barras o nombre. */
    private final ProductoService productoService;
    /** Busca clientes y da de alta uno nuevo. */
    private final ClienteService clienteService;
    /** Dice cuánto debe un cliente (fiado). */
    private final CuentaCorrienteService ccService;
    
    /** La venta que se está armando. Se reemplaza por una nueva al cobrar. */
    private Venta ventaActual;
    /** Cuánto debe el cliente elegido (cero si no hay cliente). */
    private BigDecimal deudaClienteActualBuscada = BigDecimal.ZERO;

    /**
     * Arma el presenter con la pantalla, el cajero y los services.
     * Los services llegan de afuera: en las pruebas se pasan unos de mentira, sin base.
     * La venta arranca después, cuando la pantalla llama a iniciarNuevaVenta().
     */
    public VentaPresenter(VentaView view, Usuario usuario,
                          VentaService ventaService,
                          ProductoService productoService,
                          ClienteService clienteService,
                          CuentaCorrienteService ccService) {
        this.view = view;
        this.usuarioActual = usuario;

        this.ventaService = ventaService;
        this.productoService = productoService;
        this.clienteService = clienteService;
        this.ccService = ccService;

    }

    /**
     * Empieza una venta vacía y deja la pantalla en blanco (al abrir, después de cobrar y al cancelar).
     */
    public void iniciarNuevaVenta() {
        this.porcentajeDescuento = null;
        this.ventaActual = new Venta();
        this.ventaActual.setUsuario(this.usuarioActual);
        
        view.resetearVista();

    }

    /** Cómo es la venta. Ejemplo: "MOSTRADOR". */
    public void setTipoVenta(String tipo) {
        if(ventaActual != null) ventaActual.setTipoVenta(tipo);
    }

    // ─── Productos ───
    
    /** Suma una unidad del producto recién creado con "Nuevo (+)", en una línea nueva y sin revisar stock. */
    public void agregarProductoDirecto(Producto producto) {
        if(producto != null) {
             ventaActual.agregarDetalle(producto, 1);
             actualizarVista();
        }
    }

    /**
     * Busca productos mientras se escribe. Ejemplo: "coca" → [Coca 500, Coca 1.5L].
     * Si la base acaba de fallar, no busca (devuelve vacío) para no trabar el tipeo.
     */
    public java.util.List<Producto> buscarProductos(String texto) {
        if (enPausaPorFalloDeConexion()) return java.util.List.of();
        try {
            java.util.List<Producto> encontrados = productoService.buscarPorNombreOCodigo(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("buscar el producto", e, true);
            return java.util.List.of();
        }
    }

    /**
     * Agrega al carrito el producto elegido.
     * Ejemplo: Coca 500 ya está con 1 → pasa a 2; si no estaba → línea nueva con 1.
     * 1) Sin stock → no entra (si es un producto que controla stock).
     * 2) Si ya está, suma una unidad.
     * 3) Si es nuevo y está vencido, pregunta "¿Venderlo igual?".
     * 4) Actualiza la pantalla.
     */
    public void agregarProductoSeleccionado(Producto producto) {
        if (producto == null) return;
        // 1) Stock.
        if (Boolean.TRUE.equals(producto.getControlaStock()) && producto.getStockActual() <= 0) {
            view.mostrarError("Sin Stock: " + producto.getNombre());
            return;
        }
        // 2) ¿Ya está?
        boolean existe = false;
        for (VentaDetalle detalle : ventaActual.getDetalles()) {
            if (detalle.getProducto().getId().equals(producto.getId())) {
                detalle.setCantidad(detalle.getCantidad() + 1);
                existe = true;
                break;
            }
        }
        if (!existe) {
            // 3) ¿Vencido?
            if (producto.isVencido() && !view.confirmarAccion("«" + producto.getNombre() + "» venció el "
                    + producto.getFechaVencimiento().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    + ".\n\n¿Venderlo igual?")) {
                view.enfocarBusquedaProducto();
                return;
            }
            ventaActual.agregarDetalle(producto, 1);
        }
        // 4) Pantalla.
        actualizarVista();
        view.enfocarBusquedaProducto();
    }

    /** Quita del carrito la línea de esa posición. Ejemplo: quitarArticulo(0) → saca la primera. */
    public void quitarArticulo(int index) {
        if (index >= 0) {
            ventaActual.removerProducto(index);
            actualizarVista();
        }
    }

    /**
     * Pone el cliente en la venta y se fija si debe algo.
     * Ejemplo: Ana debe $3.500 → pregunta si la incluye en el total → si dice que sí, el total sube $3.500.
     * 1) Pone el cliente. 2) Lee cuánto debe. 3) Lo muestra. 4) Si debe, pregunta si paga ahora.
     */
    public void setClienteEnVenta(Cliente cliente) {
        try {
            // 1)
            ventaActual.setCliente(cliente);
            
            // 2)
            CuentaCorriente cuenta = ccService.findByClienteId(cliente.getId());
            deudaClienteActualBuscada = (cuenta != null) ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
            
            // 3)
            view.mostrarInfoCliente(cliente.getNombreCompleto(), deudaClienteActualBuscada);
            
            // 4)
            if (deudaClienteActualBuscada.compareTo(BigDecimal.ZERO) > 0) {
                boolean pagarAhora = view.preguntarPagarDeudaAnterior(deudaClienteActualBuscada);
                ventaActual.setDeudaPreviaAgregada(pagarAhora ? deudaClienteActualBuscada : BigDecimal.ZERO);
            } else {
                ventaActual.setDeudaPreviaAgregada(BigDecimal.ZERO);
            }
            actualizarVista();
            
        } catch (SQLException e) {
            mostrarErrorDeBase("consultar la cuenta del cliente", e, false);
        }
    }

    /**
     * Da de alta un cliente sin salir de Ventas y lo pone en la venta.
     * Si algo está mal (por ejemplo, DNI repetido), muestra el motivo.
     */
    public void guardarNuevoClienteYSetear(Cliente cliente) {
        try {
            Cliente guardado = clienteService.save(cliente, usuarioActual);
            setClienteEnVenta(guardado);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            // Dato mal cargado.
            view.mostrarError(ex.getMessage());
        } catch (com.kiosco.constants.SinPermisoException ex) {
            // Sin permiso.
            view.mostrarError(MensajesDeError.sinPermiso(ex, ventaService.hayConexion()));
        } catch (Exception ex) {
            // Falló la base.
            mostrarErrorDeBase("guardar el cliente", ex, false);
        }
    }

    /** Busca clientes mientras se escribe, por nombre o DNI. Ejemplo: "ana" → [Ana Pérez]. */
    public java.util.List<Cliente> buscarClientes(String texto) {
        if (enPausaPorFalloDeConexion()) return java.util.List.of();
        try {
            java.util.List<Cliente> encontrados = clienteService.buscarPorNombreODni(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("buscar el cliente", e, true);
            return java.util.List.of();
        }
    }

    /** Saca el cliente: la venta vuelve a "Consumidor Final", sin deuda. */
    public void quitarCliente() {
        if (ventaActual != null) {
            ventaActual.setCliente(null);
            ventaActual.setDeudaPreviaAgregada(BigDecimal.ZERO);
            deudaClienteActualBuscada = BigDecimal.ZERO;
            view.mostrarInfoCliente("Consumidor Final", BigDecimal.ZERO);
            actualizarVista();
        }
    }

    // ─── Pagos ───
    /** Atajo: agregarPago("EFECTIVO", 500). */
    public void agregarPago(String medioPago, BigDecimal monto) {
        agregarPago(new Pago(medioPago, monto));
    }

    /**
     * Agrega un pago. Una venta puede tener varios (parte efectivo, parte fiado).
     * 1) El monto tiene que ser mayor a cero.
     * 2) Para fiar hace falta un cliente. Ejemplo: fiado sin cliente → "Debe seleccionar un cliente para fiar."
     * 3) Lo agrega y actualiza la pantalla.
     */
    public void agregarPago(Pago pago) {
        // 1)
        BigDecimal monto = pago.getMonto();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            view.mostrarError("Monto inválido");
            return;
        }

        // 2)
        if (MedioPago.requiereCliente(pago.getFormaPago())) {
            if (ventaActual.getCliente() == null) {
                view.mostrarError("Debe seleccionar un cliente para fiar.");
                return;
            }
        }

        // 3)
        ventaActual.agregarPago(pago);
        actualizarVista();
        view.limpiarCampoMontoPago();
    }

    /** Quita el pago de esa posición. Ejemplo: quitarPago(0) → saca el primero. */
    public void quitarPago(int index) {
        if (index >= 0) {
            ventaActual.removerPago(index);
            actualizarVista();
        }
    }

    // ─── Descuento ───
    /**
     * El descuento en porcentaje (null si no hay). Se guarda el % y no la plata, así se recalcula
     * si cambia el carrito. Ejemplo: 10% de $1.000 = $100; con $2.000 pasa a $200.
     */
    private BigDecimal porcentajeDescuento;

    /** Descuento en pesos. Ejemplo: aplicarDescuento(200) → $200 menos. */
    public void aplicarDescuento(BigDecimal monto) {
        if (ventaActual != null) {
            porcentajeDescuento = null;
            ventaActual.setDescuento(monto != null ? monto : BigDecimal.ZERO);
            actualizarVista();
        }
    }

    /** Descuento en porcentaje. Ejemplo: aplicarDescuentoPorcentaje(10) → 10% menos. */
    public void aplicarDescuentoPorcentaje(BigDecimal porcentaje) {
        if (ventaActual != null) {
            porcentajeDescuento = porcentaje;
            actualizarVista();
        }
    }

    /** Recalcula y muestra los totales. */
    public void refrescarTotales() {
        if (ventaActual != null) actualizarVista();
    }

    /** El descuento en pesos de ahora ($0 si no hay). */
    public BigDecimal getDescuentoAplicado() {
        return ventaActual != null && ventaActual.getDescuento() != null ? ventaActual.getDescuento() : BigDecimal.ZERO;
    }

    // ─── Cobrar ───
    /**
     * Cobra la venta.
     * Ejemplo: Coca $1.500, pagan $1.500 en efectivo → se guarda y sale el ticket.
     * 1) Revisa: carrito con algo, base que responde, pagos que alcanzan.
     * 2) Guarda la venta (VentaService).
     * 3) Muestra el ticket y empieza una venta nueva.
     * Si algo falla, el carrito queda como estaba.
     */
    public void finalizarVenta() {
        try {
            // 1) Revisar.
            if (ventaActual == null) {
                view.mostrarError("No hay una venta iniciada.");
                return;
            }

            if (ventaActual.getDetalles().isEmpty()) {
                view.mostrarError("El carrito está vacío.");
                return;
            }
        
            if (!ventaService.hayConexion()) {
                log.warn("COBRAR sin conexión con la base: venta {} no guardada", ventaParaLog());
                view.mostrarError(MensajesDeError.SIN_CONEXION);
                return;
            }

            if (!ventaActual.esPagada()) {
                BigDecimal faltante = ventaActual.getTotalFinal().subtract(ventaActual.getTotalPagado());
                view.mostrarError("Faltan $" + faltante + " para completar el pago.");
                return;
            }

            // 2) Guardar.
            String textoTicket = ventaService.procesarVentaCompleta(ventaActual, usuarioActual);

            // 3) Avisos y ticket.
            if (ventaActual.getAdvertenciaStockNegativo() != null) {
                view.mostrarAdvertencia("La venta se registró, pero dejó stock negativo en:\n\n" +
                    ventaActual.getAdvertenciaStockNegativo());
            }
            if (textoTicket != null) {
                view.mostrarTicket(textoTicket);
            } else {
                view.mostrarMensaje("Venta registrada con éxito. Ticket N°: " + ventaActual.getNumeroVenta());
            }
        
            iniciarNuevaVenta();

        } catch (com.kiosco.constants.SinPermisoException e) {
            // Sin permiso.
            view.mostrarError(MensajesDeError.sinPermiso(e, ventaService.hayConexion()));
        } catch (IllegalStateException | IllegalArgumentException e) {
            // Una regla (por ejemplo, caja cerrada): el mensaje dice qué corregir.
            view.mostrarError(e.getMessage());
        } catch (Exception e) {
            // Falló la base: no se guardó. Se anota en el registro y se avisa.
            log.error("No se pudo guardar la venta {}: {}", ventaParaLog(), e.getMessage(), e);
            String sinConexion = MensajesDeError.siEsFalloDeConexion(e);
            view.mostrarError(sinConexion != null ? sinConexion : MensajesDeError.fallaTecnica("guardar la venta"));
        }
    }

    /** Cuándo falló la última búsqueda por falta de base (0 si anduvo). */
    private long ultimoFalloConexion = 0;
    /** Después de una falla, se esperan 10 segundos antes de volver a buscar. */
    private static final long PAUSA_TRAS_FALLO_MS = 10_000;

    /**
     * ¿Hay que esperar antes de buscar? Se busca con cada letra: si la base acaba de fallar,
     * reintentar en cada letra trabaría el tipeo. Pasados 10 segundos, se vuelve a intentar.
     */
    private boolean enPausaPorFalloDeConexion() {
        return ultimoFalloConexion != 0
            && System.currentTimeMillis() - ultimoFalloConexion < PAUSA_TRAS_FALLO_MS;
    }

    /**
     * Avisa que falló la base, sin texto técnico (ese queda en el registro).
     * Ejemplo: mostrarErrorDeBase("buscar el producto", e, true) → "No se pudo buscar el producto."
     * Si es una búsqueda sin conexión, avisa una sola vez (no una por letra).
     */
    private void mostrarErrorDeBase(String accion, Exception e, boolean esBusqueda) {
        // Otra falla (no de conexión).
        String sinConexion = MensajesDeError.siEsFalloDeConexion(e);
        if (sinConexion == null) {
            log.error("No se pudo {}: {}", accion, e.getMessage(), e);
            view.mostrarError(MensajesDeError.fallaTecnica(accion));
            return;
        }
        log.warn("Sin conexión con la base ({}): {}", accion, e.getMessage());
        // Búsqueda: avisar una sola vez.
        if (esBusqueda) {
            boolean yaAvisado = ultimoFalloConexion != 0;
            ultimoFalloConexion = System.currentTimeMillis();
            if (yaAvisado) return;
        }
        // Aviso de conexión.
        view.mostrarError(sinConexion);
    }

    /**
     * Cómo se nombra la venta en el registro: su número o, si no tiene, "(sin número todavía, 3 ítems, total $4500)".
     */
    private String ventaParaLog() {
        String numero = ventaActual.getNumeroVenta();
        return numero != null ? numero
            : "(sin número todavía, " + ventaActual.getDetalles().size() + " ítems, total $"
                + ventaActual.getTotalFinal() + ")";
    }

    /**
     * Le pasa todo a la pantalla: recalcula el descuento en % (si hay), y manda el carrito, los
     * totales y los pagos.
     */
    private void actualizarVista() {
        // Descuento en %.
        if (porcentajeDescuento != null) {
            ventaActual.setDescuento(Montos.porcentaje(ventaActual.getSubtotal(), porcentajeDescuento));
        }
        // Carrito.
        view.actualizarCarrito(ventaActual.getDetalles());
        
        // Totales.
        BigDecimal subtotal = ventaActual.getSubtotal();
        BigDecimal deudaAgregada = ventaActual.getDeudaPreviaAgregada();
        BigDecimal totalFinal = ventaActual.getTotalFinal();
        BigDecimal totalPagado = ventaActual.getTotalPagado();
        BigDecimal faltante = totalFinal.subtract(totalPagado);
        
        view.actualizarTotales(subtotal, deudaAgregada, totalFinal, totalPagado, faltante);
        // Pagos.
        view.actualizarListaPagos(ventaActual.getPagos());
    }
}