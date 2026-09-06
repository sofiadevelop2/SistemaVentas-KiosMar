package com.kiosco.model;

import com.kiosco.constants.EstadoCompra;
import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'compras'.
 *
 * La columna real se llama 'estado' (no 'estado_compra'); el getter mantiene
 * getEstadoCompra() por compatibilidad. fecha_compra es DATE en la BD → se
 * mapea como LocalDate con getter/setter de compatibilidad que aceptan/devuelven
 * LocalDateTime (como el POJO original).
 */
@Entity
@Table(name = "compras")
public class Compra {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "proveedor_id", nullable = false)
    private Proveedor proveedor;

    @Column(name = "numero_factura", length = 50)
    private String numeroFactura;

    // fecha_compra es DATE en BD → LocalDate
    @Column(name = "fecha_compra", nullable = false)
    private LocalDate fechaCompraDate;

    @Column(name = "total_compra", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalCompra;

    @Column(name = "forma_pago", length = 50)
    private String formaPago;

    @Column(name = "saldo_pendiente", precision = 12, scale = 2)
    private BigDecimal saldoPendiente;

    @Column(name = "fecha_vencimiento")
    private LocalDate fechaVencimiento;

    // columna real: 'estado' (no 'estado_compra')
    @Column(name = "estado", length = 20)
    private String estadoCompra;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "observaciones", columnDefinition = "TEXT")
    private String observaciones;

    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Sin orphanRemoval, a propósito. Antes estaba en true y era una mina: si alguien
    // hacía em.merge(compra) con esta colección YA INICIALIZADA y con menos elementos
    // que los que hay en la BD, Hibernate BORRABA los faltantes, en silencio y sin
    // error. La seguridad dependía de que nadie tocara compra.getDetalles() antes de
    // un merge — o sea, de que todos leyeran un comentario. Un `size()` agregado para
    // loguear alcanzaba para borrar filas de una compra real.
    //
    // Y no aportaba nada: los detalles de una compra no se editan después de creada.
    // registrarCompra los persiste junto con la compra y nadie los quita después.
    //
    // REMOVE se conserva (no se pasa a {PERSIST, MERGE} a secas) porque
    // CompraDAO.delete hace em.remove(compra) y las FK compra_detalles.compra_id y
    // compra_pagos.compra_id son NO ACTION: sin la cascada de borrado, eliminar una
    // compra fallaría contra la restricción de la base. Se dejan afuera REFRESH y
    // DETACH, que nadie usa. Quitar orphanRemoval ya elimina el riesgo por completo:
    // el borrado silencioso lo causaba esa marca, no la cascada.
    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraDetalle> detalles = new ArrayList<>();

    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraPago> pagos = new ArrayList<>();

    // @Transient — compatibilidad con callers que usan IDs directamente
    @Transient private Integer proveedorId;
    @Transient private Integer usuarioId;

    public Compra() {
        this.fechaCompraDate = LocalDate.now();
        this.estadoCompra    = EstadoCompra.PENDIENTE;
        this.totalCompra     = BigDecimal.ZERO;
        this.saldoPendiente  = BigDecimal.ZERO;
    }

    // ── Lógica de negocio (sin cambios) ─────────────────────────────────────

    public void recalcularTotales() {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle d : detalles) total = total.add(d.getSubtotal());
        this.totalCompra    = total;
        this.saldoPendiente = total;
    }

    // ── Compatibilidad: callers usan getFechaCompra() → LocalDateTime ────────

    public LocalDateTime getFechaCompra() {
        return fechaCompraDate != null ? fechaCompraDate.atStartOfDay() : null;
    }

    public void setFechaCompra(LocalDateTime fechaCompra) {
        this.fechaCompraDate = fechaCompra != null ? fechaCompra.toLocalDate() : null;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Proveedor getProveedor() { return proveedor; }
    public void setProveedor(Proveedor proveedor) {
        this.proveedor   = proveedor;
        this.proveedorId = proveedor != null ? proveedor.getId() : null;
    }

    public Integer getProveedorId() { return proveedor != null ? proveedor.getId() : proveedorId; }
    public void setProveedorId(Integer proveedorId) { this.proveedorId = proveedorId; }

    public String getNumeroFactura() { return numeroFactura; }
    public void setNumeroFactura(String numeroFactura) { this.numeroFactura = numeroFactura; }

    public BigDecimal getTotalCompra() { return totalCompra; }
    public BigDecimal totalCompra()    { return totalCompra; } // alias del POJO original
    public void setTotalCompra(BigDecimal totalCompra) { this.totalCompra = totalCompra; }

    public String getEstadoCompra() { return estadoCompra; }
    public void setEstadoCompra(String estadoCompra) { this.estadoCompra = estadoCompra; }

    /**
     * Saldo pendiente sin nulos. La columna admite NULL y media docena de
     * pantallas venían escribiendo {@code saldo != null ? saldo : ZERO} por su
     * cuenta antes de poder operar con él.
     */
    @Transient
    public BigDecimal getSaldoPendienteOCero() {
        return saldoPendiente != null ? saldoPendiente : BigDecimal.ZERO;
    }

    /**
     * Si a esta compra le falta pagar algo.
     *
     * Es la MISMA regla que usa {@link #getEstadoPago()} para decir "Pagada",
     * expresada una sola vez. Antes vivía repetida en cuatro pantallas
     * (CuentasPagar ×2, HistorialCompras, ProveedorHistorial), cada una con su
     * propio manejo del null: el escenario exacto en el que dos pantallas
     * empiezan a dar cifras distintas sobre la misma plata.
     */
    @Transient
    public boolean tieneSaldoPendiente() {
        return getSaldoPendienteOCero().compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Estado de PAGO derivado del saldo pendiente (NO persistido, @Transient).
     * Independiente del estado logístico (estadoCompra): responde "¿le pagué al
     * proveedor?". saldo == total → "Sin pagos"; 0 &lt; saldo &lt; total → "Pago
     * parcial"; saldo == 0 → "Pagada".
     */
    @Transient
    public String getEstadoPago() {
        // Se apoya en tieneSaldoPendiente() para que "Pagada" y "tiene saldo"
        // no puedan discrepar nunca: son la misma pregunta.
        if (!tieneSaldoPendiente()) return "Pagada";
        BigDecimal total = totalCompra != null ? totalCompra : BigDecimal.ZERO;
        if (getSaldoPendienteOCero().compareTo(total) >= 0) return "Sin pagos";
        return "Pago parcial";
    }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) {
        this.usuario   = usuario;
        this.usuarioId = usuario != null ? usuario.getId() : null;
    }

    public Integer getUsuarioId() { return usuario != null ? usuario.getId() : usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public BigDecimal getSaldoPendiente() { return saldoPendiente; }
    public void setSaldoPendiente(BigDecimal saldoPendiente) { this.saldoPendiente = saldoPendiente; }

    public String getFormaPago() { return formaPago; }
    public void setFormaPago(String formaPago) { this.formaPago = formaPago; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public List<CompraDetalle> getDetalles() { return detalles; }
    public void setDetalles(List<CompraDetalle> detalles) { this.detalles = detalles; }

    public List<CompraPago> getPagos() { return pagos; }
    public void setPagos(List<CompraPago> pagos) { this.pagos = pagos; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }

    @Override
    public String toString() {
        return "Compra " + (numeroFactura != null ? numeroFactura : "N° " + id)
             + " - " + estadoCompra
             + " - " + com.kiosco.util.Formato.moneda(totalCompra);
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
        Integer otroId = ((Compra) o).getId();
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
        return Compra.class.hashCode();
    }
}
