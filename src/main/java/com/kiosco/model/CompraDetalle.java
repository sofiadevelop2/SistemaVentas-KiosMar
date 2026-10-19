package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import org.hibernate.Hibernate;

/**
 * Línea de una compra: un producto, la cantidad comprada, el precio unitario y el
 * subtotal (cantidad por precio, que se recalcula al cambiar precio o cantidad).
 * Una compra tiene una línea por cada producto distinto que llegó en la factura.
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code compra_detalles}. Colabora con {@link Compra} y {@link Producto}.</li>
 *   <li>Se crean desde la pantalla Nueva Compra y {@code CompraService.registrarCompra}
 *       las persiste junto con la compra. Al registrar, el service recalcula el subtotal
 *       de cada línea, suma el total de la compra y aumenta el stock de cada producto.</li>
 *   <li>El precio unitario es el costo de compra: el service lo copia al
 *       {@code precioCompra} del producto si cambió.</li>
 *   <li>Los importes son {@code BigDecimal} (decimales exactos) para no perder centavos.</li>
 *   <li>Una vez creada la compra, las líneas no se editan (solo se consultan, por ejemplo
 *       con {@code CompraDetalleDAO.findByCompra}).</li>
 * </ul>
 *
 * {@code descripcion} y {@code precioCosto} no tienen columna en la tabla (son transitorios).
 * {@code compraId} y {@code productoId} tampoco se persisten (la relación ya los mapea),
 * pero {@code setProductoId()} sí guarda el valor: la pantalla Nueva Compra informa solo
 * el id del producto y {@code CompraService} lo usa para buscar el producto y validarlo
 * cuando no hay objeto {@code Producto} en la línea.
 */
@Entity
@Table(name = "compra_detalles")
public class CompraDetalle {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Compra a la que pertenece la línea. LAZY: no se trae hasta que se pide (evita cargar
    // la compra completa por cada línea).
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compra_id", nullable = false)
    private Compra compra;

    // Producto comprado. EAGER: se trae con la línea para mostrar su nombre en el detalle.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    // Unidades compradas (el service exige que sea mayor a cero).
    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;

    // Costo de una unidad pagado al proveedor (el service exige que sea mayor a cero).
    @Column(name = "precio_unitario", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioUnitario;

    // Precio unitario por cantidad. Se recalcula con calcularSubtotal().
    @Column(name = "subtotal", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    // Campos transitorios (@Transient: JPA no los guarda): no tienen columna en la tabla o
    // repiten lo que ya dan las relaciones. descripcion y precioCosto son datos auxiliares de la pantalla.
    @Transient private String descripcion;
    @Transient private BigDecimal precioCosto;
    @Transient private Integer compraId;
    @Transient private Integer productoId;

    /** Línea vacía con valores de partida: 1 unidad, precio y subtotal en cero. */
    public CompraDetalle() {
        this.cantidad       = 1;
        this.precioUnitario = BigDecimal.ZERO;
        this.subtotal       = BigDecimal.ZERO;
    }

    // Subtotal = precio unitario x cantidad; cero si falta alguno de los dos. Se llama desde los
    // setters de cantidad y precio para que el subtotal nunca quede desfasado. No se redondea:
    // con precio de 2 decimales y cantidad entera el resultado ya tiene, como mucho, 2 decimales.
    private void calcularSubtotal() {
        if (cantidad != null && precioUnitario != null) {
            this.subtotal = precioUnitario.multiply(new BigDecimal(cantidad));
        } else {
            this.subtotal = BigDecimal.ZERO;
        }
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

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    // Devuelve el id del producto de la relación o, si no está seteada, el id informado con setProductoId().
    public Integer getProductoId() { return producto != null ? producto.getId() : productoId; }
    public void setProductoId(Integer productoId) { this.productoId = productoId; }

    public Integer getCantidad() { return cantidad; }
    /** Cambia la cantidad y recalcula el subtotal. */
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; calcularSubtotal(); }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    /** Cambia el precio unitario y recalcula el subtotal. */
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
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((CompraDetalle) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return CompraDetalle.class.hashCode();
    }
}
