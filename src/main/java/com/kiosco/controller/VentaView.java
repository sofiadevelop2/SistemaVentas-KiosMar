package com.kiosco.controller;

import java.math.BigDecimal;
import java.util.List;

import com.kiosco.model.Pago;
import com.kiosco.model.VentaDetalle;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LISTA todo lo que el Presenter le puede pedir a la pantalla de ventas.
//
// El Presenter decide QUÉ pasa (agregar, revisar, cobrar). No sabe de ventanas ni botones.
// La View decide CÓMO se ve. No decide nada: muestra y avisa qué tocó el usuario.
// Ej: el carrito está vacío → el Presenter pide mostrarError("El carrito está vacío.") → la View abre el aviso.
//
// Quién lo usa: VentaPresenter (le pide cosas a la pantalla) y PointOfSaleFrame (la cumple).
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// ═══════════════════════════════════════════════════════════════════════════════
public interface VentaView {

    // ─── Mensajes al usuario ───
    // Un aviso, sin problema. "Venta registrada con éxito."
    void mostrarMensaje(String mensaje);

    // Algo salió mal y no se pudo hacer. "Sin Stock".
    void mostrarError(String error);

    // Se hizo, pero con detalle a tener en cuenta. "La venta se registró, pero dejó
    // stock negativo en: ..."
    void mostrarAdvertencia(String advertencia);

    // Una pregunta de sí o no. "¿Venderlo igual?".
    boolean confirmarAccion(String mensaje);

    // Abre ventana del ticket (texto ya armado que lo genera VentaService).
    void mostrarTicket(String textoTicket);

    // ─── Carrito ───
    // Vuelve a dibujar el carrito.
    void actualizarCarrito(List<VentaDetalle> detalles);

    // cursor en el buscador para cargar el próximo producto.
    void enfocarBusquedaProducto();

    // ─── Cliente y totales ───
    // Muestra el cliente y, si debe, la deuda en rojo.
    void mostrarInfoCliente(String nombre, BigDecimal deudaActual);

    // Pregunta si suma la deuda al total de esta venta.
    boolean preguntarPagarDeudaAnterior(BigDecimal deuda);

    // Actualiza los importes de la derecha.
    void actualizarTotales(BigDecimal subtotalVenta, BigDecimal deudaAPagarAhora,
            BigDecimal totalFinal, BigDecimal pagado, BigDecimal faltante);

    // ─── Pagos ───
    // Vuelve a dibujar la lista de pagos cargados (efectivo, transferencia, fiado).
    void actualizarListaPagos(List<Pago> pagos);

    // Vacía el campo del monto, para cargar otro pago.
    void limpiarCampoMontoPago();

    // ─── Venta nueva ───
    // todo limpio para nueva venta, cursor en el buscador de productos.
    void resetearVista();
}