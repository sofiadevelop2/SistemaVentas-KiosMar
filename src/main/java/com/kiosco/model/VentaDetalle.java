package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'venta_detalles'.
 *
 * venta_detalles (id, venta_id, producto_id, cantidad,
 *                 precio_unitario, subtotal, descuento_porcentaje)
 *
 * La lógica de calcularSubtotal() se conserva intacta.
 */
@Entity
@Table(name = "venta_detalles")
public class VentaDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = false)
    private Venta venta;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(name = "cantidad", nullable = false)
    private int cantidad;

    @Column(name = "precio_unitario", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioUnitario;

    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "descuento_porcentaje", precision = 5, scale = 2)
    private BigDecimal descuentoPorcentaje;

    @Column(name = "cantidad_devuelta")
    private Integer cantidadDevuelta = 0;

    public VentaDetalle() {
        this.descuentoPorcentaje = BigDecimal.ZERO;
        this.subtotal            = BigDecimal.ZERO;
    }

    public VentaDetalle(Producto producto, int cantidad, BigDecimal precioUnitario) {
        this.producto             = producto;
        this.cantidad             = cantidad;
        this.precioUnitario       = precioUnitario;
        this.descuentoPorcentaje  = BigDecimal.ZERO;
        calcularSubtotal();
    }

    // ── Lógica de negocio (sin cambios) ─────────────────────────────────────

    public void calcularSubtotal() {
        if (precioUnitario != null && cantidad > 0) {
            BigDecimal totalBruto = precioUnitario.multiply(new BigDecimal(cantidad));
            if (descuentoPorcentaje != null && descuentoPorcentaje.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal descuento = totalBruto.multiply(descuentoPorcentaje)
                                                 .divide(new BigDecimal(100));
                this.subtotal = totalBruto.subtract(descuento);
            } else {
                this.subtotal = totalBruto;
            }
        } else {
            this.subtotal = BigDecimal.ZERO;
        }
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Venta getVenta() { return venta; }
    public void setVenta(Venta venta) { this.venta = venta; }

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; calcularSubtotal(); }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) {
        this.precioUnitario = precioUnitario;
        calcularSubtotal();
    }

    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }

    public BigDecimal getDescuentoPorcentaje() { return descuentoPorcentaje; }
    public void setDescuentoPorcentaje(BigDecimal descuentoPorcentaje) {
        this.descuentoPorcentaje = descuentoPorcentaje;
        calcularSubtotal();
    }

    public Integer getCantidadDevuelta() { return cantidadDevuelta; }
    public void setCantidadDevuelta(Integer cantidadDevuelta) { this.cantidadDevuelta = cantidadDevuelta; }

    /** Unidades de este ítem que todavía NO fueron devueltas. */
    public Integer getCantidadDisponible() {
        return cantidad - (cantidadDevuelta != null ? cantidadDevuelta : 0);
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
        Integer otroId = ((VentaDetalle) o).getId();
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
        return VentaDetalle.class.hashCode();
    }
}
