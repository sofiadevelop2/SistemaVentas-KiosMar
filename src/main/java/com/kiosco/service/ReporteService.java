package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.ReporteDAO;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.model.Usuario;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class ReporteService {

    private final ReporteDAO reporteDAO;
    private final UsuarioService usuarioService;

    public ReporteService() {
        this.reporteDAO = new ReporteDAO();
        this.usuarioService = new UsuarioService();
    }

    /**
     * Exige REPORTES_VER. Los reportes agregan ventas, caja y deuda de clientes de todo
     * el negocio; no son parte de la operación diaria de venta. Lo tienen Administrador
     * y Encargado, no Vendedor.
     */
    private void exigirVerReportes(Usuario usuario) {
        if (!usuarioService.hasPermission(usuario, Permisos.REPORTES_VER)) {
            throw new SinPermisoException(Permisos.REPORTES_VER,
                "No tiene permiso para ver reportes.");
        }
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorDia(desde, hasta);
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorVendedor(desde, hasta);
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorCategoria(desde, hasta);
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        int lim = (limit == null || limit <= 0) ? 50 : limit;
        return reporteDAO.ventasPorProducto(desde, hasta, lim);
    }

    /**
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        validarRangoFechas(desde, hasta);
        return reporteDAO.ventasPorFormaPago(desde, hasta);
    }

    /**
     * Un renglon por turno de caja, con lo esperado, lo contado y la diferencia.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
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
     * Clientes ordenados por deuda, de mayor a menor.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteMorosoItem> topMorosos(Integer limit, Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        int lim = (limit == null || limit <= 0) ? 20 : limit;
        return reporteDAO.topMorosos(lim);
    }

    /**
     * Deuda de cuenta corriente agrupada por antiguedad.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso REPORTES_VER
     */
    public List<ReporteVentaItem> fiadoAging(Usuario usuario) throws SQLException {
        exigirVerReportes(usuario);
        return reporteDAO.fiadoAging();
    }

    private void validarRangoFechas(LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha desde y hasta");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'");
        }
    }
}
