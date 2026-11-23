package com.kiosco.controller;

import java.math.BigDecimal;
import java.util.List;

import com.kiosco.model.Pago;
import com.kiosco.model.VentaDetalle;

/**
 * Lo que el presenter de ventas (VentaPresenter) le puede pedir a la pantalla de ventas.
 * Ejemplo: el presenter dice view.mostrarError("El carrito está vacío.") y la pantalla lo muestra.
 *
 * - El presenter decide QUÉ pasa (agregar un producto, validar el pago, guardar la venta).
 * - La pantalla decide CÓMO se ve.
 * - Al revés, cuando el usuario toca un botón, la pantalla llama al presenter.
 *
 * Es una interfaz (una lista de métodos sin código). La pantalla real que la cumple es
 * PointOfSaleFrame; en los tests se usa una pantalla falsa, sin abrir ventanas.
 * Está en controller y no en ui porque la define el presenter: lo que él necesita de una pantalla.
 */
public interface VentaView {
    // ─── Mensajes al usuario ───
    /** Un aviso. Ejemplo: "Venta registrada con éxito." */
    void mostrarMensaje(String mensaje);
    /** Un error que no dejó hacer algo. Ejemplo: "Sin Stock: Coca 500". */
    void mostrarError(String error);
    /** Un aviso que no frena. Ejemplo: "La venta se registró, pero dejó stock negativo en: ...". */
    void mostrarAdvertencia(String advertencia);
    /** Una pregunta de sí o no. Ejemplo: "¿Venderlo igual?" → true si dice que sí. */
    boolean confirmarAccion(String mensaje);

    /** Muestra el ticket. El texto lo arma VentaService; la pantalla solo abre la ventana. */
    void mostrarTicket(String textoTicket);
    
    // ─── Carrito (izquierda y centro) ───
    /** Vuelve a dibujar la tabla del carrito. */
    void actualizarCarrito(List<VentaDetalle> detalles);
    /** Pone el cursor en el buscador, para cargar el próximo producto. */
    void enfocarBusquedaProducto();
    
    // ─── Cliente y totales (derecha) ───
    /** Muestra el cliente y, si debe, la deuda en rojo. Ejemplo: "Ana Pérez — debe $3.500,00". */
    void mostrarInfoCliente(String nombre, BigDecimal deudaActual);
    /**
     * Pregunta si quiere pagar ahora lo que debía. Ejemplo: "Debe $3.500. ¿Lo paga ahora?" → true si sí.
     */
    boolean preguntarPagarDeudaAnterior(BigDecimal deuda);
    
    /**
     * Actualiza los importes de la derecha.
     * Ejemplo: subtotal $1.000 + deuda que paga ahora $500 = total $1.500; pagado $1.000; falta $500.
     */
    void actualizarTotales(BigDecimal subtotalVenta, BigDecimal deudaAPagarAhora, BigDecimal totalFinal, BigDecimal pagado, BigDecimal faltante);
    
    // ─── Pagos (derecha abajo) ───
    /** Vuelve a dibujar la lista de pagos cargados (efectivo, transferencia, fiado). */
    void actualizarListaPagos(List<Pago> pagos);
    /** Vacía el campo del monto, para cargar otro pago. */
    void limpiarCampoMontoPago();
    
    // ─── Venta nueva ───
    /** Deja todo en blanco para una venta nueva: carrito, cliente, totales y pagos. */
    void resetearVista();
}