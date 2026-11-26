package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Un renglón del "cuaderno del fiado": una deuda o un pago, con cuánto debía antes y después.
// Ejemplo: DEUDA $2.000 · 1.000 → 3.000 · Venta V-00000124.
// Nunca se edita uno viejo: se agrega uno nuevo. Así se puede explicar lo que debe hoy.
// Tipos: DEUDA y PAGO (TipoMovimientoCC). La cuenta, la venta y el usuario se cargan recién
// cuando se piden (LAZY), por eso las consultas que los muestran usan JOIN FETCH.
// Tabla: cc_movimientos.
//
// Quién lo usa:
//   - CcMovimientoDAO, ClienteDAO, UsuarioDAO (lee y guarda en la base).
//   - CuentaCorrienteService.
//   - pantallas: CuentasCorrientesFrame.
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
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "cc_movimientos")
public class CcMovimiento extends EntidadBase {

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

    // Momento del movimiento; lo completa la base al insertar (Java no la escribe).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    // Constructor vacío (también lo usa Hibernate al leer de la base). Deja la fecha en la hora actual solo para
    // que el objeto sea coherente en memoria; al guardar, la fecha que vale es la de la base.
    public CcMovimiento() {
        this.fechaMovimiento = LocalDateTime.now();
    }

    // --- Getters / Setters ---

    public void setCuentaCorriente(CuentaCorriente cuentaCorriente) { this.cuentaCorriente = cuentaCorriente; }

    public Venta getVenta() { return venta; }
    public void setVenta(Venta venta) { this.venta = venta; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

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
}
