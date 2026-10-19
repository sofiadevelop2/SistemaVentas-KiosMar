package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Hibernate;

/**
 * Venta del POS (punto de venta): cabecera con número, fecha, cliente, totales, descuento,
 * estado y tipo, más sus detalles (productos) y pagos. También hace de carrito mientras
 * se arma la venta en pantalla.
 *
 * <p>Ciclo de vida:
 * <ul>
 *   <li>Armado: la pantalla ({@code PointOfSaleFrame}, a través de {@code VentaPresenter})
 *       agrega productos con {@link #agregarDetalle}, un descuento y pagos con
 *       {@link #agregarPago}. Nada de esto toca la base todavía.</li>
 *   <li>Confirmación: {@code VentaService.procesarVenta} valida y guarda cabecera,
 *       detalles y pagos en una sola transacción (si algo falla se deshace todo), descuenta
 *       stock y registra los movimientos de caja o de cuenta corriente.</li>
 *   <li>Anulación: la venta no se borra; pasa a estado ANULADA con su motivo y el usuario
 *       que la anuló, para poder auditarla.</li>
 * </ul>
 *
 * <p>Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a la tabla 'ventas'. Colabora con Usuario (quién vendió), CajaTurno (en qué
 * turno de caja), Cliente (opcional, para ventas fiadas o con nombre), VentaDetalle
 * (líneas) y VentaPago (pagos persistidos).
 *
 * <p>Notas de mapeo:
 * <ul>
 *   <li>{@code estadoVenta} y {@code tipoVenta} se guardan como texto (no con
 *       {@code @Enumerated}). Los valores de estado están en {@code EstadoVenta}.</li>
 *   <li>{@code deudaPreviaAgregada}, {@code usuarioId}, {@code cajaTurnoId},
 *       {@code advertenciaStockNegativo} y {@code pagos} son {@code @Transient} (no se
 *       guardan): los dos ids repiten lo que ya dicen las relaciones, y los otros son
 *       datos de pantalla.</li>
 *   <li>{@code pagos} (lista de {@code Pago}) es el objeto liviano de pantalla;
 *       {@code ventaPagos} (lista de {@code VentaPago}) es la relación que sí se guarda.</li>
 *   <li>Los importes son {@code BigDecimal}, no {@code double}, para que las sumas de
 *       dinero no arrastren errores de redondeo.</li>
 * </ul>
 */
