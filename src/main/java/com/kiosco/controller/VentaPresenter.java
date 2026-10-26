package com.kiosco.controller;

import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.ui.VentaView;
import com.kiosco.constants.MedioPago;
import java.math.BigDecimal;
import java.sql.SQLException;

/**
 * Presenter (patrón MVP: Modelo-Vista-Presentador) de la pantalla de punto de venta (POS).
 *
 * Es el intermediario entre la pantalla ({@code PointOfSaleFrame}, vista) y las reglas de
 * negocio ({@code VentaService}): mantiene la venta en curso (carrito, cliente, pagos,
 * descuento), valida antes de cobrar y le avisa a la pantalla qué mostrar a través de la
 * interfaz {@link VentaView}. No usa Swing, por lo que se puede probar sin ventanas.
 *
 * Flujo típico: la pantalla llama a {@link #iniciarNuevaVenta()}, el cajero agrega productos,
 * elige un cliente (opcional), carga uno o más pagos y {@link #finalizarVenta()} guarda todo.
 * Las reglas de dinero y stock NO se aplican acá: las valida {@code VentaService} dentro de
 * una transacción (todo se guarda junto o no se guarda nada). El presenter solo evita
 * pedidos obviamente inválidos para responder rápido en pantalla.
 *
 * Es el único presenter del sistema: se usa en la pantalla de ventas por ser la más
 * compleja (carrito, pagos mixtos, fiado, descuentos). El resto de las pantallas son más
 * simples y llaman directamente a su service.
 */
public class VentaPresenter {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(VentaPresenter.class);

    /** Pantalla a la que se le informan cambios y errores. */
    private final VentaView view;
    /** Usuario logueado (el cajero): queda como responsable de la venta y se usa para validar permisos. */
    private final Usuario usuarioActual;
    
    // Servicios de negocio que usa el presenter
    /** Registra la venta completa (guarda, descuenta stock, mueve caja y cuenta corriente). */
    private final VentaService ventaService;
    /** Busca productos por código de barras o nombre. */
    private final ProductoService productoService;
    /** Alta y búsqueda de clientes. */
    private final ClienteService clienteService;
    /** Consulta el saldo de deuda (fiado) del cliente. */
    private final CuentaCorrienteService ccService;
    
    /** Venta que se está armando en pantalla; se reemplaza al finalizar o cancelar. */
    private Venta ventaActual;
    /** Saldo de deuda de la cuenta corriente del cliente elegido (cero si no hay cliente). */
    private BigDecimal deudaClienteActualBuscada = BigDecimal.ZERO;

    /**
     * @param view            pantalla a la que se le informan cambios y errores
     * @param usuario         usuario logueado que está vendiendo
     * @param ventaService    reglas de negocio para registrar la venta
     * @param productoService búsqueda de productos
     * @param clienteService  alta y búsqueda de clientes
     * @param ccService       consulta de cuenta corriente (fiado)
     */
    public VentaPresenter(VentaView view, Usuario usuario,
                          VentaService ventaService,
                          ProductoService productoService,
                          ClienteService clienteService,
                          CuentaCorrienteService ccService) {
        this.view = view;
        this.usuarioActual = usuario;

        // Los services se reciben por inyección: el Presenter no sabe cómo se
        // construyen, lo que permite pasar mocks para testear sin BD.
        this.ventaService = ventaService;
        this.productoService = productoService;
        this.clienteService = clienteService;
        this.ccService = ccService;

        // No se llama a iniciarNuevaVenta() acá: la ventana todavía no armó sus componentes
        // y fallaría con NullPointer. La ventana lo invoca después de initUI().
    }

    /** Descarta la venta en curso y empieza una vacía a nombre del usuario logueado. */
    public void iniciarNuevaVenta() {
        this.ventaActual = new Venta();
        this.ventaActual.setUsuario(this.usuarioActual);
        
        view.resetearVista();
        
        // No hace falta actualizarVista(): resetearVista() ya limpia la UI y la venta está vacía.
    }

    /** Define el tipo de venta (por ejemplo mostrador) de la venta en curso. */
    public void setTipoVenta(String tipo) {
        if(ventaActual != null) ventaActual.setTipoVenta(tipo);
    }

