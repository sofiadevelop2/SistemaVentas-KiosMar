package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un pago al proveedor por una compra.
//
// Ej: $10.000 en efectivo, el 23/11, por rocio.
// Una compra se puede pagar en varias veces; cada pago baja lo que se debe. Solo el efectivo sale
// de la caja. Si se anula desde Cuentas a Pagar, la fila se borra y la deuda vuelve.
// Tabla: compra_pagos (la fecha la pone la base).
//
// Quién lo usa:
//   - CompraPagoDAO, UsuarioDAO (lee y guarda en la base).
//   - CompraService, CuentaPagarService.
//   - pantallas: CuentasPagarFrame, DetalleCompraDialog, NuevaCompraFrame y otras.
//   - otras clases del modelo: Compra.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "compra_pagos")
public class CompraPago extends EntidadBase {

    // Compra que se está pagando. LAZY: no se trae hasta que se pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compra_id", nullable = false)
    private Compra compra;

    // Medio con que se pagó (constantes de FormaPago: EFECTIVO o TRANSFERENCIA).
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

    // Momento del pago. La asigna la base (Java no la escribe).
    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    // Pago vacío; la fecha local solo sirve para mostrarlo antes de guardar, la real la pone la base.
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

    // Texto corto para listas: forma de pago, monto formateado y fecha (dd/MM/yyyy HH:mm, o "-" si no tiene).
    @Override
    public String toString() {
        return "Pago " + formaPago
             + " - " + com.kiosco.util.Formato.moneda(monto)
             + " - " + (fechaPago != null
                 ? fechaPago.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                 : "-");
    }
}
