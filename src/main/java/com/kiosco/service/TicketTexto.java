package com.kiosco.service;

import com.kiosco.model.Pago;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA el texto del ticket de una venta, como sale en la tickera de 80 mm.
// Ejemplo de una línea: "2   Coca 500                       $3.000,00".
//
// Es texto con letra de ancho fijo: las columnas se alinean con espacios.
// Orden: 1) datos del negocio, 2) datos de la venta, 3) productos, 4) descuento y total,
// 5) pagos y vuelto, 6) pie y la leyenda "NO VALIDO COMO FACTURA" (no es un ticket fiscal).
//
// Está en service porque qué total y qué vuelto se muestran es una regla del negocio.
// La pantalla solo lo muestra (TicketPreviewDialog) y la impresora solo lo imprime
// (TicketPrinter). Así se puede probar sin pantalla ni impresora.
//
// Quién lo usa:
//   - otros services: VentaService.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - StringBuilder: armar un texto de a pedacitos (append = agregar al final).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class TicketTexto {

    // Cuántas letras entran en una línea del ticket: 42.
    private static final int ANCHO = 42;
    // Cómo se escribe la fecha. Ejemplo: "23/11/2026 18:30".
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TicketTexto() {}

    // Arma el ticket completo de la venta, con saltos de línea.
    // Si vendedor es null, no se imprime la línea del vendedor. Los 6 pasos están marcados abajo.
    public static String armar(Venta venta, Usuario vendedor) {
        ConfiguracionService configuracion = new ConfiguracionService();
        String moneda = configuracion.getString("moneda_simbolo", "$");
        StringBuilder ticket = new StringBuilder();

        // 1) Datos del negocio
        agregarLinea(ticket, centrar(configuracion.getString("nombre_negocio", "KIOSCO")));
        agregarSiTieneTexto(ticket, "", configuracion.getString("direccion", ""));
        agregarSiTieneTexto(ticket, "Tel: ", configuracion.getString("telefono", ""));
        agregarLinea(ticket, separador());

        // 2) Datos de la venta
        agregarLinea(ticket, "Ticket: " + textoONada(venta.getNumeroVenta()));
        LocalDateTime fecha = venta.getFechaVenta() != null ? venta.getFechaVenta() : LocalDateTime.now();
        agregarLinea(ticket, "Fecha:  " + fecha.format(FORMATO_FECHA));
        if (vendedor != null) {
            agregarLinea(ticket, "Vendedor: " + textoONada(vendedor.getNombreCompleto()));
        }
        if (venta.getCliente() != null) {
            agregarLinea(ticket, "Cliente: " + textoONada(venta.getClienteNombre()));
        }
        agregarLinea(ticket, separador());

        // 3) Ítems
        agregarLinea(ticket, String.format("%-3s %-25s %12s", "Cnt", "Descripcion", "Subtotal"));
        for (VentaDetalle item : venta.getDetalles()) {
            agregarItem(ticket, item, moneda);
        }
        agregarLinea(ticket, separador());

        // 4) Descuento y total
        if (venta.getDescuento() != null && venta.getDescuento().compareTo(BigDecimal.ZERO) > 0) {
            agregarLinea(ticket, montoALaDerecha("Descuento:", "-" + importe(moneda, venta.getDescuento())));
        }
        BigDecimal total = totalAMostrar(venta);
        agregarLinea(ticket, montoALaDerecha("TOTAL:", importe(moneda, total)));
        agregarLinea(ticket, separador());

        // 5) Pagos y vuelto
        for (Pago pago : venta.getPagos()) {
            agregarLinea(ticket, montoALaDerecha(nombreLegible(pago.getFormaPago()) + ":", importe(moneda, pago.getMonto())));
        }
        BigDecimal vuelto = ceroSiFalta(venta.getTotalPagado()).subtract(total);
        // Vuelto solo desde un centavo (no imprimir "Vuelto: $0,00" por un redondeo).
        if (vuelto.compareTo(new BigDecimal("0.01")) >= 0) {
            agregarLinea(ticket, montoALaDerecha("Vuelto:", importe(moneda, vuelto)));
        }
        agregarLinea(ticket, separador());

        // 6) Pie
        String pie = configuracion.getString("ticket_pie", "");
        agregarSiTieneTexto(ticket, "", pie);
        agregarLinea(ticket, centrar("Gracias por su compra!"));
        // Este ticket no sale de un controlador fiscal: en Argentina tiene que decirlo. Si el pie de
        // Configuración ya lo dice (por ejemplo "Documento no válido como factura"), no se repite.
        if (!pie.toLowerCase().contains("factura")) agregarLinea(ticket, centrar("NO VALIDO COMO FACTURA"));

        return ticket.toString();
    }

    // Una línea por producto: cantidad, nombre (cortado a 25 letras) y subtotal.
    // Si son 2 o más, abajo va el precio de cada uno. Ejemplo: "    2 x $1.500,00".
    private static void agregarItem(StringBuilder ticket, VentaDetalle item, String moneda) {
        String nombre = item.getProducto() != null ? textoONada(item.getProducto().getNombre()) : "Producto";
        agregarLinea(ticket, String.format("%-3d %-25s %12s",
            item.getCantidad(), cortar(nombre, 25), importe(moneda, item.getSubtotal())));
        if (item.getCantidad() > 1 && item.getPrecioUnitario() != null) {
            agregarLinea(ticket, "    " + item.getCantidad() + " x " + importe(moneda, item.getPrecioUnitario()));
        }
    }

    // Qué total imprimir. Venta ya guardada → el total guardado (así una reimpresión coincide con
    // la base). Venta sin guardar → el total calculado.
    private static BigDecimal totalAMostrar(Venta venta) {
        if (venta.getId() != null && venta.getTotalVenta() != null) {
            return venta.getTotalVenta();
        }
        return venta.getTotalFinal();
    }

    // Agrega una línea y su salto de línea.
    private static void agregarLinea(StringBuilder ticket, String linea) {
        ticket.append(linea).append('\n');
    }

    // Agrega la línea centrada solo si tiene texto (dirección, teléfono y pie son opcionales).
    private static void agregarSiTieneTexto(StringBuilder ticket, String prefijo, String valor) {
        if (valor == null || valor.isBlank()) return;
        agregarLinea(ticket, centrar(prefijo + valor.trim()));
    }

    // Una línea de guiones del ancho del ticket: "------...".
    private static String separador() {
        return "-".repeat(ANCHO);
    }

    // Centra el texto con espacios adelante; si no entra, lo corta. Ejemplo: "KiosMar" → "                 KiosMar".
    private static String centrar(String texto) {
        texto = textoONada(texto);
        if (texto.length() >= ANCHO) return texto.substring(0, ANCHO);
        int espacios = (ANCHO - texto.length()) / 2;
        return " ".repeat(espacios) + texto;
    }

    // La etiqueta a la izquierda y el monto pegado a la derecha.
    // Ejemplo: "TOTAL:                          $4.500,00".
    private static String montoALaDerecha(String etiqueta, String monto) {
        int espacios = Math.max(1, ANCHO - etiqueta.length() - monto.length());
        return etiqueta + " ".repeat(espacios) + monto;
    }

    // El importe con símbolo y 2 decimales, como se escribe en Argentina; null cuenta como cero.
    // Ejemplo: ("$", 4500) → "$4.500,00" (igual en cualquier PC).
    private static String importe(String moneda, BigDecimal valor) {
        return moneda + com.kiosco.util.Formato.numero(ceroSiFalta(valor));
    }

    // Corta el texto si es más largo. Ejemplo: cortar("Alfajor triple", 7) → "Alfajor".
    private static String cortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    // El código de la forma de pago, legible. Ejemplo: "TRANSFERENCIA_QR" → "Transferencia qr".
    private static String nombreLegible(String codigo) {
        String texto = textoONada(codigo).replace('_', ' ').toLowerCase();
        if (texto.isEmpty()) return texto;
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    // null → "" (para no imprimir la palabra "null").
    private static String textoONada(String texto) {
        return texto != null ? texto : "";
    }

    // null → 0.
    private static BigDecimal ceroSiFalta(BigDecimal valor) {
        return valor != null ? valor : BigDecimal.ZERO;
    }
}
