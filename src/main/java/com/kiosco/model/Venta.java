package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'ventas'.
 *
 * Decisiones de mapeo:
 * - estado_venta / tipo_venta: ENUM MySQL → String en Java (no @Enumerated)
 *   para no romper el código existente que ya usa los strings directos.
 * - deudaPreviaAgregada: @Transient — estado UI, no se persiste.
 * - usuarioId / cajaTurnoId como campos sueltos: @Transient — redundantes con
 *   los @ManyToOne, mantenidos por compatibilidad con callers existentes.
 * - pagos (List<Pago>): @Transient (helper UI del Presenter).
 *   ventaPagos (List<VentaPago>): relación real persistida.
 */
@Entity
@Table(name = "ventas")
public class Venta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "numero_venta", nullable = false, unique = true, length = 20)
    private String numeroVenta;

    @Column(name = "fecha_venta", insertable = false, updatable = false)
    private LocalDateTime fechaVenta;

    @Column(name = "cliente_nombre", length = 100)
    private String clienteNombre;

    @Column(name = "total_venta", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalVenta = BigDecimal.ZERO;

    @Column(name = "estado_venta", length = 20)
    private String estadoVenta;

    @Column(name = "tipo_venta", length = 20)
    private String tipoVenta;

    @Column(name = "descuento")
    private BigDecimal descuento = BigDecimal.ZERO;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "caja_turno_id")
    private CajaTurno cajaTurno;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;

    @Column(name = "motivo_anulacion")
    private String motivoAnulacion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_anulacion_id")
    private Usuario usuarioAnulacion;

    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<VentaDetalle> detalles = new ArrayList<>();

    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<VentaPago> ventaPagos = new ArrayList<>();

    // ── @Transient — estado UI, no se persiste ───────────────────────────────

    @Transient
    private BigDecimal deudaPreviaAgregada = BigDecimal.ZERO;

    @Transient
    private Integer usuarioId;

    @Transient
    private Integer cajaTurnoId;

    @Transient
    private List<Pago> pagos = new ArrayList<>();

    public Venta() {}

    // ── Lógica de negocio (sin cambios) ─────────────────────────────────────

    public void agregarDetalle(Producto producto, int cantidad) {
        VentaDetalle detalle = new VentaDetalle(producto, cantidad, producto.getPrecioVenta());
        detalle.setVenta(this);
        this.detalles.add(detalle);
        recalcularTotal();
    }

    public void agregarPago(Pago pago) { this.pagos.add(pago); }

    public void removerPago(int index) {
        if (index >= 0 && index < pagos.size()) pagos.remove(index);
    }

    public void removerProducto(int index) {
        if (index >= 0 && index < detalles.size()) {
            detalles.remove(index);
            recalcularTotal();
        }
    }

    private void recalcularTotal() { this.totalVenta = getSubtotal(); }

    public BigDecimal getSubtotal() {
        return detalles.stream()
                .map(VentaDetalle::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalFinal() {
        BigDecimal deuda = deudaPreviaAgregada != null ? deudaPreviaAgregada : BigDecimal.ZERO;
        BigDecimal desc = descuento != null ? descuento : BigDecimal.ZERO;
        BigDecimal total = getSubtotal().subtract(desc).add(deuda);
        return total.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : total;
    }

    public BigDecimal getTotalPagado() {
        return pagos.stream()
                .map(Pago::getMonto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void limpiar() {
        detalles.clear();
        pagos.clear();
        cliente       = null;
        clienteNombre = null;
        deudaPreviaAgregada = BigDecimal.ZERO;
        totalVenta    = BigDecimal.ZERO;
    }

    public boolean esPagada() {
        BigDecimal diferencia = getTotalFinal().subtract(getTotalPagado());
        return diferencia.abs().compareTo(new BigDecimal("0.01")) <= 0;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNumeroVenta() { return numeroVenta; }
    public void setNumeroVenta(String numeroVenta) { this.numeroVenta = numeroVenta; }

    public LocalDateTime getFechaVenta() { return fechaVenta; }
    public void setFechaVenta(LocalDateTime fechaVenta) { this.fechaVenta = fechaVenta; }

    public String getEstadoVenta() { return estadoVenta; }
    public void setEstadoVenta(String estadoVenta) { this.estadoVenta = estadoVenta; }

    public String getTipoVenta() { return tipoVenta; }
    public void setTipoVenta(String tipoVenta) { this.tipoVenta = tipoVenta; }

    public BigDecimal getTotalVenta() { return totalVenta; }
    public void setTotalVenta(BigDecimal totalVenta) { this.totalVenta = totalVenta; }

    public BigDecimal getDescuento() { return descuento; }
    public void setDescuento(BigDecimal descuento) { this.descuento = descuento != null ? descuento : BigDecimal.ZERO; }

    public String getMotivoAnulacion() { return motivoAnulacion; }
    public void setMotivoAnulacion(String motivoAnulacion) { this.motivoAnulacion = motivoAnulacion; }

    public Usuario getUsuarioAnulacion() { return usuarioAnulacion; }
    public void setUsuarioAnulacion(Usuario usuarioAnulacion) { this.usuarioAnulacion = usuarioAnulacion; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario u) {
        this.usuario   = u;
        this.usuarioId = u != null ? u.getId() : null;
    }

    public Integer getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public CajaTurno getCajaTurno() { return cajaTurno; }
    public void setCajaTurno(CajaTurno ct) {
        this.cajaTurno   = ct;
        this.cajaTurnoId = ct != null ? ct.getId() : null;
    }

    public Integer getCajaTurnoId() { return cajaTurnoId; }
    public void setCajaTurnoId(Integer cajaTurnoId) { this.cajaTurnoId = cajaTurnoId; }

    public Cliente getCliente() { return cliente; }
    public void setCliente(Cliente c) {
        this.cliente      = c;
        if (c != null) this.clienteNombre = c.getNombreCompleto();
    }

    public String getClienteNombre() {
        if (cliente != null) return cliente.getNombreCompleto();
        return clienteNombre;
    }
    public void setClienteNombre(String clienteNombre) { this.clienteNombre = clienteNombre; }

    public BigDecimal getDeudaPreviaAgregada() { return deudaPreviaAgregada; }
    public void setDeudaPreviaAgregada(BigDecimal d) { this.deudaPreviaAgregada = d; }

    public List<VentaDetalle> getDetalles() { return detalles; }
    public void setDetalles(List<VentaDetalle> detalles) { this.detalles = detalles; recalcularTotal(); }

    public List<Pago> getPagos() { return pagos; }
    public void setPagos(List<Pago> pagos) { this.pagos = pagos; }

    public List<VentaPago> getVentaPagos() { return ventaPagos; }
    public void setVentaPagos(List<VentaPago> ventaPagos) { this.ventaPagos = ventaPagos; }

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
        Integer otroId = ((Venta) o).getId();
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
        return Venta.class.hashCode();
    }
}
