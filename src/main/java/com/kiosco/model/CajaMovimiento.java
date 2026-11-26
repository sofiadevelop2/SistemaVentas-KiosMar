package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA una entrada o salida de efectivo en un turno de caja.
//
// Ejemplo: VENTA_EFECTIVO $1.500 "Venta V-00000124" · EGRESO $800 "Bolsas".
// Tipos: APERTURA, VENTA_EFECTIVO, INGRESO, EGRESO y CIERRE (TipoMovimientoCaja).
// Puede decir de dónde vino (referenciaId + referenciaTipo): un EGRESO puede ser de una
// devolución o de una compra. Tabla: caja_movimientos.
//
// Quién lo usa:
//   - CajaMovimientoDAO, ReporteDAO, UsuarioDAO (lee y guarda en la base).
//   - CajaService.
//   - pantallas: ControlCajaPanel, DetalleTurnoDialog.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - @Transient: un dato que NO se guarda en la base (solo se usa mientras el programa anda).
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "caja_movimientos")
public class CajaMovimiento extends EntidadBase {

    // Turno de caja al que pertenece el movimiento.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "caja_turno_id", nullable = false)
    private CajaTurno cajaTurno;

    // Id del turno para quien aun no tiene el objeto completo (no se guarda en la base; la columna se escribe a través de cajaTurno).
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

    // Documento que originó el movimiento (id y tipo, ej. una venta o una compra).
    @Column(name = "referencia_id")
    private Integer referenciaId;

    @Column(name = "referencia_tipo", length = 50)
    private String referenciaTipo;

    // Momento del movimiento; lo completa la base al insertar (Java no la escribe).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    // Constructor vacío (también lo usa Hibernate al leer de la base). Deja la fecha en la hora actual solo para
    // que el objeto sea coherente en memoria; al guardar, la fecha que vale es la de la base.
    public CajaMovimiento() {
        this.fechaMovimiento = LocalDateTime.now();
    }

    // --- Getters / Setters; los de objeto y los de id se mantienen sincronizados ---

    public CajaTurno getCajaTurno() { return cajaTurno; }
    // Asigna el turno (la relación que se guarda) y copia su id al campo transitorio.
    public void setCajaTurno(CajaTurno cajaTurno) {
        this.cajaTurno = cajaTurno;
        if (cajaTurno != null) this.cajaTurnoId = cajaTurno.getId();
    }

    public Integer getCajaTurnoId() { return cajaTurnoId; }
    // Permite asignar el turno sólo por id (lo usa VentaService) antes de tener el objeto completo.
    public void setCajaTurnoId(Integer cajaTurnoId) {
        this.cajaTurnoId = cajaTurnoId;
        // Si ya hay objeto lo sincroniza; si no, el DAO lo completa antes de guardar.
        if (this.cajaTurno != null && cajaTurnoId != null) this.cajaTurno.setId(cajaTurnoId);
    }

    public String getTipoMovimiento() { return tipoMovimiento; }
    public void setTipoMovimiento(String tipoMovimiento) { this.tipoMovimiento = tipoMovimiento; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public Integer getReferenciaId() { return referenciaId; }
    public void setReferenciaId(Integer referenciaId) { this.referenciaId = referenciaId; }

    public String getReferenciaTipo() { return referenciaTipo; }
    public void setReferenciaTipo(String referenciaTipo) { this.referenciaTipo = referenciaTipo; }

    public LocalDateTime getFechaMovimiento() { return fechaMovimiento; }
    public void setFechaMovimiento(LocalDateTime fechaMovimiento) { this.fechaMovimiento = fechaMovimiento; }
}
