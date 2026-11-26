package com.kiosco.model;

import com.kiosco.constants.EstadoCompra;
import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA una compra a un proveedor (el encabezado de la factura).
//
// Una compra a un proveedor (el encabezado de la factura): proveedor, factura, total, forma de
// pago, lo que se debe, el vencimiento y el estado. Tiene sus productos (CompraDetalle) y sus
// pagos (CompraPago).
// Ejemplo: Distribuidora Norte · factura A-0001-123 · $36.000 · se deben $26.000 · vence 10/12.
// - El estado (PENDIENTE, RECIBIDA, CANCELADA) dice si llegó la mercadería. Si está pagada sale
//   de lo que se debe (getEstadoPago()).
// - La columna se llama "estado" pero en Java es estadoCompra.
// - La fecha es solo el día (DATE); getFechaCompra() la da con hora 00:00.
// Tabla: compras.
//
// Quién lo usa:
//   - CompraDAO, ProveedorDAO, UsuarioDAO (lee y guarda en la base).
//   - CompraService, CuentaPagarService.
//   - pantallas: CuentasPagarFrame, DetalleCompraDialog, HistorialComprasFrame y otras.
//   - otras clases del modelo: CompraDetalle, CompraPago.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @OneToMany: "uno de estos tiene muchos de aquellos". Ej: una venta → muchos productos.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - EAGER: lo relacionado se trae siempre, junto.
// - cascade: lo que se hace con este (guardar, borrar) se hace también con lo relacionado.
// - @Transient: un dato que NO se guarda en la base (solo se usa mientras el programa anda).
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - List / Set: una lista de cosas (Set = sin repetidos).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "compras")
public class Compra extends EntidadBase {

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

    // Momento en que la base insertó la fila; la completa la base y Java nunca la escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Los productos de la compra (uno por línea). LAZY: se traen recién cuando se piden.
    // cascade: al guardar la compra, se guardan también sus líneas (registrarCompra las guarda
    // juntas). Las líneas no se editan después de creadas.
    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraDetalle> detalles = new ArrayList<>();

    // Los pagos al proveedor por esta compra (puede haber varios, en partes). LAZY y cascade,
    // igual que los productos.
    @OneToMany(mappedBy = "compra", fetch = FetchType.LAZY,
               cascade = { CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE })
    private List<CompraPago> pagos = new ArrayList<>();

    // Números (id) de ayuda para quien no tiene el objeto completo (no se guardan en la base).
    @Transient private Integer proveedorId;

    // Crea una compra vacía con valores de partida: fecha de hoy, estado PENDIENTE y
    // total y saldo en cero. CompraService los reemplaza al registrarla.
    public Compra() {
        this.fechaCompraDate = LocalDate.now();
        this.estadoCompra    = EstadoCompra.PENDIENTE;
        this.totalCompra     = BigDecimal.ZERO;
        this.saldoPendiente  = BigDecimal.ZERO;
    }

    // Fecha de compra como LocalDateTime a las 00:00. La base solo guarda el día, así
    // que la hora es siempre medianoche; se expone así por compatibilidad con quienes la piden con hora.
    public LocalDateTime getFechaCompra() {
        return fechaCompraDate != null ? fechaCompraDate.atStartOfDay() : null;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Proveedor getProveedor() { return proveedor; }

    // Nombre del proveedor, o "Sin proveedor" si la compra no tiene uno asignado.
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

    // Saldo pendiente sin nulos: la columna admite NULL, así que devuelve cero en ese caso.
    @Transient
    public BigDecimal getSaldoPendienteOCero() {
        return saldoPendiente != null ? saldoPendiente : BigDecimal.ZERO;
    }

    // Indica si a esta compra le falta pagar algo (saldo pendiente mayor que cero).
    //
    // Es la misma regla que usa getEstadoPago() para decir "Pagada", definida
    // en un solo lugar para que todas las pantallas coincidan (por ejemplo, Cuentas a
    // Pagar y el historial de compras).
    @Transient
    public boolean tieneSaldoPendiente() {
        return getSaldoPendienteOCero().compareTo(BigDecimal.ZERO) > 0;
    }

    // Estado de PAGO derivado del saldo pendiente (NO se guarda en la base, @Transient: se calcula
    // cada vez que se pide y no tiene columna).
    //
    // Es independiente del estado logístico (estadoCompra): responde "¿le pagué al
    // proveedor?", no "¿llegó la mercadería?". Se deduce así:
    // - compra cancelada (anulada): "Cancelada". Su saldo queda en cero, pero no es que se
    //   haya pagado: ya no se debe porque se anuló.
    // - saldo == 0: "Pagada".
    // - saldo >= total: "Sin pagos" (no se abonó nada).
    // - 0 < saldo < total: "Pago parcial".
    // Se calcula en vez de guardarse para que no pueda quedar desactualizado respecto del saldo.
    @Transient
    public String getEstadoPago() {
        if (isCancelada()) return PAGO_CANCELADA;
        // Se apoya en tieneSaldoPendiente() para que "Pagada" y "tiene saldo" nunca discrepen.
        if (!tieneSaldoPendiente()) return PAGO_PAGADA;
        BigDecimal total = totalCompra != null ? totalCompra : BigDecimal.ZERO;
        if (getSaldoPendienteOCero().compareTo(total) >= 0) return PAGO_SIN_PAGOS;
        return PAGO_PARCIAL;
    }

    // Estados de pago que devuelve getEstadoPago(). Son también el texto que se muestra: las
    // pantallas comparan contra estas constantes, nunca contra el texto escrito a mano.
    public static final String PAGO_PAGADA    = "Pagada";
    public static final String PAGO_PARCIAL   = "Pago parcial";
    public static final String PAGO_SIN_PAGOS = "Sin pagos";
    public static final String PAGO_CANCELADA = "Cancelada";

    // true si la compra se anuló (estado logístico CANCELADA).
    @Transient
    public boolean isCancelada() {
        return EstadoCompra.CANCELADA.equalsIgnoreCase(estadoCompra);
    }

    // Lo que se le debe hoy al proveedor por esta compra: el saldo pendiente, o cero si se
    // anuló (una compra cancelada no se debe aunque conserve un saldo viejo).
    @Transient
    public BigDecimal getSaldoQueSeDebe() {
        return isCancelada() ? BigDecimal.ZERO : getSaldoPendienteOCero();
    }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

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

    // Texto corto para listas y logs: factura (o "N° id" si no tiene), estado y total formateado.
    @Override
    public String toString() {
        return "Compra " + (numeroFactura != null ? numeroFactura : "N° " + getId())
             + " - " + estadoCompra
             + " - " + com.kiosco.util.Formato.moneda(totalCompra);
    }
}
