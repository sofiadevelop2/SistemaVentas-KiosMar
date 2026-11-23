package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.util.MensajesDeError;
import com.kiosco.util.Montos;

import java.math.BigDecimal;
import java.sql.SQLException;

/**
 * El que maneja la venta que se está armando en la pantalla de ventas (patrón MVP).
 * Ejemplo: el cajero escanea una Coca → la pantalla llama a agregarProductoSeleccionado(coca) →
 * el presenter la suma al carrito → le pide a la pantalla actualizarCarrito(...).
 *
 * MVP = Modelo, Vista, Presentador:
 * - Vista: PointOfSaleFrame (lo que se ve). Solo muestra y avisa qué tocó el usuario.
 * - Presentador: esta clase. Guarda la venta en curso (carrito, cliente, pagos, descuento).
 * - Modelo: Venta, Producto... y las reglas en VentaService.
 *
 * Mapa del archivo:
 * - Productos: buscarProductos, agregarProductoSeleccionado, quitarArticulo.
 * - Cliente: setClienteEnVenta, guardarNuevoClienteYSetear, buscarClientes, quitarCliente.
 * - Pagos: agregarPago, quitarPago.
 * - Descuento: aplicarDescuento (en pesos), aplicarDescuentoPorcentaje.
 * - Cobrar: finalizarVenta.
 * - Errores de base: enPausaPorFalloDeConexion, mostrarErrorDeBase.
 * - actualizarVista: le pasa a la pantalla carrito, totales y pagos.
 *
 * Las reglas de plata y stock las revisa VentaService al guardar. Acá solo se frena lo obvio
 * (carrito vacío, falta plata) para responder rápido. No usa Swing: se prueba sin ventanas.
 * Es el único presenter: ventas es la pantalla más compleja; las demás llaman directo a su service.
 */
public class VentaPresenter {

    /** Para anotar errores en el registro del sistema (kiosco.log). */
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(VentaPresenter.class);

    /** La pantalla, a la que se le pide qué mostrar. */
    private final VentaView view;
    /**
     * El cajero que está vendiendo: queda como responsable de la venta y se usa para los permisos.
     */
    private final Usuario usuarioActual;
    
    // Los services que usa.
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
     * Arma el presenter con la pantalla, el cajero y los services que va a usar.
     * Los services llegan de afuera: así en los tests se pueden pasar unos falsos, sin base.
     * No arranca la venta acá: la pantalla todavía no tiene sus partes armadas. La pantalla
     * llama a iniciarNuevaVenta() cuando terminó de armarse.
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
     * Empieza una venta vacía a nombre del cajero y deja la pantalla en blanco.
     * Se llama al abrir la pantalla, después de cobrar y al cancelar.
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
    
    /**
     * Agrega una unidad del producto, sin revisar stock (ya lo eligió quien llama).
     * Siempre crea una línea nueva en el carrito.
     */
    public void agregarProductoDirecto(Producto producto) {
        if(producto != null) {
             ventaActual.agregarDetalle(producto, 1);
             actualizarVista();
        }
    }

