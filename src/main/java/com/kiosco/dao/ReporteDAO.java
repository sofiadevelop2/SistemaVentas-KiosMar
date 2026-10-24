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
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;
import com.kiosco.infra.HibernateUtil;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los reportes: ventas
 * por día, vendedor, categoría, producto y forma de pago; resumen de caja por turno;
 * morosos (clientes que deben plata) y antigüedad del fiado.
 *
 * <ul>
 *   <li>Son consultas de agregación: juntan muchas filas en una sola con {@code SUM}
 *       (suma), {@code COUNT} (cuenta) y {@code GROUP BY} (agrupa). Por eso se escriben en
 *       SQL nativo y se leen con JDBC ({@code rs.getBigDecimal/getInt/getDate...}), en vez
 *       de pasar por entidades JPA.</li>
 *   <li>La {@code Connection} (conexión JDBC con la base) sale del EntityManager, que
 *       Hibernate obtiene del pool de conexiones HikariCP (conexiones abiertas que se
 *       reutilizan). Se accede con {@code Session.doReturningWork}.</li>
 *   <li>Son solo lecturas: no modifican ninguna tabla.</li>
 *   <li>Los importes se leen como {@code BigDecimal} (decimal exacto), para no perder
 *       centavos como pasaría con {@code double}.</li>
 *   <li>Las ventas anuladas ({@code EstadoVenta.ANULADA}) nunca se suman a los reportes
 *       de ventas.</li>
 *   <li>Lo consume {@code ReporteService}, que exige el permiso {@code REPORTES_VER}; este
 *       DAO no controla permisos. Los resultados se muestran en {@code ReportesFrame}.</li>
 * </ul>
 */
public class ReporteDAO {

    // ── Venta neta: una sola definición para todos los reportes de ventas ───────────────
    // "Lo vendido" es la mercadería: con su descuento y sin lo devuelto, y SIN el cobro de
    // deuda vieja que a veces viaja en la misma venta (eso es plata de una venta anterior, ya
    // contada cuando se fió). Es la misma cuenta que hace VentaService.devolverItem.

    /** Deuda vieja cobrada junto con cada venta (movimiento PAGO "Cobro deuda previa en Venta #…"). */
    private static final String JOIN_DEUDA_PREVIA =
        "LEFT JOIN (SELECT venta_id, SUM(monto) AS monto FROM cc_movimientos "
        + "WHERE tipo_movimiento = '" + TipoMovimientoCC.PAGO + "' AND venta_id IS NOT NULL "
        + "AND descripcion LIKE 'Cobro deuda previa en Venta #%' GROUP BY venta_id) dp ON dp.venta_id = v.id ";

    /** Importe neto de la venta: total guardado (ya descuenta devoluciones) menos la deuda vieja cobrada. */
    private static final String NETO_VENTA = "(v.total_venta - COALESCE(dp.monto, 0))";

    /**
     * Importe neto de un renglón: lo que se cobró por las unidades que no se devolvieron, con
     * la parte proporcional del descuento general de la venta.
     */
    private static final String NETO_RENGLON =
        "(d.subtotal * (d.cantidad - d.cantidad_devuelta) / d.cantidad "
        + "* CASE WHEN v.descuento > 0 THEN 1 - v.descuento / NULLIF((SELECT SUM(x.subtotal) "
        + "FROM venta_detalles x WHERE x.venta_id = v.id), 0) ELSE 1 END)";

    /** Unidades vendidas netas de devoluciones. */
    private static final String UNIDADES_RENGLON = "(d.cantidad - d.cantidad_devuelta)";

    /**
     * Bloque de trabajo JDBC que recibe la conexión y devuelve un resultado. Permite
     * escribir cada reporte como una lambda y que {@link #conEm} se ocupe del
     * EntityManager.
     */
    @FunctionalInterface
    private interface SqlWork<T> {
        T execute(Connection conn) throws SQLException;
    }

