package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'compra_pagos'.
 *
 * compra_pagos (id, compra_id, forma_pago, monto, referencia, usuario_id, fecha_pago)
 */
@Entity
@Table(name = "compra_pagos")
public class CompraPago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compra_id", nullable = false)
    private Compra compra;

    @Column(name = "forma_pago", nullable = false, length = 50)
    private String formaPago;

    @Column(name = "monto", nullable = false, precision = 15, scale = 2)
    private BigDecimal monto;

    @Column(name = "referencia", length = 100)
    private String referencia;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "fecha_pago", insertable = false, updatable = false)
    private LocalDateTime fechaPago;

    // @Transient — compatibilidad con callers que usan IDs directamente
    @Transient private Integer compraId;
    @Transient private Integer usuarioId;

    public CompraPago() {
        this.fechaPago = LocalDateTime.now();
    }

    public CompraPago(Integer compraId, String formaPago, BigDecimal monto) {
        this();
        this.compraId  = compraId;
        this.formaPago = formaPago;
        this.monto     = monto;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Compra getCompra() { return compra; }
    public void setCompra(Compra compra) {
        this.compra   = compra;
        this.compraId = compra != null ? compra.getId() : null;
    }

    public Integer getCompraId() { return compra != null ? compra.getId() : compraId; }
    public void setCompraId(Integer compraId) { this.compraId = compraId; }

    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getReferencia() { return referencia; }
    public void setReferencia(String referencia) { this.referencia = referencia; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) {
        this.usuario   = usuario;
        this.usuarioId = usuario != null ? usuario.getId() : null;
    }

    public Integer getUsuarioId() { return usuario != null ? usuario.getId() : usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public LocalDateTime getFechaPago() { return fechaPago; }
    public void setFechaPago(LocalDateTime fechaPago) { this.fechaPago = fechaPago; }

    @Override
    public String toString() {
        return "Pago " + formaPago
             + " - " + com.kiosco.util.Formato.moneda(monto)
             + " - " + (fechaPago != null
                 ? fechaPago.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                 : "-");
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
        Integer otroId = ((CompraPago) o).getId();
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
        return CompraPago.class.hashCode();
    }
}
