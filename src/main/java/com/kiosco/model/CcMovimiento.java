package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Movimiento de la cuenta corriente (CC, el crédito/fiado de un cliente): una
 * deuda generada por una venta o un pago que la reduce. Guarda el saldo antes y
 * después, para poder reconstruir el historial.
 *
 * Es el renglón del "cuaderno del fiado": cada vez que un cliente se lleva mercadería a
 * cuenta o paga parte de lo que debe, se agrega un movimiento y nunca se edita uno
 * anterior. Así, el saldo actual se puede explicar sumando y restando desde el
 * principio, y cada fila deja ver cuánto debía el cliente antes y cuánto después.
 *
 * Entidad JPA (Java Persistence API, mapeo objeto-tabla) mapeada a 'cc_movimientos'.
 * Lo crean {@code CuentaCorrienteService} y {@code VentaService} dentro de la misma
 * transacción que actualiza el saldo de la cuenta. Los tipos están en
 * {@code TipoMovimientoCC} (DEUDA, PAGO, COMPRA). Colabora con CuentaCorriente,
 * Venta (opcional) y Usuario; las tres relaciones son LAZY (se cargan recién cuando
 * se piden), por eso las consultas que las muestran usan JOIN FETCH.
 */
@Entity
@Table(name = "cc_movimientos")
public class CcMovimiento {

    // Clave primaria; la genera la base con AUTO_INCREMENT (IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Cuenta corriente (del cliente) a la que pertenece el movimiento.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cc_id", nullable = false)
    private CuentaCorriente cuentaCorriente;

    // Venta que originó el movimiento; es opcional (un pago de deuda no tiene venta).
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id", nullable = true)
    private Venta venta;

    // Usuario que registró el movimiento.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Tipo de movimiento (texto de hasta 10 caracteres, ej. un cargo de deuda o un pago).
    @Column(name = "tipo_movimiento", nullable = false, length = 10)
    private String tipoMovimiento;

    // Importe del movimiento, siempre positivo; el tipo dice si suma o resta a la deuda.
    // BigDecimal (y no double) para no arrastrar errores de redondeo con el dinero.
    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    // Deuda del cliente justo antes de este movimiento.
    @Column(name = "saldo_anterior", precision = 12, scale = 2, nullable = false)
    private BigDecimal saldoAnterior;

    // Deuda del cliente justo después de este movimiento.
    @Column(name = "saldo_nuevo", precision = 12, scale = 2, nullable = false)
    private BigDecimal saldoNuevo;

    // Texto libre que ve el usuario en el historial de la cuenta.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // Momento del movimiento; lo completa la base al insertar (no insertable desde JPA).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    /**
     * Constructor vacío (también lo usa JPA). Deja la fecha en la hora actual solo para
     * que el objeto sea coherente en memoria; al guardar, la fecha que vale es la de la base.
     */
    public CcMovimiento() {
        this.fechaMovimiento = LocalDateTime.now();
    }

    // --- Getters / Setters ---

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public CuentaCorriente getCuentaCorriente() { return cuentaCorriente; }
    public void setCuentaCorriente(CuentaCorriente cuentaCorriente) { this.cuentaCorriente = cuentaCorriente; }

    /**
     * Asigna la cuenta corriente sólo por id (lo usa el DAO, objeto de acceso a datos).
     * Crea una {@code CuentaCorriente} vacía con ese id: alcanza para que JPA escriba la
     * clave foránea {@code cc_id}, sin leer la cuenta completa.
     */
    public void setCcId(Integer id) {
        if (this.cuentaCorriente == null) this.cuentaCorriente = new CuentaCorriente();
        this.cuentaCorriente.setId(id);
    }

    public Venta getVenta() { return venta; }
    public void setVenta(Venta venta) { this.venta = venta; }

    /** Asigna la venta sólo por id; con null no hace nada porque la venta es opcional. */
    public void setVentaId(Integer id) {
        if (id == null) return;
        if (this.venta == null) this.venta = new Venta();
        this.venta.setId(id);
    }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    /** Asigna el usuario sólo por id (lo usa el DAO), con un {@code Usuario} vacío que lleva solo el id para la clave foránea. */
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

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((CcMovimiento) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return CcMovimiento.class.hashCode();
    }
}
