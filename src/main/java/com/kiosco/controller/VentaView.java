package com.kiosco.controller;

import java.math.BigDecimal;
import java.util.List;

import com.kiosco.model.Pago;
import com.kiosco.model.VentaDetalle;

/**
 * Contrato entre el presenter de ventas ({@code VentaPresenter}) y la pantalla del punto de
 * venta (POS, "point of sale": la caja donde se cobra). Lista lo que el presenter necesita
 * pedirle a la pantalla (mostrar mensajes, actualizar el carrito, los totales, el cliente y
 * los pagos) sin saber nada de Swing.
 *
 * <ul>
 *   <li>El presenter decide QUÉ pasa (agregar un producto, validar el pago, registrar la venta).
 *       La pantalla sólo decide CÓMO se muestra.</li>
 *   <li>Los métodos son órdenes del presenter a la pantalla; las acciones del usuario (botones,
 *       teclas) hacen el camino inverso: la pantalla llama al presenter.</li>
 *   <li>Los métodos de consulta ({@code confirmarAccion}, {@code preguntarPagarDeudaAnterior})
 *       devuelven la respuesta del usuario: {@code true} si aceptó.</li>
 * </ul>
 *
 * Existe para poder probar la lógica de la venta con una vista simulada, sin abrir ventanas.
 * La única implementación real es {@code ui.PointOfSaleFrame}.
 * <p>
 * Está en el paquete {@code controller} y no en {@code ui} porque la interfaz la define el
 * presenter (es lo que él necesita de una pantalla). Así la pantalla depende del controller
 * y no al revés.
 */
public interface VentaView {
    // --- MENSAJES AL USUARIO ---
    /** Aviso informativo (por ejemplo, "Venta registrada con éxito"). */
    void mostrarMensaje(String mensaje);
    /** Error que impidió una acción (validación, falta de stock, falla de base de datos). */
    void mostrarError(String error);
    /** Aviso que no frena la operación (por ejemplo, la venta quedó registrada pero dejó stock negativo). */
    void mostrarAdvertencia(String advertencia);
    /** Pregunta de sí/no; devuelve {@code true} si el usuario confirma. */
    boolean confirmarAccion(String mensaje);

    /**
     * Muestra el ticket ya armado. El texto lo produce el Service (capa de lógica de negocio);
     * abrir la ventana es responsabilidad de la vista, para que el negocio no dependa de Swing.
     */
    void mostrarTicket(String textoTicket);
    
    // --- CARRITO (Izquierda/Centro) ---
    /** Redibuja la tabla del carrito con las líneas de la venta en curso. */
    void actualizarCarrito(List<VentaDetalle> detalles);
    /** Devuelve el cursor al campo de búsqueda/código de barras para cargar el siguiente producto. */
    void enfocarBusquedaProducto();
    
    // --- CLIENTE Y TOTALES (Derecha) ---
    // Muestra el nombre del cliente y, si tiene deuda, la resalta en rojo
    void mostrarInfoCliente(String nombre, BigDecimal deudaActual);
    // Pregunta si se quiere sumar la deuda anterior (fiado o cuenta corriente) al total de esta compra
    boolean preguntarPagarDeudaAnterior(BigDecimal deuda);
    
    /**
     * Refresca los importes del panel derecho: subtotal de los productos, deuda anterior que se
     * cobra en esta misma operación, total final, lo ya pagado y lo que falta para cubrir el total.
     */
    void actualizarTotales(BigDecimal subtotalVenta, BigDecimal deudaAPagarAhora, BigDecimal totalFinal, BigDecimal pagado, BigDecimal faltante);
    
    // --- PAGOS (Derecha Abajo) ---
    /** Redibuja la lista de pagos cargados (efectivo, tarjeta, fiado, etc.) para la venta en curso. */
    void actualizarListaPagos(List<Pago> pagos);
    /** Vacía el campo del monto para poder cargar el siguiente pago. */
    void limpiarCampoMontoPago();
    
    // --- LIMPIEZA GENERAL ---
    /** Deja la pantalla lista para una venta nueva: carrito, cliente, totales y pagos en blanco. */
    void resetearVista();
}