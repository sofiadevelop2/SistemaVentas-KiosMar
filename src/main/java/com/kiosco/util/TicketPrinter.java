package com.kiosco.util;

import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import com.kiosco.model.Pago;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaDetalle;
import com.kiosco.service.ConfiguracionService;

/**
 * Impresión de ticket de venta para impresora térmica 80mm (impresión directa,
 * sin Jasper). buildTicket() arma el texto (testeable sin impresora);
 * imprimir() lo manda a la impresora por defecto con PrinterJob.
 *
 * El ancho/fuente puede necesitar ajuste fino contra la tickera real.
 */
public final class TicketPrinter {

    private static final int WIDTH = 42; // columnas ~ 80mm con Monospaced 9
    private static final Font FONT = new Font("Monospaced", Font.PLAIN, 9);
    private static final int LINE_H = 11;
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TicketPrinter() {}

    // ── Construcción del texto (sin dependencia de impresora) ─────────────────

    public static String buildTicket(Venta venta, Usuario usuario) {
        ConfiguracionService cfg = new ConfiguracionService();
        String moneda = cfg.getString("moneda_simbolo", "$");
        StringBuilder sb = new StringBuilder();

        // Encabezado del negocio (desde configuracion)
        sb.append(center(cfg.getString("nombre_negocio", "KIOSCO"))).append('\n');
        appendIfPresent(sb, cfg.getString("direccion", ""), true, null);
        appendIfPresent(sb, cfg.getString("telefono", ""), true, "Tel: ");
        sb.append(sep()).append('\n');

        // Datos de la venta
        sb.append("Ticket: ").append(nz(venta.getNumeroVenta())).append('\n');
        LocalDateTime f = venta.getFechaVenta() != null ? venta.getFechaVenta() : LocalDateTime.now();
        sb.append("Fecha:  ").append(f.format(DTF)).append('\n');
        if (usuario != null) sb.append("Vendedor: ").append(nz(usuario.getNombreCompleto())).append('\n');
        if (venta.getCliente() != null) {
            sb.append("Cliente: ").append(nz(venta.getClienteNombre())).append('\n');
        }
        sb.append(sep()).append('\n');

        // Ítems
        sb.append(String.format("%-3s %-25s %12s", "Cnt", "Descripcion", "Subtotal")).append('\n');
        for (VentaDetalle d : venta.getDetalles()) {
            String nom = (d.getProducto() != null) ? nz(d.getProducto().getNombre()) : "Producto";
            sb.append(String.format("%-3d %-25s %12s",
                    d.getCantidad(), trunc(nom, 25), money(moneda, d.getSubtotal()))).append('\n');
        }
        sb.append(sep()).append('\n');

        // Descuento (si hay) entre el subtotal de ítems y el total
        if (venta.getDescuento() != null && venta.getDescuento().compareTo(BigDecimal.ZERO) > 0) {
            sb.append(rightAmount("Descuento:", "-" + money(moneda, venta.getDescuento()))).append('\n');
        }

        // Total
        BigDecimal totalTicket = totalTicket(venta);
        sb.append(rightAmount("TOTAL:", money(moneda, totalTicket))).append('\n');
        sb.append(sep()).append('\n');

        // Pagos + vuelto
        for (Pago p : venta.getPagos()) {
            sb.append(rightAmount(cap(p.getFormaPago()) + ":", money(moneda, p.getMonto()))).append('\n');
        }
        BigDecimal vuelto = nzBig(venta.getTotalPagado()).subtract(nzBig(totalTicket));
        if (vuelto.compareTo(new BigDecimal("0.01")) >= 0) {
            sb.append(rightAmount("Vuelto:", money(moneda, vuelto))).append('\n');
        }
        sb.append(sep()).append('\n');

        // Pie
        appendIfPresent(sb, cfg.getString("ticket_pie", ""), true, null);
        sb.append(center("Gracias por su compra!")).append('\n');

        return sb.toString();
    }

    // ── Impresión a tickera 80mm ──────────────────────────────────────────────

    public static void imprimir(Venta venta, Usuario usuario) throws PrinterException {
        imprimirTexto(buildTicket(venta, usuario));
    }

    /** Imprime un texto de ticket ya armado (lo usa el preview en pantalla). */
    public static void imprimirTexto(String texto) throws PrinterException {
        final String[] lineas = texto.split("\n", -1);

        PrinterJob job = PrinterJob.getPrinterJob();

        PageFormat pf = job.defaultPage();
        Paper paper = new Paper();
        double w = mm(80);
        double h = mm(8) + lineas.length * LINE_H + mm(12); // alto según cantidad de líneas
        paper.setSize(w, h);
        paper.setImageableArea(mm(2), mm(2), w - mm(4), h - mm(4));
        pf.setPaper(paper);

        job.setPrintable((Graphics g, PageFormat page, int pageIndex) -> {
            if (pageIndex > 0) return Printable.NO_SUCH_PAGE;
            Graphics2D g2 = (Graphics2D) g;
            g2.translate(page.getImageableX(), page.getImageableY());
            g2.setFont(FONT);
            int y = FONT.getSize();
            for (String l : lineas) {
                g2.drawString(l, 0, y);
                y += LINE_H;
            }
            return Printable.PAGE_EXISTS;
        }, pf);

        job.print(); // impresora por defecto, sin diálogo
    }

    // ── Helpers de formato ────────────────────────────────────────────────────

    private static double mm(double mm) { return mm / 25.4 * 72.0; }

    private static String sep() { return "-".repeat(WIDTH); }

    private static String center(String s) {
        s = nz(s);
        if (s.length() >= WIDTH) return s.substring(0, WIDTH);
        int pad = (WIDTH - s.length()) / 2;
        return " ".repeat(pad) + s;
    }

    /** Línea "etiqueta ...... monto" alineando el monto a la derecha (ancho WIDTH). */
    private static String rightAmount(String label, String amount) {
        int space = WIDTH - label.length() - amount.length();
        if (space < 1) space = 1;
        return label + " ".repeat(space) + amount;
    }

    private static String money(String moneda, BigDecimal v) {
        return moneda + String.format("%,.2f", nzBig(v));
    }

    private static BigDecimal totalTicket(Venta venta) {
        if (venta != null && venta.getId() != null && venta.getTotalVenta() != null) {
            return venta.getTotalVenta();
        }
        return venta != null ? venta.getTotalFinal() : BigDecimal.ZERO;
    }

    private static String trunc(String s, int max) {
        s = nz(s);
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String cap(String s) {
        s = nz(s).replace('_', ' ').toLowerCase();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void appendIfPresent(StringBuilder sb, String value, boolean centered, String prefix) {
        if (value == null || value.isBlank()) return;
        String line = (prefix != null ? prefix : "") + value.trim();
        sb.append(centered ? center(line) : line).append('\n');
    }

    private static String nz(String s) { return s != null ? s : ""; }
    private static BigDecimal nzBig(BigDecimal b) { return b != null ? b : BigDecimal.ZERO; }
}
