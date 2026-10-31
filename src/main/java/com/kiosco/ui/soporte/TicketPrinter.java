package com.kiosco.ui.soporte;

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
 * Impresión del ticket de venta en impresora térmica de 80 mm (impresión directa, sin
 * Jasper). buildTicket() arma el texto (se puede probar sin impresora) a partir de la
 * Venta y los datos del negocio de ConfiguracionService; imprimir() lo manda a la
 * impresora por defecto con PrinterJob.
 * <p>
 * El ticket es texto plano en letra de ancho fijo (Monospaced), lo que permite alinear
 * columnas y montos con espacios. Se arma en este orden: encabezado del negocio (nombre,
 * dirección y teléfono tomados de la configuración), datos de la venta (número, fecha,
 * vendedor, cliente), ítems, descuento si hubo, total, pagos con el vuelto y pie.
 * Separar "armar el texto" de "imprimir" permite probar el contenido sin impresora y
 * mostrar una vista previa en pantalla con el mismo texto que saldrá en papel.
 * <p>
 * Los importes son {@code BigDecimal} (números decimales exactos, sin los errores de
 * redondeo de {@code double}), necesarios para dinero. Esta clase sólo lee: no modifica la
 * venta ni la base. El ancho y la fuente pueden requerir ajuste fino según la impresora real.
 */
public final class TicketPrinter {

    private static final int WIDTH = 42; // columnas que entran en ~80 mm con fuente Monospaced 9
    private static final Font FONT = new Font("Monospaced", Font.PLAIN, 9);
    private static final int LINE_H = 11; // alto de cada renglón, en puntos de impresión (1 punto = 1/72 de pulgada)
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TicketPrinter() {}

    // ── Construcción del texto (sin dependencia de impresora) ─────────────────

    /**
     * Arma el texto completo del ticket: encabezado del negocio, datos de la venta, ítems, descuento, total, pagos con vuelto y pie.
     * <p>
     * Detalles que conviene saber:
     * <ul>
     *   <li>Los datos del negocio y el símbolo de moneda se leen de la configuración, con
     *       valores por defecto si faltan ("KIOSCO", "$"); dirección, teléfono y pie se
     *       omiten si están vacíos.</li>
     *   <li>Si la venta aún no tiene fecha se usa la actual.</li>
     *   <li>El nombre del producto se corta a 25 caracteres para que la línea entre en el
     *       ancho del papel.</li>
     *   <li>El vuelto es lo pagado menos el total, y se imprime sólo si llega a un
     *       centavo: así un redondeo mínimo no genera un "Vuelto: $0,00".</li>
     * </ul>
     *
     * @param venta   venta a imprimir, con sus detalles y pagos cargados
     * @param usuario vendedor que la realizó; si es null no se imprime la línea del vendedor
     * @return el ticket completo, con saltos de línea
     */
    public static String buildTicket(Venta venta, Usuario usuario) {
        ConfiguracionService cfg = new ConfiguracionService();
        String moneda = cfg.getString("moneda_simbolo", "$");
        StringBuilder sb = new StringBuilder();

        // 1) Encabezado del negocio (se lee de la configuración)
        sb.append(center(cfg.getString("nombre_negocio", "KIOSCO"))).append('\n');
        appendIfPresent(sb, cfg.getString("direccion", ""), true, null);
        appendIfPresent(sb, cfg.getString("telefono", ""), true, "Tel: ");
        sb.append(sep()).append('\n');

        // 2) Datos de la venta
        sb.append("Ticket: ").append(nz(venta.getNumeroVenta())).append('\n');
        LocalDateTime f = venta.getFechaVenta() != null ? venta.getFechaVenta() : LocalDateTime.now();
        sb.append("Fecha:  ").append(f.format(DTF)).append('\n');
        if (usuario != null) sb.append("Vendedor: ").append(nz(usuario.getNombreCompleto())).append('\n');
        if (venta.getCliente() != null) {
            sb.append("Cliente: ").append(nz(venta.getClienteNombre())).append('\n');
        }
        sb.append(sep()).append('\n');

        // 3) Ítems: cantidad, descripción (truncada) y subtotal alineado a la derecha;
        //    con más de una unidad, una línea más con el precio unitario
        sb.append(String.format("%-3s %-25s %12s", "Cnt", "Descripcion", "Subtotal")).append('\n');
        for (VentaDetalle d : venta.getDetalles()) {
            String nom = (d.getProducto() != null) ? nz(d.getProducto().getNombre()) : "Producto";
            sb.append(String.format("%-3d %-25s %12s",
                    d.getCantidad(), trunc(nom, 25), money(moneda, d.getSubtotal()))).append('\n');
            // Con 2 o más unidades, abajo va el precio de cada una ("2 x $500,00").
            if (d.getCantidad() > 1 && d.getPrecioUnitario() != null) {
                sb.append("    ").append(d.getCantidad()).append(" x ")
                  .append(money(moneda, d.getPrecioUnitario())).append('\n');
            }
        }
        sb.append(sep()).append('\n');

        // 4) Descuento (si hay) entre el subtotal de ítems y el total
        if (venta.getDescuento() != null && venta.getDescuento().compareTo(BigDecimal.ZERO) > 0) {
            sb.append(rightAmount("Descuento:", "-" + money(moneda, venta.getDescuento()))).append('\n');
        }

        // 5) Total
        BigDecimal totalTicket = totalTicket(venta);
        sb.append(rightAmount("TOTAL:", money(moneda, totalTicket))).append('\n');
        sb.append(sep()).append('\n');

        // 6) Pagos + vuelto: una línea por forma de pago (efectivo, tarjeta, etc.)
        for (Pago p : venta.getPagos()) {
            sb.append(rightAmount(cap(p.getFormaPago()) + ":", money(moneda, p.getMonto()))).append('\n');
        }
        BigDecimal vuelto = nzBig(venta.getTotalPagado()).subtract(nzBig(totalTicket));
        if (vuelto.compareTo(new BigDecimal("0.01")) >= 0) {
            sb.append(rightAmount("Vuelto:", money(moneda, vuelto))).append('\n');
        }
        sb.append(sep()).append('\n');

        // 7) Pie (texto configurable del negocio + agradecimiento)
        appendIfPresent(sb, cfg.getString("ticket_pie", ""), true, null);
        sb.append(center("Gracias por su compra!")).append('\n');

        return sb.toString();
    }