    // --- PRODUCTOS ---
    /**
     * Agrega al carrito el producto buscado por código de barras o, si no hay coincidencia,
     * por nombre (toma el primero). Si ya está en el carrito suma una unidad; si controla
     * stock y no hay existencias, lo rechaza.
     *
     * Se prueba primero el código de barras exacto y recién después el nombre, así un código
     * escaneado nunca se confunde con una búsqueda por texto. La comprobación
     * de stock acá solo mira que quede al menos una unidad: la validación final contra el
     * stock real la hace {@code VentaService} al cobrar.
     *
     * @param codigoOrNombre texto escrito o escaneado; si es nulo o vacío no hace nada
     */
    public void agregarProducto(String codigoOrNombre) {
        if (codigoOrNombre == null || codigoOrNombre.isEmpty()) return;
        try {
            Producto p = productoService.findByCodigoBarras(codigoOrNombre);
            
            if (p == null) {
                var list = productoService.findByNombre(codigoOrNombre);
                if(!list.isEmpty()) p = list.get(0);
            }

            if (p != null) {
                // Un producto dado de baja no entra al carrito (el service también lo rechaza).
                if (!p.isActivo()) {
                    view.mostrarError("'" + p.getNombre() + "' está desactivado: no se puede vender.");
                    return;
                }
                // Boolean.TRUE.equals evita NullPointer si controlaStock viene nulo
                if (Boolean.TRUE.equals(p.getControlaStock()) && p.getStockActual() <= 0) {
                    view.mostrarError("Sin Stock: " + p.getNombre());
                    return;
                }
                
                // Si el producto ya está en el carrito se suma una unidad a esa línea
                // (una sola línea por producto) en lugar de crear una línea repetida.
                boolean existe = false;
                for(VentaDetalle d : ventaActual.getDetalles()) {
                    if(d.getProducto().getId().equals(p.getId())) {
                        d.setCantidad(d.getCantidad() + 1);
                        existe = true;
                        break;
                    }
                }
                
                if(!existe) {
                    ventaActual.agregarDetalle(p, 1);
                }
                
                actualizarVista();
                view.enfocarBusquedaProducto();
            } else {
                view.mostrarError("Producto no encontrado");
            }
        } catch (SQLException e) {
            mostrarErrorDeBase("No se pudo buscar el producto: ", e, false);
        }
    }
    
    /**
     * Agrega una unidad del producto sin validar stock (el llamador ya lo eligió).
     * Siempre crea una línea nueva; no suma a una línea existente.
     */
    public void agregarProductoDirecto(Producto p) {
        if(p != null) {
             ventaActual.agregarDetalle(p, 1);
             actualizarVista();
        }
    }