    /**
     * Busca productos mientras se tipea (para la lista que aparece abajo del buscador).
     * Ejemplo: buscarProductos("coca") → [Coca 500, Coca 1.5L].
     * 1) Si la base acaba de fallar, no intenta (devuelve vacío) para no trabar el tipeo.
     * 2) Busca.
     * Si falla la base: avisa una sola vez y devuelve vacío.
     */
    public java.util.List<Producto> buscarProductos(String texto) {
        // 1) ¿Pausa por falla?
        if (enPausaPorFalloDeConexion()) return java.util.List.of();
        try {
            // 2) Buscar.
            java.util.List<Producto> encontrados = productoService.buscarPorNombreOCodigo(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("buscar el producto", e, true);
            return java.util.List.of();
        }
    }

    /**
     * Agrega al carrito el producto elegido en la lista.
     * Ejemplo: Coca 500 ya está con 1 → pasa a 2. Si no estaba → línea nueva con 1.
     * 1) Sin stock → no entra.
     * 2) Si ya está en el carrito, le suma una unidad.
     * 3) Si es nuevo y está vencido, pregunta "¿Venderlo igual?" (no se bloquea: unas pilas
     *    vencidas se pueden vender igual). Se pregunta una vez, no en cada unidad.
     * 4) Actualiza la pantalla y vuelve el cursor al buscador.
     */
    public void agregarProductoSeleccionado(Producto producto) {
        if (producto == null) return;
        // 1) ¿Hay stock?
        if (Boolean.TRUE.equals(producto.getControlaStock()) && producto.getStockActual() <= 0) {
            view.mostrarError("Sin Stock: " + producto.getNombre());
            return;
        }
        // 2) ¿Ya está en el carrito?
        boolean existe = false;
        for (VentaDetalle detalle : ventaActual.getDetalles()) {
            if (detalle.getProducto().getId().equals(producto.getId())) {
                detalle.setCantidad(detalle.getCantidad() + 1);
                existe = true;
                break;
            }
        }
        if (!existe) {
            // 3) Nuevo: si está vencido, preguntar.
            if (producto.isVencido() && !view.confirmarAccion("«" + producto.getNombre() + "» venció el "
                    + producto.getFechaVencimiento().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    + ".\n\n¿Venderlo igual?")) {
                view.enfocarBusquedaProducto();
                return;
            }
            ventaActual.agregarDetalle(producto, 1);
        }
        // 4) Pantalla y cursor.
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
     * Ejemplo: se elige a Ana Pérez, que debe $3.500 → pregunta "¿Lo paga ahora?" → si dice que sí,
     * el total de esta venta sube $3.500.
     * 1) Pone el cliente en la venta.
     * 2) Lee cuánto debe (cero si nunca fió).
     * 3) Lo muestra en pantalla.
     * 4) Si debe, pregunta si lo paga ahora; si sí, se suma al total.
     * Si falla la base: muestra el aviso.
     */
    public void setClienteEnVenta(Cliente cliente) {
        try {
            // 1) El cliente en la venta.
            ventaActual.setCliente(cliente);
            
            // 2) ¿Cuánto debe?
            CuentaCorriente cuenta = ccService.findByClienteId(cliente.getId());
            deudaClienteActualBuscada = (cuenta != null) ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
            
            // 3) Mostrarlo.
            view.mostrarInfoCliente(cliente.getNombreCompleto(), deudaClienteActualBuscada);
            
            // 4) Si debe, ¿lo paga ahora?
            if (deudaClienteActualBuscada.compareTo(BigDecimal.ZERO) > 0) {
                boolean pagarAhora = view.preguntarPagarDeudaAnterior(deudaClienteActualBuscada);
                ventaActual.setDeudaPreviaAgregada(pagarAhora ? deudaClienteActualBuscada : BigDecimal.ZERO);
            } else {
                ventaActual.setDeudaPreviaAgregada(BigDecimal.ZERO);
            }
            actualizarVista();
            
        } catch (SQLException e) {
            // Falla de la base al leer la deuda.
            mostrarErrorDeBase("consultar la cuenta del cliente", e, false);
        }
    }

    /**
     * Da de alta un cliente sin salir de ventas y lo pone en la venta.
     * Ejemplo: viene alguien nuevo que quiere fiar → se carga y queda elegido.
     * El service revisa permisos y datos (por ejemplo, DNI repetido).
     */
    public void guardarNuevoClienteYSetear(Cliente cliente) {
        try {
            Cliente guardado = clienteService.save(cliente, usuarioActual);
            setClienteEnVenta(guardado);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            // Dato mal cargado (DNI repetido, nombre vacío): se muestra el motivo.
            view.mostrarError(ex.getMessage());
        } catch (com.kiosco.constants.SinPermisoException ex) {
            // No tiene permiso para dar de alta clientes.
            view.mostrarError(MensajesDeError.sinPermiso(ex, ventaService.hayConexion()));
        } catch (Exception ex) {
            // Falla de la base.
            mostrarErrorDeBase("guardar el cliente", ex, false);
        }
    }

    /**
     * Busca clientes mientras se tipea, por nombre o DNI. Ejemplo: buscarClientes("ana") → [Ana Pérez].
     * Igual que buscarProductos: si la base acaba de fallar, no intenta.
     */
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

    /** Saca el cliente de la venta: vuelve a "Consumidor Final" y sin deuda agregada. */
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
    /**
     * Atajo: agrega un pago con solo la forma y el monto. Ejemplo: agregarPago("EFECTIVO", 500).
     */
    public void agregarPago(String medioPago, BigDecimal monto) {
        agregarPago(new Pago(medioPago, monto));
    }

    /**
     * Agrega un pago a la venta. Una venta puede tener varios (por ejemplo, parte en efectivo y parte fiado).
     * Ejemplo: agregarPago(fiado de $500) sin cliente → "Debe seleccionar un cliente para fiar."
     * 1) El monto tiene que ser mayor a cero.
     * 2) Para fiar hace falta un cliente (a quién se le anota la deuda).
     * 3) Lo agrega, actualiza la pantalla y vacía el campo del monto.
     * Si alcanza o no para el total se revisa al cobrar (finalizarVenta).
     */
    public void agregarPago(Pago pago) {
        // 1) Monto mayor a cero.
        BigDecimal monto = pago.getMonto();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            view.mostrarError("Monto inválido");
            return;
        }

        // 2) Fiado: hace falta cliente.
        if (MedioPago.requiereCliente(pago.getFormaPago())) {
            if (ventaActual.getCliente() == null) {
                view.mostrarError("Debe seleccionar un cliente para fiar.");
                return;
            }
        }

        // 3) Agregar.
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
     * El descuento en porcentaje elegido (o null si no hay o es en pesos).
     * Se guarda el porcentaje y no la plata: si después se agregan productos, el descuento se
     * vuelve a calcular. Ejemplo: 10% de $1.000 = $100; si el carrito sube a $2.000, pasa a $200.
     */
    private BigDecimal porcentajeDescuento;

    /**
     * Descuento en pesos. Ejemplo: aplicarDescuento(200) → $200 menos. null = sin descuento.
     * Reemplaza un descuento en porcentaje que hubiera.
     */
    public void aplicarDescuento(BigDecimal monto) {
        if (ventaActual != null) {
            porcentajeDescuento = null;
            ventaActual.setDescuento(monto != null ? monto : BigDecimal.ZERO);
            actualizarVista();
        }
    }

    /**
     * Descuento en porcentaje del subtotal. Ejemplo: aplicarDescuentoPorcentaje(10) → 10% menos.
     * Se recalcula cada vez que cambia el carrito, con la misma cuenta que usa VentaService.
     */
    public void aplicarDescuentoPorcentaje(BigDecimal porcentaje) {
        if (ventaActual != null) {
            porcentajeDescuento = porcentaje;
            actualizarVista();
        }
    }

    /** Vuelve a calcular y mostrar los totales (por ejemplo, después de cambiar una cantidad). */
    public void refrescarTotales() {
        if (ventaActual != null) actualizarVista();
    }

    /** El descuento en pesos que tiene ahora la venta ($0 si no hay). */
    public BigDecimal getDescuentoAplicado() {
        return ventaActual != null && ventaActual.getDescuento() != null ? ventaActual.getDescuento() : BigDecimal.ZERO;
    }

    // ─── Cobrar ───
    /**
     * Cobra: revisa la venta, la guarda y muestra el ticket.
     * Ejemplo: carrito con Coca $1.500, pago en efectivo $1.500 → se guarda y sale el ticket.
     * 1) Tiene que haber una venta.
     * 2) El carrito no puede estar vacío.
     * 3) La base tiene que responder (si no, se avisa al instante y el carrito queda).
     * 4) Los pagos tienen que cubrir el total (el fiado cuenta como pago).
     * 5) VentaService guarda la venta, descuenta stock, mueve la caja y devuelve el ticket.
     * 6) Avisos: stock negativo, y el ticket.
     * 7) Empieza una venta nueva.
     * Si algo falla, la venta en curso NO se borra: el cajero corrige y vuelve a cobrar.
     * El service guarda todo junto o nada (si falla, deshace lo que había escrito).
     */
    public void finalizarVenta() {
        try {
            // 1) ¿Hay venta?
            if (ventaActual == null) {
                view.mostrarError("No hay una venta iniciada.");
                return;
            }

            // 2) ¿Carrito vacío?
            if (ventaActual.getDetalles().isEmpty()) {
                view.mostrarError("El carrito está vacío.");
                return;
            }
        
            // 3) ¿Responde la base? Si no, se avisa ya (cobrar hace varias consultas y cada una
            //    esperaría antes de fallar).
            if (!ventaService.hayConexion()) {
                log.warn("COBRAR sin conexión con la base: venta {} no guardada", ventaParaLog());
                view.mostrarError(MensajesDeError.SIN_CONEXION);
                return;
            }

            // 4) ¿Alcanzan los pagos?
            if (!ventaActual.esPagada()) {
                BigDecimal faltante = ventaActual.getTotalFinal().subtract(ventaActual.getTotalPagado());
                view.mostrarError("Faltan $" + faltante + " para completar el pago.");
                return;
            }

            // 5) Guardar.
            String textoTicket = ventaService.procesarVentaCompleta(ventaActual, usuarioActual);

            // 6) Avisos. Si no salió el ticket (la venta se guardó igual), se avisa con el número.
            if (ventaActual.getAdvertenciaStockNegativo() != null) {
                view.mostrarAdvertencia("La venta se registró, pero dejó stock negativo en:\n\n" +
                    ventaActual.getAdvertenciaStockNegativo());
            }
            if (textoTicket != null) {
                view.mostrarTicket(textoTicket);
            } else {
                view.mostrarMensaje("Venta registrada con éxito. Ticket N°: " + ventaActual.getNumeroVenta());
            }
        
            // 7) Venta nueva.
            iniciarNuevaVenta();

        } catch (com.kiosco.constants.SinPermisoException e) {
            // No tiene permiso para vender.
            view.mostrarError(MensajesDeError.sinPermiso(e, ventaService.hayConexion()));
        } catch (IllegalStateException | IllegalArgumentException e) {
            // Una regla no se cumple (caja cerrada, descuento mayor al subtotal...): el mensaje
            // dice qué corregir.
            view.mostrarError(e.getMessage());
        } catch (Exception e) {
            // Falla de la base: la venta no se guardó. Se anota en el registro (con el número de
            // venta, sin los datos del cliente) y se muestra el aviso.
            log.error("No se pudo guardar la venta {}: {}", ventaParaLog(), e.getMessage(), e);
            String sinConexion = MensajesDeError.siEsFalloDeConexion(e);
            view.mostrarError(sinConexion != null ? sinConexion : MensajesDeError.fallaTecnica("guardar la venta"));
        }
    }

    /**
     * Cuándo falló la última búsqueda por falta de conexión (en milisegundos); 0 si la última anduvo.
     */
    private long ultimoFalloConexion = 0;
    /** Después de una falla de conexión, se esperan 10 segundos antes de volver a buscar. */
    private static final long PAUSA_TRAS_FALLO_MS = 10_000;

    /**
     * ¿Hay que esperar antes de volver a buscar?
     * Se busca con cada letra que se tipea. Si la base acaba de fallar y se volviera a intentar en
     * cada letra, cada intento tardaría segundos y el tipeo se trabaría. Pasados 10 s se reintenta.
     */
    private boolean enPausaPorFalloDeConexion() {
        return ultimoFalloConexion != 0
            && System.currentTimeMillis() - ultimoFalloConexion < PAUSA_TRAS_FALLO_MS;
    }

    /**
     * Muestra una falla de la base, sin el texto técnico (ese queda en el registro).
     * Ejemplo: mostrarErrorDeBase("buscar el producto", e, true) → "No se pudo buscar el producto."
     * 1) Si no es de conexión: "No se pudo ..." y listo.
     * 2) Si es de conexión y es una búsqueda: avisa solo la primera vez (no una por letra) y pausa.
     * 3) Muestra el aviso de conexión.
     */
    private void mostrarErrorDeBase(String accion, Exception e, boolean esBusqueda) {
        // 1) ¿No es de conexión?
        String sinConexion = MensajesDeError.siEsFalloDeConexion(e);
        if (sinConexion == null) {
            log.error("No se pudo {}: {}", accion, e.getMessage(), e);
            view.mostrarError(MensajesDeError.fallaTecnica(accion));
            return;
        }
        log.warn("Sin conexión con la base ({}): {}", accion, e.getMessage());
        // 2) Búsqueda: avisar una sola vez.
        if (esBusqueda) {
            boolean yaAvisado = ultimoFalloConexion != 0;
            ultimoFalloConexion = System.currentTimeMillis();
            if (yaAvisado) return;
        }
        // 3) Aviso de conexión.
        view.mostrarError(sinConexion);
    }

    /**
     * Cómo nombrar la venta en el registro: su número, o, si todavía no tiene,
     * "(sin número todavía, 3 ítems, total $4500)".
     */
    private String ventaParaLog() {
        String numero = ventaActual.getNumeroVenta();
        return numero != null ? numero
            : "(sin número todavía, " + ventaActual.getDetalles().size() + " ítems, total $"
                + ventaActual.getTotalFinal() + ")";
    }

    /**
     * Le pasa a la pantalla todo lo de la venta.
     * 1) Si el descuento es en porcentaje, lo vuelve a calcular sobre el subtotal actual.
     * 2) El carrito.
     * 3) Los totales: subtotal, deuda que paga ahora, total, pagado y lo que falta.
     * 4) La lista de pagos.
     */
    private void actualizarVista() {
        // 1) Descuento en porcentaje.
        if (porcentajeDescuento != null) {
            ventaActual.setDescuento(Montos.porcentaje(ventaActual.getSubtotal(), porcentajeDescuento));
        }
        // 2) Carrito.
        view.actualizarCarrito(ventaActual.getDetalles());
        
        // 3) Totales.
        BigDecimal subtotal = ventaActual.getSubtotal();
        BigDecimal deudaAgregada = ventaActual.getDeudaPreviaAgregada();
        BigDecimal totalFinal = ventaActual.getTotalFinal();
        BigDecimal totalPagado = ventaActual.getTotalPagado();
        BigDecimal faltante = totalFinal.subtract(totalPagado);
        
        view.actualizarTotales(subtotal, deudaAgregada, totalFinal, totalPagado, faltante);
        // 4) Pagos.
        view.actualizarListaPagos(ventaActual.getPagos());
    }
}