package com.kiosco.model;

import java.math.BigDecimal;

public class Pago {
    private String formaPago;
    private BigDecimal monto;

    // Datos opcionales del medio de pago (Etapa 2): se muestran en el POS y se persisten en venta_pagos.
    private String referencia;   // últimos 4 díg. de tarjeta o referencia de transferencia
    private String tipoTarjeta;  // "DEBITO" / "CREDITO"
    private Integer cuotas;      // solo crédito
    private String banco;        // transferencia (opcional)
    private String cuit;         // transferencia (opcional)
    private String cbu;          // transferencia: CBU / Alias

    public Pago(String formaPago, BigDecimal monto) {
        this.formaPago = formaPago;
        this.monto = monto;
    }

    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }

    public String getTipoTarjeta() { return tipoTarjeta; }
    public void setTipoTarjeta(String tipoTarjeta) { this.tipoTarjeta = tipoTarjeta; }

    public Integer getCuotas() { return cuotas; }
    public void setCuotas(Integer cuotas) { this.cuotas = cuotas; }

    public String getBanco() { return banco; }
    public void setBanco(String banco) { this.banco = banco; }

    public String getCuit() { return cuit; }
    public void setCuit(String cuit) { this.cuit = cuit; }

    public String getCbu() { return cbu; }
    public void setCbu(String cbu) { this.cbu = cbu; }

    @Override
    public String toString() {
        return formaPago + ": $" + monto;
    }
}