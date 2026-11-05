package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import javax.persistence.EntityManager;
import javax.persistence.Query;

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
 *       (suma), {@code COUNT} (cuenta) y {@code GROUP BY} (agrupa).</li>
 *   <li>Todo pasa por el EntityManager de JPA. Caja, morosos y antigüedad del fiado son
 *       JPQL sobre las entidades. Los cinco reportes de ventas son consultas nativas
 *       ({@code em.createNativeQuery}), porque usan una subconsulta en el FROM y la función
 *       {@code DATE()}, que JPQL no tiene.</li>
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
     * Corre una consulta nativa de ventas con el rango de fechas ({@code ?1} = desde,
     * {@code ?2} = día siguiente a hasta, para que hasta quede incluido) y arma un item por
     * fila. Cada fila trae etiqueta, total y cantidad, en ese orden.
     *
     * @param limite          cantidad máxima de filas, o 0 para traerlas todas
     * @param etiquetaSiFalta texto a mostrar cuando la etiqueta viene vacía
     */
    private List<ReporteVentaItem> ventasDelRango(String sql, LocalDate desde, LocalDate hasta,
                                                  int limite, String etiquetaSiFalta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Query consulta = em.createNativeQuery(sql)
                .setParameter(1, java.sql.Date.valueOf(desde))
                .setParameter(2, java.sql.Date.valueOf(hasta.plusDays(1)));
            if (limite > 0) consulta.setMaxResults(limite);
            List<ReporteVentaItem> items = new ArrayList<>();
            for (Object fila : consulta.getResultList()) {
                Object[] columnas = (Object[]) fila;
                String etiqueta = columnas[0] == null || columnas[0].toString().trim().isEmpty()
                    ? etiquetaSiFalta : columnas[0].toString();
                items.add(new ReporteVentaItem(etiqueta, decimal(columnas[1]), ((Number) columnas[2]).intValue()));
            }
            return items;
        } catch (RuntimeException e) {
            throw new SQLException("Error en el reporte de ventas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Pasa a BigDecimal un número que devuelve la base, conservando sus decimales. */
    private static BigDecimal decimal(Object numero) {
        return numero instanceof BigDecimal ? (BigDecimal) numero : new BigDecimal(numero.toString());
    }

    /**
     * Corre una consulta JPQL de solo lectura con un EntityManager propio, que siempre se
     * cierra. Los errores de JPA se re-lanzan como SQLException.
     */
    private <T> T leer(String reporte, Function<EntityManager, T> consulta) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return consulta.apply(em);
        } catch (RuntimeException e) {
            throw new SQLException("Error en el reporte de " + reporte + ": " + e.getMessage(), e);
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
        // Rango de fechas como ">= desde AND < hasta+1" y no "DATE(fecha) BETWEEN": envolver la
        // columna en DATE() impide usar el índice por fecha y obliga a recorrer todas las
        // ventas de la historia (con 3 años de datos, un reporte de un año tardaba 2 s).
        // Las otras consultas por rango de este DAO usan la misma forma.
        String sql = "SELECT DATE(v.fecha_venta) as dia, ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY DATE(v.fecha_venta) "
                + "ORDER BY dia";

        return ventasDelRango(sql, desde, hasta, 0, null);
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
        String sql = "SELECT TRIM(CONCAT(u.nombre, ' ', COALESCE(u.apellido,''))) as vendedor, "
                + "ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v INNER JOIN usuarios u ON u.id = v.usuario_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY vendedor "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, 0, null);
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
        String sql = "SELECT c.nombre as categoria, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "LEFT JOIN categorias c ON c.id = p.categoria_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY categoria "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, 0, "Sin categoría");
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
        String sql = "SELECT p.nombre as producto, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "
                + "FROM venta_detalles d "
                + "INNER JOIN ventas v ON v.id = d.venta_id "
                + "INNER JOIN productos p ON p.id = d.producto_id "
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY p.id, p.nombre "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, limit, null);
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
        // Cada pago se lleva la parte de la venta NETA que le corresponde por su monto (un pago
        // de $900 en efectivo y $100 fiado reparte 90 % y 10 %): así este reporte suma lo mismo
        // que los otros, aunque haya habido devoluciones o se haya cobrado deuda vieja.
        String sql = "SELECT vp.forma_pago as forma, ROUND(COALESCE(SUM(" + NETO_VENTA + " * vp.monto / "
                + "NULLIF((SELECT SUM(y.monto) FROM venta_pagos y WHERE y.venta_id = v.id), 0)),0), 2) as total, COUNT(*) as cantidad "
                + "FROM venta_pagos vp "
                + "INNER JOIN ventas v ON v.id = vp.venta_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY vp.forma_pago "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, 0, "(sin forma)");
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
        String jpql = "SELECT t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre, "
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.VENTA_EFECTIVO + "' THEN m.monto ELSE 0 END),0), "
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.INGRESO + "' THEN m.monto ELSE 0 END),0), "
                // Egresos: los TRES tipos que sacan plata del cajón (RETIRO, EGRESO y
                // PAGO_PROVEEDOR), igual que CajaMovimientoDAO.sumarEgresosPorTurno.
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento IN ('"
                + TipoMovimientoCaja.RETIRO + "','"
                + TipoMovimientoCaja.EGRESO + "','"
                + TipoMovimientoCaja.PAGO_PROVEEDOR + "') THEN m.monto ELSE 0 END),0) "
                + "FROM CajaTurno t JOIN t.usuario u "
                + "LEFT JOIN CajaMovimiento m ON m.cajaTurno = t "
                + "WHERE t.fechaApertura BETWEEN :desde AND :hasta "
                + "GROUP BY t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre "
                + "ORDER BY t.fechaApertura DESC";

        List<Object[]> filas = leer("caja", em -> em.createQuery(jpql, Object[].class)
            .setParameter("desde", desde)
            .setParameter("hasta", hasta)
            .getResultList());

        List<ReporteCajaTurnoItem> items = new ArrayList<>();
        for (Object[] f : filas) {
            ReporteCajaTurnoItem it = new ReporteCajaTurnoItem();
            it.setTurnoId((Integer) f[0]);
            it.setOperador((f[1] + " " + (f[2] != null ? f[2] : "")).trim());
            it.setApertura((LocalDateTime) f[3]);
            it.setCierre((LocalDateTime) f[4]);
            it.setMontoApertura((BigDecimal) f[5]);
            it.setMontoCierre((BigDecimal) f[6]);
            it.setVentasEfectivo(decimal(f[7]));
            it.setIngresos(decimal(f[8]));
            it.setRetiros(decimal(f[9]));

            BigDecimal aperturaMonto = it.getMontoApertura() != null ? it.getMontoApertura() : BigDecimal.ZERO;
            BigDecimal cierreMonto = it.getMontoCierre() != null ? it.getMontoCierre() : BigDecimal.ZERO;

            // 2) Con esos totales se calcula el efectivo esperado y la diferencia.
            // Efectivo esperado, con la MISMA fórmula que
            // CajaService.calcularEfectivoEsperado (referencia única del cálculo):
            //   apertura + (VENTA_EFECTIVO + INGRESO) − (RETIRO + EGRESO + PAGO_PROVEEDOR)
            // La diferencia es lo contado al cierre menos lo esperado.
            BigDecimal esperado = aperturaMonto.add(it.getVentasEfectivo()).add(it.getIngresos()).subtract(it.getRetiros());
            it.setDiferencia(cierreMonto.subtract(esperado));

            items.add(it);
        }
        return items;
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
        List<Object[]> filas = leer("morosos", em -> em.createQuery(
                "SELECT cc.id, c.nombre, c.apellido, cc.saldoDeuda, cc.fechaVencimiento "
                + "FROM CuentaCorriente cc JOIN cc.cliente c "
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0 "
                + "ORDER BY cc.saldoDeuda DESC", Object[].class)
            .setMaxResults(limit)
            .getResultList());

        LocalDate hoy = LocalDate.now();
        List<ReporteMorosoItem> items = new ArrayList<>();
        for (Object[] f : filas) {
            ReporteMorosoItem it = new ReporteMorosoItem();
            it.setCuentaId((Integer) f[0]);
            it.setCliente((f[1] + " " + (f[2] != null ? f[2] : "")).trim());
            it.setSaldoDeuda((BigDecimal) f[3]);
            LocalDate vencimiento = (LocalDate) f[4];
            if (vencimiento != null) {
                it.setFechaVencimiento(vencimiento);
                it.setDiasVencidos((int) ChronoUnit.DAYS.between(vencimiento, hoy));
            }
            items.add(it);
        }
        return items;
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
        List<Object[]> cuentas = leer("antigüedad del fiado", em -> em.createQuery(
                "SELECT cc.saldoDeuda, cc.fechaVencimiento FROM CuentaCorriente cc "
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0", Object[].class)
            .getResultList());

        // Se suma por tramo; el TreeMap deja los tramos ordenados por su etiqueta.
        LocalDate hoy = LocalDate.now();
        Map<String, BigDecimal> totalPorTramo = new TreeMap<>();
        Map<String, Integer> cuentasPorTramo = new TreeMap<>();
        for (Object[] cuenta : cuentas) {
            String tramo = tramoDeAntiguedad((LocalDate) cuenta[1], hoy);
            totalPorTramo.merge(tramo, (BigDecimal) cuenta[0], BigDecimal::add);
            cuentasPorTramo.merge(tramo, 1, Integer::sum);
        }
        List<ReporteVentaItem> items = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> tramo : totalPorTramo.entrySet()) {
            items.add(new ReporteVentaItem(tramo.getKey(), tramo.getValue(), cuentasPorTramo.get(tramo.getKey())));
        }
        return items;
    }

    /** Tramo de antigüedad de una deuda según los días pasados desde su vencimiento. */
    private static String tramoDeAntiguedad(LocalDate vencimiento, LocalDate hoy) {
        if (vencimiento == null) return "SIN_VENCIMIENTO";
        long diasVencidos = ChronoUnit.DAYS.between(vencimiento, hoy);
        if (diasVencidos <= 0) return "NO_VENCIDA";
        if (diasVencidos <= 30) return "1-30";
        if (diasVencidos <= 60) return "31-60";
        if (diasVencidos <= 90) return "61-90";
        return "90+";
    }
}
