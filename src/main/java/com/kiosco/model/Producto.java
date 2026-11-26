package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un producto del kiosco (una fila de la tabla productos).
//
// Un producto que vende el kiosco. Ejemplo: Helado palito frutilla, costo $1.000, venta $1.500,
// stock 30, mínimo 10, vence 15/12.
// - Cada uno elige si controla stock y vencimiento.
// - La categoría y el proveedor se cargan junto (EAGER), para usarlos después de cerrar la conexión.
// - El código de barras no se repite.
// - Con ventas o compras no se borra: se da de baja (marca activo).
// - isStockBajo(), isVencido() e isPorVencer() se calculan al preguntar; no son columnas.
// Tabla: productos.
//
// Quién lo usa:
//   - CategoriaDAO, MovimientoStockDAO, ProductoDAO y otros DAO (lee y guarda en la base).
//   - CompraService, ProductoService, VentaService.
//   - pantallas: DetalleCompraDialog, DetalleVentaDialog, ExportacionFrame y otras.
//   - otras clases del modelo: CompraDetalle, MovimientoStock, Venta y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - Boolean (con mayúscula): sí / no / vacío (null). boolean (minúscula): solo sí / no.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "productos")
public class Producto extends EntidadBase {

    // Código de barras del producto (el que lee el escáner). Es único: no puede haber dos productos con el mismo.
    @Column(name = "codigo_barras", unique = true, length = 50)
    private String codigoBarras;

