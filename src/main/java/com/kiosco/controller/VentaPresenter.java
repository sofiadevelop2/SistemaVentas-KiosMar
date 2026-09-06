package com.kiosco.controller;

import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.ui.VentaView;
import com.kiosco.constants.FormaPago;
import java.math.BigDecimal;
import java.sql.SQLException;

public class VentaPresenter {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(VentaPresenter.class);

    // 1. Unificamos el nombre a 'view'
    private final VentaView view;
    private final Usuario usuarioActual;
    
    // Servicios
    private final VentaService ventaService;
    private final ProductoService productoService;
    private final ClienteService clienteService;
    private final CuentaCorrienteService ccService;
    
    private Venta ventaActual;
    private BigDecimal deudaClienteActualBuscada = BigDecimal.ZERO;

    public VentaPresenter(VentaView view, Usuario usuario,
                          VentaService ventaService,
                          ProductoService productoService,
                          ClienteService clienteService,
                          CuentaCorrienteService ccService) {
        this.view = view;
        this.usuarioActual = usuario;

        // Los services se reciben por inyección: el Presenter ya no sabe cómo se
        // construyen (permite pasar mocks para testear sin BD).
        this.ventaService = ventaService;
        this.productoService = productoService;
        this.clienteService = clienteService;
        this.ccService = ccService;

        // NO llamamos a iniciarNuevaVenta() aquí para evitar el NullPointer del Frame
        // Se llamará manualmente desde el Frame después de initUI()
    }

    public void iniciarNuevaVenta() {
        this.ventaActual = new Venta();
        // 2. Usamos 'this.usuarioActual' que ya tenemos, no pedimos a la vista
        this.ventaActual.setUsuario(this.usuarioActual);
        
        // 3. Llamamos al método que SÍ existe en la interfaz VentaView
        view.resetearVista();
        
        // No llamamos a actualizarVista() aquí porque resetearVista() ya limpia la UI
        // y ventaActual está vacía.
    }

    public void setTipoVenta(String tipo) {
        if(ventaActual != null) ventaActual.setTipoVenta(tipo);
    }