    /** Búsqueda de productos para el POS (popup de coincidencias). */
    public java.util.List<Producto> buscarProductos(String texto) {
        if (enPausaPorFalloDeConexion()) return java.util.List.of();
        try {
            java.util.List<Producto> encontrados = productoService.buscarPorNombreOCodigo(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("No se pudo buscar el producto: ", e, true);
            return java.util.List.of();
        }
    }

    /**
     * Agrega un producto ya elegido en el popup de coincidencias, con la misma validación de
     * stock y la misma regla de suma que {@link #agregarProducto(String)}, pero sin buscar
     * en la base porque el producto ya viene resuelto.
     */
    public void agregarProductoSeleccionado(Producto p) {
        if (p == null) return;
        if (Boolean.TRUE.equals(p.getControlaStock()) && p.getStockActual() <= 0) {
            view.mostrarError("Sin Stock: " + p.getNombre());
            return;
        }
        boolean existe = false;
        for (VentaDetalle d : ventaActual.getDetalles()) {
            if (d.getProducto().getId().equals(p.getId())) {
                d.setCantidad(d.getCantidad() + 1);
                existe = true;
                break;
            }
        }
        if (!existe) ventaActual.agregarDetalle(p, 1);
        actualizarVista();
        view.enfocarBusquedaProducto();
    }

    /** Quita del carrito la línea ubicada en la posición indicada. */
    public void quitarArticulo(int index) {
        if (index >= 0) {
            ventaActual.removerProducto(index);
            actualizarVista();
        }
    }

    /**
     * Asigna el cliente a la venta y consulta su deuda en cuenta corriente. Si tiene deuda,
     * pregunta si se quiere cobrar junto con esta venta; la deuda aceptada se suma al total.
     *
     * Pasos: 1) asociar el cliente a la venta, 2) leer su saldo de deuda (cero si todavía no
     * tiene cuenta corriente), 3) mostrarlo en pantalla, 4) si debe, preguntar si cobra la
     * deuda ahora. La respuesta se guarda como "deuda previa agregada", que aumenta el total
     * a pagar de esta venta.
     *
     * @param c cliente elegido (no puede ser nulo; para quitarlo se usa {@link #quitarCliente()})
     */
    public void setClienteEnVenta(Cliente c) {
        try {
            ventaActual.setCliente(c);
            
            CuentaCorriente cc = ccService.findByClienteId(c.getId());
            deudaClienteActualBuscada = (cc != null) ? cc.getSaldoDeuda() : BigDecimal.ZERO;
            
            view.mostrarInfoCliente(c.getNombreCompleto(), deudaClienteActualBuscada);
            
            if (deudaClienteActualBuscada.compareTo(BigDecimal.ZERO) > 0) {
                boolean pagarAhora = view.preguntarPagarDeudaAnterior(deudaClienteActualBuscada);
                ventaActual.setDeudaPreviaAgregada(pagarAhora ? deudaClienteActualBuscada : BigDecimal.ZERO);
            } else {
                ventaActual.setDeudaPreviaAgregada(BigDecimal.ZERO);
            }
            actualizarVista();
            
        } catch (SQLException e) {
             mostrarErrorDeBase("No se pudo consultar la cuenta del cliente: ", e, false);
        }
    }

    /**
     * Guarda un cliente nuevo y lo asigna a la venta actual.
     *
     * Permite dar de alta un cliente sin salir de la pantalla de ventas. El service valida
     * permisos y datos (por ejemplo documento duplicado); cualquier fallo se informa a la vista.
     */
    public void guardarNuevoClienteYSetear(Cliente cliente) {
        try {
            Cliente guardado = clienteService.save(cliente, usuarioActual);
            setClienteEnVenta(guardado);
        } catch (Exception ex) {
            mostrarErrorDeBase("No se pudo guardar el cliente: ", ex, false);
        }
    }

    /** Búsqueda incremental de clientes para el POS (popup). */
    public java.util.List<Cliente> buscarClientes(String texto) {
        if (enPausaPorFalloDeConexion()) return java.util.List.of();
        try {
            java.util.List<Cliente> encontrados = clienteService.buscarPorNombreODni(texto);
            ultimoFalloConexion = 0;
            return encontrados;
        } catch (SQLException e) {
            mostrarErrorDeBase("No se pudo buscar el cliente: ", e, true);
            return java.util.List.of();
        }
    }

    /** Quita el cliente de la venta (vuelve a Consumidor Final). */
    public void quitarCliente() {
        if (ventaActual != null) {
            ventaActual.setCliente(null);
            ventaActual.setDeudaPreviaAgregada(BigDecimal.ZERO);
            deudaClienteActualBuscada = BigDecimal.ZERO;
            view.mostrarInfoCliente("Consumidor Final", BigDecimal.ZERO);
            actualizarVista();
        }
    }

    // --- PAGOS ---
    /**
     * Atajo para agregar un pago indicando solo medio y monto.
     *
     * @param medioPago forma de pago (ver {@code MedioPago}: efectivo, transferencia, fiado)
     * @param monto     importe pagado con ese medio
     */
    public void agregarPago(String medioPago, BigDecimal monto) {
        agregarPago(new Pago(medioPago, monto));
    }

    /**
     * Agrega un pago a la venta. El monto debe ser positivo, y pagar con cuenta corriente
     * (fiado) exige haber elegido un cliente al que cargarle la deuda.
     *
     * Una venta puede tener varios pagos (pago mixto, por ejemplo parte en efectivo y parte
     * fiado). La suma de los pagos se compara con el total en {@link #finalizarVenta()}.
     * Se usa {@code BigDecimal} y no {@code double} para que los importes en pesos no
     * arrastren errores de redondeo.
     */
    public void agregarPago(Pago pago) {
        BigDecimal monto = pago.getMonto();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            view.mostrarError("Monto inválido");
            return;
        }

        if (MedioPago.requiereCliente(pago.getFormaPago())) {
            if (ventaActual.getCliente() == null) {
                view.mostrarError("Debe seleccionar un cliente para fiar.");
                return;
            }
        }

        ventaActual.agregarPago(pago);
        actualizarVista();
        view.limpiarCampoMontoPago();
    }

