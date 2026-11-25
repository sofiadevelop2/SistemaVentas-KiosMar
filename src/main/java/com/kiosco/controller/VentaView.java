package com.kiosco.controller;

import java.math.BigDecimal;
import java.util.List;

import com.kiosco.model.Pago;
import com.kiosco.model.VentaDetalle;

/**
 * Lo que el presenter le puede pedir a la pantalla de ventas.
 * Ejemplo: el presenter pide mostrarError("El carrito está vacío.") y la pantalla lo muestra.
 *
 * El presenter decide QUÉ pasa; la pantalla decide CÓMO se ve.
 * Es una lista de métodos sin código: la cumple PointOfSaleFrame (y en las pruebas, una pantalla
 * de mentira, sin ventanas).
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

    /** Muestra el ticket (el texto ya viene armado). */
    void mostrarTicket(String textoTicket);
    
    // ─── Carrito (izquierda y centro) ───
    /** Vuelve a dibujar la tabla del carrito. */
    void actualizarCarrito(List<VentaDetalle> detalles);
    /** Pone el cursor en el buscador, para cargar el próximo producto. */
    void enfocarBusquedaProducto();
    
    // ─── Cliente y totales (derecha) ───
    /** Muestra el cliente y, si debe, la deuda en rojo. Ejemplo: "Ana Pérez  [DEUDA: $3.500,00]". */
    void mostrarInfoCliente(String nombre, BigDecimal deudaActual);
    /**
     * Pregunta si suma la deuda al total. Ejemplo: "El cliente tiene una deuda pendiente de $3.500,00.
     * ¿Desea incluirla en el total a pagar ahora?" → sí o no.
     */
    boolean preguntarPagarDeudaAnterior(BigDecimal deuda);
    
    /** Los importes. Ejemplo: subtotal $1.000 + deuda $500 = total $1.500; pagado $1.000; falta $500. */
    void actualizarTotales(BigDecimal subtotalVenta, BigDecimal deudaAPagarAhora, BigDecimal totalFinal, BigDecimal pagado, BigDecimal faltante);
    
    // ─── Pagos (derecha abajo) ───
    /** Vuelve a dibujar la lista de pagos. */
    void actualizarListaPagos(List<Pago> pagos);
    /** Vacía el campo del monto, para cargar otro pago. */
    void limpiarCampoMontoPago();
    
    // ─── Venta nueva ───
    /** Deja todo en blanco para una venta nueva. */
    void resetearVista();
}