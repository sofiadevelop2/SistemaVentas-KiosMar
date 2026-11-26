package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.util.MensajesDeError;
import com.kiosco.util.Montos;

import java.math.BigDecimal;
import java.sql.SQLException;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA la venta en el Punto de Venta: carrito, cliente, pagos y descuento, y la manda a cobrar.
//
// La View avisa qué tocó el usuario → el Presenter decide → VentaService guarda.
// Acá solo se frena lo obvio (carrito vacío, falta plata); las reglas de plata y stock las
// revisa VentaService al guardar.
//
// Quién lo usa: PointOfSaleFrame (la pantalla del Punto de Venta).
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class VentaPresenter {
    // Para anotar errores en el registro (kiosco.log).
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(VentaPresenter.class);

    private final VentaView view; // la pantalla: se le pide qué mostrar
    private final Usuario usuarioActual; // el cajero que está vendiendo
    private final VentaService ventaService; // guarda la venta
    private final ProductoService productoService; // busca productos
    private final ClienteService clienteService; // busca y da de alta clientes
    private final CuentaCorrienteService ccService; // cuánto debe un cliente (fiado)

    // ─── La venta en curso ───
    private Venta ventaActual; // la que se está armando
    private BigDecimal deudaClienteActualBuscada = BigDecimal.ZERO; // cuánto debe el cliente elegido
    private BigDecimal porcentajeDescuento; // descuento en %, o null si no hay

    // ─── Si se cae la base ───
    private long ultimoFalloConexion = 0; // cuándo falló la última búsqueda
    private static final long PAUSA_TRAS_FALLO_MS = 10_000; // 10 segundos sin reintentar

    // Arma el Presenter con la View, el cajero y los services.
    // Los services llegan de afuera: en las pruebas se pasan unos de mentira, sin
    // base.
    // La venta arranca después, con iniciarNuevaVenta().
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

    // ─── Empezar ───
    // Venta vacía a nombre del cajero y pantalla en blanco. Se llama al abrir la
    // pantalla y
    // después de cobrar.
    public void iniciarNuevaVenta() {
        this.porcentajeDescuento = null;
        this.ventaActual = new Venta();
        this.ventaActual.setUsuario(this.usuarioActual);
        view.resetearVista();
    }

    // El tipo de venta. El Punto de Venta siempre pone "VENTA"; se ve en
    // Exportación.
    public void setTipoVenta(String tipo) {
        if (ventaActual != null)
            ventaActual.setTipoVenta(tipo);
    }

    // ─── Productos ───
    // Para el producto recién creado con "Nuevo (+)": una línea nueva con 1, sin
    // revisar stock.
    public void agregarProductoDirecto(Producto producto) {
        if (producto != null) {
            ventaActual.agregarDetalle(producto, 1);
            actualizarVista();
        }
    }

    // Busca productos mientras se escribe. Ej: "coca" → [Coca 500, Coca 1.5L].
    // Si la base acaba de fallar, devuelve vacío para no trabar el tipeo.
    public java.util.List<Producto> buscarProductos(String texto) {
        if (enPausaPorFalloDeConexion())
            return java.util.List.of();
        try {
            java.util.List<Producto> encontrados = productoService.buscarPorNombreOCodigo(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("buscar el producto", e, true);
            return java.util.List.of();
        }
    }

    // Agrega el producto elegido. Ej: Coca 500 ya está con 1 → pasa a 2; si no
    // estaba → línea nueva.
    // 1) Sin stock → no entra. 2) Si ya está, suma 1. 3) Si es nuevo y está
    // vencido, pregunta.
    // 4) Actualiza la pantalla.
    public void agregarProductoSeleccionado(Producto producto) {
        if (producto == null)
            return;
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
            // 3) ¿Vencido? "¿Venderlo igual?"
            if (producto.isVencido() && !view.confirmarAccion("«" + producto.getNombre() + "» venció el "
                    + producto.getFechaVencimiento().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    + ".\n\n¿Venderlo igual?")) {
                view.enfocarBusquedaProducto();
                return;
            }
            ventaActual.agregarDetalle(producto, 1);
        }
        // 4) Pantalla y cursor al buscador.
        actualizarVista();
        view.enfocarBusquedaProducto();
    }

    // Quita la línea de esa posición. Ej: quitarArticulo(0) → saca la primera.
    public void quitarArticulo(int index) {
        if (index >= 0) {
            ventaActual.removerProducto(index);
            actualizarVista();
        }
    }

    // ─── Cliente ───

    // Pone el cliente y se fija si debe. Ej: Ana debe $3.500 → pregunta si la suma
    // al total →
    // si dice que sí, el total sube $3.500.
    public void setClienteEnVenta(Cliente cliente) {
        try {
            // 1) El cliente en la venta.
            ventaActual.setCliente(cliente);
            // 2) ¿Cuánto debe?
            CuentaCorriente cuenta = ccService.findByClienteId(cliente.getId());
            deudaClienteActualBuscada = (cuenta != null) ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
            // 3) Mostrarlo.
            view.mostrarInfoCliente(cliente.getNombreCompleto(), deudaClienteActualBuscada);
            // 4) Si debe, ¿la suma al total?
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

    // Da de alta un cliente sin salir de Ventas y lo pone en la venta.
    // Si algo está mal (DNI repetido, sin permiso), muestra el motivo.
    public void guardarNuevoClienteYSetear(Cliente cliente) {
        try {
            Cliente guardado = clienteService.save(cliente, usuarioActual);
            setClienteEnVenta(guardado);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            view.mostrarError(ex.getMessage());
        } catch (com.kiosco.constants.SinPermisoException ex) {
            view.mostrarError(MensajesDeError.sinPermiso(ex, ventaService.hayConexion()));
        } catch (Exception ex) {
            mostrarErrorDeBase("guardar el cliente", ex, false);
        }
    }

    // Busca clientes mientras se escribe, por nombre o DNI. Ej: "ana" → [Ana
    // Pérez].
    // Si la base acaba de fallar, no intenta.
    public java.util.List<Cliente> buscarClientes(String texto) {
        if (enPausaPorFalloDeConexion())
            return java.util.List.of();
        try {
            java.util.List<Cliente> encontrados = clienteService.buscarPorNombreODni(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("buscar el cliente", e, true);
            return java.util.List.of();
        }
    }

    // Saca el cliente: vuelve a "Consumidor Final", sin deuda sumada.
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

    // Atajo con la forma y el monto. Ej: agregarPago("EFECTIVO", 500).
    public void agregarPago(String medioPago, BigDecimal monto) {
        agregarPago(new Pago(medioPago, monto));
    }

    // Agrega un pago. Una venta puede tener varios (parte efectivo, parte fiado).
    // Ej: fiado sin cliente → "Debe seleccionar un cliente para fiar."
    public void agregarPago(Pago pago) {
        // 1) Monto mayor a cero.
        BigDecimal monto = pago.getMonto();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            view.mostrarError("Monto inválido");
            return;
        }
        // 2) Para fiar, hace falta cliente.
        if (MedioPago.requiereCliente(pago.getFormaPago())) {
            if (ventaActual.getCliente() == null) {
                view.mostrarError("Debe seleccionar un cliente para fiar.");
                return;
            }
        }
        // 3) Agregar y vaciar el campo del monto.
        ventaActual.agregarPago(pago);
        actualizarVista();
        view.limpiarCampoMontoPago();
    }

    // Quita el pago de esa posición. Ej: quitarPago(0) → saca el primero.
    public void quitarPago(int index) {
        if (index >= 0) {
            ventaActual.removerPago(index);
            actualizarVista();
        }
    }

    // ─── Descuento ───

    // Descuento en pesos. Ej: aplicarDescuento(200) → $200 menos. Reemplaza uno en
    // %.
    public void aplicarDescuento(BigDecimal monto) {
        if (ventaActual != null) {
            porcentajeDescuento = null;
            ventaActual.setDescuento(monto != null ? monto : BigDecimal.ZERO);
            actualizarVista();
        }
    }

    // Descuento en %. Se recalcula si cambia el carrito.
    // Ej: 10% de $1.000 = $100; si el carrito sube a $2.000 → $200.
    public void aplicarDescuentoPorcentaje(BigDecimal porcentaje) {
        if (ventaActual != null) {
            porcentajeDescuento = porcentaje;
            actualizarVista();
        }
    }

    // Recalcula y muestra los totales (por ejemplo, después de cambiar una
    // cantidad).
    public void refrescarTotales() {
        if (ventaActual != null)
            actualizarVista();
    }

    // El descuento en pesos de ahora ($0 si no hay).
    public BigDecimal getDescuentoAplicado() {
        return ventaActual != null && ventaActual.getDescuento() != null
                ? ventaActual.getDescuento()
                : BigDecimal.ZERO;
    }

    // ─── Cobrar ───

    // Cobra. Ej: Coca $1.500, pagan $1.500 en efectivo → se guarda y sale el
    // ticket.
    // Si algo falla, el carrito queda como estaba: se corrige y se vuelve a cobrar.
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
            // 3) ¿Responde la base?
            if (!ventaService.hayConexion()) {
                log.warn("COBRAR sin conexión con la base: venta {} no guardada", ventaParaLog());
                view.mostrarError(MensajesDeError.SIN_CONEXION);
                return;
            }
            // 4) ¿Alcanzan los pagos? (el fiado cuenta como pago)
            if (!ventaActual.esPagada()) {
                BigDecimal faltante = ventaActual.getTotalFinal().subtract(ventaActual.getTotalPagado());
                view.mostrarError("Faltan $" + faltante + " para completar el pago.");
                return;
            }
            // 5) Guardar: VentaService descuenta stock, mueve la caja y arma el ticket.
            String textoTicket = ventaService.procesarVentaCompleta(ventaActual, usuarioActual);
            // 6) Avisos y ticket.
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
            // Sin permiso para vender.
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

    // ─── Ayudas ───

    // ¿Está en la pausa de 10 segundos tras un fallo? Si sí, no se busca.
    private boolean enPausaPorFalloDeConexion() {
        return ultimoFalloConexion != 0
                && System.currentTimeMillis() - ultimoFalloConexion < PAUSA_TRAS_FALLO_MS;
    }

    // Avisa que falló la base, sin texto técnico (ese queda en el registro).
    // Ej: mostrarErrorDeBase("buscar el producto", e, true) → "No se pudo buscar el
    // producto."
    // Si es una búsqueda sin conexión, avisa una sola vez (no una por letra) y
    // pausa 10 s.
    private void mostrarErrorDeBase(String accion, Exception e, boolean esBusqueda) {
        String sinConexion = MensajesDeError.siEsFalloDeConexion(e);
        if (sinConexion == null) {
            log.error("No se pudo {}: {}", accion, e.getMessage(), e);
            view.mostrarError(MensajesDeError.fallaTecnica(accion));
            return;
        }
        log.warn("Sin conexión con la base ({}): {}", accion, e.getMessage());
        if (esBusqueda) {
            boolean yaAvisado = ultimoFalloConexion != 0;
            ultimoFalloConexion = System.currentTimeMillis();
            if (yaAvisado)
                return;
        }
        view.mostrarError(sinConexion);
    }

    // Cómo se nombra la venta en el registro: su número o, si no tiene,
    // "(sin número todavía, 3 ítems, total $4500)".
    private String ventaParaLog() {
        String numero = ventaActual.getNumeroVenta();
        return numero != null ? numero
                : "(sin número todavía, " + ventaActual.getDetalles().size() + " ítems, total $"
                        + ventaActual.getTotalFinal() + ")";
    }

    // Le pasa todo a la View: carrito, totales y pagos.
    private void actualizarVista() {
        // 1) Descuento en %: se recalcula sobre el subtotal de ahora.
        if (porcentajeDescuento != null) {
            ventaActual.setDescuento(Montos.porcentaje(ventaActual.getSubtotal(), porcentajeDescuento));
        }
        // 2) Carrito.
        view.actualizarCarrito(ventaActual.getDetalles());
        // 3) Totales: subtotal + deuda sumada = total; pagado; lo que falta.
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