    /** Quita de la venta el pago ubicado en la posición indicada. */
    public void quitarPago(int index) {
        if (index >= 0) {
            ventaActual.removerPago(index);
            actualizarVista();
        }
    }

    // --- DESCUENTO ---
    /**
     * Aplica un descuento en monto (pesos, no porcentaje) a la venta; null equivale a sin
     * descuento. Recalcula el total y el faltante en pantalla.
     */
    public void aplicarDescuento(BigDecimal monto) {
        if (ventaActual != null) {
            ventaActual.setDescuento(monto != null ? monto : BigDecimal.ZERO);
            actualizarVista();
        }
    }

    // --- FINALIZAR ---
    /**
     * Valida la venta (existe, tiene ítems y está cubierta por los pagos), la registra mediante
     * el service y muestra ticket y avisos. Cada tipo de error se informa a la vista por separado.
     *
     * Errores que distingue:
     * <ul>
     *   <li>{@code SinPermisoException}: el usuario no tiene permiso; no es una falla técnica.</li>
     *   <li>{@code IllegalStateException}: regla de negocio incumplida (por ejemplo, caja cerrada).</li>
     *   <li>{@code SQLException}: la venta no se guardó por un problema de base de datos; se deja en el log.</li>
     *   <li>Cualquier otra excepción: error inesperado, también al log.</li>
     * </ul>
     * Si el service falla, la venta en curso no se reinicia (solo se reinicia tras un éxito),
     * así el cajero puede corregir y reintentar. La transacción del service hace rollback
     * (deshace lo escrito) ante errores, para no dejar una venta a medias.
     */
    public void finalizarVenta() {
    try {
        // 1. Debe haber una venta iniciada
        if (ventaActual == null) {
            view.mostrarError("No hay una venta iniciada.");
            return;
        }

        // 2. El carrito no puede estar vacío
        if (ventaActual.getDetalles().isEmpty()) {
            view.mostrarError("El carrito está vacío.");
            return;
        }
        
        // Sin base no se intenta: cobrar hace varias consultas seguidas y cada una esperaría
        // el tiempo máximo antes de fallar. Se avisa al instante y el carrito queda como está.
        if (!ventaService.hayConexion()) {
            log.warn("COBRAR sin conexión con la base: venta {} no guardada", ventaParaLog());
            view.mostrarError(com.kiosco.ui.soporte.UiErrores.MENSAJE_SIN_CONEXION);
            return;
        }

        // El total (con descuento y deuda previa aceptada) debe estar cubierto por los pagos;
        // el fiado cuenta como pago porque queda registrado como deuda del cliente.
        if (!ventaActual.esPagada()) {
            BigDecimal faltante = ventaActual.getTotalFinal().subtract(ventaActual.getTotalPagado());
            view.mostrarError("Faltan $" + faltante + " para completar el pago.");
            return;
        }

        // 3. El service guarda la venta, mueve stock y caja, y devuelve el texto del ticket
        String textoTicket = ventaService.procesarVentaCompleta(ventaActual, usuarioActual);

        // 4. Éxito. El ticket lo muestra la vista: el service solo devuelve el texto
        //    (null si la venta se guardó pero falló la generación del ticket).
        view.mostrarMensaje("Venta registrada con éxito. Ticket N°: " + ventaActual.getNumeroVenta());
        if (ventaActual.getAdvertenciaStockNegativo() != null) {
            view.mostrarAdvertencia("La venta se registró, pero dejó stock negativo en:\n\n" +
                ventaActual.getAdvertenciaStockNegativo());
        }
        view.mostrarTicket(textoTicket);
        
        // 5. Se deja lista una venta nueva
        iniciarNuevaVenta();

    } catch (com.kiosco.constants.SinPermisoException e) {
        // Falta de permiso (no es una falla técnica). Se informa por la vista
        // para no usar Swing dentro del presenter.
        view.mostrarError(com.kiosco.ui.soporte.UiErrores.textoSinPermiso(e));
    } catch (IllegalStateException e) {
        // Errores de regla de negocio (Caja cerrada, etc.)
        view.mostrarError(e.getMessage());
    } catch (SQLException e) {
        // La venta no se guardó: es lo más grave que puede pasar en el POS, por eso se
        // deja en el log. Se registra el número de venta para rastrearla, no el detalle
        // del carrito ni los datos del cliente.
        log.error("Fallo de base de datos al guardar la venta {}: {}",
                ventaParaLog(), e.getMessage(), e);
        mostrarErrorDeBase("Error de base de datos al guardar: ", e, false);
    } catch (Exception e) {
        log.error("Error inesperado al finalizar la venta {}: {}",
                ventaParaLog(), e.getMessage(), e);
        // Una caída de la base también puede llegar como RuntimeException de Hibernate.
        mostrarErrorDeBase("Error crítico: ", e, false);
    }
    }

