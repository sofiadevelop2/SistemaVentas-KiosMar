package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Producto del catálogo: cada artículo que el kiosco vende. Guarda el código de barras,
 * los precios de compra (costo) y de venta, el stock actual, el mínimo y el máximo, y la
 * fecha de vencimiento. Cada producto decide si controla stock y/o vencimiento.
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code productos}. Colabora con {@link Categoria} y {@link Proveedor}.</li>
 *   <li>Categoría y proveedor se cargan EAGER (junto con el producto) para poder usarlos
 *       después de cerrar el {@code EntityManager} (el objeto que representa la sesión de trabajo
 *       con la base); con carga LAZY (diferida) fallarían al pedirlos con la sesión cerrada.</li>
 *   <li>Se puede buscar por código de barras (único). {@code ProductoService} valida el alta
 *       y la edición; {@code CompraService} suma stock y actualiza el costo al recibir mercadería;
 *       {@code VentaService} controla el stock disponible al vender.</li>
 *   <li>Los ajustes manuales y las compras dejan un {@link MovimientoStock} por cada cambio de stock.</li>
 *   <li>Si el producto ya tiene ventas o compras, no se puede eliminar: se lo da de baja de
 *       forma lógica con la marca {@code activo}, para conservar el historial.</li>
 *   <li>Los precios son {@code BigDecimal} (decimales exactos) para no perder centavos.</li>
 *   <li>Los indicadores de estado ({@link #isStockBajo()}, {@link #isVencido()},
 *       {@link #isPorVencer()}) se calculan al consultarlos; no son columnas.</li>
 * </ul>
 */
@Entity
@Table(name = "productos")
public class Producto {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Código de barras del producto (el que lee el escáner). Es único: no puede haber dos productos con el mismo.
    @Column(name = "codigo_barras", unique = true, length = 50)
    private String codigoBarras;

    // Nombre que ve el usuario en el POS, los listados y el ticket.
    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    // Detalle libre del producto (opcional).
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    // Rubro del producto (bebidas, golosinas...). Opcional.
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

    // Momento en que la base insertó la fila; la completa la base y JPA nunca la escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // La base de datos la actualiza sola (ON UPDATE CURRENT_TIMESTAMP); JPA no la escribe.
    @Column(name = "fecha_actualizacion", insertable = false, updatable = false)
    private LocalDateTime fechaActualizacion;

    /** Constructor vacío que exige JPA para poder crear el objeto al leer de la base. */
    public Producto() {}

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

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

    /** Null-safe: la columna admite NULL, y un producto sin marca no está activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }

    /**
     * Indica si el stock actual llegó al mínimo o por debajo; sólo aplica si el producto controla stock.
     * Un stock o un mínimo sin cargar se toman como 0 para esta comparación. Es la regla simple
     * (stock actual menor o igual al mínimo) y no usa el porcentaje configurable de aviso.
     */
    public boolean isStockBajo() {
        // Boolean.TRUE.equals tolera valores nulos.
        if (Boolean.TRUE.equals(this.controlaStock)) {
            int actual = (this.stockActual != null) ? this.stockActual : 0;
            int minimo = (this.stockMinimo != null) ? this.stockMinimo : 0;
            return actual <= minimo;
        }
        return false; // Sin control de stock (o nulo) nunca se considera bajo
    }

    /** Indica si el producto controla vencimiento y su fecha ya pasó (la fecha es anterior a hoy). */
    public boolean isVencido() {
        return controlaVencimiento && fechaVencimiento != null &&
               fechaVencimiento.isBefore(LocalDate.now());
    }

    /**
     * Indica si el producto controla vencimiento y su fecha es anterior a dentro de 7 días.
     * La comparación es "anterior a hoy + 7", por lo que un producto ya vencido también da true.
     */
    public boolean isPorVencer() {
        if (!controlaVencimiento || fechaVencimiento == null) return false;
        return fechaVencimiento.isBefore(LocalDate.now().plusDays(7));
    }

    /** Nombre de la categoría, o "Sin categoría" si no tiene una asignada. */
    public String getNombreCategoria() {
        return categoria != null ? categoria.getNombre() : "Sin categoría";
    }

    /** Nombre del proveedor, o "Sin proveedor" si no tiene uno asignado. */
    public String getNombreProveedor() {
        return proveedor != null ? proveedor.getNombre() : "Sin proveedor";
    }

    /**
     * Ganancia por unidad: precio de venta menos costo. Es null si falta el costo o el precio,
     * o si alguno no es mayor a cero (sin esos dos datos la ganancia no se puede saber).
     */
    public BigDecimal getMargen() {
        if (!tieneCostoYPrecio()) return null;
        return precioVenta.subtract(precioCompra);
    }

    /**
     * Ganancia como porcentaje del precio de venta (por ejemplo, costo $80 y precio $100 da 20).
     * Es null en los mismos casos que {@link #getMargen()}.
     */
    public BigDecimal getMargenPorcentaje() {
        if (!tieneCostoYPrecio()) return null;
        BigDecimal parteDelPrecio = getMargen().divide(precioVenta, 4, RoundingMode.HALF_UP);
        return parteDelPrecio.multiply(new BigDecimal("100"));
    }

    private boolean tieneCostoYPrecio() {
        return precioCompra != null && precioCompra.compareTo(BigDecimal.ZERO) > 0
            && precioVenta != null && precioVenta.compareTo(BigDecimal.ZERO) > 0;
    }

    /** Cuánto vale lo que hay en el depósito, a precio de venta (precio × stock actual). */
    public BigDecimal getValorEnStock() {
        if (precioVenta == null || stockActual == null) return BigDecimal.ZERO;
        return precioVenta.multiply(new BigDecimal(stockActual));
    }

    /**
     * Estado del producto para los reportes. Gana el primero que se cumple, así un producto
     * agotado figura como SIN STOCK aunque además esté vencido.
     */
    public String getEstado() {
        if (stockActual == null || stockActual <= 0) return "SIN STOCK";
        if (isVencido()) return "VENCIDO";
        if (isPorVencer()) return "POR VENCER";
        if (isStockBajo()) return "STOCK BAJO";
        return "NORMAL";
    }

    /** Nombre del producto seguido del código de barras entre paréntesis, si lo tiene. */
    @Override
    public String toString() {
        return nombre + (codigoBarras != null ? " (" + codigoBarras + ")" : "");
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
        Integer otroId = ((Producto) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Producto.class.hashCode();
    }
}
