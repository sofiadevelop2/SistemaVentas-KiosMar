package com.kiosco.model;

import java.math.BigDecimal;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// GUARDA una fila de un reporte: un nombre, un total y una cantidad.
//
// Ejemplo: ("Bebidas", $210.000, 180) o ("2026-11-02", $52.300, 41).
// Sirve para varios reportes porque todos tienen esa forma; qué cuenta "cantidad" depende del
// reporte (ventas, pagos, unidades o cuentas).
// No es una tabla: solo lleva los datos de ReporteDAO a ReportesFrame.
//
// Quién lo usa:
//   - ReporteDAO (lee y guarda en la base).
//   - ReporteService.
//   - pantallas: ReportesFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// ═══════════════════════════════════════════════════════════════════════════════
public class ReporteVentaItem {
    // Nombre del grupo (día, forma de pago, vendedor, categoría, producto o tramo).
    private String label;
    // Suma en pesos del grupo. BigDecimal para evitar errores de redondeo con dinero.
    private BigDecimal total;
    // Cuántos elementos tiene el grupo.
    private Integer cantidad;

    public ReporteVentaItem() {
    }

    // Crea la fila completa; es la forma que usan las consultas del ReporteDAO.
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
