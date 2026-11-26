package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.dao.ReporteDAO;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.model.Usuario;
import com.kiosco.util.CsvUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Los reportes: números para que el dueño vea cómo anda el negocio.
// Ejemplo: ventasPorDia(1/11, 23/11, admin) → [1/11: $45.000 en 38 ventas, 2/11: ...].
//
// Mapa del archivo:
// - Ventas: ventasPorDia, ventasPorVendedor, ventasPorCategoria, ventasPorProducto,
//   ventasPorFormaPago. No cuentan las ventas anuladas.
// - Caja: resumenCajaPorTurno (lo que debía haber, lo contado y la diferencia).
// - Fiado: topMorosos (los que más deben) y fiadoAging (cuánto hace que deben).
// - exportar / registrarImpresion: guardar a un archivo o imprimir, y dejarlo en Logs.
//
// Todos piden el permiso REPORTES_VER (lo tiene el administrador, no la vendedora).
// Solo lee, no cambia nada. Las consultas las hace ReporteDAO; lo muestra ReportesFrame.
//
// Quién lo usa:
//   - pantallas: ExportacionFrame, ReporteStockFrame, ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteService {

    // Hace las consultas de sumas y conteos.
    private final ReporteDAO reporteDAO;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;
    // Para dejar en Logs cada exportación e impresión.
    private final AuditoriaService auditoriaService;

    // Crea el service con sus ayudantes.
    public ReporteService() {
        this.reporteDAO = new ReporteDAO();
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
    }

    // Si el usuario no tiene REPORTES_VER, corta con un error. Los reportes muestran las ventas, la
    // caja y las deudas de todo el negocio: no son para la venta del día a día.
    private void exigirVerReportes(Usuario usuario) {
        usuarioService.exigirPermiso(usuario, Permisos.REPORTES_VER,
            "No tiene permiso para ver reportes.");
    }

    // Cuánto se vendió cada día, y cuántas ventas. Ejemplo: 2/11 → $52.300 en 41 ventas.
    // 1) Permiso. 2) Fechas válidas. 3) Consulta.
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorDia(desde, hasta);
    }

    // Cuánto vendió cada vendedor, del que más al que menos. Ejemplo: rocio → $380.000.
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorVendedor(desde, hasta);
    }

    // Cuánto se vendió de cada categoría. Ejemplo: Bebidas → $210.000. Sin categoría → "Sin categoría".
    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorCategoria(desde, hasta);
    }

    // Los productos que más plata dejaron (los primeros "limit"; si no se dice, 50).
    // Ejemplo: ventasPorProducto(1/11, 23/11, 10, admin) → los 10 primeros.
    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        // Sin límite o inválido: 50.
        int lim = (limit == null || limit <= 0) ? 50 : limit;
        return reporteDAO.ventasPorProducto(desde, hasta, lim);
    }

    // Cuánto se cobró con cada forma de pago. Ejemplo: Efectivo → $300.000, Transferencia → $90.000.
    // Una venta pagada con dos formas suma a las dos.
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorFormaPago(desde, hasta);
    }

    // Un renglón por turno de caja: lo que debía haber, lo que se contó y la diferencia.
    // Ejemplo: turno del 2/11 a la mañana → esperado $25.000, contado $24.900, diferencia -$100.
    // Las fechas llevan hora porque un día puede tener varios turnos; cuenta la hora de apertura.
    // 1) Permiso. 2) Fechas válidas. 3) Consulta.
    public List<ReporteCajaTurnoItem> resumenCajaPorTurno(LocalDateTime desde, LocalDateTime hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha/hora desde y hasta");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'");
        }
        return reporteDAO.resumenCajaPorTurno(desde, hasta);
    }

    // Los clientes que más deben, de mayor a menor (los primeros "limit"; si no se dice, 20).
    // Ejemplo: [Ana Pérez $12.000, Juan Gómez $8.500, ...]. Es la deuda de hoy, sin fechas.
    public List<ReporteMorosoItem> topMorosos(Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        // Sin límite o inválido: 20.
        int lim = (limit == null || limit <= 0) ? 20 : limit;
        return reporteDAO.topMorosos(lim);
    }

    // Cuánto hace que deben (en inglés, "aging"): la deuda que todavía no venció y la vencida
    // hace 1-30, 31-60, 61-90 y más de 90 días. Ejemplo: "61-90 días → $15.000".
    public List<ReporteVentaItem> fiadoAging(Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        return reporteDAO.fiadoAging();
    }

    // Si no tiene permiso para exportar (REPORTES_EXPORTAR), corta con un error. La pantalla lo
    // pregunta antes de abrir la ventana para elegir el archivo, así no lo elige en vano.
    public void exigirExportar(Usuario usuario) {
        usuarioService.exigirPermiso(usuario, Permisos.REPORTES_EXPORTAR,
            "No tiene permiso para exportar reportes.");
    }

    // Guarda un reporte en un archivo y lo deja en Logs.
    // Ejemplo: detalle "Reporte de Ventas - Por día | 31 fila(s)" → Logs: "... | Archivo: ventas.csv".
    // 1) Permiso REPORTES_EXPORTAR (exportar saca datos del sistema).
    // 2) Escribe el archivo: un .csv con CsvUtil (para que Excel muestre las tildes); otro, texto común.
    // 3) Logs. Si no se pudo escribir el archivo, sale un error y no se anota.
    public void exportar(Usuario usuario, AccionAuditoria accion, String detalle,
                         Path destino, String contenido) throws IOException {
        // 1) Permiso.
        exigirExportar(usuario);
        // 2) Escribir.
        if (destino.toString().toLowerCase().endsWith(".csv")) {
            CsvUtil.escribir(destino, contenido);
        } else {
            Files.writeString(destino, contenido, StandardCharsets.UTF_8);
        }
        // 3) Logs.
        auditoriaService.registrarAccion(usuario, accion, "reportes",
            detalle + " | Archivo: " + destino.getFileName());
    }

    // Deja en Logs que se imprimió un reporte (imprimir también saca datos, en papel).
    // Ejemplo: "Reporte de Caja | 12 fila(s)". No pide otro permiso: quien lo ve, lo puede imprimir.
    public void registrarImpresion(Usuario usuario, String detalle) {
        auditoriaService.registrarAccion(usuario, AccionAuditoria.IMPRIMIR_REPORTE, "reportes", detalle);
    }

    // Las dos fechas son obligatorias y "hasta" no puede ser antes que "desde".
    // Ejemplo: desde 20/11, hasta 10/11 → "El rango es inválido...".
    private void validarRangoFechas(LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha desde y hasta");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'");
        }
    }
}
