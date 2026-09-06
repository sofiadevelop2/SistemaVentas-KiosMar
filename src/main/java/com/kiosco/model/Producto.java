package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'productos'.
 *
 * categoria y proveedor son @ManyToOne EAGER: se cargan junto con el producto
 * para poder usarlos (getCategoria().getNombre(), etc.) después de cerrar el
 * EntityManager, igual que Usuario.rol. Se conserva toda la lógica de negocio
 * del POJO original (acceso por campos: las anotaciones van sobre los atributos).
 */
@Entity
@Table(name = "productos")
public class Producto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "codigo_barras", unique = true, length = 50)
    private String codigoBarras;

    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "categoria_id")
    private Categoria categoria;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "proveedor_id")
    private Proveedor proveedor;

    @Column(name = "precio_compra", precision = 10, scale = 2)
    private BigDecimal precioCompra;

    @Column(name = "precio_venta", nullable = false, precision = 10, scale = 2)
    private BigDecimal precioVenta;

    @Column(name = "stock_actual")
    private Integer stockActual;

    @Column(name = "stock_minimo")
    private Integer stockMinimo;

    @Column(name = "stock_maximo")
    private Integer stockMaximo;

    @Column(name = "unidad_medida", length = 20)
    private String unidadMedida;

    @Column(name = "fecha_vencimiento")
    private LocalDate fechaVencimiento;

    @Column(name = "controla_stock")
    private Boolean controlaStock;

    @Column(name = "controla_vencimiento")
    private Boolean controlaVencimiento;

    @Column(name = "activo")
    private Boolean activo;

    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // La BD la actualiza sola (ON UPDATE CURRENT_TIMESTAMP); JPA no la escribe.
    @Column(name = "fecha_actualizacion", insertable = false, updatable = false)
    private LocalDateTime fechaActualizacion;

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

    /** Null-safe: la columna admite NULL, y un producto sin marca no esta activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }

    // ── Lógica de negocio (sin cambios respecto al POJO original) ─────────────

    public boolean isStockBajo() {
        // Usar Boolean.TRUE.equals para manejar nulos de forma segura
        if (Boolean.TRUE.equals(this.controlaStock)) {
            int actual = (this.stockActual != null) ? this.stockActual : 0;
            int minimo = (this.stockMinimo != null) ? this.stockMinimo : 0;
            return actual <= minimo;
        }
        return false; // Si no controla stock o es null, no es bajo stock
    }

    public boolean isVencido() {
        return controlaVencimiento && fechaVencimiento != null &&
               fechaVencimiento.isBefore(LocalDate.now());
    }

    public boolean isPorVencer() {
        if (!controlaVencimiento || fechaVencimiento == null) return false;
        return fechaVencimiento.isBefore(LocalDate.now().plusDays(7));
    }

    public long getDiasParaVencer() {
        if (!controlaVencimiento || fechaVencimiento == null) return -1;
        return java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), fechaVencimiento);
    }

    // Métodos para manejo de stock
    public void descontarStock(Integer cantidad) {
        if (!Boolean.TRUE.equals(controlaStock)) return;
        if (cantidad <= 0) throw new IllegalArgumentException("Cantidad inválida");
        if (stockActual < cantidad) throw new IllegalArgumentException("Stock insuficiente");
        this.stockActual -= cantidad;
    }

    public void agregarStock(Integer cantidad) {
        if (!Boolean.TRUE.equals(controlaStock)) return;
        if (cantidad <= 0) throw new IllegalArgumentException("Cantidad inválida");
        this.stockActual = (this.stockActual == null ? 0 : this.stockActual) + cantidad;
    }

    public boolean hayStockSuficiente(Integer cantidad) {
        if (!controlaStock || cantidad == null || cantidad <= 0) {
            return true; // No controla stock o cantidad inválida
        }
        return stockActual >= cantidad;
    }

    @Override
    public String toString() {
        return nombre + (codigoBarras != null ? " (" + codigoBarras + ")" : "");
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
        Integer otroId = ((Producto) o).getId();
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
        return Producto.class.hashCode();
    }
}
