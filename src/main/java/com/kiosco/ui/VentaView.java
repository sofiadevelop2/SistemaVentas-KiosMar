package com.kiosco.ui;

import java.math.BigDecimal;
import java.util.List;

import com.kiosco.model.Pago;
import com.kiosco.model.VentaDetalle;

public interface VentaView {
    void mostrarMensaje(String mensaje);
    void mostrarError(String error);
    boolean confirmarAccion(String mensaje);

    /**
     * Muestra el ticket ya armado. El texto lo produce el Service; abrir la
     * ventana es responsabilidad de la vista, no de la capa de negocio.
     */
    void mostrarTicket(String textoTicket);
    
    // --- CARRITO (Izquierda/Centro) ---
    void actualizarCarrito(List<VentaDetalle> detalles);
    void enfocarBusquedaProducto();
    
    // --- CLIENTE Y TOTALES (Derecha) ---
    // Muestra nombre y si tiene deuda, la muestra en rojo
    void mostrarInfoCliente(String nombre, BigDecimal deudaActual);
    // Pregunta si quiere sumar la deuda vieja al total de esta compra
    boolean preguntarPagarDeudaAnterior(BigDecimal deuda);
    
    void actualizarTotales(BigDecimal subtotalVenta, BigDecimal deudaAPagarAhora, BigDecimal totalFinal, BigDecimal pagado, BigDecimal faltante);
    
    // --- PAGOS (Derecha Abajo) ---
    void actualizarListaPagos(List<Pago> pagos);
    void limpiarCampoMontoPago();
    
    // --- LIMPIEZA GENERAL ---
    void resetearVista();
}