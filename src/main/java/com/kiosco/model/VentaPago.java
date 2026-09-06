package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'venta_pagos'.
 *
 * Pago.java sigue siendo el helper de UI (formaPago + monto); VentaPago es la
 * entidad persistida.
 *
 * Compatibilidad con VentaPagoDAO (JDBC): se conservan ventaId (@Transient),
 * setVentaId(), el constructor (ventaId, formaPago, monto) y el toString rico.
 * La relación real con Venta se mapea por 'venta' (@JoinColumn venta_id);
 * getVentaId() devuelve el id de la relación o, si no está seteada, el transient.
 */
@Entity
@Table(name = "venta_pagos")
public class VentaPago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = false)
    private Venta venta;

    @Column(name = "forma_pago", nullable = false, length = 50)
    private String formaPago;

    @Column(name = "monto", nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Column(name = "referencia", length = 255)
    private String referencia;

    @Column(name = "cuotas")
    private Integer cuotas;

    @Column(name = "banco", length = 30)
    private String banco;

    @Column(name = "tipo_tarjeta", length = 20)
    private String tipoTarjeta;

    @Column(name = "cuit", length = 13)
    private String cuit;

    @Column(name = "cbu", length = 22)
    private String cbu;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    // Compatibilidad con el DAO JDBC: no se persiste (la relación 'venta' mapea venta_id).
    @Transient
    private Integer ventaId;

    public VentaPago() {}

    public VentaPago(Integer ventaId, String formaPago, BigDecimal monto) {
        this.ventaId   = ventaId;
        this.formaPago = formaPago;
        this.monto     = monto;
    }

    // ── Constructor desde Pago (helper UI → entidad) ─────────────────────────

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

    // venta_id: la relación 'venta' es la fuente; ventaId @Transient es el fallback JDBC.
    public Integer getVentaId() { return venta != null ? venta.getId() : ventaId; }
    public void setVentaId(Integer ventaId) { this.ventaId = ventaId; }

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
     * Igualdad por identidad de base: el id. Dos precauciones propias de JPA:
     *
     * 1. Hibernate.getClass() y no getClass() pelado. Una relacion LAZY entrega un
     *    proxy, que es una subclase generada, y el getClass() del proxy NO es igual
     *    al de la instancia real de la misma fila. Verificado contra esta base: el
     *    cliente id 1 cargado como proxy y cargado directo da getClass() distintos,
     *    asi que un equals() con getClass() los daria por distintos siendo la misma
     *    fila. Hibernate.getClass() desenvuelve el proxy y devuelve la clase real.
     *
     * 2. id null = entidad transitoria: solo es igual a si misma. Dos objetos nuevos
     *    con los mismos datos son cosas distintas mientras no se persistan, porque
     *    todavia no hay identidad de base que comparar.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((VentaPago) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a proposito, y no derivado del id: al persistir, el id
     * pasa de null a un valor real, y un hashCode que dependiera de el cambiaria,
     * dejando a la entidad perdida dentro de cualquier HashSet donde ya estuviera.
     *
     * Se usa la clase literal y no getClass(), por lo mismo del punto 1: getClass()
     * sobre un proxy da otra clase, o sea otro hash, y el proxy y su instancia real
     * caerian en buckets distintos del Set.
     */
    @Override
    public int hashCode() {
        return VentaPago.class.hashCode();
    }
}
