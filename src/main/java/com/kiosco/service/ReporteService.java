package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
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

/**
 * Reportes de gestión: números para que el dueño entienda cómo anda el negocio.
 * <ul>
 *   <li>Ventas por día, vendedor, categoría, producto y forma de pago.</li>
 *   <li>Resumen de caja por turno (lo esperado, lo contado y la diferencia).</li>
 *   <li>Deuda de clientes: los mayores morosos y la antigüedad del fiado (ventas a cuenta
 *       corriente, es decir, "anotadas" para pagar después).</li>
 * </ul>
 *
 * <p>Todos los reportes exigen el permiso {@code REPORTES_VER}: si falta, se lanza
 * {@code SinPermisoException}. El control está en el service y no en la pantalla para que
 * valga desde cualquier lugar que lo invoque. Después de controlar permiso y rango de
 * fechas, la consulta la hace {@code ReporteDAO} (DAO = clase de acceso a datos). Este
 * service solo lee: no modifica ninguna tabla. Lo muestra {@code ReportesFrame}.</p>
 */
public class ReporteService {

    /** Ejecuta las consultas de agregación (sumas y conteos) sobre la base. */
    private final ReporteDAO reporteDAO;
    /** Verifica los permisos del usuario. */
    private final UsuarioService usuarioService;
    /** Deja constancia de cada exportación e impresión. */
    private final AuditoriaService auditoriaService;

    public ReporteService() {
        this.reporteDAO = new ReporteDAO();
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
    }

    /**
     * Corta la operación con {@code SinPermisoException} si el usuario no tiene
     * REPORTES_VER. Los reportes agregan ventas, caja y deuda de clientes de todo
     * el negocio y no son parte de la operación diaria de venta: los tienen
     * Administrador y Encargado, no Vendedor.
     */
    private void exigirVerReportes(Usuario usuario) {
        usuarioService.exigirPermiso(usuario, Permisos.REPORTES_VER,
            "No tiene permiso para ver reportes.");
    }

    /**
     * Total vendido y cantidad de ventas de cada día del rango (las ventas anuladas no se cuentan).
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si falta alguna fecha o "hasta" es anterior a "desde"
     */
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorDia(desde, hasta);
    }

    /**
     * Total vendido por cada vendedor (usuario que registró la venta) en el rango, del que
     * más vendió al que menos. No cuenta ventas anuladas.
     *
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si el rango de fechas es inválido
     */
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorVendedor(desde, hasta);
    }

    /**
     * Total vendido por categoría de producto en el rango; los productos sin categoría
     * se agrupan como "Sin categoría". No cuenta ventas anuladas.
     *
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si el rango de fechas es inválido
     */
    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorCategoria(desde, hasta);
    }

    /**
     * Los productos que más importe generaron en el rango (un "top N"). No cuenta ventas anuladas.
     *
     * @param limit cantidad de productos a mostrar; si es nulo o no es mayor a cero se usan 50
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si el rango de fechas es inválido
     */
    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        // Un límite ausente o inválido no falla: se usa el valor por defecto.
        int lim = (limit == null || limit <= 0) ? 50 : limit;
        return reporteDAO.ventasPorProducto(desde, hasta, lim);
    }

    /**
     * Total cobrado por cada forma de pago (efectivo, tarjeta, etc.) en el rango. Una venta
     * pagada con varias formas suma a cada una. No cuenta ventas anuladas.
     *
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si el rango de fechas es inválido
     */
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorFormaPago(desde, hasta);
    }

    /**
     * Un renglón por turno de caja, con lo esperado, lo contado y la diferencia (el arqueo:
     * comparar el efectivo que debería haber con el que realmente se contó al cerrar).
     * El rango se aplica a la fecha y hora de apertura del turno. Acá las fechas llevan
     * hora, porque un día puede tener varios turnos.
     *
     * @throws SinPermisoException      si el usuario no tiene el permiso REPORTES_VER
     * @throws IllegalArgumentException si falta alguna fecha o "hasta" es anterior a "desde"
     */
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

    /**
     * Clientes ordenados por deuda, de mayor a menor (los "morosos": los que más deben).
     * No depende de fechas: muestra la deuda actual.
     *
     * @param limit cantidad de clientes a mostrar; si es nulo o no es mayor a cero se usan 20
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteMorosoItem> topMorosos(Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        // Un límite ausente o inválido no falla: se usa el valor por defecto.
        int lim = (limit == null || limit <= 0) ? 20 : limit;
        return reporteDAO.topMorosos(lim);
    }

    /**
     * Deuda de cuenta corriente agrupada por antigüedad ("aging"): cuánto se debe sin
     * vencer y cuánto está vencido hace 1-30, 31-60, 61-90 o más de 90 días, para saber
     * qué tan atrasada está la cobranza.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> fiadoAging(Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        return reporteDAO.fiadoAging();
    }

    /**
     * Corta con {@code SinPermisoException} si el usuario no puede exportar. Las pantallas lo
     * llaman antes de abrir el selector de archivo, para no hacer elegir un destino en vano;
     * {@link #exportar} lo vuelve a exigir igual.
     */
    public void exigirExportar(Usuario usuario) {
        usuarioService.exigirPermiso(usuario, Permisos.REPORTES_EXPORTAR,
            "No tiene permiso para exportar reportes.");
    }

    /**
     * Guarda un reporte en un archivo y deja constancia en la auditoría: quién, qué reporte,
     * cuántas filas y con qué nombre de archivo. Exportar saca datos del negocio fuera del
     * sistema, por eso exige REPORTES_EXPORTAR acá y no solo en la pantalla.
     * <p>
     * Un {@code .csv} se escribe con {@code CsvUtil} (UTF-8 con BOM, para que Excel respete
     * las tildes); cualquier otro archivo, en UTF-8 sin BOM.
     *
     * @param accion  qué se exportó, para la auditoría (por ejemplo {@code EXPORTAR_REPORTE_CSV})
     * @param detalle descripción para la auditoría: "Reporte de Ventas - Por día | 31 fila(s)"
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_EXPORTAR
     * @throws IOException         si no se pudo escribir el archivo (en ese caso no se audita)
     */
    public void exportar(Usuario usuario, AccionAuditoria accion, String detalle,
                         Path destino, String contenido) throws IOException {
        exigirExportar(usuario);
        if (destino.toString().toLowerCase().endsWith(".csv")) {
            CsvUtil.escribir(destino, contenido);
        } else {
            Files.writeString(destino, contenido, StandardCharsets.UTF_8);
        }
        auditoriaService.registrarAccion(usuario, accion, "reportes",
            detalle + " | Archivo: " + destino.getFileName());
    }

    /**
     * Deja constancia de que se imprimió un reporte. Imprimir también saca los datos del
     * sistema (en papel), así que se registra igual que una exportación. No pide un permiso
     * aparte: quien puede ver el reporte lo puede imprimir, como hasta ahora.
     *
     * @param detalle qué se imprimió: "Reporte de Caja | 12 fila(s)"
     */
    public void registrarImpresion(Usuario usuario, String detalle) {
        auditoriaService.registrarAccion(usuario, AccionAuditoria.IMPRIMIR_REPORTE, "reportes", detalle);
    }

    /**
     * Valida un rango de días: ambas fechas son obligatorias y "hasta" no puede ser anterior
     * a "desde". Se hace acá para dar un mensaje claro antes de consultar la base.
     *
     * @throws IllegalArgumentException si no se cumple
     */
    private void validarRangoFechas(LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha desde y hasta");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'");
        }
    }
}
