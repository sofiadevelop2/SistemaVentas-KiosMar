package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un renglón del "libro de stock": cada cambio en la cantidad de un producto.
//
// Ejemplo: Helado palito frutilla · ENTRADA 24 · 6 → 30 · "Compra #7" · admin.
// Tipo ENTRADA o SALIDA (TipoMovimientoStock); un ajuste a mano también es ENTRADA o SALIDA,
// con referencia AJUSTE. Se guarda junto con el cambio de stock y nunca se edita.
// referenciaId + referenciaTipo dicen de dónde salió (por ejemplo COMPRA y su id).
// Tabla: movimientos_stock.
//
// Quién lo usa:
//   - MovimientoStockDAO, ProductoDAO, UsuarioDAO (lee y guarda en la base).
//   - CompraService, ProductoService, VentaService.
//   - pantallas: MovimientosStockFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "movimientos_stock")
public class MovimientoStock extends EntidadBase {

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

    // Momento del movimiento; lo asigna la base (Java no la escribe).
    @Column(name = "fecha_movimiento", insertable = false, updatable = false)
    private LocalDateTime fechaMovimiento;

    // Id del documento que originó el movimiento (compra, venta...), o null si no hay documento.
    @Column(name = "referencia_id")
    private Integer referenciaId;

    // Qué clase de documento es (constantes de ReferenciaTipo); junto con referenciaId lo identifica.
    @Column(name = "referencia_tipo", length = 50)
    private String referenciaTipo;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public MovimientoStock() {}

    // Arma un movimiento completo listo para guardar. La fecha no se pasa: la pone la base.
    //
    // stockAnterior = stock del producto antes del cambio
    // stockNuevo = stock del producto después del cambio
    // referenciaId = id del documento de origen, o null si no hay (ej. ajuste manual)
    // referenciaTipo = tipo del documento de origen (constantes de ReferenciaTipo)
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

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }

    public String getTipoMovimiento() { return tipoMovimiento; }
    public void setTipoMovimiento(String tipoMovimiento) { this.tipoMovimiento = tipoMovimiento; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

    public Integer getStockAnterior() { return stockAnterior; }
    public Integer getStockNuevo() { return stockNuevo; }
    public String getMotivo() { return motivo; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public LocalDateTime getFechaMovimiento() { return fechaMovimiento; }
    public void setFechaMovimiento(LocalDateTime fechaMovimiento) { this.fechaMovimiento = fechaMovimiento; }

    public Integer getReferenciaId() { return referenciaId; }
    public void setReferenciaId(Integer referenciaId) { this.referenciaId = referenciaId; }

    public String getReferenciaTipo() { return referenciaTipo; }
    public void setReferenciaTipo(String referenciaTipo) { this.referenciaTipo = referenciaTipo; }

    // Texto corto para listas: tipo, nombre del producto, cantidad y el cambio de stock (anterior → nuevo).
    @Override
    public String toString() {
        return String.format("%s - %s: %d unidades (%d → %d)",
            tipoMovimiento,
            producto != null ? producto.getNombre() : "Producto",
            cantidad, stockAnterior, stockNuevo);
    }
}
