package com.kiosco.service;

import com.kiosco.model.Pago;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Arma el texto del ticket de una venta, tal como sale en la tickera de 80 mm.
 * <p>
 * Es texto plano en letra de ancho fijo: las columnas y los montos se alinean con espacios.
 * Orden: datos del negocio (de la configuración), datos de la venta, ítems, descuento, total,
 * pagos con el vuelto y pie.
 * <p>
 * Está en la capa service porque armar el ticket es una regla del negocio (qué total se muestra,
 * cuándo hay vuelto). La pantalla solo lo muestra ({@code TicketPreviewDialog}) y la impresora
 * solo lo imprime ({@code TicketPrinter}). Así el texto se puede probar sin pantalla ni impresora.
 */
public final class TicketTexto {

    /** Caracteres que entran en una línea de 80 mm con letra Monospaced de 9 puntos. */
    private static final int ANCHO = 42;
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TicketTexto() {}

    /**
     * Arma el ticket completo.
     *
     * @param venta    venta con sus ítems y pagos cargados
     * @param vendedor quien la hizo; si es null no se imprime la línea del vendedor
     * @return el ticket, con saltos de línea
     */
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
        // Solo desde un centavo: un redondeo mínimo no debe imprimir "Vuelto: $0,00".
        if (vuelto.compareTo(new BigDecimal("0.01")) >= 0) {
            agregarLinea(ticket, montoALaDerecha("Vuelto:", importe(moneda, vuelto)));
        }
        agregarLinea(ticket, separador());

        // 6) Pie
        agregarSiTieneTexto(ticket, "", configuracion.getString("ticket_pie", ""));
        agregarLinea(ticket, centrar("Gracias por su compra!"));

        return ticket.toString();
    }

    /**
     * Un renglón por ítem: cantidad, nombre (cortado para que entre) y subtotal. Con 2 o más
     * unidades, abajo va el precio de cada una ("2 x $500,00").
     */
    private static void agregarItem(StringBuilder ticket, VentaDetalle item, String moneda) {
        String nombre = item.getProducto() != null ? textoONada(item.getProducto().getNombre()) : "Producto";
        agregarLinea(ticket, String.format("%-3d %-25s %12s",
            item.getCantidad(), cortar(nombre, 25), importe(moneda, item.getSubtotal())));
        if (item.getCantidad() > 1 && item.getPrecioUnitario() != null) {
            agregarLinea(ticket, "    " + item.getCantidad() + " x " + importe(moneda, item.getPrecioUnitario()));
        }
    }

    /**
     * Una venta ya guardada muestra el total registrado, así una reimpresión coincide con la
     * base. Una venta sin guardar (vista previa) muestra el total calculado.
     */
    private static BigDecimal totalAMostrar(Venta venta) {
        if (venta.getId() != null && venta.getTotalVenta() != null) {
            return venta.getTotalVenta();
        }
        return venta.getTotalFinal();
    }

    private static void agregarLinea(StringBuilder ticket, String linea) {
        ticket.append(linea).append('\n');
    }

    /** Agrega la línea centrada solo si el valor tiene texto (dirección, teléfono y pie son opcionales). */
    private static void agregarSiTieneTexto(StringBuilder ticket, String prefijo, String valor) {
        if (valor == null || valor.isBlank()) return;
        agregarLinea(ticket, centrar(prefijo + valor.trim()));
    }

    private static String separador() {
        return "-".repeat(ANCHO);
    }

    /** Centra el texto en el ancho del ticket; si no entra, lo corta. */
    private static String centrar(String texto) {
        texto = textoONada(texto);
        if (texto.length() >= ANCHO) return texto.substring(0, ANCHO);
        int espacios = (ANCHO - texto.length()) / 2;
        return " ".repeat(espacios) + texto;
    }

    /** "Etiqueta ......... monto", con el monto pegado al borde derecho. */
    private static String montoALaDerecha(String etiqueta, String monto) {
        int espacios = Math.max(1, ANCHO - etiqueta.length() - monto.length());
        return etiqueta + " ".repeat(espacios) + monto;
    }

    /** Importe con símbolo, separador de miles y dos decimales; null cuenta como cero. */
    private static String importe(String moneda, BigDecimal valor) {
        return moneda + String.format("%,.2f", ceroSiFalta(valor));
    }

    private static String cortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    /** "TRANSFERENCIA_QR" pasa a "Transferencia qr". */
    private static String nombreLegible(String codigo) {
        String texto = textoONada(codigo).replace('_', ' ').toLowerCase();
        if (texto.isEmpty()) return texto;
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    /** Para no imprimir la palabra "null". */
    private static String textoONada(String texto) {
        return texto != null ? texto : "";
    }

    private static BigDecimal ceroSiFalta(BigDecimal valor) {
        return valor != null ? valor : BigDecimal.ZERO;
    }
}
