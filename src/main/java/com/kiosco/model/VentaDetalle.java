package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un renglón de una venta: producto, cantidad, precio y subtotal.
//
// Ejemplo: 2 × Helado palito frutilla a $1.500 = $3.000 (1 devuelta).
// El precio se guarda en el renglón: si después el producto cambia de precio, la venta queda con
// el precio cobrado. El subtotal se recalcula solo. cantidadDevuelta sirve para las devoluciones.
// Tabla: venta_detalles.
//
// Quién lo usa:
//   - ProductoDAO, VentaDetalleDAO (lee y guarda en la base).
//   - VentaService.
//   - pantallas: DetalleVentaDialog, PointOfSaleFrame, TicketTexto y otras.
//   - otras clases del modelo: Venta.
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
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "venta_detalles")
public class VentaDetalle extends EntidadBase {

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

    // Constructor vacío (lo usa Hibernate al leer de la base); deja descuento y subtotal en cero.
    public VentaDetalle() {
        this.descuentoPorcentaje = BigDecimal.ZERO;
        this.subtotal            = BigDecimal.ZERO;
    }

    // Crea la línea con el precio indicado, sin descuento, y calcula su subtotal.
    public VentaDetalle(Producto producto, int cantidad, BigDecimal precioUnitario) {
        this.producto             = producto;
        this.cantidad             = cantidad;
        this.precioUnitario       = precioUnitario;
        this.descuentoPorcentaje  = BigDecimal.ZERO;
        calcularSubtotal();
    }

    // Recalcula el subtotal: precio x cantidad, menos el descuento porcentual si lo hay.
    // Queda en cero si falta el precio o la cantidad no es positiva.
    //
    // Se usa BigDecimal y no double para que el dinero no tenga errores de redondeo
    // (con double, 0.1 + 0.2 no da exactamente 0.3). Dividir por 100 es exacto en
    // BigDecimal, por eso no hace falta indicar modo de redondeo. Lo llaman los
    // constructores y los setters de cantidad, precio y descuento, así el subtotal nunca
    // queda desactualizado.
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

    public Integer getCantidadDevuelta() { return cantidadDevuelta; }
    // Guarda las unidades devueltas; quien devuelve (VentaService) valida antes que no exceda lo vendido.
    public void setCantidadDevuelta(Integer cantidadDevuelta) { this.cantidadDevuelta = cantidadDevuelta; }

    // Unidades de este ítem que todavía NO fueron devueltas.
    public Integer getCantidadDisponible() {
        return cantidad - (cantidadDevuelta != null ? cantidadDevuelta : 0);
    }
}