    // --- PRODUCTOS ---
    public void agregarProducto(String codigoOrNombre) {
        if (codigoOrNombre == null || codigoOrNombre.isEmpty()) return;
        try {
            Producto p = productoService.findByCodigoBarras(codigoOrNombre);
            
            if (p == null) {
                var list = productoService.findByNombre(codigoOrNombre);
                if(!list.isEmpty()) p = list.get(0);
            }

            if (p != null) {
                // Validación de nulos segura
                if (Boolean.TRUE.equals(p.getControlaStock()) && p.getStockActual() <= 0) {
                    view.mostrarError("Sin Stock: " + p.getNombre());
                    return;
                }
                
                // Lógica de sumar cantidad si ya existe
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
            view.mostrarError("Error DB: " + e.getMessage());
        }
    }
    
    public void agregarProductoDirecto(Producto p) {
        if(p != null) {
             ventaActual.agregarDetalle(p, 1);
             actualizarVista();
        }
    }

    /** Búsqueda de productos para el POS (popup de coincidencias). */
    public java.util.List<Producto> buscarProductos(String texto) {
        try {
            return productoService.buscarPorNombreOCodigo(texto);
        } catch (SQLException e) {
            view.mostrarError("Error DB: " + e.getMessage());
            return java.util.List.of();
        }
    }

    /** Agrega un producto ya elegido (popup), con la misma validación de stock + suma que agregarProducto. */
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

    public void quitarArticulo(int index) {
        if (index >= 0) {
            ventaActual.removerProducto(index);
            actualizarVista();
        }
    }

    // --- CLIENTE ---
    public void seleccionarCliente(String documento) {
        try {
            Cliente c = clienteService.findByDocumento(documento);
            if (c == null) {
                view.mostrarError("Cliente no encontrado con DNI: " + documento);
                return;
            }
            setClienteEnVenta(c);
        } catch (SQLException e) {
            view.mostrarError("Error buscando cliente: " + e.getMessage());
        }
    }
    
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
             view.mostrarError("Error al consultar Cuenta Corriente: " + e.getMessage());
        }
    }

    /**
     * Guarda un cliente nuevo y lo setea en la venta actual.
     * Centraliza el flujo que antes estaba partido entre la vista y el presenter.
     */
    public void guardarNuevoClienteYSetear(Cliente cliente) {
        try {
            Cliente guardado = clienteService.save(cliente, usuarioActual);
            setClienteEnVenta(guardado);
        } catch (Exception ex) {
            view.mostrarError("Error al guardar cliente: " + ex.getMessage());
        }
    }

    /** Búsqueda incremental de clientes para el POS (popup). */
    public java.util.List<Cliente> buscarClientes(String texto) {
        try {
            return clienteService.buscarPorNombreODni(texto);
        } catch (SQLException e) {
            view.mostrarError("Error buscando cliente: " + e.getMessage());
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
    public void agregarPago(String medioPago, BigDecimal monto) {
        agregarPago(new Pago(medioPago, monto));
    }

    public void agregarPago(Pago pago) {
        BigDecimal monto = pago.getMonto();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            view.mostrarError("Monto inválido");
            return;
        }

        if (FormaPago.CUENTA_CORRIENTE.equals(pago.getFormaPago())) {
            if (ventaActual.getCliente() == null) {
                view.mostrarError("Debe seleccionar un cliente para fiar.");
                return;
            }
        }

        ventaActual.agregarPago(pago);
        actualizarVista();
        view.limpiarCampoMontoPago();
    }

    public void quitarPago(int index) {
        if (index >= 0) {
            ventaActual.removerPago(index);
            actualizarVista();
        }
    }

    // --- DESCUENTO ---
    public void aplicarDescuento(BigDecimal monto) {
        if (ventaActual != null) {
            ventaActual.setDescuento(monto != null ? monto : BigDecimal.ZERO);
            actualizarVista();
        }
    }

    // --- FINALIZAR ---
    public void finalizarVenta() {
    try {
        // 1. Validar que la ventaActual no sea nula
        if (ventaActual == null) {
            view.mostrarError("No hay una venta iniciada.");
            return;
        }

        // 2. Validaciones de negocio usando el objeto ventaActual
        if (ventaActual.getDetalles().isEmpty()) {
            view.mostrarError("El carrito está vacío.");
            return;
        }
        
        // Validar que el total esté cubierto por los pagos (o sea fiado)
        if (!ventaActual.esPagada()) {
            BigDecimal faltante = ventaActual.getTotalFinal().subtract(ventaActual.getTotalPagado());
            view.mostrarError("Faltan $" + faltante + " para completar el pago.");
            return;
        }

        // 3. LLAMADA AL SERVICIO (Usamos el método procesarVentaCompleta del Service)
        // Pasamos la ventaActual y el usuarioActual que el Presenter ya conoce
        String textoTicket = ventaService.procesarVentaCompleta(ventaActual, usuarioActual);

        // 4. Éxito. El ticket lo abre la vista: el Service ya no muestra ventanas,
        //    solo devuelve el texto (null si la venta se guardó y el ticket falló).
        view.mostrarMensaje("Venta registrada con éxito. Ticket N°: " + ventaActual.getNumeroVenta());
        view.mostrarTicket(textoTicket);
        
        // 5. Limpieza y reinicio
        iniciarNuevaVenta();

    } catch (com.kiosco.constants.SinPermisoException e) {
        // Falta de permiso, no falla técnica. Va por la vista y no por
        // UiErrores, para no meter Swing en el presenter.
        view.mostrarError("Acción no autorizada: " + e.getMessage());
    } catch (IllegalStateException e) {
        // Errores de regla de negocio (Caja cerrada, etc.)
        view.mostrarError(e.getMessage());
    } catch (SQLException e) {
        // ERROR: la venta no se guardó. Es lo más grave que puede pasar en el POS y
        // hasta ahora solo dejaba un stack trace en una consola que nadie mira.
        // Se registra el número de venta para poder rastrearla, no el detalle del
        // carrito ni los datos del cliente.
        log.error("Fallo de base de datos al guardar la venta {}: {}",
                ventaActual.getNumeroVenta(), e.getMessage(), e);
        view.mostrarError("Error de base de datos al guardar: " + e.getMessage());
    } catch (Exception e) {
        log.error("Error inesperado al finalizar la venta {}: {}",
                ventaActual.getNumeroVenta(), e.getMessage(), e);
        view.mostrarError("Error crítico: " + e.getMessage());
    }
    }
    public void cancelarVenta() {
        iniciarNuevaVenta();
    }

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