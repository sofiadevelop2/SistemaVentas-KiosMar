package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Una venta: número, fecha, cliente, totales, descuento, estado, sus renglones y sus pagos.
// Mientras se arma en pantalla también hace de carrito.
// Ejemplo: V-00000124 · Ana Pérez · 2 helados $3.000 · EFECTIVO $1.000 + FIADO $2.000.
// 1) Se arma: la pantalla agrega productos (agregarDetalle), descuento y pagos (agregarPago).
//    Todavía no toca la base.
// 2) Se cobra: VentaService.procesarVentaCompleta guarda todo junto.
// 3) Si se anula, no se borra: queda ANULADA con el motivo y quién.
// Campos que no se guardan (@Transient): deudaPreviaAgregada, cajaTurnoId,
// advertenciaStockNegativo y pagos (los Pago de pantalla; los guardados son ventaPagos).
// Tabla: ventas.
//
// Quién lo usa:
//   - ClienteDAO, UsuarioDAO, VentaDAO y otros DAO (lee y guarda en la base).
//   - CuentaCorrienteService, VentaService.
//   - pantallas: CuentasCorrientesFrame, DetalleVentaDialog, ExportacionFrame y otras.
//   - otras clases del modelo: CcMovimiento, VentaDetalle, VentaPago.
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
// - List / Set: una lista de cosas (Set = sin repetidos).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "ventas")
public class Venta extends EntidadBase {

    // Número legible y correlativo (formato V-00000001); lo asigna VentaDAO al guardar.
    @Column(name = "numero_venta", nullable = false, unique = true, length = 20)
    private String numeroVenta;

    // Fecha y hora de la venta. Java no la escribe (insertable/updatable = false): la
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

    // Datos de paso: solo para la pantalla, no se guardan en la base.

    // Deuda vieja de cuenta corriente que el cliente decide cobrar junto con esta venta;
    // se suma al total a cobrar (ver getTotalFinal).
    @Transient
    private BigDecimal deudaPreviaAgregada = BigDecimal.ZERO;

    // Lo llena VentaService cuando un administrador fuerza una venta que deja el stock de
    // algún producto en negativo; la pantalla (Presenter) lo lee para avisarle, ya que
    // restarStock() no rechaza la venta. Null si no hubo advertencia.
    @Transient
    private String advertenciaStockNegativo;

    // Id del turno de caja, copiado por el setter de la relación.
    @Transient
    private Integer cajaTurnoId;

    // Pagos ingresados en pantalla (objeto liviano Pago). VentaService los convierte en
    // VentaPago al confirmar la venta.
    @Transient
    private List<Pago> pagos = new ArrayList<>();

    // Constructor vacío (lo usa Hibernate al leer de la base); deja la venta lista para armar el carrito.
    public Venta() {}

    // Agrega un producto al carrito al precio de venta actual y recalcula el total.
    // El precio se copia al detalle en este momento, de modo que si después el producto
    // cambia de precio, esta venta conserva el precio con el que se vendió.
    public void agregarDetalle(Producto producto, int cantidad) {
        VentaDetalle detalle = new VentaDetalle(producto, cantidad, producto.getPrecioVenta());
        detalle.setVenta(this);
        this.detalles.add(detalle);
        recalcularTotal();
    }

    // Agrega un pago ingresado en pantalla.
    public void agregarPago(Pago pago) { this.pagos.add(pago); }

    // Quita el pago de la posición indicada, si existe.
    public void removerPago(int index) {
        if (index >= 0 && index < pagos.size()) pagos.remove(index);
    }

    // Quita el producto de la posición indicada, si existe, y recalcula el total.
    public void removerProducto(int index) {
        if (index >= 0 && index < detalles.size()) {
            detalles.remove(index);
            recalcularTotal();
        }
    }

    // Mantiene totalVenta igual a la suma de los detalles mientras se arma el carrito.
    private void recalcularTotal() { this.totalVenta = getSubtotal(); }

