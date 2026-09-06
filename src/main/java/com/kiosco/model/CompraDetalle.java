package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'compra_detalles'.
 *
 * compra_detalles (id, compra_id, producto_id, cantidad, precio_unitario, subtotal)
 *
 * La tabla NO tiene columnas 'descripcion' ni 'precio_costo' → @Transient.
 * productoId/compraId se mantienen @Transient (la relación los mapea), pero
 * setProductoId() SÍ guarda el valor: CompraDetalleDAO.saveList usa
 * getProductoId() para el INSERT y el update de stock, y hay callers
 * (IngresoCompraFrame) que solo setean el id sin el objeto Producto.
 */
@Entity
@Table(name = "compra_detalles")
public class CompraDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compra_id", nullable = false)
    private Compra compra;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;

    @Column(name = "precio_unitario", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioUnitario;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    // ── @Transient — no existen como columnas / redundantes con las relaciones ──
    @Transient private String descripcion;
    @Transient private BigDecimal precioCosto;
    @Transient private Integer compraId;
    @Transient private Integer productoId;

    public CompraDetalle() {
        this.cantidad       = 1;
        this.precioUnitario = BigDecimal.ZERO;
        this.subtotal       = BigDecimal.ZERO;
    }

    // ── Lógica de negocio (sin cambios) ─────────────────────────────────────

    private void calcularSubtotal() {
        if (cantidad != null && precioUnitario != null) {
            this.subtotal = precioUnitario.multiply(new BigDecimal(cantidad));
        } else {
            this.subtotal = BigDecimal.ZERO;
        }
    }

    public void recalcularSubtotal() { calcularSubtotal(); }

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

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    // Devuelve el id de la relación o, si no está seteada, el transient.
    public Integer getProductoId() { return producto != null ? producto.getId() : productoId; }
    public void setProductoId(Integer productoId) { this.productoId = productoId; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; calcularSubtotal(); }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) {
        this.precioUnitario = precioUnitario;
        calcularSubtotal();
    }

    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public BigDecimal getPrecioCosto() { return precioCosto; }
    public void setPrecioCosto(BigDecimal precioCosto) { this.precioCosto = precioCosto; }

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
        Integer otroId = ((CompraDetalle) o).getId();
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
        return CompraDetalle.class.hashCode();
    }
}
