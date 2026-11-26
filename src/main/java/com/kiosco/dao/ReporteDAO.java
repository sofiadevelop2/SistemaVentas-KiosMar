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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LEE y SUMA para la pantalla Reportes. No guarda nada.
// Ventas por día, por vendedor, por categoría, por producto y por forma de pago; la caja por
// turno; los clientes que más deben y hace cuánto.
// Ej: ventas por día del 1/11 al 23/11 → 2026-11-01: $45.000 en 38 ventas · 2026-11-02: ...
// - Las ventas anuladas nunca se suman.
// - Las preguntas de ventas están escritas en el SQL propio de MySQL: las pruebas automáticas
//   (que usan otra base, H2) no las corren; se revisan a mano.
//
// Quién lo usa: ReporteService (que revisa los permisos).
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.createNativeQuery("..."): una pregunta escrita en el SQL propio de MySQL.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - setMaxResults(n): traer como mucho n resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - COUNT(...): contar cuántos hay.
// - SUM(...): sumar. Si no hay nada que sumar, la base devuelve null (por eso se cambia por $0).
// - GROUP BY: "agrupar por" (ej. una suma por cada turno).
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - BETWEEN :a AND :b: "entre a y b" (los dos incluidos).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteDAO {

    // ─── "Lo vendido": la misma cuenta en todos los reportes de ventas ───
    // Lo vendido = la mercadería, con su descuento, sin lo devuelto y SIN la deuda vieja que el
    // cliente pagó junto (esa plata es de una venta anterior, ya contada cuando se fió).
    // Ej: venta de $3.500 en la que además pagó $500 que debía → vendido $3.000.
    // Estos pedacitos de SQL se pegan en las preguntas de abajo, así todas cuentan igual.

    // Pedacito que agrega, a cada venta, cuánta deuda vieja se pagó con ella (si pagó).
    // Sale de los movimientos de fiado de tipo PAGO que dicen "Cobro deuda previa en Venta #...".
    private static final String JOIN_DEUDA_PREVIA =
        "LEFT JOIN (SELECT venta_id, SUM(monto) AS monto FROM cc_movimientos "
        + "WHERE tipo_movimiento = '" + TipoMovimientoCC.PAGO + "' AND venta_id IS NOT NULL "
        + "AND descripcion LIKE '" + TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA + "%' GROUP BY venta_id) dp ON dp.venta_id = v.id ";

    // Lo vendido en una venta: el total − la deuda vieja (si no pagó deuda, cuenta 0).
    // Ej: $3.500 − $500 = $3.000.
    private static final String NETO_VENTA = "(v.total_venta - COALESCE(dp.monto, 0))";

    // Lo vendido en un renglón: lo que se cobró por las unidades que NO se devolvieron, con su
    // parte del descuento de la venta. Ej: 2 helados a $1.500, se devolvió 1, venta con 10% de
    // descuento → $1.350.
    private static final String NETO_RENGLON =
        "(d.subtotal * (d.cantidad - d.cantidad_devuelta) / d.cantidad "
        + "* CASE WHEN v.descuento > 0 THEN 1 - v.descuento / NULLIF((SELECT SUM(x.subtotal) "
        + "FROM venta_detalles x WHERE x.venta_id = v.id), 0) ELSE 1 END)";

    // Unidades vendidas, sin las devueltas. Ej: 3 vendidas − 1 devuelta = 2.
    private static final String UNIDADES_RENGLON = "(d.cantidad - d.cantidad_devuelta)";

    // Hace una pregunta de ventas entre dos días y arma una fila por resultado: nombre, total y cantidad.
    // Ej: "Bebidas · $210.000 · 180". limite 0 = todas las filas. etiquetaSiFalta = qué poner si el
    // nombre viene vacío (ej. "Sin categoría").
    private List<ReporteVentaItem> ventasDelRango(String sql, LocalDate desde, LocalDate hasta,
                                                  int limite, String etiquetaSiFalta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        return BaseDeDatos.leer("Error en el reporte de ventas", em -> {
            Query consulta = em.createNativeQuery(sql)
                .setParameter(1, java.sql.Date.valueOf(desde))  // ?1 = desde
                .setParameter(2, java.sql.Date.valueOf(hasta.plusDays(1)));  // ?2 = el día siguiente a "hasta" (así "hasta" entra entero)
            if (limite > 0) consulta.setMaxResults(limite);  // si se pidió, cortar en "limite" filas
            List<ReporteVentaItem> items = new ArrayList<>();
            for (Object fila : consulta.getResultList()) {
                Object[] columnas = (Object[]) fila;
                String etiqueta = columnas[0] == null || columnas[0].toString().trim().isEmpty()
                    ? etiquetaSiFalta : columnas[0].toString();
                items.add(new ReporteVentaItem(etiqueta, decimal(columnas[1]), ((Number) columnas[2]).intValue()));  // nombre · total · cantidad
            }
            return items;
        });
    }

    // Pasa el número que devuelve la base a BigDecimal (el tipo de la plata), sin perder centavos.
    private static BigDecimal decimal(Object numero) {
        return numero instanceof BigDecimal ? (BigDecimal) numero : new BigDecimal(numero.toString());
    }

    // ─── Reportes de ventas ───

    // Lo vendido y cuántas ventas, día por día. Los días sin ventas no aparecen.
    // Ej: "2026-11-02 · $52.300 · 41" (41 ventas ese día).
    public List<ReporteVentaItem> ventasPorDia(LocalDate desde, LocalDate hasta) throws SQLException {
        // Las fechas se comparan como ">= desde y < día siguiente" para que la base busque rápido
        // (de otra forma, un reporte de un año tardaba 2 segundos).
        String sql = "SELECT DATE(v.fecha_venta) as dia, ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "  // por día: lo vendido (redondeado a centavos) y cuántas ventas...
                + "FROM ventas v " + JOIN_DEUDA_PREVIA  // ...de las ventas (con su deuda vieja, para descontarla)
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "  // sin las anuladas, entre esas fechas
                + "GROUP BY DATE(v.fecha_venta) "  // agrupadas por día (GROUP BY = "agrupar por")
                + "ORDER BY dia";  // del primer día al último

        return ventasDelRango(sql, desde, hasta, 0, null);
    }

    // Lo vendido y cuántas ventas por cajero, del que más vendió al que menos.
    // Ej: "Rocío Gómez · $380.000 · 290".
    public List<ReporteVentaItem> ventasPorVendedor(LocalDate desde, LocalDate hasta) throws SQLException {
        String sql = "SELECT TRIM(CONCAT(u.nombre, ' ', COALESCE(u.apellido,''))) as vendedor, "  // el nombre y apellido del cajero...
                + "ROUND(COALESCE(SUM(" + NETO_VENTA + "),0), 2) as total, COUNT(*) as cantidad "
                + "FROM ventas v INNER JOIN usuarios u ON u.id = v.usuario_id " + JOIN_DEUDA_PREVIA  // ...de las ventas, unidas con su cajero
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "  // sin las anuladas, entre esas fechas
                + "GROUP BY vendedor "  // agrupadas por cajero
                + "ORDER BY total DESC";  // el que más vendió primero

        return ventasDelRango(sql, desde, hasta, 0, null);
    }

    // Lo vendido y las unidades por categoría, de mayor a menor. Ej: "Bebidas · $210.000 · 180 unidades".
    // Sale de los productos de cada venta. Los productos sin categoría van como "Sin categoría".
    public List<ReporteVentaItem> ventasPorCategoria(LocalDate desde, LocalDate hasta) throws SQLException {
        String sql = "SELECT c.nombre as categoria, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "  // la categoría y lo vendido...
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "  // ...y las unidades
                + "FROM venta_detalles d "  // de los productos vendidos...
                + "INNER JOIN ventas v ON v.id = d.venta_id "  // ...con su venta...
                + "INNER JOIN productos p ON p.id = d.producto_id "  // ...su producto...
                + "LEFT JOIN categorias c ON c.id = p.categoria_id "  // ...y su categoría (si tiene)
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "  // sin las anuladas, entre esas fechas
                + "GROUP BY categoria "  // agrupados por categoría
                + "ORDER BY total DESC";  // la que más vendió primero

        return ventasDelRango(sql, desde, hasta, 0, "Sin categoría");
    }

    // Los productos que más plata dejaron (los primeros "limit"). Ej: "Coca 500 · $96.000 · 64 unidades".
    public List<ReporteVentaItem> ventasPorProducto(LocalDate desde, LocalDate hasta, int limit) throws SQLException {
        String sql = "SELECT p.nombre as producto, ROUND(COALESCE(SUM(" + NETO_RENGLON + "),0), 2) as total, "  // el producto y lo vendido...
                + "COALESCE(SUM(" + UNIDADES_RENGLON + "),0) as cantidad "  // ...y las unidades
                + "FROM venta_detalles d "  // de los productos vendidos...
                + "INNER JOIN ventas v ON v.id = d.venta_id "  // ...con su venta...
                + "INNER JOIN productos p ON p.id = d.producto_id "  // ...y su producto
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "  // sin las anuladas, entre esas fechas
                + "GROUP BY p.id, p.nombre "  // agrupados por producto (también por número, para no mezclar dos con el mismo nombre)
                + "ORDER BY total DESC";  // el que más vendió primero

        return ventasDelRango(sql, desde, hasta, limit, null);
    }

    // Lo vendido por forma de pago. Ej: "EFECTIVO · $300.000 · 250 pagos".
    // Una venta pagada con efectivo y fiado suma en las dos.
    public List<ReporteVentaItem> ventasPorFormaPago(LocalDate desde, LocalDate hasta) throws SQLException {
        // Cada pago se lleva su parte de lo vendido según su monto ($900 efectivo y $100 fiado → 90%
        // y 10%): así este reporte da el mismo total que los otros.
        String sql = "SELECT vp.forma_pago as forma, ROUND(COALESCE(SUM(" + NETO_VENTA + " * vp.monto / "  // la forma de pago y su parte de lo vendido...
                + "NULLIF((SELECT SUM(y.monto) FROM venta_pagos y WHERE y.venta_id = v.id), 0)),0), 2) as total, COUNT(*) as cantidad "  // ...(su monto / todo lo pagado en esa venta) y cuántos pagos
                + "FROM venta_pagos vp "  // de los pagos...
                + "INNER JOIN ventas v ON v.id = vp.venta_id " + JOIN_DEUDA_PREVIA  // ...con su venta
                + "WHERE v.estado_venta <> '" + EstadoVenta.ANULADA + "' AND v.fecha_venta >= ?1 AND v.fecha_venta < ?2 "  // sin las anuladas, entre esas fechas
                + "GROUP BY vp.forma_pago "  // agrupados por forma de pago
                + "ORDER BY total DESC";  // la que más vendió primero

        return ventasDelRango(sql, desde, hasta, 0, "(sin forma)");
    }

    // ─── Caja ───

    // Un renglón por turno de caja, el más nuevo arriba: apertura, ventas en efectivo, ingresos,
    // egresos, cuánto tendría que haber y la diferencia con lo contado.
    // Ej: "rocio · 23/11 8:00 · esperado $22.000 · contado $21.900 · diferencia -$100".
    // 1) Una sola pregunta suma, por turno, cada tipo de movimiento.
    // 2) Con eso se calcula lo esperado y la diferencia (la misma cuenta que el cierre de caja).
    public List<ReporteCajaTurnoItem> resumenCajaPorTurno(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("desde y hasta son requeridas");
        }
        // 1) Sumar por turno y tipo.
        String jpql = "SELECT t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre, "  // el turno, quién lo abrió, fechas y montos...
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.VENTA_EFECTIVO + "' THEN m.monto ELSE 0 END),0), "  // ...la suma de las ventas en efectivo...
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento = '" + TipoMovimientoCaja.INGRESO + "' THEN m.monto ELSE 0 END),0), "  // ...la suma de los ingresos a mano...
                // Egresos: los mismos tipos que usa el cierre.
                + "COALESCE(SUM(CASE WHEN m.tipoMovimiento IN ('"
                + String.join("','", TipoMovimientoCaja.SALEN)
                + "') THEN m.monto ELSE 0 END),0) "  // ...y la suma de los egresos
                + "FROM CajaTurno t JOIN t.usuario u "  // de los turnos, con su usuario...
                + "LEFT JOIN CajaMovimiento m ON m.cajaTurno = t "  // ...y sus movimientos (un turno sin movimientos sale en $0)
                + "WHERE t.fechaApertura BETWEEN :desde AND :hasta "  // abiertos entre esas fechas
                + "GROUP BY t.id, u.nombre, u.apellido, t.fechaApertura, t.fechaCierre, t.montoApertura, t.montoCierre "  // un renglón por turno
                + "ORDER BY t.fechaApertura DESC";  // el más nuevo primero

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
            item.setDiferencia(cierreMonto.subtract(esperado));  // diferencia = contado − esperado

            items.add(item);
        }
        return items;
    }

    // ─── Fiado ───

    // Los clientes que más deben (los primeros "limit"), con hace cuántos días venció su deuda.
    // Ej: "Ana Pérez · $12.000 · venció 10/11 · 13 días". Sin fecha de vencimiento, esos datos quedan vacíos.
    public List<ReporteMorosoItem> topMorosos(int limit) throws SQLException {
        List<Object[]> filas = BaseDeDatos.leer("Error en el reporte de morosos", em -> em.createQuery(
                "SELECT cc.id, c.nombre, c.apellido, cc.saldoDeuda, cc.fechaVencimiento "  // la cuenta, el cliente, lo que debe y cuándo vence...
                + "FROM CuentaCorriente cc JOIN cc.cliente c "  // ...de las cuentas, con su cliente
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0 "  // solo activas que deben algo
                + "ORDER BY cc.saldoDeuda DESC", Object[].class)  // el que más debe primero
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
                item.setDiasVencidos((int) ChronoUnit.DAYS.between(vencimiento, hoy));  // días entre el vencimiento y hoy
            }
            items.add(item);
        }
        return items;
    }

    // Hace cuánto deben: la deuda agrupada por antigüedad ("aging" = antigüedad).
    // Tramos: SIN_VENCIMIENTO, NO_VENCIDA, 1-30, 31-60, 61-90 y 90+ días de atraso.
    // Ej: "31-60 · $15.000 · 3 cuentas".
    public List<ReporteVentaItem> fiadoAging() throws SQLException {
        List<Object[]> cuentas = BaseDeDatos.leer("Error en el reporte de antigüedad del fiado", em -> em.createQuery(
                "SELECT cc.saldoDeuda, cc.fechaVencimiento FROM CuentaCorriente cc "  // lo que debe cada cuenta y cuándo vence...
                + "WHERE cc.activa = true AND cc.saldoDeuda > 0", Object[].class)  // ...solo activas que deben algo
            .getResultList());

        // Cada cuenta suma en su tramo (los tramos quedan ordenados por nombre).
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

    // El tramo de una deuda según hace cuántos días venció. Ej: hace 40 días → "31-60".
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
