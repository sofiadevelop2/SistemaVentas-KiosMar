package com.kiosco.model;

import java.math.BigDecimal;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// GUARDA un pago mientras se arma la venta en pantalla (todavía no está en la base).
//
// Ejemplo: Pago("EFECTIVO", 1000) y Pago("FIADO", 2000) en una venta de $3.000.
// No es una tabla: vive en memoria. Al cobrar, VentaService lo pasa a VentaPago, que sí se guarda.
// Los datos extra (referencia, banco, CUIT) son opcionales.
//
// Quién lo usa:
//   - VentaPagoDAO (lee y guarda en la base).
//   - CompraService, CuentaCorrienteService, CuentaPagarService y otros services.
//   - pantallas: ArmadoPagos, CuentasCorrientesFrame, CuentasPagarFrame y otras.
//   - otras clases del modelo: Compra, CompraPago, Venta y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// ═══════════════════════════════════════════════════════════════════════════════
public class Pago {
    // Forma de pago (FormaPago): EFECTIVO, TRANSFERENCIA, FIADO...
    private String formaPago;
    // Importe cobrado con este medio.
    private BigDecimal monto;

    // Datos extra opcionales (se muestran en ventas y se guardan en venta_pagos).
    private String referencia;   // por ejemplo, el número de la transferencia
    private String tipoTarjeta;  // quedó de cuando se cobraba con tarjeta; hoy no se usa
    private Integer cuotas;      // ídem
    private String banco;        // transferencia (opcional)
    private String cuit;         // transferencia (opcional)
    private String cbu;          // transferencia: CBU / Alias

    // Un pago con la forma y el monto. Ejemplo: new Pago("EFECTIVO", 1000). Lo demás, con los setters.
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

    // Texto corto: "EFECTIVO: $1000".
    @Override
    public String toString() {
        return formaPago + ": $" + monto;
    }
}