    // Nombre que ve el usuario en el POS, los listados y el ticket.
    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    // Detalle libre del producto (opcional).
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    // Categoría (Bebidas, Golosinas...). Al guardar es obligatoria (lo revisa ProductoService).
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "categoria_id")
    private Categoria categoria;

    // Proveedor habitual del producto. Opcional.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "proveedor_id")
    private Proveedor proveedor;

    // Costo: lo que le cuesta al kiosco cada unidad. Se actualiza al recibir una compra con otro precio.
    @Column(name = "precio_compra", precision = 10, scale = 2)
    private BigDecimal precioCompra;

    // Precio al público: el que se cobra en el POS. Obligatorio.
    @Column(name = "precio_venta", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioVenta;

    // Unidades disponibles hoy. Sube con las compras y baja con las ventas.
    @Column(name = "stock_actual")
    private Integer stockActual;

    // Umbral de reposición: con este stock o menos el producto se considera con stock bajo.
    @Column(name = "stock_minimo")
    private Integer stockMinimo;

    // Cantidad tope que conviene tener en el local.
    @Column(name = "stock_maximo")
    private Integer stockMaximo;

    // Cómo se cuenta el producto (unidad, kg, etc.), texto libre.
    @Column(name = "unidad_medida", length = 20)
    private String unidadMedida;

    // Fecha de vencimiento del producto; solo se tiene en cuenta si controla vencimiento.
    @Column(name = "fecha_vencimiento")
    private LocalDate fechaVencimiento;

    // Si es false, el producto no lleva control de existencias y nunca figura con stock bajo.
    @Column(name = "controla_stock")
    private Boolean controlaStock;

    // Si es true, se vigila la fecha de vencimiento (alertas de vencido / por vencer).
    @Column(name = "controla_vencimiento")
    private Boolean controlaVencimiento;

    // Baja lógica: false significa dado de baja (sale de circulación, pero el historial se conserva).
    @Column(name = "activo")
    private Boolean activo;

    // Momento en que la base insertó la fila; la completa la base y Java nunca la escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // La base de datos la actualiza sola (ON UPDATE CURRENT_TIMESTAMP); Java no la escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_actualizacion", insertable = false, updatable = false)
    private LocalDateTime fechaActualizacion;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Producto() {}

    // ── Getters y Setters ────────────────────────────────────────────────────

    public String getCodigoBarras() { return codigoBarras; }
    public void setCodigoBarras(String codigoBarras) { this.codigoBarras = codigoBarras; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Categoria getCategoria() { return categoria; }
    public void setCategoria(Categoria categoria) { this.categoria = categoria; }

    public Proveedor getProveedor() { return proveedor; }
    public void setProveedor(Proveedor proveedor) { this.proveedor = proveedor; }

    public BigDecimal getPrecioCompra() { return precioCompra; }
    public void setPrecioCompra(BigDecimal precioCompra) { this.precioCompra = precioCompra; }

    public BigDecimal getPrecioVenta() { return precioVenta; }
    public void setPrecioVenta(BigDecimal precioVenta) { this.precioVenta = precioVenta; }

    public Integer getStockActual() { return stockActual; }
    public void setStockActual(Integer stockActual) { this.stockActual = stockActual; }

    public Integer getStockMinimo() { return stockMinimo; }
    public void setStockMinimo(Integer stockMinimo) { this.stockMinimo = stockMinimo; }

    public Integer getStockMaximo() { return stockMaximo; }
    public void setStockMaximo(Integer stockMaximo) { this.stockMaximo = stockMaximo; }

    public String getUnidadMedida() { return unidadMedida; }
    public void setUnidadMedida(String unidadMedida) { this.unidadMedida = unidadMedida; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public Boolean getControlaStock() { return controlaStock; }
    public void setControlaStock(Boolean controlaStock) { this.controlaStock = controlaStock; }

    public Boolean getControlaVencimiento() { return controlaVencimiento; }
    public void setControlaVencimiento(Boolean controlaVencimiento) { this.controlaVencimiento = controlaVencimiento; }

    // Seguro si está vacío: la columna admite NULL, y un producto sin marca no está activo.
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    // Indica si el stock actual llegó al mínimo o por debajo; sólo aplica si el producto controla stock.
    // Un stock o un mínimo sin cargar se toman como 0 para esta comparación. Es la regla simple
    // (stock actual menor o igual al mínimo) y no usa el porcentaje configurable de aviso.
    public boolean isStockBajo() {
        // Boolean.TRUE.equals tolera valores nulos.
        if (Boolean.TRUE.equals(this.controlaStock)) {
            int actual = (this.stockActual != null) ? this.stockActual : 0;
            int minimo = (this.stockMinimo != null) ? this.stockMinimo : 0;
            return actual <= minimo;
        }
        return false; // Sin control de stock (o nulo) nunca se considera bajo
    }

    // Indica si el producto controla vencimiento y su fecha ya pasó (la fecha es anterior a hoy).
    public boolean isVencido() {
        // Boolean.TRUE.equals tolera el valor nulo (productos cargados con el alta rápida).
        return Boolean.TRUE.equals(controlaVencimiento) && fechaVencimiento != null &&
               fechaVencimiento.isBefore(LocalDate.now());
    }

    // Indica si el producto controla vencimiento y su fecha es anterior a dentro de 7 días.
    // La comparación es "anterior a hoy + 7", por lo que un producto ya vencido también da true.
    public boolean isPorVencer() {
        if (!Boolean.TRUE.equals(controlaVencimiento) || fechaVencimiento == null) return false;
        return fechaVencimiento.isBefore(LocalDate.now().plusDays(7));
    }

    // Nombre de la categoría, o "Sin categoría" si no tiene una asignada.
    public String getNombreCategoria() {
        return categoria != null ? categoria.getNombre() : "Sin categoría";
    }

    // Nombre del proveedor, o "Sin proveedor" si no tiene uno asignado.
    public String getNombreProveedor() {
        return proveedor != null ? proveedor.getNombre() : "Sin proveedor";
    }

    // Ganancia por unidad: precio de venta menos costo. Es null si falta el costo o el precio,
    // o si alguno no es mayor a cero (sin esos dos datos la ganancia no se puede saber).
    public BigDecimal getMargen() {
        if (!tieneCostoYPrecio()) return null;
        return precioVenta.subtract(precioCompra);
    }

    // Ganancia como porcentaje del precio de venta (por ejemplo, costo $80 y precio $100 da 20).
    // Es null en los mismos casos que getMargen().
    public BigDecimal getMargenPorcentaje() {
        if (!tieneCostoYPrecio()) return null;
        BigDecimal parteDelPrecio = getMargen().divide(precioVenta, 4, RoundingMode.HALF_UP);
        return parteDelPrecio.multiply(new BigDecimal("100"));
    }

    private boolean tieneCostoYPrecio() {
        return precioCompra != null && precioCompra.compareTo(BigDecimal.ZERO) > 0
            && precioVenta != null && precioVenta.compareTo(BigDecimal.ZERO) > 0;
    }

    // Cuánto vale lo que hay en el depósito, a precio de venta (precio × stock actual).
    public BigDecimal getValorEnStock() {
        if (precioVenta == null || stockActual == null) return BigDecimal.ZERO;
        return precioVenta.multiply(new BigDecimal(stockActual));
    }

    // Estado del producto para los reportes. Gana el primero que se cumple, así un producto
    // agotado figura como SIN STOCK aunque además esté vencido.
    public String getEstado() {
        if (stockActual == null || stockActual <= 0) return "SIN STOCK";
        if (isVencido()) return "VENCIDO";
        if (isPorVencer()) return "POR VENCER";
        if (isStockBajo()) return "STOCK BAJO";
        return "NORMAL";
    }

    // Nombre del producto seguido del código de barras entre paréntesis, si lo tiene.
    @Override
    public String toString() {
        return nombre + (codigoBarras != null ? " (" + codigoBarras + ")" : "");
    }
}
