package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Pago realizado a un proveedor por una compra: forma de pago, monto, referencia
 * (ej. número de comprobante o transferencia) y usuario que lo registró. Una compra
 * puede pagarse en varios pagos parciales; cada uno es una fila de esta clase.
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code compra_pagos}. Colabora con {@link Compra} y {@link Usuario}.</li>
 *   <li>Se crea en dos momentos: al registrar la compra con un abono inicial
 *       ({@code CompraService.registrarCompra}) y después, cuando se salda deuda desde
 *       Cuentas a Pagar ({@code CuentaPagarService.registrarPago}).</li>
 *   <li>Cada pago baja el saldo pendiente de la compra. Solo los pagos en efectivo generan
 *       además un egreso en la caja; los demás medios no mueven efectivo.</li>
 *   <li>Si un pago se anula desde Cuentas a Pagar, la fila se borra y el saldo se restituye.</li>
 *   <li>El monto es {@code BigDecimal} (decimales exactos) para no perder centavos.</li>
 * </ul>
 *
 * La fecha de pago la asigna la base de datos.
 */
@Entity
@Table(name = "compra_pagos")
public class CompraPago extends EntidadBase {

    // Compra que se está pagando. LAZY: no se trae hasta que se pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compra_id", nullable = false)
    private Compra compra;

    // Medio con que se pagó (constantes de FormaPago: EFECTIVO, DEBITO, TRANSFERENCIA, etc.).
    @Column(name = "forma_pago", nullable = false, length = 50)
    private String formaPago;

    // Importe pagado; siempre mayor a cero (lo valida el service).
    @Column(name = "monto", nullable = false, precision = 15, scale = 2)
    private BigDecimal monto;

    // Dato libre para identificar el pago (comprobante, transferencia). Al registrar la compra el
    // service pone "Pago mixto", "Abono inicial" o "Pago total".
    @Column(name = "referencia", length = 100)
    private String referencia;

    // Usuario que registró el pago.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Momento del pago. La asigna la base (JPA no la escribe).
    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    /** Pago vacío; la fecha local solo sirve para mostrarlo antes de guardar, la real la pone la base. */
    public CompraPago() {
        this.fechaPago = LocalDateTime.now();
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Compra getCompra() { return compra; }
    public void setCompra(Compra compra) { this.compra = compra; }

    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public LocalDateTime getFechaPago() { return fechaPago; }

    /** Texto corto para listas: forma de pago, monto formateado y fecha (dd/MM/yyyy HH:mm, o "-" si no tiene). */
    @Override
    public String toString() {
        return "Pago " + formaPago
             + " - " + com.kiosco.util.Formato.moneda(monto)
             + " - " + (fechaPago != null
                 ? fechaPago.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                 : "-");
    }
}