@Entity
@Table(name = "ventas")
public class Venta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Número legible y correlativo (formato V-00000001); lo asigna VentaDAO al guardar.
    @Column(name = "numero_venta", nullable = false, unique = true, length = 20)
    private String numeroVenta;

    // Fecha y hora de la venta. JPA no la escribe (insertable/updatable = false): la
    // completa la base de datos con su valor por defecto; este campo sólo sirve para leerla.
    @Column(name = "fecha_venta", insertable = false, updatable = false)
    private LocalDateTime fechaVenta;

    // Nombre del cliente copiado a la venta, para poder mostrarlo aunque no haya cliente
    // cargado (venta anónima con nombre) o la relación 'cliente' no esté cargada.
    @Column(name = "cliente_nombre", length = 100)
    private String clienteNombre;

    // Total guardado de la venta: lo fija VentaDAO.insert con getTotalFinal() al guardar y
    // VentaService lo recalcula cuando se devuelven ítems. Hasta entonces, mientras se arma
    // el carrito, recalcularTotal() lo mantiene igual al subtotal.
    @Column(name = "total_venta", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalVenta = BigDecimal.ZERO;

    // ACTIVA o ANULADA (ver EstadoVenta). Los reportes y la caja excluyen las anuladas.
    @Column(name = "estado_venta", length = 20)
    private String estadoVenta;

    // Tipo de venta que fija la pantalla del POS (VentaPresenter.setTipoVenta); el
    // historial lo muestra y lo usa para buscar.
    @Column(name = "tipo_venta", length = 20)
    private String tipoVenta;

    // Descuento en pesos (monto fijo, no porcentaje) aplicado a toda la venta.
    @Column(name = "descuento")
    private BigDecimal descuento = BigDecimal.ZERO;

    // Vendedor que registró la venta. EAGER = se carga junto con la venta, sin consulta
    // aparte; LAZY (en los campos siguientes) = se carga recién cuando se lo pide.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Turno de caja en el que se vendió. Puede ser null.
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "caja_turno_id")
    private CajaTurno cajaTurno;

    // Cliente asociado (necesario para vender en cuenta corriente). LAZY y opcional.
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;

    // Razón escrita por quien anuló la venta; null mientras la venta está activa.
    @Column(name = "motivo_anulacion")
    private String motivoAnulacion;

    // Usuario que anuló la venta; null mientras la venta está activa.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_anulacion_id")
    private Usuario usuarioAnulacion;

    // Líneas de la venta. Con cascade ALL y orphanRemoval, guardar la venta guarda sus
    // detalles y quitar un detalle de la lista lo borra de la base. mappedBy = 'venta'
    // indica que la columna venta_id vive en VentaDetalle.
    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<VentaDetalle> detalles = new ArrayList<>();

    // Pagos guardados de la venta (uno por forma de pago; un pago mixto tiene varios).
    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<VentaPago> ventaPagos = new ArrayList<>();

    // Campos transitorios: estado de pantalla, no se persiste.

    // Deuda vieja de cuenta corriente que el cliente decide cobrar junto con esta venta;
    // se suma al total a cobrar (ver getTotalFinal).
    @Transient
    private BigDecimal deudaPreviaAgregada = BigDecimal.ZERO;

    /** Lo llena VentaService cuando un administrador fuerza una venta que deja el stock de
     *  algún producto en negativo; la pantalla (Presenter) lo lee para avisarle, ya que
     *  restarStock() no rechaza la venta. Null si no hubo advertencia. */
    @Transient
    private String advertenciaStockNegativo;

    // Id del vendedor y del turno de caja, copiados por los setters de la relación.
    @Transient
    private Integer usuarioId;

    @Transient
    private Integer cajaTurnoId;

    // Pagos ingresados en pantalla (objeto liviano Pago). VentaService los convierte en
    // VentaPago al confirmar la venta.
    @Transient
    private List<Pago> pagos = new ArrayList<>();

    /** Constructor vacío: JPA lo necesita y deja la venta lista para armar el carrito. */
    public Venta() {}

    /**
     * Agrega un producto al carrito al precio de venta actual y recalcula el total.
     * El precio se copia al detalle en este momento, de modo que si después el producto
     * cambia de precio, esta venta conserva el precio con el que se vendió.
     */
    public void agregarDetalle(Producto producto, int cantidad) {
        VentaDetalle detalle = new VentaDetalle(producto, cantidad, producto.getPrecioVenta());
        detalle.setVenta(this);
        this.detalles.add(detalle);
        recalcularTotal();
    }

    /** Agrega un pago ingresado en pantalla. */
    public void agregarPago(Pago pago) { this.pagos.add(pago); }

    /** Quita el pago de la posición indicada, si existe. */
    public void removerPago(int index) {
        if (index >= 0 && index < pagos.size()) pagos.remove(index);
    }

    /** Quita el producto de la posición indicada, si existe, y recalcula el total. */
    public void removerProducto(int index) {
        if (index >= 0 && index < detalles.size()) {
            detalles.remove(index);
            recalcularTotal();
        }
    }

    // Mantiene totalVenta igual a la suma de los detalles mientras se arma el carrito.
    private void recalcularTotal() { this.totalVenta = getSubtotal(); }

    /** Suma de los subtotales de los detalles, sin descuento ni deuda previa. */
    public BigDecimal getSubtotal() {
        return detalles.stream()
                .map(VentaDetalle::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Total a cobrar: subtotal menos descuento más deuda previa agregada; nunca negativo.
     * Se fija en cero como mínimo para que un descuento mayor al subtotal no dé un
     * importe negativo. Es el monto contra el que se comparan los pagos.
     */
    public BigDecimal getTotalFinal() {
        BigDecimal deuda = deudaPreviaAgregada != null ? deudaPreviaAgregada : BigDecimal.ZERO;
        BigDecimal desc = descuento != null ? descuento : BigDecimal.ZERO;
        BigDecimal total = getSubtotal().subtract(desc).add(deuda);
        return total.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : total;
    }

    /** Suma de los montos de los pagos ingresados. */
    public BigDecimal getTotalPagado() {
        return pagos.stream()
                .map(Pago::getMonto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Vacía el carrito y los pagos para empezar una venta nueva: quita detalles, pagos y
     * cliente, y pone en cero la deuda previa y el total. No cambia el descuento.
     */
    public void limpiar() {
        detalles.clear();
        pagos.clear();
        cliente       = null;
        clienteNombre = null;
        deudaPreviaAgregada = BigDecimal.ZERO;
        totalVenta    = BigDecimal.ZERO;
    }

    /**
     * Indica si lo pagado coincide con el total final, con tolerancia de un centavo.
     * Compara con valor absoluto, así que tanto un pago de menos como uno de más
     * (más de un centavo de diferencia) dan false. La tolerancia evita rechazos por
     * redondeos mínimos.
     */
    public boolean esPagada() {
        BigDecimal diferencia = getTotalFinal().subtract(getTotalPagado());
        return diferencia.abs().compareTo(new BigDecimal("0.01")) <= 0;
    }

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
    /** Guarda el descuento; si llega null lo trata como cero para que los cálculos no fallen. */
    public void setDescuento(BigDecimal descuento) { this.descuento = descuento != null ? descuento : BigDecimal.ZERO; }

    public String getMotivoAnulacion() { return motivoAnulacion; }
    public void setMotivoAnulacion(String motivoAnulacion) { this.motivoAnulacion = motivoAnulacion; }

    public Usuario getUsuarioAnulacion() { return usuarioAnulacion; }
    public void setUsuarioAnulacion(Usuario usuarioAnulacion) { this.usuarioAnulacion = usuarioAnulacion; }

    public Usuario getUsuario() { return usuario; }
    /** Asigna el vendedor y copia su id a {@code usuarioId}. */
    public void setUsuario(Usuario u) {
        this.usuario   = u;
        this.usuarioId = u != null ? u.getId() : null;
    }

    public Integer getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public CajaTurno getCajaTurno() { return cajaTurno; }
    /** Asigna el turno de caja y copia su id a {@code cajaTurnoId}. */
    public void setCajaTurno(CajaTurno ct) {
        this.cajaTurno   = ct;
        this.cajaTurnoId = ct != null ? ct.getId() : null;
    }

    public Integer getCajaTurnoId() { return cajaTurnoId; }
    public void setCajaTurnoId(Integer cajaTurnoId) { this.cajaTurnoId = cajaTurnoId; }

    public Cliente getCliente() { return cliente; }
    /** Asigna el cliente y, si hay uno, copia su nombre completo a {@code clienteNombre}. */
    public void setCliente(Cliente c) {
        this.cliente      = c;
        if (c != null) this.clienteNombre = c.getNombreCompleto();
    }

    /** Nombre del cliente: el de la relación si está cargada; si no, el texto guardado en la venta. */
    public String getClienteNombre() {
        if (cliente != null) return cliente.getNombreCompleto();
        return clienteNombre;
    }
    public void setClienteNombre(String clienteNombre) { this.clienteNombre = clienteNombre; }

    public BigDecimal getDeudaPreviaAgregada() { return deudaPreviaAgregada; }
    public void setDeudaPreviaAgregada(BigDecimal d) { this.deudaPreviaAgregada = d; }
    public String getAdvertenciaStockNegativo() { return advertenciaStockNegativo; }
    public void setAdvertenciaStockNegativo(String a) { this.advertenciaStockNegativo = a; }

    public List<VentaDetalle> getDetalles() { return detalles; }
    /** Reemplaza las líneas de la venta y recalcula el total. */
    public void setDetalles(List<VentaDetalle> detalles) { this.detalles = detalles; recalcularTotal(); }

    public List<Pago> getPagos() { return pagos; }
    public void setPagos(List<Pago> pagos) { this.pagos = pagos; }

    public List<VentaPago> getVentaPagos() { return ventaPagos; }
    public void setVentaPagos(List<VentaPago> ventaPagos) { this.ventaPagos = ventaPagos; }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((Venta) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Venta.class.hashCode();
    }
}
