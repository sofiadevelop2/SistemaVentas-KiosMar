package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Movimiento de dinero dentro de un turno de caja: cada entrada o salida de efectivo
 * (apertura, cobro de una venta en efectivo, ingreso o egreso manual, retiro, pago a
 * proveedor, cierre). Con ellos se calcula cuánto efectivo debería haber en la caja al
 * hacer el arqueo (el conteo de lo que hay al cerrar el turno).
 *
 * Entidad JPA (Java Persistence API, mapeo objeto-tabla) mapeada a 'caja_movimientos'.
 * Colabora con CajaTurno y Usuario. Los tipos válidos están en
 * {@code TipoMovimientoCaja} y el origen en {@code ReferenciaTipo}. Los crean
 * {@code CajaService}, {@code VentaService}, {@code CompraService},
 * {@code CuentaPagarService} y {@code CuentaCorrienteService}, siempre dentro de una
 * transacción.
 *
 * Tiene una referencia opcional al documento que lo originó ({@code referenciaId} +
 * {@code referenciaTipo}): por ejemplo, un EGRESO puede venir de una anulación o de una
 * compra, y el tipo solo no lo distingue. Turno y usuario son LAZY (se cargan recién
 * cuando se piden), porque al listar movimientos casi nunca hace falta el detalle de
 * ambos.
 */
@Entity
@Table(name = "caja_movimientos")
public class CajaMovimiento {

    // Clave primaria; la genera la base con AUTO_INCREMENT (IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Turno de caja al que pertenece el movimiento.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "caja_turno_id", nullable = false)
    private CajaTurno cajaTurno;

    // Id del turno para quien aun no tiene el objeto completo (no se persiste; la columna se escribe a través de cajaTurno).
    @Transient
    private Integer cajaTurnoId;

    // Tipo de movimiento (ej. INGRESO, EGRESO); texto de hasta 50 caracteres para admitir tipos nuevos sin cambiar la base.
    @Column(name = "tipo_movimiento", nullable = false, length = 50)
    private String tipoMovimiento;

    // Importe del movimiento, siempre positivo; el tipo dice si entra o sale de la caja.
    // BigDecimal (y no double) para no arrastrar errores de redondeo con el dinero;
    // 12 dígitos en total, 2 decimales.
    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    // Texto libre que ve el usuario en el listado (ej. "Venta #V-00000012").
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // Usuario que registró el movimiento.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Id del usuario para quien no tiene el objeto completo (no se persiste).
    @Transient
    private Integer usuarioId;

    // Documento que originó el movimiento (id y tipo, ej. una venta o una compra).
    @Column(name = "referencia_id")
    private Integer referenciaId;

    @Column(name = "referencia_tipo", length = 50)
    private String referenciaTipo;

    // Momento del movimiento; lo completa la base al insertar (no insertable desde JPA).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    /**
     * Constructor vacío (también lo usa JPA). Deja la fecha en la hora actual solo para
     * que el objeto sea coherente en memoria; al guardar, la fecha que vale es la de la base.
     */
    public CajaMovimiento() {
        this.fechaMovimiento = LocalDateTime.now();
    }

    // --- Getters / Setters; los de objeto y los de id se mantienen sincronizados ---

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public CajaTurno getCajaTurno() { return cajaTurno; }
    /** Asigna el turno (la relación que se guarda) y copia su id al campo transitorio. */
    public void setCajaTurno(CajaTurno cajaTurno) {
        this.cajaTurno = cajaTurno;
        if (cajaTurno != null) this.cajaTurnoId = cajaTurno.getId();
    }

    public Integer getCajaTurnoId() { return cajaTurnoId; }
    /** Permite asignar el turno sólo por id (lo usa VentaService) antes de tener el objeto completo. */
    public void setCajaTurnoId(Integer cajaTurnoId) {
        this.cajaTurnoId = cajaTurnoId;
        // Si ya hay objeto lo sincroniza; si no, el DAO (objeto de acceso a datos) resuelve la referencia antes de persistir.
        if (this.cajaTurno != null && cajaTurnoId != null) this.cajaTurno.setId(cajaTurnoId);
    }

    public String getTipoMovimiento() { return tipoMovimiento; }
    public void setTipoMovimiento(String tipoMovimiento) { this.tipoMovimiento = tipoMovimiento; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
        if (usuario != null) this.usuarioId = usuario.getId();
    }

    public Integer getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public Integer getReferenciaId() { return referenciaId; }
    public void setReferenciaId(Integer referenciaId) { this.referenciaId = referenciaId; }

    public String getReferenciaTipo() { return referenciaTipo; }
    public void setReferenciaTipo(String referenciaTipo) { this.referenciaTipo = referenciaTipo; }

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
        Integer otroId = ((CajaMovimiento) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return CajaMovimiento.class.hashCode();
    }
}
