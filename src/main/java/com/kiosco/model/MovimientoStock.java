package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'movimientos_stock'.
 *
 * tipo_movimiento era ENUM(ENTRADA,SALIDA,AJUSTE) → alterado a VARCHAR(50).
 */
@Entity
@Table(name = "movimientos_stock")
public class MovimientoStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(name = "tipo_movimiento", nullable = false, length = 50)
    private String tipoMovimiento;

    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;

    @Column(name = "stock_anterior", nullable = false)
    private Integer stockAnterior;

    @Column(name = "stock_nuevo", nullable = false)
    private Integer stockNuevo;

    @Column(name = "motivo", length = 200)
    private String motivo;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    @Column(name = "referencia_id")
    private Integer referenciaId;

    @Column(name = "referencia_tipo", length = 50)
    private String referenciaTipo;

    public MovimientoStock() {}

    public MovimientoStock(Producto producto, String tipoMovimiento, Integer cantidad,
                           Integer stockAnterior, Integer stockNuevo, String motivo,
                           Usuario usuario, Integer referenciaId, String referenciaTipo) {
        this.producto       = producto;
        this.tipoMovimiento = tipoMovimiento;
        this.cantidad       = cantidad;
        this.stockAnterior  = stockAnterior;
        this.stockNuevo     = stockNuevo;
        this.motivo         = motivo;
        this.usuario        = usuario;
        this.referenciaId   = referenciaId;
        this.referenciaTipo = referenciaTipo;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    public String getTipoMovimiento() { return tipoMovimiento; }
    public void setTipoMovimiento(String tipoMovimiento) { this.tipoMovimiento = tipoMovimiento; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

    public Integer getStockAnterior() { return stockAnterior; }
    public void setStockAnterior(Integer stockAnterior) { this.stockAnterior = stockAnterior; }

    public Integer getStockNuevo() { return stockNuevo; }
    public void setStockNuevo(Integer stockNuevo) { this.stockNuevo = stockNuevo; }

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public LocalDateTime getFechaMovimiento() { return fechaMovimiento; }
    public void setFechaMovimiento(LocalDateTime fechaMovimiento) { this.fechaMovimiento = fechaMovimiento; }

    public Integer getReferenciaId() { return referenciaId; }
    public void setReferenciaId(Integer referenciaId) { this.referenciaId = referenciaId; }

    public String getReferenciaTipo() { return referenciaTipo; }
    public void setReferenciaTipo(String referenciaTipo) { this.referenciaTipo = referenciaTipo; }

    @Override
    public String toString() {
        return String.format("%s - %s: %d unidades (%d → %d)",
            tipoMovimiento,
            producto != null ? producto.getNombre() : "Producto",
            cantidad, stockAnterior, stockNuevo);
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
        Integer otroId = ((MovimientoStock) o).getId();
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
        return MovimientoStock.class.hashCode();
    }
}
