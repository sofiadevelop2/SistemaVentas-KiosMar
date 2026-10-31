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
 * Compra de mercadería a un proveedor: es el "encabezado" de la factura que el kiosco
 * recibe cuando repone productos. Guarda el proveedor, el número de factura, el total,
 * la forma de pago, el saldo que todavía se le debe al proveedor, la fecha de
 * vencimiento de esa deuda y el estado de la compra. De ella cuelgan sus líneas
 * ({@link CompraDetalle}, un producto por línea) y sus pagos ({@link CompraPago}).
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: la forma estándar de Java de guardar objetos
 *       en tablas): se mapea a la tabla {@code compras}.</li>
 *   <li>Colabora con {@link Proveedor}, {@link Usuario} (quien registró la compra),
 *       {@link CompraDetalle} y {@link CompraPago}.</li>
 *   <li>La crea y completa {@code CompraService.registrarCompra}, que calcula el total, el
 *       saldo y el estado, y exige el permiso de compras. Los pagos posteriores los
 *       registra {@code CuentaPagarService}, que va bajando el saldo pendiente.</li>
 *   <li>El estado de la compra ({@code estadoCompra}) es logístico: indica si la mercadería
 *       ingresó. Si la compra está paga o no se deduce del saldo pendiente
 *       (ver {@link #getEstadoPago()}).</li>
 *   <li>Los importes son {@code BigDecimal} (decimales exactos) y no {@code double}, para
 *       no arrastrar errores de redondeo al sumar dinero.</li>
 * </ul>
 *
 * La columna se llama {@code estado} pero el atributo y el getter usan "estadoCompra".
 * {@code fecha_compra} es DATE en la base (sin hora): internamente es {@code LocalDate}, y
 * {@code getFechaCompra()}/{@code setFechaCompra()} la exponen como {@code LocalDateTime}
 * (a las 00:00) para quienes la piden con hora.
 */
@Entity
@Table(name = "compras")
public class Compra {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Proveedor al que se le compró. EAGER: se trae junto con la compra, así los listados
    // pueden mostrar su nombre aunque la sesión de la base ya se haya cerrado.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "proveedor_id", nullable = false)
    private Proveedor proveedor;

    // Número de la factura o remito del proveedor (texto libre, opcional).
    @Column(name = "numero_factura", length = 50)
    private String numeroFactura;

    // Fecha de la compra (columna DATE, sin hora).
    @Column(name = "fecha_compra", nullable = false)
    private LocalDate fechaCompraDate;

    // Total de la compra: suma de los subtotales de los detalles. Lo calcula el service al registrar.
    @Column(name = "total_compra", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalCompra;

    // Forma de pago de la compra (constantes de FormaPago): la del único pago, MIXTO si hubo
    // varios, o CREDITO si no se pagó nada al registrar.
    @Column(name = "forma_pago", length = 50)
    private String formaPago;

    // Lo que todavía se le debe al proveedor: total menos los pagos hechos. Es la base de la
    // pantalla de Cuentas a Pagar; 0 significa compra saldada.
    @Column(name = "saldo_pendiente", precision = 12, scale = 2)
    private BigDecimal saldoPendiente;

    // Fecha límite para pagar el saldo. CompraService la exige cuando la compra es a crédito.
    @Column(name = "fecha_vencimiento")
    private LocalDate fechaVencimiento;

    // Estado logístico de la compra (constantes de EstadoCompra); la columna se llama 'estado'.
    @Column(name = "estado", length = 20)
    private String estadoCompra;

    // Usuario que registró la compra (queda para saber quién cargó la mercadería).
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Notas libres sobre la compra.
    @Column(name = "observaciones", columnDefinition = "TEXT")
    private String observaciones;

    // Momento en que la base insertó la fila; la completa la base y JPA nunca la escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Líneas de la compra (un producto por línea). LAZY: se cargan recién cuando se piden.
    // Sin orphanRemoval a propósito: con esa marca, un merge de
    // una compra con la colección ya inicializada y con menos elementos que la base
    // borraría en silencio los faltantes. Además no hace falta, porque los detalles no
    // se editan después de creados (registrarCompra los persiste junto con la compra).
    // Se conserva REMOVE porque CompraDAO.delete hace em.remove(compra) y las claves
    // foráneas de compra_detalles y compra_pagos (NO ACTION) impedirían borrar la compra
    // sin la cascada.
    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraDetalle> detalles = new ArrayList<>();

    // Pagos hechos al proveedor por esta compra (puede haber varios parciales). LAZY, igual que
    // los detalles, y con la misma cascada: borrar la compra borra también sus pagos.
    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraPago> pagos = new ArrayList<>();

    // Ids de conveniencia para quien no tiene el objeto completo (no se persisten).
    @Transient private Integer proveedorId;
    @Transient private Integer usuarioId;

    /**
     * Crea una compra vacía con valores de partida: fecha de hoy, estado PENDIENTE y
     * total y saldo en cero. {@code CompraService} los reemplaza al registrarla.
     */
    public Compra() {
        this.fechaCompraDate = LocalDate.now();
        this.estadoCompra    = EstadoCompra.PENDIENTE;
        this.totalCompra     = BigDecimal.ZERO;
        this.saldoPendiente  = BigDecimal.ZERO;
    }

    /**
     * Fecha de compra como {@code LocalDateTime} a las 00:00. La base solo guarda el día, así
     * que la hora es siempre medianoche; se expone así por compatibilidad con quienes la piden con hora.
     */
    public LocalDateTime getFechaCompra() {
        return fechaCompraDate != null ? fechaCompraDate.atStartOfDay() : null;
    }

    /** Guarda solo el día de la fecha recibida (se descarta la hora, porque la columna es DATE). */
    public void setFechaCompra(LocalDateTime fechaCompra) {
        this.fechaCompraDate = fechaCompra != null ? fechaCompra.toLocalDate() : null;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Proveedor getProveedor() { return proveedor; }

    /** Nombre del proveedor, o "Sin proveedor" si la compra no tiene uno asignado. */
    public String getNombreProveedor() {
        return proveedor != null ? proveedor.getNombre() : "Sin proveedor";
    }

    public void setProveedor(Proveedor proveedor) {
        this.proveedor   = proveedor;
        this.proveedorId = proveedor != null ? proveedor.getId() : null;
    }

    public Integer getProveedorId() { return proveedor != null ? proveedor.getId() : proveedorId; }
    public void setProveedorId(Integer proveedorId) { this.proveedorId = proveedorId; }

    public String getNumeroFactura() { return numeroFactura; }
    public void setNumeroFactura(String numeroFactura) { this.numeroFactura = numeroFactura; }

    public BigDecimal getTotalCompra() { return totalCompra; }
    public void setTotalCompra(BigDecimal totalCompra) { this.totalCompra = totalCompra; }

    public String getEstadoCompra() { return estadoCompra; }
    public void setEstadoCompra(String estadoCompra) { this.estadoCompra = estadoCompra; }

    /** Saldo pendiente sin nulos: la columna admite NULL, así que devuelve cero en ese caso. */
    @Transient
    public BigDecimal getSaldoPendienteOCero() {
        return saldoPendiente != null ? saldoPendiente : BigDecimal.ZERO;
    }

    /**
     * Indica si a esta compra le falta pagar algo (saldo pendiente mayor que cero).
     *
     * Es la misma regla que usa {@link #getEstadoPago()} para decir "Pagada", definida
     * en un solo lugar para que todas las pantallas coincidan (por ejemplo, Cuentas a
     * Pagar y el historial de compras).
     */
    @Transient
    public boolean tieneSaldoPendiente() {
        return getSaldoPendienteOCero().compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Estado de PAGO derivado del saldo pendiente (NO persistido, @Transient: se calcula
     * cada vez que se pide y no tiene columna).
     *
     * Es independiente del estado logístico ({@code estadoCompra}): responde "¿le pagué al
     * proveedor?", no "¿llegó la mercadería?". Se deduce así:
     * <ul>
     *   <li>saldo == 0: "Pagada".</li>
     *   <li>saldo &gt;= total: "Sin pagos" (no se abonó nada).</li>
     *   <li>0 &lt; saldo &lt; total: "Pago parcial".</li>
     * </ul>
     * Se calcula en vez de guardarse para que no pueda quedar desactualizado respecto del saldo.
     */
    @Transient
    public String getEstadoPago() {
        // Se apoya en tieneSaldoPendiente() para que "Pagada" y "tiene saldo" nunca discrepen.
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

    /** Texto corto para listas y logs: factura (o "N° id" si no tiene), estado y total formateado. */
    @Override
    public String toString() {
        return "Compra " + (numeroFactura != null ? numeroFactura : "N° " + id)
             + " - " + estadoCompra
             + " - " + com.kiosco.util.Formato.moneda(totalCompra);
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
        Integer otroId = ((Compra) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Compra.class.hashCode();
    }
}
