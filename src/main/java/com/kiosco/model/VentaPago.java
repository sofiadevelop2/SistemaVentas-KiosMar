package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Pago de una venta guardado en la base: forma de pago, monto y datos del medio
 * (tarjeta, cuotas, banco, CUIT y CBU, esto último en transferencias), más el usuario
 * que cobró.
 *
 * <p>Una venta puede tener varios pagos (pago mixto, por ejemplo parte en efectivo y
 * parte en cuenta corriente). Estos registros son la fuente que usan los reportes por
 * forma de pago, el ticket reimpreso y la anulación, que revierte el dinero de cada
 * pago según su forma (efectivo vuelve a la caja, cuenta corriente baja la deuda).
 *
 * <p>Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a 'venta_pagos'. {@code Pago} es el objeto liviano que se arma en pantalla;
 * esta clase es la versión persistida (ver {@link #desdePago}). Colabora con Venta y
 * Usuario. CUIT es la clave tributaria argentina de 11 dígitos; CBU es el número de
 * 22 dígitos que identifica una cuenta bancaria.
 *
 * <p>La relación real con Venta es 'venta' (columna venta_id); ventaId es un valor
 * transitorio para quien sólo conoce el id, y getVentaId() devuelve el de la
 * relación o, si no está seteada, ese valor.
 */
@Entity
@Table(name = "venta_pagos")
public class VentaPago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Venta a la que pertenece el pago. LAZY = se carga sólo cuando se la pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = false)
    private Venta venta;

    // Forma de pago (efectivo, cuenta corriente, tarjeta, transferencia, etc.), guardada
    // como texto con los valores de FormaPago.
    @Column(name = "forma_pago", nullable = false, length = 50)
    private String formaPago;

    // Importe cobrado con esta forma de pago. BigDecimal por ser dinero.
    @Column(name = "monto", nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    // Dato de referencia del medio: últimos 4 dígitos de la tarjeta o referencia de la transferencia.
    @Column(name = "referencia", length = 255)
    private String referencia;

    // Cantidad de cuotas, cuando el pago es con tarjeta de crédito.
    @Column(name = "cuotas")
    private Integer cuotas;

    // Datos opcionales de la transferencia: banco, CUIT del titular y CBU o alias.
    @Column(name = "banco", length = 30)
    private String banco;

    // Débito o crédito, cuando el pago es con tarjeta.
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

    // Fecha y hora del pago. JPA no la escribe: la completa la base con su valor por defecto.
    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    // Id de la venta para quien no tiene el objeto; no se persiste (la relación 'venta' mapea venta_id).
    @Transient
    private Integer ventaId;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public VentaPago() {}

    /** Crea un pago mínimo (forma y monto) para quien conoce sólo el id de la venta; ese id no se guarda por sí solo. */
    public VentaPago(Integer ventaId, String formaPago, BigDecimal monto) {
        this.ventaId   = ventaId;
        this.formaPago = formaPago;
        this.monto     = monto;
    }

    /**
     * Crea el pago persistible a partir del objeto de pantalla, copiando forma, monto y datos del medio.
     * Lo llama la capa de datos al guardar la venta, dentro de su transacción.
     *
     * @param pago    pago ingresado en pantalla
     * @param venta   venta a la que se asocia
     * @param usuario usuario que cobró
     */
    public static VentaPago desdePago(Pago pago, Venta venta, Usuario usuario) {
        VentaPago vp = new VentaPago();
        vp.venta       = venta;
        vp.formaPago   = pago.getFormaPago();
        vp.monto       = pago.getMonto();
        vp.usuario     = usuario;
        vp.referencia  = pago.getReferencia();
        vp.tipoTarjeta = pago.getTipoTarjeta();
        vp.cuotas      = pago.getCuotas();
        vp.banco       = pago.getBanco();
        vp.cuit        = pago.getCuit();
        vp.cbu         = pago.getCbu();
        return vp;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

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
    public void setFechaPago(LocalDateTime fechaPago) { this.fechaPago = fechaPago; }

    // venta_id: la fuente es la relación 'venta'; ventaId (transitorio) se usa sólo si no hay objeto.
    public Integer getVentaId() { return venta != null ? venta.getId() : ventaId; }
    public void setVentaId(Integer ventaId) { this.ventaId = ventaId; }

    /** Texto corto para mostrar el pago (forma, monto y, si existen, tarjeta, referencia, cuotas y CBU). */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(formaPago + ": $" + monto);
        if (tipoTarjeta != null) sb.append(" [" + tipoTarjeta + "]");
        if (referencia != null && !referencia.isEmpty()) sb.append(" ref:" + referencia);
        if (cuotas != null && cuotas > 1) sb.append(" " + cuotas + "ctas");
        if (cbu != null && !cbu.isEmpty()) sb.append(" cbu:" + cbu);
        return sb.toString();
    }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((VentaPago) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return VentaPago.class.hashCode();
    }
}
