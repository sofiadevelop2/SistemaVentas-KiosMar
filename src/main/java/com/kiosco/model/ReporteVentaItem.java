package com.kiosco.model;

import java.math.BigDecimal;

/**
 * Fila genérica de un reporte agrupado: una etiqueta, un total en pesos y una cantidad.
 *
 * <p>Una misma clase sirve para varios reportes porque todos tienen la misma forma. La
 * etiqueta cambia según cómo se agrupe: día, forma de pago, vendedor, categoría,
 * producto o tramo de antigüedad de la deuda de clientes (por ejemplo "1-30" días).
 * El significado de {@code cantidad} depende del reporte (cantidad de ventas o de pagos, de
 * unidades vendidas o de cuentas).
 *
 * <p>DTO (Data Transfer Object: objeto que sólo transporta datos, sin lógica ni tabla
 * propia). Lo construyen las consultas de {@code ReporteDAO} y lo muestra
 * {@code ReportesFrame}. No es una entidad JPA, no se guarda en la base.
 */
public class ReporteVentaItem {
    // Nombre del grupo (día, forma de pago, vendedor, categoría, producto o tramo).
    private String label;
    // Suma en pesos del grupo. BigDecimal para evitar errores de redondeo con dinero.
    private BigDecimal total;
    // Cuántos elementos tiene el grupo.
    private Integer cantidad;

    public ReporteVentaItem() {
    }

    /** Crea la fila completa; es la forma que usan las consultas del {@code ReporteDAO}. */
    public ReporteVentaItem(String label, BigDecimal total, Integer cantidad) {
        this.label = label;
        this.total = total;
        this.cantidad = cantidad;
    }

    public String getLabel() { return label; }

    public BigDecimal getTotal() { return total; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }
}