    // Suma de los subtotales de los detalles, sin descuento ni deuda previa.
    public BigDecimal getSubtotal() {
        return detalles.stream()
                .map(VentaDetalle::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // Total a cobrar: subtotal menos descuento más deuda previa agregada; nunca negativo.
    // Se fija en cero como mínimo para que un descuento mayor al subtotal no dé un
    // importe negativo. Es el monto contra el que se comparan los pagos.
    public BigDecimal getTotalFinal() {
        BigDecimal deuda = deudaPreviaAgregada != null ? deudaPreviaAgregada : BigDecimal.ZERO;
        BigDecimal desc = descuento != null ? descuento : BigDecimal.ZERO;
        BigDecimal total = getSubtotal().subtract(desc).add(deuda);
        return total.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : total;
    }

    // Suma de los montos de los pagos ingresados.
    public BigDecimal getTotalPagado() {
        return pagos.stream()
                .map(Pago::getMonto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // Indica si lo pagado coincide EXACTO con el total final: ni un centavo de menos ni de más,
    // igual que exige el punto de venta (ArmadoPagos) y Cuentas a Pagar. Los importes ya
    // llegan redondeados a 2 decimales (el descuento por porcentaje se redondea en
    // Montos.porcentaje), así que no hace falta tolerancia. Con tolerancia, una venta podía
    // quedar con un total distinto de sus pagos y su devolución "inventaba" un centavo.
    public boolean esPagada() {
        return getTotalFinal().compareTo(getTotalPagado()) == 0;
    }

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
    // Guarda el descuento; si llega null lo trata como cero para que los cálculos no fallen.
    public void setDescuento(BigDecimal descuento) { this.descuento = descuento != null ? descuento : BigDecimal.ZERO; }

    public String getMotivoAnulacion() { return motivoAnulacion; }
    public void setMotivoAnulacion(String motivoAnulacion) { this.motivoAnulacion = motivoAnulacion; }

    public void setUsuarioAnulacion(Usuario usuarioAnulacion) { this.usuarioAnulacion = usuarioAnulacion; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public CajaTurno getCajaTurno() { return cajaTurno; }
    // Asigna el turno de caja y copia su id a cajaTurnoId.
    public void setCajaTurno(CajaTurno turno) {
        this.cajaTurno   = turno;
        this.cajaTurnoId = turno != null ? turno.getId() : null;
    }

    public Integer getCajaTurnoId() { return cajaTurnoId; }
    public void setCajaTurnoId(Integer cajaTurnoId) { this.cajaTurnoId = cajaTurnoId; }

    public Cliente getCliente() { return cliente; }
    // Asigna el cliente y, si hay uno, copia su nombre completo a clienteNombre.
    public void setCliente(Cliente cliente) {
        this.cliente      = cliente;
        if (cliente != null) this.clienteNombre = cliente.getNombreCompleto();
    }

    // Nombre del cliente: el de la relación si está cargada; si no, el texto guardado en la venta.
    public String getClienteNombre() {
        if (cliente != null) return cliente.getNombreCompleto();
        return clienteNombre;
    }
    public void setClienteNombre(String clienteNombre) { this.clienteNombre = clienteNombre; }

    public BigDecimal getDeudaPreviaAgregada() { return deudaPreviaAgregada; }
    public void setDeudaPreviaAgregada(BigDecimal deudaPrevia) { this.deudaPreviaAgregada = deudaPrevia; }
    public String getAdvertenciaStockNegativo() { return advertenciaStockNegativo; }
    public void setAdvertenciaStockNegativo(String advertencia) { this.advertenciaStockNegativo = advertencia; }

    public List<VentaDetalle> getDetalles() { return detalles; }
    // Reemplaza las líneas de la venta y recalcula el total.
    public void setDetalles(List<VentaDetalle> detalles) { this.detalles = detalles; recalcularTotal(); }

    public List<Pago> getPagos() { return pagos; }
    public void setPagos(List<Pago> pagos) { this.pagos = pagos; }

    public List<VentaPago> getVentaPagos() { return ventaPagos; }
}