    /** Momento (ms) de la última búsqueda que falló por falta de conexión; 0 si la última anduvo. */
    private long ultimoFalloConexion = 0;
    /** Tras una búsqueda sin conexión, cuánto esperar antes de volver a intentar. */
    private static final long PAUSA_TRAS_FALLO_MS = 10_000;

    /**
     * Las búsquedas corren con cada letra que se tipea. Si la base acaba de fallar, no se
     * vuelve a intentar enseguida: cada intento esperaría varios segundos y congelaría el
     * tipeo. Pasada la pausa se reintenta, y si la base volvió todo sigue normal.
     */
    private boolean enPausaPorFalloDeConexion() {
        return ultimoFalloConexion != 0
            && System.currentTimeMillis() - ultimoFalloConexion < PAUSA_TRAS_FALLO_MS;
    }

    /**
     * Muestra una falla al consultar o guardar. Si la causa es que la base no responde, en
     * lugar del texto técnico se muestra el aviso en castellano (ver {@code UiErrores}); el
     * detalle queda en el log.
     *
     * @param prefijo    qué no se pudo hacer, para los errores que no son de conexión
     * @param esBusqueda si es una búsqueda por tecla: el aviso de conexión se muestra una sola
     *                   vez por corte (no uno por letra) y se pausa la búsqueda
     */
    private void mostrarErrorDeBase(String prefijo, Exception e, boolean esBusqueda) {
        String sinConexion = com.kiosco.ui.soporte.UiErrores.mensajeSiEsFalloDeConexion(e);
        if (sinConexion == null) {
            view.mostrarError(prefijo + e.getMessage());
            return;
        }
        log.warn("Sin conexión con la base ({}): {}", prefijo.trim(), e.getMessage());
        if (esBusqueda) {
            boolean yaAvisado = ultimoFalloConexion != 0;
            ultimoFalloConexion = System.currentTimeMillis();
            if (yaAvisado) return;
        }
        view.mostrarError(sinConexion);
    }

    /**
     * Cómo identificar la venta en el log: su número si ya lo tiene. Si la falla fue antes de
     * numerarla (por ejemplo, sin conexión), se dice eso en vez de "null".
     */
    private String ventaParaLog() {
        String numero = ventaActual.getNumeroVenta();
        return numero != null ? numero
            : "(sin número todavía, " + ventaActual.getDetalles().size() + " ítems, total $"
                + ventaActual.getTotalFinal() + ")";
    }

    /** Cancela la venta en curso y arranca una nueva. No toca la base: la venta aún no se había guardado. */
    public void cancelarVenta() {
        iniciarNuevaVenta();
    }

    /** Vuelca a la pantalla el carrito, los totales (subtotal, deuda previa, faltante) y los pagos. */
    private void actualizarVista() {
        view.actualizarCarrito(ventaActual.getDetalles());
        
        BigDecimal subtotal = ventaActual.getSubtotal();
        BigDecimal deudaAgregada = ventaActual.getDeudaPreviaAgregada();
        BigDecimal totalFinal = ventaActual.getTotalFinal();
        BigDecimal totalPagado = ventaActual.getTotalPagado();
        BigDecimal faltante = totalFinal.subtract(totalPagado);
        
        view.actualizarTotales(subtotal, deudaAgregada, totalFinal, totalPagado, faltante);
        view.actualizarListaPagos(ventaActual.getPagos());
    }
}