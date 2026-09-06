package com.kiosco.service;

import com.kiosco.dao.CompraDAO;
import com.kiosco.dao.CompraDetalleDAO;
import com.kiosco.dao.ProductoDAO;
import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.constants.SinPermisoException;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class CompraService {

    private final CompraDAO compraDAO;
    private final CompraDetalleDAO compraDetalleDAO;
    private final ProductoDAO productoDAO;
    private final ProveedorDAO proveedorDAO;
    private final AuditoriaService auditoriaService;
    private final CajaService cajaService;
    private final UsuarioService usuarioService;

    public CompraService() {
        this.compraDAO = new CompraDAO();
        this.compraDetalleDAO = new CompraDetalleDAO();
        this.productoDAO = new ProductoDAO();
        this.proveedorDAO = new ProveedorDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
    }

    // === VALIDACIONES ===
    private void validarPrevioAGuardar(Compra compra) throws Exception {
        // Al menos un producto
        if (compra.getDetalles() == null || compra.getDetalles().isEmpty())
            throw new IllegalArgumentException(
                "La compra debe tener al menos un producto.");

        // Proveedor activo
        Proveedor proveedor = proveedorDAO.findById(compra.getProveedorId());
        if (proveedor == null)
            throw new IllegalArgumentException("Proveedor no encontrado.");
        if (!proveedor.isActivo())
            throw new IllegalStateException(
                "No se puede registrar una compra a un proveedor inactivo.");

        // Fecha obligatoria
        if (compra.getFechaCompra() == null)
            throw new IllegalArgumentException("La fecha de compra es obligatoria.");

        // Validar cada detalle
        for (CompraDetalle d : compra.getDetalles()) {
            if (d.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad debe ser mayor a cero para todos los productos.");
            if (d.getPrecioUnitario() == null || d.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException(
                    "El precio unitario debe ser mayor a cero.");

            Producto producto = productoDAO.findById(d.getProductoId());
            if (producto == null)
                throw new IllegalArgumentException(
                    "Producto no encontrado: ID " + d.getProductoId());
            if (!producto.isActivo())
                throw new IllegalStateException(
                    "El producto '" + producto.getNombre() + "' está inactivo.");
        }

        // Crédito: fecha de vencimiento obligatoria
        if (FormaPago.CREDITO.equals(compra.getFormaPago()) &&
                compra.getFechaVencimiento() == null)
            throw new IllegalArgumentException(
                "Las compras a crédito requieren fecha de vencimiento.");
    }

    // registrarPago(compra) fue ELIMINADO (Bloque 3): era código muerto sin callers.
    // El pago vivo de compras es CuentaPagarService.registrarPago. El estado de pago
    // ("Pagada"/"Pago parcial"/"Sin pagos") se deriva de saldo_pendiente en la consulta,
    // NO se persiste como estado 'PAGADA' — el campo estado queda puramente logístico
    // (PENDIENTE/RECIBIDA/CANCELADA). Ver Bloque 4.

    /**
     * Cancela una compra y revierte el stock si ya fue recibida
     *
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_ANULAR
     */
    public void cancelarCompra(Integer compraId, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.COMPRAS_ANULAR)) {
            throw new SinPermisoException(Permisos.COMPRAS_ANULAR,
                "No tiene permiso para cancelar compras.");
        }
        Compra compra = compraDAO.findById(compraId);

        if (compra == null)
            throw new IllegalArgumentException("Compra no encontrada.");

        if (EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()))
            throw new IllegalStateException("La compra ya está cancelada.");

        if (EstadoCompra.PAGADA.equals(compra.getEstadoCompra()))
            throw new IllegalStateException(
                "No se puede cancelar una compra ya pagada.");

        boolean fueRecibida = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());
        List<CompraDetalle> detalles = fueRecibida
            ? compraDetalleDAO.findByCompra(compraId)
            : new ArrayList<>();

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Compra compraGestionada   = em.merge(compra);
            Usuario usuarioGestionado = em.merge(usuario);

            compraGestionada.setEstadoCompra(EstadoCompra.CANCELADA);
            if (fueRecibida) {
                revertirStockPorCompra(compraGestionada, detalles, usuarioGestionado, em);
            }

            em.getTransaction().commit();

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "CANCELAR_COMPRA",
            "compras", "Compra #" + compraId +
            (fueRecibida ? " (stock revertido)" : ""));

    }

    // === MÉTODOS DE BÚSQUEDA ===
    public List<Compra> findAll() throws SQLException {
        return compraDAO.findAll();
    }

    /**
     * @return la compra, o null si no existe ese id.
     */
    public Compra findById(Integer id) throws SQLException {
        return compraDAO.findById(id);
    }

    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin) throws SQLException {
        return compraDAO.findByFecha(fechaInicio, fechaFin);
    }

    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        return compraDAO.findByProveedor(proveedorId);
    }

    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    public List<CompraDetalle> getDetallesDeCompra(Integer compraId) throws SQLException {
        return compraDetalleDAO.findByCompra(compraId);
    }

    /**
     * Cuántas compras quedan con saldo y cuánto suman.
     *
     * Dos entradas y UNA sola cuenta, a propósito: el contador del Historial de
     * Compras necesita el resumen de la lista que está mostrando (con sus
     * filtros de fecha y estado aplicados), y un panel de inicio necesita el
     * global. Si cada uno hiciera su propia suma, serían dos definiciones de
     * "lo que le debemos a los proveedores" — el patrón que en este sistema ya
     * hizo que la misma plata diera distinto según la pantalla.
     */
    public static class ResumenSaldos {
        public final int cantidad;
        public final BigDecimal total;

        ResumenSaldos(int cantidad, BigDecimal total) {
            this.cantidad = cantidad;
            this.total = total;
        }
    }

    /**
     * Resume una lista ya cargada: la usa el contador del historial.
     *
     * Las CANCELADAS quedan afuera, y no es un detalle: cancelarCompra cambia el
     * estado pero NO pone el saldo en cero, así que una compra anulada conserva
     * su saldo_pendiente en la base. Si esta cuenta las incluyera, no coincidiría
     * con la global — que sale de una query que ya filtra estado <> 'CANCELADA'.
     * Dos números distintos para "lo que le debemos a los proveedores" es
     * exactamente lo que este método existe para evitar.
     *
     * No busques el síntoma en la base: hoy no hay ninguna compra CANCELADA, así
     * que quitar este filtro no cambiaría un solo número — hasta la primera vez
     * que alguien use "Anular Compra", botón que se agregó en la misma ronda que
     * esta cuenta. Verificado en vivo sobre base descartable: anular una compra a
     * crédito de $960 la deja en CANCELADA con saldo_pendiente = 960.00, y
     * {@link Compra#tieneSaldoPendiente()} sigue devolviendo true. Sin este
     * {@code continue}, esos $960 se sumarían a la deuda con proveedores para
     * siempre.
     */
    public static ResumenSaldos resumirSaldos(List<Compra> compras) {
        int cantidad = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Compra c : compras) {
            if (EstadoCompra.CANCELADA.equals(c.getEstadoCompra())) continue;
            if (c.tieneSaldoPendiente()) {
                cantidad++;
                total = total.add(c.getSaldoPendienteOCero());
            }
        }
        return new ResumenSaldos(cantidad, total);
    }

    /**
     * Resume TODAS las compras del sistema: para un panel de inicio.
     *
     * Se apoya en findComprasCreditoPendientes(), cuyo nombre engaña: la query
     * es {@code saldoPendiente > 0 AND estadoCompra <> 'CANCELADA'}, sin filtrar
     * por forma de pago. O sea que trae todas las que deben algo, que es
     * justamente lo que hace falta acá.
     */
    public ResumenSaldos resumenSaldosPendientes() throws SQLException {
        return resumirSaldos(compraDAO.findComprasCreditoPendientes());
    }

    // === MÉTODOS PRIVADOS AUXILIARES ===

    /**
     * Ingresa stock por compra: modifica el stock del Producto gestionado
     * (JPA hace el UPDATE por dirty-checking) y persiste el MovimientoStock.
     */
    private void ingresarStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle d : detalles) {
            Producto producto = em.find(Producto.class,
                d.getProducto() != null ? d.getProducto().getId() : d.getProductoId());
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            int stockNuevo    = stockAnterior + d.getCantidad();
            producto.setStockActual(stockNuevo); // dirty → UPDATE al flush

            // Actualizar el costo de compra del producto si cambió respecto al actual.
            BigDecimal nuevoCosto = d.getPrecioUnitario();
            if (nuevoCosto != null &&
                (producto.getPrecioCompra() == null || producto.getPrecioCompra().compareTo(nuevoCosto) != 0)) {
                producto.setPrecioCompra(nuevoCosto); // dirty → UPDATE al flush
            }

            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.ENTRADA, d.getCantidad(),
                stockAnterior, stockNuevo,
                "Compra #" + compra.getId(),
                usuario, compra.getId(), ReferenciaTipo.COMPRA);
            em.persist(mov);
        }
    }

    /**
     * Revierte stock por cancelación de compra recibida (movimientos SALIDA).
     */
    private void revertirStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle d : detalles) {
            Producto producto = em.find(Producto.class,
                d.getProducto() != null ? d.getProducto().getId() : d.getProductoId());
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            int stockNuevo    = Math.max(0, stockAnterior - d.getCantidad());
            producto.setStockActual(stockNuevo);

            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.SALIDA, d.getCantidad(),
                stockAnterior, stockNuevo,
                "Cancelación Compra #" + compra.getId(),
                usuario, compra.getId(), ReferenciaTipo.COMPRA_CANCELADA);
            em.persist(mov);
        }
    }

    /**
     * Registra el movimiento de caja de una compra (EGRESO) en el turno activo,
     * dentro de la transacción JPA del caller.
     */
    private void registrarMovimientoCajaCompra(Compra compra, BigDecimal monto,
                                               String tipo, String descripcion,
                                               Usuario usuario, EntityManager em) throws SQLException {
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException("Caja cerrada. Abra caja para registrar el pago.");

        CajaTurno turnoGestionado = em.merge(turno);

        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turnoGestionado);
        mov.setCajaTurnoId(turnoGestionado.getId()); // @Transient — compatibilidad
        mov.setTipoMovimiento(tipo);
        mov.setMonto(monto);
        mov.setDescripcion(descripcion);
        mov.setUsuario(usuario);
        mov.setReferenciaId(compra.getId());
        mov.setReferenciaTipo(ReferenciaTipo.COMPRA);
        em.persist(mov);
    }

    /**
     * Registra una compra con uno o varios pagos (pago mixto) y un eventual saldo a deber.
     *
     * - La mercadería ingresa al stock al registrar (estado RECIBIDA).
     * - Cada pago se persiste con su forma real (EFECTIVO/DEBITO/TRANSFERENCIA/CREDITO);
     *   solo los pagos en EFECTIVO generan movimiento de caja (EGRESO).
     * - El saldo (total - suma de pagos) queda como deuda con el proveedor y aparece
     *   en Cuentas a Pagar.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_NUEVA
     */
    public void registrarCompra(Compra compra, List<CompraPago> pagos, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.COMPRAS_NUEVA)) {
            throw new SinPermisoException(Permisos.COMPRAS_NUEVA,
                "No tiene permiso para registrar compras.");
        }
        if (pagos == null) pagos = new ArrayList<>();

        // Total a partir de los detalles.
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle d : compra.getDetalles()) {
            d.setSubtotal(d.getPrecioUnitario().multiply(new BigDecimal(d.getCantidad())));
            total = total.add(d.getSubtotal());
        }
        compra.setTotalCompra(total);

        // Suma de los abonos.
        BigDecimal abono = BigDecimal.ZERO;
        for (CompraPago p : pagos) {
            if (p.getMonto() == null || p.getMonto().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            abono = abono.add(p.getMonto());
        }
        if (abono.compareTo(total) > 0)
            throw new IllegalArgumentException(
                "La suma de los pagos ($" + com.kiosco.util.Formato.numero(abono) +
                ") no puede superar el total ($" + com.kiosco.util.Formato.numero(total) + ").");

        BigDecimal saldo = total.subtract(abono);

        // Forma de pago para la compra (display): única, MIXTO, o CREDITO si no se abonó nada.
        String formaCompra;
        if (pagos.isEmpty())        formaCompra = FormaPago.CREDITO;
        else if (pagos.size() == 1) formaCompra = pagos.get(0).getFormaPago();
        else                        formaCompra = FormaPago.MIXTO;
        compra.setFormaPago(formaCompra);

        // Validaciones de negocio (proveedor/productos activos, cantidades, precios,
        // y fecha de vencimiento si es crédito puro).
        validarPrevioAGuardar(compra);

        compra.setSaldoPendiente(saldo);
        compra.setEstadoCompra(EstadoCompra.RECIBIDA); // la mercadería ingresa al stock al registrar
        compra.setUsuario(usuario);

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            compra.setUsuario(em.merge(usuario));
            compra.setProveedor(em.merge(compra.getProveedor()));
            Usuario usuarioGestionado = compra.getUsuario();

            for (CompraDetalle d : compra.getDetalles()) {
                d.setCompra(compra);
                Producto prod = (d.getProducto() != null && d.getProducto().getId() != null)
                    ? em.merge(d.getProducto())
                    : em.find(Producto.class, d.getProductoId());
                d.setProducto(prod);
            }

            em.persist(compra); // cascade ALL → persiste también los detalles
            em.flush();         // popula compra.id (y los ids de detalle)

            // La mercadería llegó: ingresa al stock siempre.
            ingresarStockPorCompra(compra, compra.getDetalles(), usuarioGestionado, em);

            // Registrar cada pago con su forma real.
            for (CompraPago p : pagos) {
                p.setCompra(compra);
                p.setUsuario(usuarioGestionado);
                p.setReferencia(pagos.size() > 1 ? "Pago mixto"
                    : (saldo.compareTo(BigDecimal.ZERO) > 0 ? "Abono inicial" : "Pago total"));
                em.persist(p);

                // Movimiento de caja solo para los pagos en efectivo.
                if (FormaPago.EFECTIVO.equals(p.getFormaPago())) {
                    registrarMovimientoCajaCompra(
                        compra, p.getMonto(), TipoMovimientoCaja.EGRESO,
                        "Compra #" + compra.getId() + " - Prov: " +
                        (compra.getProveedor() != null ? compra.getProveedor().getNombre() : "S/P"),
                        usuarioGestionado, em);
                }
            }

            em.getTransaction().commit();

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "REGISTRAR_COMPRA",
            "compras", "Compra #" + compra.getId() +
            " | Total: $" + total + " | Abonado: $" + abono + " | Saldo: $" + saldo +
            " | Pagos: " + pagos.size());
    }

    /** Compatibilidad: un solo abono con una forma de pago. */
    public void registrarCompra(Compra compra, BigDecimal abono, String formaPago, Usuario usuario) throws Exception {
        List<CompraPago> pagos = new ArrayList<>();
        if (abono != null && abono.compareTo(BigDecimal.ZERO) > 0) {
            CompraPago p = new CompraPago();
            p.setFormaPago(formaPago);
            p.setMonto(abono);
            pagos.add(p);
        }
        registrarCompra(compra, pagos, usuario);
    }
}