    /**
     * Corre trabajo JDBC sobre la Connection del EntityManager (no la cierra: la
     * gestiona Hibernate). Re-lanza la SQLException ORIGINAL (Hibernate la envuelve
     * como JDBCException, y getSQLException() la devuelve intacta con mensaje, SQLState
     * y causa) para no perder el detalle del error.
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

    /**
     * Total vendido y cantidad de ventas por día en el rango, sin contar las anuladas.
     * Una fila por cada día que tuvo ventas, ordenadas por fecha; los días sin ventas no
     * aparecen. La etiqueta de cada fila es la fecha ({@code AAAA-MM-DD}) y la cantidad es
     * el número de ventas (no de unidades).
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive (se compara solo la fecha, sin la hora)
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        // Rango de fechas como ">= desde AND < hasta+1" y no "DATE(fecha) BETWEEN": envolver la
        // columna en DATE() impide usar el índice por fecha y obliga a recorrer todas las
        // ventas de la historia (con 3 años de datos, un reporte de un año tardaba 2 s).
        // Las otras consultas por rango de este DAO usan la misma forma.
        String sql = "SELECT DATE(v.fecha_venta) as dia, ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ? AND v.fecha_venta < ? "
                + "GROUP BY DATE(v.fecha_venta) "
                + "ORDER BY dia";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta.plusDays(1))); // hasta inclusive: "< día siguiente"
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

    /**
     * Total vendido y cantidad de ventas por vendedor (el usuario que registró la venta) en
     * el rango, sin contar las anuladas. Ordenado del que más vendió al que menos. La
     * etiqueta es "nombre apellido". Se agrupa por ese texto, así que dos usuarios con el
     * mismo nombre y apellido se sumarían en una sola fila.
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT CONCAT(u.nombre, ' ', COALESCE(u.apellido,'')) as vendedor, "
                + "ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v INNER JOIN usuarios u ON u.id = v.usuario_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ? AND v.fecha_venta < ? "
                + "GROUP BY vendedor "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta.plusDays(1))); // hasta inclusive: "< día siguiente"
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

    /**
     * Total vendido por categoría de producto en el rango, sin contar ventas anuladas.
     * Parte de las líneas de venta ({@code venta_detalles}); el total es la suma de los
     * subtotales de las líneas y la cantidad es la suma de unidades vendidas. Los productos
     * sin categoría se agrupan bajo la etiqueta "Sin categoría" (por eso el
     * {@code LEFT JOIN} con categorías: un {@code INNER JOIN} los dejaría afuera).
     * Ordenado de mayor a menor total.
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT c.nombre as categoria, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "LEFT JOIN categorias c ON c.id = p.categoria_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ? AND v.fecha_venta < ? "
                + "GROUP BY categoria "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta.plusDays(1))); // hasta inclusive: "< día siguiente"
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

    /**
     * Los {@code limit} productos más vendidos del rango, sin contar ventas anuladas.
     * "Más vendido" se mide por importe (suma de subtotales), no por unidades; la cantidad
     * de cada fila sí son las unidades. Se agrupa por id de producto además del nombre,
     * para que dos productos con el mismo nombre no se mezclen.
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive
     * @param limit cantidad máxima de productos a devolver (el "top N")
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, int limit) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        String sql = "SELECT p.nombre as producto, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ? AND v.fecha_venta < ? "
                + "GROUP BY p.id, p.nombre "
                + "ORDER BY total DESC "
                + "LIMIT ?";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta.plusDays(1))); // hasta inclusive: "< día siguiente"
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

    /**
     * Ventas agrupadas por forma de pago (sobre venta_pagos), excluyendo anuladas.
     * Se parte de los pagos y no de las ventas porque una misma venta puede pagarse con
     * varias formas (por ejemplo, parte en efectivo y parte con tarjeta): cada pago suma a
     * su forma. Por eso la cantidad cuenta pagos, no ventas, y una venta con dos pagos
     * figura dos veces. El filtro de fechas es el de la venta. Si un pago no trae forma
     * se muestra "(sin forma)".
     *
     * @param desde primer día, inclusive
     * @param hasta último día, inclusive
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        // Cada pago se lleva la parte de la venta NETA que le corresponde por su monto (un pago
        // de $900 en efectivo y $100 fiado reparte 90 % y 10 %): así este reporte suma lo mismo
        // que los otros, aunque haya habido devoluciones o se haya cobrado deuda vieja.
        String sql = "SELECT vp.forma_pago as forma, ROUND(COALESCE(SUM(" + NETO_VENTA + " * vp.monto / "
                + "NULLIF((SELECT SUM(y.monto) FROM venta_pagos y WHERE y.venta_id = v.id), 0)),0), 2) as total, COUNT(*) as cantidad "
                + "FROM venta_pagos vp "
                + "INNER JOIN ventas v ON v.id = vp.venta_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ? AND v.fecha_venta < ? "
                + "GROUP BY vp.forma_pago "
                + "ORDER BY total DESC";

        return conEm(conn -> {
            List<ReporteVentaItem> items = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setDate(1, Date.valueOf(desde));
                pstmt.setDate(2, Date.valueOf(hasta.plusDays(1))); // hasta inclusive: "< día siguiente"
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

    /**
     * Resumen de cada turno de caja abierto en el rango: apertura, ventas en efectivo,
     * ingresos, egresos, efectivo esperado y diferencia contra lo contado al cierre.
     * Es la base del arqueo (control que compara el efectivo que debería haber en el cajón
     * con el que realmente se contó al cerrar).
     *
     * <p>El filtro es por la fecha de apertura del turno. Se usa {@code LEFT JOIN} con los
     * movimientos de caja para que un turno sin movimientos igual aparezca (con ceros).
     * Un turno todavía abierto trae el monto de cierre en {@code NULL}, que se toma como
     * cero; por eso su diferencia no es significativa hasta que se cierre.</p>
     *
     * @param desde fecha y hora inicial de apertura, inclusive
     * @param hasta fecha y hora final de apertura, inclusive
     * @return un item por turno, del más reciente al más antiguo
     * @throws IllegalArgumentException si alguna de las dos fechas es {@code null}
     * @throws SQLException             si falla la consulta
     */
    public List<ReporteCajaTurnoItem> resumenCajaPorTurno(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        // 1) Una sola consulta suma, por turno, cada tipo de movimiento de caja.
        String sql = "SELECT t.id as turno_id, "
                + "CONCAT(u.nombre, ' ', COALESCE(u.apellido,'')) as operador, "
                + "t.fecha_apertura, t.fecha_cierre, t.monto_apertura, t.monto_cierre, "
                + "COALESCE(SUM(CASE WHEN m.tipo_movimiento = '" + TipoMovimientoCaja.VENTA_EFECTIVO + "' THEN m.monto ELSE 0 END),0) as ventas_efectivo, "
                + "COALESCE(SUM(CASE WHEN m.tipo_movimiento = '" + TipoMovimientoCaja.INGRESO + "' THEN m.monto ELSE 0 END),0) as ingresos, "
                // Egresos: los TRES tipos que sacan plata del cajón (RETIRO, EGRESO y
                // PAGO_PROVEEDOR), igual que CajaMovimientoDAO.sumarEgresosPorTurno.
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

                        // 2) Con esos totales se calcula el efectivo esperado y la diferencia.
                        // Efectivo esperado, con la MISMA fórmula que
                        // CajaService.calcularEfectivoEsperado (referencia única del cálculo):
                        //   apertura + (VENTA_EFECTIVO + INGRESO) − (RETIRO + EGRESO + PAGO_PROVEEDOR)
                        // La diferencia es lo contado al cierre menos lo esperado.
                        BigDecimal esperado = aperturaMonto.add(ventasEf).add(ingresos).subtract(retiros);
                        it.setDiferencia(cierreMonto.subtract(esperado));

                        items.add(it);
                    }
                }
            }
            return items;
        });
    }

    /**
     * Las {@code limit} cuentas corrientes activas con mayor deuda (los "morosos"), de mayor
     * a menor saldo. Cada item trae cliente, saldo y, solo si la cuenta tiene fecha de
     * vencimiento, esa fecha y los días de atraso (puede ser negativo o cero si todavía no
     * venció). Sin fecha de vencimiento, la fecha y los días quedan sin informar.
     *
     * @param limit cantidad máxima de cuentas a devolver
     * @throws SQLException si falla la consulta
     */
    public List<ReporteMorosoItem> topMorosos(int limit) throws SQLException {
        // cuentas_corrientes no guarda el nombre del cliente: se obtiene por la clave
        // foránea cliente_id hacia clientes.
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

                        // getInt devuelve 0 cuando la columna es NULL; wasNull() permite
                        // distinguir "0 días" de "sin vencimiento".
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

    /**
     * Antigüedad del fiado ("aging"): suma y cantidad de cuentas con deuda agrupadas por
     * días de vencimiento. Considera solo cuentas activas con saldo mayor a cero. Cada
     * fila es un tramo, con la etiqueta:
     * <ul>
     *   <li>{@code SIN_VENCIMIENTO}: la cuenta no tiene fecha de vencimiento cargada.</li>
     *   <li>{@code NO_VENCIDA}: tiene fecha y todavía no pasó (o vence hoy).</li>
     *   <li>{@code 1-30}, {@code 31-60}, {@code 61-90}, {@code 90+}: días transcurridos
     *       desde el vencimiento.</li>
     * </ul>
     * El total de cada fila es la deuda del tramo y la cantidad es el número de cuentas.
     * Las filas salen ordenadas por el texto de la etiqueta, no por antigüedad.
     *
     * @throws SQLException si falla la consulta
     */
    public List<ReporteVentaItem> fiadoAging() throws SQLException {
        // Tramos (buckets) de días vencidos: 1-30, 31-60, 61-90 y más de 90.
        // La consulta interna asigna un tramo a cada cuenta; la externa suma por tramo.
        // No lleva parámetros, por eso se usa Statement y no PreparedStatement.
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
