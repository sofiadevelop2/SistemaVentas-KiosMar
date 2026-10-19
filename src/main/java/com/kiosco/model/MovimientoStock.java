package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Movimiento de stock: es una línea del "libro de existencias". Registra cada cambio en la
 * cantidad de un producto, con cuánto cambió, el stock antes y después, el motivo, el
 * usuario responsable y, si corresponde, el documento que lo originó (referencia).
 * Sirve para auditar por qué el stock tiene el valor que tiene.
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code movimientos_stock}. Colabora con {@link Producto} y {@link Usuario}.</li>
 *   <li>El tipo se guarda como texto (VARCHAR(50)) y vale ENTRADA o SALIDA (ver
 *       {@code TipoMovimientoStock}); un ajuste manual se registra como ENTRADA o SALIDA
 *       según suba o baje el stock, con el motivo en {@code motivo} y {@code referencia_tipo} AJUSTE.</li>
 *   <li>Lo generan los services en la misma transacción que modifica el stock del producto
 *       (así stock e historial no pueden quedar desparejos): {@code CompraService} al
 *       ingresar mercadería o revertir una compra cancelada, {@code ProductoService} en
 *       ajustes manuales de stock.</li>
 *   <li>Es un registro histórico: no se edita. La pantalla Movimientos de Stock lo consulta.</li>
 * </ul>
 *
 * {@code referenciaId} y {@code referenciaTipo} (constantes de {@code ReferenciaTipo}) dicen de
 * qué documento salió el movimiento, por ejemplo COMPRA con el id de la compra.
 */
@Entity
@Table(name = "movimientos_stock")
public class MovimientoStock {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Producto cuyo stock cambió. EAGER: se trae con el movimiento para mostrar su nombre en el historial.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    // ENTRADA (suma stock) o SALIDA (resta stock).
    @Column(name = "tipo_movimiento", nullable = false, length = 50)
    private String tipoMovimiento;

    // Unidades que se movieron (cantidad absoluta; el signo lo da el tipo).
    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;

    // Stock del producto justo antes del movimiento.
    @Column(name = "stock_anterior", nullable = false)
    private Integer stockAnterior;

    // Stock del producto justo después del movimiento.
    @Column(name = "stock_nuevo", nullable = false)
    private Integer stockNuevo;

    // Explicación legible (por ejemplo "Compra #15"), hasta 200 caracteres.
    @Column(name = "motivo", length = 200)
    private String motivo;

    // Usuario que originó el movimiento.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Momento del movimiento; lo asigna la base (JPA no la escribe).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    // Id del documento que originó el movimiento (compra, venta...), o null si no hay documento.
    @Column(name = "referencia_id")
    private Integer referenciaId;

    // Qué clase de documento es (constantes de ReferenciaTipo); junto con referenciaId lo identifica.
    @Column(name = "referencia_tipo", length = 50)
    private String referenciaTipo;

    /** Constructor vacío que exige JPA para poder crear el objeto al leer de la base. */
    public MovimientoStock() {}

    /**
     * Arma un movimiento completo listo para guardar. La fecha no se pasa: la pone la base.
     *
     * @param stockAnterior stock del producto antes del cambio
     * @param stockNuevo    stock del producto después del cambio
     * @param referenciaId  id del documento de origen, o null si no hay (ej. ajuste manual)
     * @param referenciaTipo tipo del documento de origen (constantes de {@code ReferenciaTipo})
     */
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

    /** Texto corto para listas: tipo, nombre del producto, cantidad y el cambio de stock (anterior → nuevo). */
    @Override
    public String toString() {
        return String.format("%s - %s: %d unidades (%d → %d)",
            tipoMovimiento,
            producto != null ? producto.getNombre() : "Producto",
            cantidad, stockAnterior, stockNuevo);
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
        Integer otroId = ((MovimientoStock) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return MovimientoStock.class.hashCode();
    }
}