    // ── Impresión a tickera 80mm ──────────────────────────────────────────────

    /**
     * Arma el ticket de la venta y lo imprime en la impresora por defecto, sin diálogo.
     *
     * @throws PrinterException si no hay impresora disponible o falla el trabajo de impresión
     */
    public static void imprimir(Venta venta, Usuario usuario) throws PrinterException {
        imprimirTexto(buildTicket(venta, usuario));
    }

    /**
     * Imprime un texto de ticket ya armado (lo usa el preview en pantalla).
     * <p>
     * Define una página de 80 mm de ancho con un alto que depende de la cantidad de líneas
     * (el rollo térmico no tiene un tamaño de hoja fijo) y márgenes de 2 mm. Dibuja el texto
     * renglón por renglón; todo entra en una única página.
     *
     * @param texto ticket completo, con saltos de línea
     * @throws PrinterException si no hay impresora o falla la impresión
     */
    public static void imprimirTexto(String texto) throws PrinterException {
        final String[] lineas = texto.split("\n", -1);

        PrinterJob job = PrinterJob.getPrinterJob();

        PageFormat pf = job.defaultPage();
        Paper paper = new Paper();
        double w = mm(80);
        double h = mm(8) + lineas.length * LINE_H + mm(12); // alto según cantidad de líneas (más margen arriba y abajo)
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

    /** Convierte milímetros a puntos de impresión (25,4 mm por pulgada, 72 puntos por pulgada). */
    private static double mm(double mm) { return mm / 25.4 * 72.0; }

    private static String sep() { return "-".repeat(WIDTH); }

    /** Centra el texto en el ancho del ticket; si no entra lo corta. */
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

    /** Importe con símbolo, separador de miles y dos decimales; un valor null se trata como cero. */
    private static String money(String moneda, BigDecimal v) {
        return moneda + String.format("%,.2f", nzBig(v));
    }

    /**
     * Total que se imprime. Si la venta ya está guardada (tiene id) se usa el total que quedó
     * registrado, para que el ticket coincida con lo que figura en la base aunque se
     * reimprima más tarde. Si todavía no se guardó (por ejemplo, vista previa antes de
     * confirmar) se calcula con {@code getTotalFinal()}.
     */
    private static BigDecimal totalTicket(Venta venta) {
        if (venta != null && venta.getId() != null && venta.getTotalVenta() != null) {
            return venta.getTotalVenta();
        }
        return venta != null ? venta.getTotalFinal() : BigDecimal.ZERO;
    }

    /** Corta el texto a {@code max} caracteres. */
    private static String trunc(String s, int max) {
        s = nz(s);
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** Convierte un código como {@code TARJETA_DEBITO} en un texto legible: "Tarjeta debito". */
    private static String cap(String s) {
        s = nz(s).replace('_', ' ').toLowerCase();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Agrega una línea (con prefijo opcional) sólo si el valor tiene contenido. */
    private static void appendIfPresent(StringBuilder sb, String value, boolean centered, String prefix) {
        if (value == null || value.isBlank()) return;
        String line = (prefix != null ? prefix : "") + value.trim();
        sb.append(centered ? center(line) : line).append('\n');
    }

    // "nz" = no nulo: devuelve vacío o cero en lugar de null, para no imprimir "null".
    private static String nz(String s) { return s != null ? s : ""; }
    private static BigDecimal nzBig(BigDecimal b) { return b != null ? b : BigDecimal.ZERO; }
}
