package com.kiosco.model;

import java.math.BigDecimal;

public class ReporteVentaItem {
    private String label;
    private BigDecimal total;
    private Integer cantidad;

    public ReporteVentaItem() {
    }

    public ReporteVentaItem(String label, BigDecimal total, Integer cantidad) {
        this.label = label;
        this.total = total;
        this.cantidad = cantidad;
    }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }
}
