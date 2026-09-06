package com.kiosco.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public class ReporteMorosoItem {
    private Integer cuentaId;
    private String cliente;
    private BigDecimal saldoDeuda;
    private LocalDate fechaVencimiento;
    private Integer diasVencidos;

    public Integer getCuentaId() { return cuentaId; }
    public void setCuentaId(Integer cuentaId) { this.cuentaId = cuentaId; }

    public String getCliente() { return cliente; }
    public void setCliente(String cliente) { this.cliente = cliente; }

    public BigDecimal getSaldoDeuda() { return saldoDeuda; }
    public void setSaldoDeuda(BigDecimal saldoDeuda) { this.saldoDeuda = saldoDeuda; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public Integer getDiasVencidos() { return diasVencidos; }
    public void setDiasVencidos(Integer diasVencidos) { this.diasVencidos = diasVencidos; }
}
