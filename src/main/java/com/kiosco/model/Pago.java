package com.kiosco.model;

import java.math.BigDecimal;

/**
 * Pago ingresado en el POS (punto de venta, la pantalla de caja donde se cobra) al
 * cobrar una venta: forma de pago, monto y datos opcionales del medio (tarjeta o
 * transferencia). Una venta puede cobrarse con varios pagos (pago mixto, por ejemplo
 * parte en efectivo y parte con tarjeta); cada uno es un objeto de esta clase.
 *
 * <ul>
 *   <li>Es un objeto simple, no entidad JPA: vive solo en memoria mientras se arma la venta
 *       (lo crea la pantalla del POS y {@code VentaPresenter}).</li>
 *   <li>Al guardar, {@code VentaService} lo convierte en {@code VentaPago}, que es lo que
 *       queda en la tabla {@code venta_pagos}.</li>
 *   <li>Para reimprimir el ticket de una venta ya guardada, el service rearma estos objetos a
 *       partir de los {@code VentaPago} persistidos.</li>
 *   <li>El monto es {@code BigDecimal} (decimales exactos) para no perder centavos.</li>
 *   <li>Siglas: CUIT (clave única de identificación tributaria), CBU (clave bancaria uniforme,
 *       el número de cuenta bancaria; también se puede informar un alias).</li>
 * </ul>
 */
public class Pago {
    // Medio de pago (constantes de FormaPago: EFECTIVO, tarjeta, transferencia, cuenta corriente...).
    private String formaPago;
    // Importe cobrado con este medio.
    private BigDecimal monto;

    // Datos opcionales del medio de pago: se muestran en el POS y se guardan en venta_pagos.
    private String referencia;   // últimos 4 díg. de tarjeta o referencia de transferencia
    private String tipoTarjeta;  // "DEBITO" / "CREDITO"
    private Integer cuotas;      // sólo crédito
    private String banco;        // transferencia (opcional)
    private String cuit;         // transferencia (opcional)
    private String cbu;          // transferencia: CBU / Alias

    /** Pago con los datos obligatorios; los datos del medio (tarjeta, banco...) se completan con los setters. */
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

    /** Texto corto para logs y listas, con el formato "forma: $monto". */
    @Override
    public String toString() {
        return formaPago + ": $" + monto;
    }
}