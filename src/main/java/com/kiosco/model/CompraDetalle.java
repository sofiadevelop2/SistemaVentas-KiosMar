package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un producto de una compra: cuántos y a qué costo.
//
// Ejemplo: 24 × Helado palito frutilla a $1.500 = $36.000.
// El subtotal se recalcula solo al cambiar cantidad o precio. El precio pasa a ser el costo del
// producto. Una vez guardada la compra no se editan.
// productoId no es una columna: la pantalla manda solo el id y CompraService busca el producto.
// Tabla: compra_detalles.
//
// Quién lo usa:
//   - CompraDetalleDAO, ProductoDAO (lee y guarda en la base).
//   - CompraService.
//   - pantallas: DetalleCompraDialog, NuevaCompraFrame.
//   - otras clases del modelo: Compra.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - EAGER: lo relacionado se trae siempre, junto.
// - @Transient: un dato que NO se guarda en la base (solo se usa mientras el programa anda).
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "compra_detalles")
public class CompraDetalle extends EntidadBase {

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

    // Id del producto para cuando la pantalla todavía no tiene el objeto (@Transient: no se guarda).
    @Transient private Integer productoId;

    // Línea vacía con valores de partida: 1 unidad, precio y subtotal en cero.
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

    public Compra getCompra() { return compra; }
    public void setCompra(Compra compra) { this.compra = compra; }

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    // Devuelve el id del producto de la relación o, si no está seteada, el id informado con setProductoId().
    public Integer getProductoId() { return producto != null ? producto.getId() : productoId; }
    public void setProductoId(Integer productoId) { this.productoId = productoId; }

    public Integer getCantidad() { return cantidad; }
    // Cambia la cantidad y recalcula el subtotal.
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; calcularSubtotal(); }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    // Cambia el precio unitario y recalcula el subtotal.
    public void setPrecioUnitario(BigDecimal precioUnitario) {
        this.precioUnitario = precioUnitario;
        calcularSubtotal();
    }

    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
}
