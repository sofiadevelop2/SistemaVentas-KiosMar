package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import org.hibernate.Hibernate;

/**
 * Línea de una venta: un producto, la cantidad, el precio unitario, un descuento
 * porcentual opcional y el subtotal resultante. Lleva también cuántas unidades ya
 * fueron devueltas.
 *
 * <p>El precio unitario se guarda en la línea (no se lee del producto) para que la venta
 * conserve el precio con el que se cobró aunque el producto cambie de precio después.
 * El subtotal se recalcula solo cada vez que cambian cantidad, precio o descuento.
 *
 * <p>Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a 'venta_detalles'. Colabora con Venta (a quien pertenece) y Producto (lo
 * vendido). {@code VentaService} usa {@code cantidadDevuelta} para controlar las
 * devoluciones parciales y para saber qué stock reponer al anular.
 */
@Entity
@Table(name = "venta_detalles")
public class VentaDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Venta a la que pertenece la línea. LAZY = se carga sólo cuando se la pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = false)
    private Venta venta;

    // Producto vendido. EAGER = se carga junto con la línea, porque casi siempre se
    // necesita su nombre (ticket, historial, devoluciones).
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    // Unidades vendidas.
    @Column(name = "cantidad", nullable = false)
    private int cantidad;

    // Precio de una unidad al momento de la venta. BigDecimal por ser dinero.
    @Column(name = "precio_unitario", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioUnitario;

    // Importe de la línea: precio x cantidad menos el descuento porcentual (ver calcularSubtotal).
    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    // Descuento de la línea en porcentaje (por ejemplo 10 = 10 %); cero si no hay.
    @Column(name = "descuento_porcentaje", precision = 5, scale = 2)
    private BigDecimal descuentoPorcentaje;

    // Unidades de esta línea que el cliente ya devolvió; nunca debería superar 'cantidad'.
    @Column(name = "cantidad_devuelta")
    private Integer cantidadDevuelta = 0;

    /** Constructor vacío que JPA necesita; deja descuento y subtotal en cero. */
    public VentaDetalle() {
        this.descuentoPorcentaje = BigDecimal.ZERO;
        this.subtotal            = BigDecimal.ZERO;
    }

    /** Crea la línea con el precio indicado, sin descuento, y calcula su subtotal. */
    public VentaDetalle(Producto producto, int cantidad, BigDecimal precioUnitario) {
        this.producto             = producto;
        this.cantidad             = cantidad;
        this.precioUnitario       = precioUnitario;
        this.descuentoPorcentaje  = BigDecimal.ZERO;
        calcularSubtotal();
    }

    /**
     * Recalcula el subtotal: precio x cantidad, menos el descuento porcentual si lo hay.
     * Queda en cero si falta el precio o la cantidad no es positiva.
     *
     * <p>Se usa BigDecimal y no double para que el dinero no tenga errores de redondeo
     * (con double, 0.1 + 0.2 no da exactamente 0.3). Dividir por 100 es exacto en
     * BigDecimal, por eso no hace falta indicar modo de redondeo. Lo llaman los
     * constructores y los setters de cantidad, precio y descuento, así el subtotal nunca
     * queda desactualizado.
     */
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
    /** Guarda las unidades devueltas; quien devuelve (VentaService) valida antes que no exceda lo vendido. */
    public void setCantidadDevuelta(Integer cantidadDevuelta) { this.cantidadDevuelta = cantidadDevuelta; }

    /** Unidades de este ítem que todavía NO fueron devueltas. */
    public Integer getCantidadDisponible() {
        return cantidad - (cantidadDevuelta != null ? cantidadDevuelta : 0);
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
        Integer otroId = ((VentaDetalle) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return VentaDetalle.class.hashCode();
    }
}
