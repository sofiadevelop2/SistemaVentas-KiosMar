package com.kiosco.dao;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.ReporteCajaTurnoItem;
import com.kiosco.model.ReporteMorosoItem;
import com.kiosco.model.ReporteVentaItem;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.persistence.Query;

// Las cuentas de los reportes: ventas por día, vendedor, categoría, producto y forma de pago;
// la caja por turno; los que más deben y hace cuánto.
// Ej: ventasPorDia(1/11, 23/11) → [2026-11-01: $45.000 en 38 ventas, ...].
// - Son sumas y conteos: juntan muchas filas en una. Solo leen.
// - Las anuladas nunca se suman.
// - Las de ventas usan SQL propio de MySQL: las pruebas automáticas (con H2) no las corren, se
//   revisan a mano.
// Camino: ReporteService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class ReporteDAO {

    // ─── "Lo vendido": la misma cuenta en todos los reportes de ventas ───
    // La mercadería, con su descuento, sin lo devuelto y SIN la deuda vieja que se pagó junto.
    // Ej: venta de $3.500 en la que además pagó $500 que debía → vendido $3.000.

    // La deuda vieja pagada con cada venta.
    private static final String JOIN_DEUDA_PREVIA =
        "LEFT JOIN (SELECT venta_id, SUM(monto) AS monto FROM cc_movimientos "
        + "WHERE tipo_movimiento = '" + TipoMovimientoCC.PAGO + "' AND venta_id IS NOT NULL "
        + "AND descripcion LIKE '" + TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA + "%' GROUP BY venta_id) dp ON dp.venta_id = v.id ";

    // Lo vendido en la venta: el total (ya sin lo devuelto) − la deuda vieja.
    private static final String NETO_VENTA = "(v.total_venta - COALESCE(dp.monto, 0))";

    // Lo vendido en un renglón: las unidades no devueltas, con su parte del descuento.
    private static final String NETO_RENGLON =
        "(d.subtotal * (d.cantidad - d.cantidad_devuelta) / d.cantidad "
        + "* CASE WHEN v.descuento > 0 THEN 1 - v.descuento / NULLIF((SELECT SUM(x.subtotal) "
        + "FROM venta_detalles x WHERE x.venta_id = v.id), 0) ELSE 1 END)";

    // Unidades vendidas, sin las devueltas. Ej: 3 vendidas − 1 devuelta = 2.
    private static final String UNIDADES_RENGLON = "(d.cantidad - d.cantidad_devuelta)";

    // Corre una consulta de ventas entre dos días y arma una fila por resultado (nombre, total y cantidad).
    // limite 0 = todas. etiquetaSiFalta = qué mostrar si el nombre viene vacío.
    private List<ReporteVentaItem> ventasDelRango(String sql, LocalDate desde, LocalDate hasta,
                                                  int limite, String etiquetaSiFalta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        return BaseDeDatos.leer("Error en el reporte de ventas", em -> {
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
        });
    }

    // Pasa el número que devuelve la base a BigDecimal, sin perder centavos.
    private static BigDecimal decimal(Object numero) {
        return numero instanceof BigDecimal ? (BigDecimal) numero : new BigDecimal(numero.toString());
    }

    // ─── Reportes de ventas ───

    // Lo vendido y cuántas ventas, por día. Los días sin ventas no aparecen.
    // Ej: "2026-11-02 · $52.300 · 41" (41 ventas).
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta) throws SQLException {
        // Las fechas se comparan así (">= desde y < día siguiente") para que la base use su índice:
        // de la otra forma, un reporte de un año tardaba 2 segundos.
        String sql = "SELECT DATE(v.fecha_venta) as dia, ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY DATE(v.fecha_venta) "
                + "ORDER BY dia";

        return ventasDelRango(sql, desde, hasta, 0, null);
    }

    // Lo vendido y cuántas ventas por vendedor, del que más al que menos. Ej: "Rocío Gómez · $380.000 · 290".
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta) throws SQLException {
        String sql = "SELECT TRIM(CONCAT(u.nombre, ' ', COALESCE(u.apellido,''))) as vendedor, "
                + "ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v INNER JOIN usuarios u ON u.id = v.usuario_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY vendedor "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, 0, null);
    }

    // Lo vendido y las unidades por categoría. Ej: "Bebidas · $210.000 · 180".
    // Los productos sin categoría van como "Sin categoría".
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

    // Los productos que más plata dejaron (los primeros "limit"). Ej: "Coca 500 · $96.000 · 64 unidades".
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

    // Lo vendido por forma de pago. Ej: "EFECTIVO · $300.000 · 250".
    // Una venta con efectivo y fiado suma en las dos.
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta) throws SQLException {
        // Cada pago se lleva su parte según su monto ($900 efectivo y $100 fiado → 90% y 10%):
        // así este reporte da el mismo total que los otros.
        String sql = "SELECT vp.forma_pago as forma, ROUND(COALESCE(SUM(" + NETO_VENTA + " * vp.monto / "
                + "NULLIF((SELECT SUM(y.monto) FROM venta_pagos y WHERE y.venta_id = v.id), 0)),0), 2) as total, COUNT(*) as cantidad "
                + "FROM venta_pagos vp "
                + "INNER JOIN ventas v ON v.id = vp.venta_id " + JOIN_DEUDA_PREVIA
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "
                + "GROUP BY vp.forma_pago "
                + "ORDER BY total DESC";

        return ventasDelRango(sql, desde, hasta, 0, "(sin forma)");
    }

    // ─── Caja ───

    // Un renglón por turno: apertura, ventas en efectivo, ingresos, egresos, lo que tenía que haber
    // y la diferencia con lo contado. Del más nuevo al más viejo.
    // Ej: "rocio · 23/11 8:00 · esperado $22.000 · contado $21.900 · diferencia -$100".
    // 1) Suma, por turno, cada tipo de movimiento.
    // 2) Calcula lo esperado y la diferencia (la misma cuenta que el cierre de caja).
    public List<ReporteCajaTurnoItem> resumenCajaPorTurno(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        // 1) Sumar por turno y tipo.
        String jpql = "SELECT t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre, "
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.VENTA_EFECTIVO + "' THEN m.monto ELSE 0 END),0), "
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.INGRESO + "' THEN m.monto ELSE 0 END),0), "
                // Egresos: los mismos tipos que usa el cierre.
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento IN ('"
                + String.join("','", TipoMovimientoCaja.SALEN)
                + "') THEN m.monto ELSE 0 END),0) "
                + "FROM CajaTurno t JOIN t.usuario u "
                + "LEFT JOIN CajaMovimiento m ON m.cajaTurno = t "
                + "WHERE t.fechaApertura BETWEEN :desde AND :hasta "
                + "GROUP BY t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre "
                + "ORDER BY t.fechaApertura DESC";

        List<Object[]> filas = BaseDeDatos.leer("Error en el reporte de caja", em -> em.createQuery(jpql, Object[].class)
            .setParameter("desde", desde)
            .setParameter("hasta", hasta)
            .getResultList());

        List<ReporteCajaTurnoItem> items = new ArrayList<>();
        for (Object[] fila : filas) {
            ReporteCajaTurnoItem item = new ReporteCajaTurnoItem();
            item.setTurnoId((Integer) fila[0]);
            item.setOperador((fila[1] + " " + (fila[2] != null ? fila[2] : "")).trim());
            item.setApertura((LocalDateTime) fila[3]);
            item.setCierre((LocalDateTime) fila[4]);
            item.setMontoApertura((BigDecimal) fila[5]);
            item.setMontoCierre((BigDecimal) fila[6]);
            item.setVentasEfectivo(decimal(fila[7]));
            item.setIngresos(decimal(fila[8]));
            item.setRetiros(decimal(fila[9]));

            BigDecimal aperturaMonto = item.getMontoApertura() != null ? item.getMontoApertura() : BigDecimal.ZERO;
            BigDecimal cierreMonto = item.getMontoCierre() != null ? item.getMontoCierre() : BigDecimal.ZERO;

            // 2) Esperado = apertura + ventas en efectivo + ingresos − egresos. Diferencia = contado − esperado.
            BigDecimal esperado = aperturaMonto.add(item.getVentasEfectivo()).add(item.getIngresos()).subtract(item.getRetiros());
            item.setDiferencia(cierreMonto.subtract(esperado));

            items.add(item);
        }
        return items;
    }

    // ─── Fiado ───

    // Los clientes que más deben (los primeros "limit"). Ej: "Ana Pérez · $12.000 · venció 10/11 · 13 días".
    // Sin fecha de vencimiento, la fecha y los días quedan vacíos.
    public List<ReporteMorosoItem> topMorosos(int limit) throws SQLException {
        List<Object[]> filas = BaseDeDatos.leer("Error en el reporte de morosos", em -> em.createQuery(
                "SELECT cc.id, c.nombre, c.apellido, cc.saldoDeuda, cc.fechaVencimiento "
                + "FROM CuentaCorriente cc JOIN cc.cliente c "
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0 "
                + "ORDER BY cc.saldoDeuda DESC", Object[].class)
            .setMaxResults(limit)
            .getResultList());

        LocalDate hoy = LocalDate.now();
        List<ReporteMorosoItem> items = new ArrayList<>();
        for (Object[] fila : filas) {
            ReporteMorosoItem item = new ReporteMorosoItem();
            item.setCuentaId((Integer) fila[0]);
            item.setCliente((fila[1] + " " + (fila[2] != null ? fila[2] : "")).trim());
            item.setSaldoDeuda((BigDecimal) fila[3]);
            LocalDate vencimiento = (LocalDate) fila[4];
            if (vencimiento != null) {
                item.setFechaVencimiento(vencimiento);
                item.setDiasVencidos((int) ChronoUnit.DAYS.between(vencimiento, hoy));
            }
            items.add(item);
        }
        return items;
    }

    // Hace cuánto deben: la deuda por tramo de antigüedad.
    // Tramos: SIN_VENCIMIENTO, NO_VENCIDA, 1-30, 31-60, 61-90 y 90+ días. Ej: "31-60 · $15.000 · 3 cuentas".
    public List<ReporteVentaItem> fiadoAging() throws SQLException {
        List<Object[]> cuentas = BaseDeDatos.leer("Error en el reporte de antigüedad del fiado", em -> em.createQuery(
                "SELECT cc.saldoDeuda, cc.fechaVencimiento FROM CuentaCorriente cc "
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0", Object[].class)
            .getResultList());

        // Sumar por tramo (quedan ordenados por nombre).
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

    // El tramo de una deuda. Ej: venció hace 40 días → "31-60".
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
