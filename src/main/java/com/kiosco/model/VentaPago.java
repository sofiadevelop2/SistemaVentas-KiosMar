package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un pago de una venta, ya guardado en la base.
//
// Ej: EFECTIVO $1.000 y FIADO $2.000 de la venta V-00000124.
// Lo usan los reportes por forma de pago, la reimpresión del ticket y la anulación (que devuelve
// cada pago según su forma: el efectivo sale de la caja, el fiado baja la deuda).
// Se arma desde un Pago con desdePago. Tabla: venta_pagos.
//
// Quién lo usa:
//   - UsuarioDAO, VentaPagoDAO (lee y guarda en la base).
//   - VentaService.
//   - pantallas: DetalleVentaDialog, HistorialVentasFrame.
//   - otras clases del modelo: Venta.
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
@Table(name = "venta_pagos")
public class VentaPago extends EntidadBase {

    // Venta a la que pertenece el pago. LAZY = se carga sólo cuando se la pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = false)
    private Venta venta;

    // Forma de pago, como texto (FormaPago). Ejemplo: "EFECTIVO", "TRANSFERENCIA", "FIADO".
    @Column(name = "forma_pago", nullable = false, length = 50)
    private String formaPago;

    // Importe cobrado con esta forma de pago. BigDecimal por ser dinero.
    @Column(name = "monto", nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    // Dato de referencia opcional. Ejemplo: el número de la transferencia.
    @Column(name = "referencia", length = 255)
    private String referencia;

    // Cuotas: quedó de cuando se cobraba con tarjeta. Hoy no se usa (sacar la columna pide una migración).
    @Column(name = "cuotas")
    private Integer cuotas;

    // Datos opcionales de la transferencia: banco, CUIT del titular y CBU o alias.
    @Column(name = "banco", length = 30)
    private String banco;

    // Tipo de tarjeta: quedó de cuando se cobraba con tarjeta. Hoy no se usa.
    @Column(name = "tipo_tarjeta", length = 20)
    private String tipoTarjeta;

    @Column(name = "cuit", length = 13)
    private String cuit;

    @Column(name = "cbu", length = 22)
    private String cbu;

    // Usuario que cobró este pago. LAZY = se carga sólo cuando se lo pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Fecha y hora del pago. Java no la escribe: la completa la base con su valor por defecto.
    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public VentaPago() {}

    // Crea el pago que se guarda en la base a partir del objeto de pantalla, copiando forma, monto y datos del medio.
    // Lo llama la capa de datos al guardar la venta, dentro de su transacción.
    //
    // pago = pago ingresado en pantalla
    // venta = venta a la que se asocia
    // usuario = usuario que cobró
    public static VentaPago desdePago(Pago pago, Venta venta, Usuario usuario) {
        VentaPago nuevo = new VentaPago();
        nuevo.venta       = venta;
        nuevo.formaPago   = pago.getFormaPago();
        nuevo.monto       = pago.getMonto();
        nuevo.usuario     = usuario;
        nuevo.referencia  = pago.getReferencia();
        nuevo.tipoTarjeta = pago.getTipoTarjeta();
        nuevo.cuotas      = pago.getCuotas();
        nuevo.banco       = pago.getBanco();
        nuevo.cuit        = pago.getCuit();
        nuevo.cbu         = pago.getCbu();
        return nuevo;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Venta getVenta() { return venta; }
    public void setVenta(Venta venta) { this.venta = venta; }

    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }

    public Integer getCuotas() { return cuotas; }
    public void setCuotas(Integer cuotas) { this.cuotas = cuotas; }

    public String getBanco() { return banco; }
    public void setBanco(String banco) { this.banco = banco; }

    public String getTipoTarjeta() { return tipoTarjeta; }
    public void setTipoTarjeta(String tipoTarjeta) { this.tipoTarjeta = tipoTarjeta; }

    public String getCuit() { return cuit; }
    public void setCuit(String cuit) { this.cuit = cuit; }

    public String getCbu() { return cbu; }
    public void setCbu(String cbu) { this.cbu = cbu; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public LocalDateTime getFechaPago() { return fechaPago; }

    // Texto corto del pago, con los datos que tenga. Ejemplo: "TRANSFERENCIA: $2000 ref:4471".
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(formaPago + ": $" + monto);
        if (tipoTarjeta != null) sb.append(" [" + tipoTarjeta + "]");
        if (referencia != null && !referencia.isEmpty()) sb.append(" ref:" + referencia);
        if (cuotas != null && cuotas > 1) sb.append(" " + cuotas + "ctas");
        if (cbu != null && !cbu.isEmpty()) sb.append(" cbu:" + cbu);
        return sb.toString();
    }
}
