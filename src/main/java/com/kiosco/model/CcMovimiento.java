package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

@Entity
@Table(name = "cc_movimientos")
public class CcMovimiento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cc_id", nullable = false)
    private CuentaCorriente cuentaCorriente;

    // venta_id es nullable en la BD
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = true)
    private Venta venta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // VARCHAR(10) tras el ALTER ENUM→VARCHAR
    @Column(name = "tipo_movimiento", nullable = false, length = 10)
    private String tipoMovimiento;

    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    @Column(name = "saldo_anterior", precision = 12, scale = 2, nullable = false)
    private BigDecimal saldoAnterior;

    @Column(name = "saldo_nuevo", precision = 12, scale = 2, nullable = false)
    private BigDecimal saldoNuevo;

    @Column(name = "descripcion", length = 200)
    private String descripcion;

    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    public CcMovimiento() {
        this.fechaMovimiento = LocalDateTime.now();
    }

    // --- Getters / Setters (API preservada del POJO original) ---

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public CuentaCorriente getCuentaCorriente() { return cuentaCorriente; }
    public void setCuentaCorriente(CuentaCorriente cuentaCorriente) { this.cuentaCorriente = cuentaCorriente; }

    /** Compatibilidad: ccm.setCcId(id) usado en CcMovimientoDAO JDBC */
    public void setCcId(Integer id) {
        if (this.cuentaCorriente == null) this.cuentaCorriente = new CuentaCorriente();
        this.cuentaCorriente.setId(id);
    }

    public Venta getVenta() { return venta; }
    public void setVenta(Venta venta) { this.venta = venta; }

    /** Compatibilidad: ccm.setVentaId(id) usado en DAO */
    public void setVentaId(Integer id) {
        if (id == null) return;
        if (this.venta == null) this.venta = new Venta();
        this.venta.setId(id);
    }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    /** Compatibilidad: ccm.setUsuarioId(id) usado en DAO */
    public void setUsuarioId(Integer id) {
        if (this.usuario == null) this.usuario = new Usuario();
        this.usuario.setId(id);
    }

    public String getTipoMovimiento() { return tipoMovimiento; }
    public void setTipoMovimiento(String tipoMovimiento) { this.tipoMovimiento = tipoMovimiento; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public BigDecimal getSaldoAnterior() { return saldoAnterior; }
    public void setSaldoAnterior(BigDecimal saldoAnterior) { this.saldoAnterior = saldoAnterior; }

    public BigDecimal getSaldoNuevo() { return saldoNuevo; }
    public void setSaldoNuevo(BigDecimal saldoNuevo) { this.saldoNuevo = saldoNuevo; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public LocalDateTime getFechaMovimiento() { return fechaMovimiento; }
    public void setFechaMovimiento(LocalDateTime fechaMovimiento) { this.fechaMovimiento = fechaMovimiento; }

    // setCuentaCorrienteId(Integer) eliminado: lanzaba UnsupportedOperationException
    // y no tiene callers; setCcId(Integer) cubre el caso real.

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
        Integer otroId = ((CcMovimiento) o).getId();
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
        return CcMovimiento.class.hashCode();
    }
}
