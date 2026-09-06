package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import javax.persistence.EntityManager;

import org.hibernate.JDBCException;
import org.hibernate.Session;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.util.HibernateUtil;

/**
 * ReporteDAO — SQL nativo (agregaciones complejas) corrido por el EntityManager.
 *
 * Decisión Fase 4: los reportes conservan su SQL nativo Y su mapeo JDBC EXACTO
 * (rs.getBigDecimal/getInt/getDate...). Lo único que cambió respecto de la versión
 * anterior es la fuente de la Connection: sale del EntityManager (Hibernate/HikariCP)
 * vía Session.doReturningWork, no de DatabaseConnection. Así los números de cada
 * reporte quedan garantizados idénticos (no se re-deriva ningún tipo).
 */
public class ReporteDAO {

    @FunctionalInterface
    private interface SqlWork<T> {
        T execute(Connection conn) throws SQLException;
    }

    /**
     * Corre trabajo JDBC sobre la Connection del EntityManager (no la cierra: la
     * gestiona Hibernate). Re-lanza la SQLException ORIGINAL —Hibernate la envuelve
     * como JDBCException, y getSQLException() la devuelve intacta (mensaje/SQLState/
     * causa)— para conservar el contrato throws SQLException y no perder el error.
     */
    private <T> T conEm(SqlWork<T> work) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.unwrap(Session.class).doReturningWork(work::execute);
        } catch (JDBCException e) {
            throw e.getSQLException();
        } finally {
            em.close();
        }
    }

    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT DATE(v.fecha_venta) as dia, COALESCE(SUM(v.total_venta),0) as total, COUNT(*) as cantidad "
                + "FROM ventas v "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND DATE(v.fecha_venta) BETWEEN ? AND ? "
                + "GROUP BY DATE(v.fecha_venta) "
                + "ORDER BY dia";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        String label = rs.getDate("dia").toString();
                        BigDecimal total = rs.getBigDecimal("total");
                        int cantidad = rs.getInt("cantidad");
                        items.add(new ReporteVentaItem(label, total, cantidad));
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT CONCAT(u.nombre, ' ', COALESCE(u.apellido,'')) as vendedor, "
                + "COALESCE(SUM(v.total_venta),0) as total, COUNT(*) as cantidad "
                + "FROM ventas v INNER JOIN usuarios u ON u.id = v.usuario_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND DATE(v.fecha_venta) BETWEEN ? AND ? "
                + "GROUP BY vendedor "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        items.add(new ReporteVentaItem(
                                rs.getString("vendedor").trim(),
                                rs.getBigDecimal("total"),
                                rs.getInt("cantidad")
                        ));
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT c.nombre as categoria, COALESCE(SUM(d.subtotal),0) as total, COALESCE(SUM(d.cantidad),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "LEFT JOIN categorias c ON c.id = p.categoria_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND DATE(v.fecha_venta) BETWEEN ? AND ? "
                + "GROUP BY categoria "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        String categoria = rs.getString("categoria");
                        if (categoria == null || categoria.trim().isEmpty()) {
                            categoria = "Sin categoría";
                        }
                        items.add(new ReporteVentaItem(
                                categoria,
                                rs.getBigDecimal("total"),
                                rs.getInt("cantidad")
                        ));
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, int limit) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT p.nombre as producto, COALESCE(SUM(d.subtotal),0) as total, COALESCE(SUM(d.cantidad),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND DATE(v.fecha_venta) BETWEEN ? AND ? "
                + "GROUP BY p.id, p.nombre "
                + "ORDER BY total DESC "
                + "LIMIT ?";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta));
                pstmt.setInt(3, limit);
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        items.add(new ReporteVentaItem(
                                rs.getString("producto"),
                                rs.getBigDecimal("total"),
                                rs.getInt("cantidad")
                        ));
                    }
                }
            }
            return items;
        });
    }

    /** Ventas agrupadas por forma de pago (sobre venta_pagos), excluyendo anuladas. */
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT vp.forma_pago as forma, COALESCE(SUM(vp.monto),0) as total, COUNT(*) as cantidad "
                + "FROM venta_pagos vp "
                + "INNER JOIN ventas v ON v.id = vp.venta_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND DATE(v.fecha_venta) BETWEEN ? AND ? "
                + "GROUP BY vp.forma_pago "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta));
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        String forma = rs.getString("forma");
                        items.add(new ReporteVentaItem(
                                forma != null ? forma : "(sin forma)",
                                rs.getBigDecimal("total"),
                                rs.getInt("cantidad")
                        ));
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteCajaTurnoItem> resumenCajaPorTurno(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT t.id as turno_id, "
                + "CONCAT(u.nombre, ' ', COALESCE(u.apellido,'')) as operador, "
                + "t.fecha_apertura, t.fecha_cierre, t.monto_apertura, t.monto_cierre, "
                + "COALESCE(SUM(CASE WHEN m.tipo_movimiento = '" + TipoMovimientoCaja.VENTA_EFECTIVO + "' THEN m.monto ELSE 0 END),0) as ventas_efectivo, "
                + "COALESCE(SUM(CASE WHEN m.tipo_movimiento = '" + TipoMovimientoCaja.INGRESO + "' THEN m.monto ELSE 0 END),0) as ingresos, "
                // Egresos: los TRES tipos que sacan plata del cajón, igual que
                // CajaMovimientoDAO.sumarEgresosPorTurno. Antes contaba solo RETIRO, y como
                // en la práctica los egresos se registran como EGRESO y PAGO_PROVEEDOR, el
                // reporte los ignoraba por completo y el "esperado" salía inflado.
                + "COALESCE(SUM(CASE WHEN m.tipo_movimiento IN ('"
                + TipoMovimientoCaja.RETIRO + "','"
                + TipoMovimientoCaja.EGRESO + "','"
                + TipoMovimientoCaja.PAGO_PROVEEDOR + "') THEN m.monto ELSE 0 END),0) as retiros "
                + "FROM caja_turnos t "
                + "INNER JOIN usuarios u ON u.id = t.usuario_id "
                + "LEFT JOIN caja_movimientos m ON m.caja_turno_id = t.id "
                + "WHERE t.fecha_apertura BETWEEN ? AND ? "
                + "GROUP BY t.id, operador, t.fecha_apertura, t.fecha_cierre, t.monto_apertura, t.monto_cierre "
                + "ORDER BY t.fecha_apertura DESC";

        return conEm(conn -> {
            List<ReporteCajaTurnoItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setTimestamp(1, Timestamp.valueOf(desde));
                pstmt.setTimestamp(2, Timestamp.valueOf(hasta));
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        ReporteCajaTurnoItem it = new ReporteCajaTurnoItem();
                        it.setTurnoId(rs.getInt("turno_id"));
                        it.setOperador(rs.getString("operador").trim());

                        Timestamp ap = rs.getTimestamp("fecha_apertura");
                        if (ap != null) it.setApertura(ap.toLocalDateTime());

                        Timestamp ci = rs.getTimestamp("fecha_cierre");
                        if (ci != null) it.setCierre(ci.toLocalDateTime());

                        it.setMontoApertura(rs.getBigDecimal("monto_apertura"));
                        it.setMontoCierre(rs.getBigDecimal("monto_cierre"));
                        it.setVentasEfectivo(rs.getBigDecimal("ventas_efectivo"));
                        it.setIngresos(rs.getBigDecimal("ingresos"));
                        it.setRetiros(rs.getBigDecimal("retiros"));

                        BigDecimal aperturaMonto = it.getMontoApertura() != null ? it.getMontoApertura() : BigDecimal.ZERO;
                        BigDecimal cierreMonto = it.getMontoCierre() != null ? it.getMontoCierre() : BigDecimal.ZERO;
                        BigDecimal ventasEf = it.getVentasEfectivo() != null ? it.getVentasEfectivo() : BigDecimal.ZERO;
                        BigDecimal ingresos = it.getIngresos() != null ? it.getIngresos() : BigDecimal.ZERO;
                        BigDecimal retiros = it.getRetiros() != null ? it.getRetiros() : BigDecimal.ZERO;

                        // MISMA fórmula que CajaService.calcularEfectivoEsperado, que es la
                        // fuente única desde §5.2:
                        //   apertura + (VENTA_EFECTIVO + INGRESO) − (RETIRO + EGRESO + PAGO_PROVEEDOR)
                        // Era la TERCERA definición del mismo número en el sistema (las otras
                        // dos: CajaService y CajaTurno.getMontoEsperado). Acá los egresos
                        // salían de una columna que solo contaba RETIRO.
                        BigDecimal esperado = aperturaMonto.add(ventasEf).add(ingresos).subtract(retiros);
                        it.setDiferencia(cierreMonto.subtract(esperado));

                        items.add(it);
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteMorosoItem> topMorosos(int limit) throws SQLException {
        // FIX: cuentas_corrientes no tiene columna cliente_nombre; el nombre viene por
        // el FK cliente_id → clientes (mismo patrón que ventasPorVendedor con usuarios).
        String sql = "SELECT cc.id as cuenta_id, "
                + "TRIM(CONCAT(c.nombre, ' ', COALESCE(c.apellido,''))) as cliente, "
                + "cc.saldo_deuda, cc.fecha_vencimiento, "
                + "CASE WHEN cc.fecha_vencimiento IS NULL THEN NULL ELSE DATEDIFF(CURDATE(), cc.fecha_vencimiento) END as dias_vencidos "
                + "FROM cuentas_corrientes cc "
                + "JOIN clientes c ON c.id = cc.cliente_id "
                + "WHERE cc.activa = true AND cc.saldo_deuda > 0 "
                + "ORDER BY cc.saldo_deuda DESC "
                + "LIMIT ?";

        return conEm(conn -> {
            List<ReporteMorosoItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, limit);
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        ReporteMorosoItem it = new ReporteMorosoItem();
                        it.setCuentaId(rs.getInt("cuenta_id"));
                        it.setCliente(rs.getString("cliente"));
                        it.setSaldoDeuda(rs.getBigDecimal("saldo_deuda"));

                        Date fv = rs.getDate("fecha_vencimiento");
                        if (fv != null) {
                            it.setFechaVencimiento(fv.toLocalDate());
                        }

                        int dv = rs.getInt("dias_vencidos");
                        if (!rs.wasNull()) {
                            it.setDiasVencidos(dv);
                        }

                        items.add(it);
                    }
                }
            }
            return items;
        });
    }

    public List<ReporteVentaItem> fiadoAging() throws SQLException {
        // Buckets: 0-30, 31-60, 61-90, >90
        String sql = "SELECT bucket, COALESCE(SUM(saldo_deuda),0) as total, COUNT(*) as cantidad FROM ( "
                + "SELECT saldo_deuda, "
                + "CASE "
                + " WHEN fecha_vencimiento IS NULL THEN 'SIN_VENCIMIENTO' "
                + " WHEN DATEDIFF(CURDATE(), fecha_vencimiento) <= 0 THEN 'NO_VENCIDA' "
                + " WHEN DATEDIFF(CURDATE(), fecha_vencimiento) BETWEEN 1 AND 30 THEN '1-30' "
                + " WHEN DATEDIFF(CURDATE(), fecha_vencimiento) BETWEEN 31 AND 60 THEN '31-60' "
                + " WHEN DATEDIFF(CURDATE(), fecha_vencimiento) BETWEEN 61 AND 90 THEN '61-90' "
                + " ELSE '90+' END as bucket "
                + "FROM cuentas_corrientes WHERE activa = true AND saldo_deuda > 0 "
                + ") t GROUP BY bucket ORDER BY bucket";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    items.add(new ReporteVentaItem(
                            rs.getString("bucket"),
                            rs.getBigDecimal("total"),
                            rs.getInt("cantidad")
                    ));
                }
            }
            return items;
        });
    }
}
