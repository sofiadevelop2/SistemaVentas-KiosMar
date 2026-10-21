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
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.constants.SinPermisoException;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Reglas de negocio de las compras a proveedores: registro (con uno o varios pagos),
 * cancelación y consultas. Al registrar una compra ingresa la mercadería al stock y
 * genera un EGRESO de caja por los pagos en efectivo; el saldo no pagado queda como
 * deuda con el proveedor (ver CuentaPagarService). Todo corre en una transacción JPA
 * (API estándar de persistencia). Exige los permisos COMPRAS_NUEVA, COMPRAS_ANULAR y
 * COMPRAS_HISTORIAL, y registra los cambios en AuditoriaService.
 * <p>
 * Flujo de una compra: el kiosco le compra mercadería a un proveedor, la mercadería entra al
 * stock en el momento de registrar (la compra queda RECIBIDA) y se paga de una o varias formas
 * (efectivo, débito, transferencia o crédito). Lo que no se paga en el acto es deuda con el
 * proveedor ({@code saldo_pendiente}) y se cancela después desde Cuentas a Pagar.
 * <ul>
 *   <li>Solo los pagos en efectivo sacan plata del cajón, por eso solo ellos generan un EGRESO
 *       en el turno de caja abierto (si la caja está cerrada, la compra no se registra).</li>
 *   <li>Cada entrada de stock deja un movimiento de stock ({@code MovimientoStock}) con
 *       el stock anterior y el nuevo, para poder reconstruir el historial.</li>
 *   <li>El precio unitario de la compra pasa a ser el costo de compra vigente del producto.</li>
 *   <li>Los importes son {@code BigDecimal} (decimal exacto): con {@code double} los centavos
 *       se acumularían con error.</li>
 * </ul>
 * La compra, sus detalles, sus pagos, el stock y la caja se guardan en una sola transacción:
 * o queda todo registrado o no queda nada (rollback). La auditoría se escribe después de
 * confirmar la transacción. El permiso se valida acá, en el service, y no solo en la pantalla.
 */
public class CompraService {

    /** Acceso a la tabla de compras. */
    private final CompraDAO compraDAO;
    /** Acceso a las líneas (productos) de cada compra. */
    private final CompraDetalleDAO compraDetalleDAO;
    /** Para verificar que los productos existan y estén activos. */
    private final ProductoDAO productoDAO;
    /** Para verificar que el proveedor exista y esté activo. */
    private final ProveedorDAO proveedorDAO;
    /** Deja constancia de cada compra registrada o cancelada. */
    private final AuditoriaService auditoriaService;
    /** Para obtener el turno de caja abierto donde se asienta el egreso. */
    private final CajaService cajaService;
    /** Consulta de permisos del usuario. */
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

    // --- Validaciones ---

    /**
     * Validaciones de negocio previas a guardar: la compra tiene al menos un producto, el
     * proveedor existe y está activo, hay fecha de compra, cada línea tiene cantidad y precio
     * mayores a cero y apunta a un producto existente y activo, y una compra a crédito puro
     * trae fecha de vencimiento (cuándo hay que pagarle al proveedor).
     *
     * @throws IllegalArgumentException si falta un dato o el proveedor o un producto no existe
     * @throws IllegalStateException si el proveedor o un producto está inactivo
     */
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

    /**
     * Rechaza un medio que no se ofrece para pagar a proveedores (ver {@link MedioPago#paraCompras()}).
     * Lo que no se paga queda "a crédito": no es un pago, es el saldo de la compra.
     */
    static void exigirMedioDeCompras(String formaPago) {
        MedioPago medio = MedioPago.desdeCodigo(formaPago);
        if (medio == null || !MedioPago.paraCompras().contains(medio))
            throw new IllegalArgumentException(
                "Forma de pago no disponible para pagar a un proveedor: " + FormaPago.etiqueta(formaPago));
    }

    // El pago de compras se hace en CuentaPagarService.registrarPago. El estado de pago
    // ("Pagada"/"Pago parcial"/"Sin pagos") se deriva de saldo_pendiente en la consulta
    // y no se persiste como estado 'PAGADA': el campo estado es puramente logístico
    // (PENDIENTE/RECIBIDA/CANCELADA).

    /**
     * Cancela una compra y revierte el stock si ya fue recibida.
     * <p>
     * Pasos: 1) verificar el permiso, 2) cargar la compra y rechazarla si no existe, ya está
     * cancelada o ya está pagada, 3) en una transacción pasarla a CANCELADA y, si había sido
     * recibida, descontar del stock lo que había ingresado (con movimientos SALIDA),
     * 4) auditar. Si la transacción falla, se deshace y se relanza el error.
     * <p>
     * Una compra cancelada ya no se le debe al proveedor: el saldo pendiente queda en cero. Los
     * pagos registrados no se tocan y NO se genera ningún movimiento de caja: lo que ya se
     * pagó lo reintegra el proveedor (efectivo, transferencia o saldo a favor), y quien lo reciba
     * lo registra a mano en caja como ingreso. Por eso el método devuelve cuánto se había pagado,
     * para que la pantalla le avise al usuario.
     *
     * @return monto ya pagado al proveedor por esta compra (cero si no se pagó nada)
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_ANULAR
     * @throws IllegalArgumentException si la compra no existe
     * @throws IllegalStateException si ya estaba cancelada o ya está pagada
     */
    public BigDecimal cancelarCompra(Integer compraId, Usuario usuario) throws Exception {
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

        // Solo una compra RECIBIDA metió mercadería al stock; una pendiente no tiene nada que revertir.
        boolean fueRecibida = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());
        List<CompraDetalle> detalles = fueRecibida
            ? compraDetalleDAO.findByCompra(compraId)
            : new ArrayList<>();

        BigDecimal pagado = BigDecimal.ZERO;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // Se releen por id dentro de la transacción (no merge: copiaría sobre la base la
            // compra y el usuario tal como se leyeron antes, pisando un pago registrado en el
            // medio o un cambio del usuario). Las reglas de estado se vuelven a mirar acá.
            Compra compraGestionada   = em.find(Compra.class, compraId, LockModeType.PESSIMISTIC_WRITE);
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());
            if (EstadoCompra.CANCELADA.equals(compraGestionada.getEstadoCompra()))
                throw new IllegalStateException("La compra ya está cancelada.");
            if (EstadoCompra.PAGADA.equals(compraGestionada.getEstadoCompra()))
                throw new IllegalStateException("No se puede cancelar una compra ya pagada.");

            compraGestionada.setEstadoCompra(EstadoCompra.CANCELADA);
            // Pagado = total - saldo pendiente; el saldo pasa a cero porque ya no se debe nada.
            BigDecimal total = compraGestionada.getTotalCompra() != null ? compraGestionada.getTotalCompra() : BigDecimal.ZERO;
            BigDecimal saldo = compraGestionada.getSaldoPendiente() != null ? compraGestionada.getSaldoPendiente() : BigDecimal.ZERO;
            pagado = total.subtract(saldo).max(BigDecimal.ZERO);
            compraGestionada.setSaldoPendiente(BigDecimal.ZERO);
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
            (fueRecibida ? " (stock revertido)" : "") +
            (pagado.signum() > 0 ? " | pagado $" + pagado + ": pendiente de reintegro por el proveedor" : ""));
        return pagado;
    }

    // --- Búsquedas ---

    /** @return todas las compras, sin filtro. */
    public List<Compra> findAll() throws SQLException {
        return compraDAO.findAll();
    }

    /**
     * @return la compra, o null si no existe ese id.
     */
    public Compra findById(Integer id) throws SQLException {
        return compraDAO.findById(id);
    }

    /**
     * Compras de un rango de fechas. Es el historial de compras, por eso exige permiso.
     *
     * @throws SinPermisoException si el usuario no tiene COMPRAS_HISTORIAL.
     */
    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.COMPRAS_HISTORIAL)) {
            throw new SinPermisoException(Permisos.COMPRAS_HISTORIAL,
                "No tiene permiso para ver el historial de compras.");
        }
        return compraDAO.findByFecha(fechaInicio, fechaFin);
    }

    /** @return las compras hechas a un proveedor. */
    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        return compraDAO.findByProveedor(proveedorId);
    }

    /** @return las compras a crédito que todavía tienen deuda con el proveedor (la regla exacta la define el DAO). */
    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    /** @return las líneas (producto, cantidad, precio) de una compra. */
    public List<CompraDetalle> getDetallesDeCompra(Integer compraId) throws SQLException {
        return compraDetalleDAO.findByCompra(compraId);
    }

    /**
     * Cuántas compras quedan con saldo y cuánto suman.
     *
     * Hay dos formas de obtenerlo pero una sola definición de la cuenta: el contador
     * del Historial de Compras necesita el resumen de la lista que muestra (con sus
     * filtros de fecha y estado) y un panel de inicio necesita el global. Si cada uno
     * hiciera su propia suma habría dos definiciones de "lo que se le debe a los
     * proveedores" y la misma plata daría distinto según la pantalla.
     */
    public static class ResumenSaldos {
        /** Cantidad de compras con saldo pendiente. */
        public final int cantidad;
        /** Suma de esos saldos: lo que se le debe a los proveedores. */
        public final BigDecimal total;

        ResumenSaldos(int cantidad, BigDecimal total) {
            this.cantidad = cantidad;
            this.total = total;
        }
    }

    /**
     * Resume una lista ya cargada: la usa el contador del historial.
     *
     * Las CANCELADAS quedan afuera porque cancelarCompra cambia el estado pero NO pone
     * el saldo en cero: una compra anulada conserva su saldo_pendiente en la base y
     * {@link Compra#tieneSaldoPendiente()} sigue devolviendo true. Si se las incluyera,
     * su saldo se sumaría para siempre a la deuda con proveedores y no coincidiría con
     * el total global, cuya consulta ya filtra estado <> 'CANCELADA'.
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

    // --- Métodos privados auxiliares ---

    /**
     * Ingresa stock por compra: modifica el stock del Producto gestionado
     * (JPA hace el UPDATE por dirty-checking) y persiste el MovimientoStock.
     * <p>
     * Por cada línea: suma la cantidad comprada al stock actual, actualiza el costo de compra
     * del producto si el precio de esta compra es distinto del que tenía, y guarda un
     * movimiento ENTRADA con el stock anterior y el nuevo, referido a esta compra. Las líneas
     * cuyo producto ya no se encuentra se omiten. Corre dentro de la transacción del llamador.
     * <p>
     * "Dirty-checking": JPA detecta que un objeto gestionado cambió y genera el UPDATE solo,
     * al confirmar la transacción, sin llamar a un método de guardado.
     */
    private void ingresarStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle d : detalles) {
            // Se bloquea la fila hasta el commit: el stock se lee y se reescribe, y una venta
            // simultánea del mismo producto no puede colarse en el medio.
            Producto producto = em.find(Producto.class,
                d.getProducto() != null ? d.getProducto().getId() : d.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            int stockNuevo    = stockAnterior + d.getCantidad();
            producto.setStockActual(stockNuevo); // dirty → UPDATE al flush

            // El último precio pagado queda como costo de compra del producto.
            // Se actualiza solo si cambió respecto al actual.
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
     * <p>
     * Resta del stock de cada producto la cantidad que había ingresado la compra, sin dejarlo
     * en negativo (si ya se había vendido parte de esa mercadería, el stock queda en cero),
     * y guarda un movimiento SALIDA de tipo compra cancelada con el stock anterior y el nuevo.
     * Las líneas cuyo producto ya no se encuentra se omiten. Corre en la transacción del llamador.
     */
    private void revertirStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle d : detalles) {
            // Se bloquea la fila hasta el commit: el stock se lee y se reescribe, y una venta
            // simultánea del mismo producto no puede colarse en el medio.
            Producto producto = em.find(Producto.class,
                d.getProducto() != null ? d.getProducto().getId() : d.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            // Si ya se vendió parte de lo que entró, no se puede sacar todo: antes el stock se
            // dejaba en 0 y el movimiento registraba otra cantidad (los números no cerraban).
            if (stockAnterior < d.getCantidad())
                throw new IllegalStateException("No se puede cancelar la compra: de '" + producto.getNombre()
                    + "' entraron " + d.getCantidad() + " y quedan " + stockAnterior
                    + " (ya se vendieron " + (d.getCantidad() - stockAnterior) + "). "
                    + "Si hace falta, corregí el stock con un ajuste.");
            int stockNuevo    = stockAnterior - d.getCantidad();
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
     * dentro de la transacción JPA del llamador.
     * El movimiento queda referido a la compra (id y tipo COMPRA), así se puede rastrear
     * de dónde salió la plata.
     *
     * @throws IllegalStateException si no hay caja abierta; al propagarse, la transacción del
     *         llamador se deshace y la compra no se registra
     */
    private void registrarMovimientoCajaCompra(Compra compra, BigDecimal monto,
                                               String tipo, String descripcion,
                                               Usuario usuario, EntityManager em) throws SQLException {
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException("Caja cerrada. Abra caja para registrar el pago.");

        if (TipoMovimientoCaja.EGRESO.equals(tipo))
            cajaService.exigirEfectivoDisponible(turno, monto, "pagar");
        CajaTurno turnoGestionado = em.find(CajaTurno.class, turno.getId());

        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turnoGestionado);
        mov.setCajaTurnoId(turnoGestionado.getId()); // @Transient: campo no persistido, se completa por compatibilidad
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
     * <p>
     * Pasos: 1) verificar el permiso, 2) validar precios de las líneas, 3) calcular subtotales y
     * total, 4) validar y sumar los pagos (la suma no puede superar el total), 5) determinar la
     * forma de pago de la compra, 6) validar las reglas de negocio, 7) en una transacción guardar
     * la compra con sus detalles, ingresar el stock y registrar cada pago (con su egreso de caja
     * si es en efectivo), 8) auditar. Si algo falla en la transacción, se deshace todo.
     * <p>
     * Los importes se validan antes de calcular para dar un mensaje claro al usuario y no
     * dejar que un valor inválido termine en un error técnico de la base.
     *
     * @param compra  la compra con su proveedor, fecha y detalles ya cargados
     * @param pagos   pagos hechos en el acto; vacío o null significa que todo queda a deber
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_NUEVA
     * @throws IllegalArgumentException si un precio o monto es inválido, los pagos superan el total
     *         o faltan datos obligatorios
     * @throws IllegalStateException si el proveedor o un producto está inactivo, o si hay un pago
     *         en efectivo y la caja está cerrada
     */
    public void registrarCompra(Compra compra, List<CompraPago> pagos, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.COMPRAS_NUEVA)) {
            throw new SinPermisoException(Permisos.COMPRAS_NUEVA,
                "No tiene permiso para registrar compras.");
        }
        if (pagos == null) pagos = new ArrayList<>();

        // 2) Los importes se validan antes de calcular nada: un precio null provocaría NPE más
        // abajo y uno con 3 decimales o fuera de rango se redondearía o fallaría en la base.
        for (CompraDetalle d : compra.getDetalles()) {
            if (d.getPrecioUnitario() == null || d.getPrecioUnitario().signum() <= 0)
                throw new IllegalArgumentException("El precio unitario debe ser mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(d.getPrecioUnitario(), "El precio unitario", com.kiosco.util.Montos.MAXIMO_PRECIO);
        }

        // 3) Total a partir de los detalles (subtotal = precio unitario x cantidad).
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle d : compra.getDetalles()) {
            d.setSubtotal(d.getPrecioUnitario().multiply(new BigDecimal(d.getCantidad())));
            total = total.add(d.getSubtotal());
        }
        com.kiosco.util.Montos.validarEscalaYMaximo(total, "El total de la compra", com.kiosco.util.Montos.MAXIMO);
        compra.setTotalCompra(total);

        // 4) Suma de los abonos (cada pago debe ser mayor a cero y la suma no puede pasar el total).
        BigDecimal abono = BigDecimal.ZERO;
        for (CompraPago p : pagos) {
            exigirMedioDeCompras(p.getFormaPago());
            if (p.getMonto() == null || p.getMonto().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(p.getMonto(), "El monto del pago", com.kiosco.util.Montos.MAXIMO);
            abono = abono.add(p.getMonto());
        }
        if (abono.compareTo(total) > 0)
            throw new IllegalArgumentException(
                "La suma de los pagos ($" + com.kiosco.util.Formato.numero(abono) +
                ") no puede superar el total ($" + com.kiosco.util.Formato.numero(total) + ").");

        // El saldo es lo que queda a deber al proveedor.
        BigDecimal saldo = total.subtract(abono);

        // 5) Forma de pago para la compra (display): única, MIXTO, o CREDITO si no se abonó nada.
        String formaCompra;
        if (pagos.isEmpty())        formaCompra = FormaPago.CREDITO;
        else if (pagos.size() == 1) formaCompra = pagos.get(0).getFormaPago();
        else                        formaCompra = FormaPago.MIXTO;
        compra.setFormaPago(formaCompra);

        // 6) Validaciones de negocio (proveedor/productos activos, cantidades, precios,
        // y fecha de vencimiento si es crédito puro).
        validarPrevioAGuardar(compra);

        compra.setSaldoPendiente(saldo);
        compra.setEstadoCompra(EstadoCompra.RECIBIDA); // la mercadería ingresa al stock al registrar
        compra.setUsuario(usuario);

        // 7) Todo en UNA transacción: compra + detalles + stock + pagos + egresos de caja.
        //    El EntityManager es la "sesión" de JPA con la base de datos.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // Usuario, proveedor y productos se leen por id (no merge): los objetos de la
            // pantalla pueden estar viejos y copiarlos pisaría, por ejemplo, el stock vendido
            // mientras se armaba la compra.
            compra.setUsuario(em.find(Usuario.class, usuario.getId()));
            compra.setProveedor(em.find(Proveedor.class, compra.getProveedor().getId()));
            Usuario usuarioGestionado = compra.getUsuario();

            // Cada detalle se vincula a la compra y a su producto gestionado.
            for (CompraDetalle d : compra.getDetalles()) {
                d.setCompra(compra);
                Producto prod = (d.getProducto() != null && d.getProducto().getId() != null)
                    ? em.find(Producto.class, d.getProducto().getId())
                    : em.find(Producto.class, d.getProductoId());
                d.setProducto(prod);
            }

            em.persist(compra); // cascade ALL → persiste también los detalles
            em.flush();         // popula compra.id (y los ids de detalle)

            // La mercadería llegó: ingresa al stock siempre.
            ingresarStockPorCompra(compra, compra.getDetalles(), usuarioGestionado, em);

            // Registrar cada pago con su forma real. La referencia es un texto descriptivo:
            // "Pago mixto" si hay varios pagos, "Abono inicial" si quedó saldo, "Pago total" si no.
            for (CompraPago p : pagos) {
                p.setCompra(compra);
                p.setUsuario(usuarioGestionado);
                p.setReferencia(pagos.size() > 1 ? "Pago mixto"
                    : (saldo.compareTo(BigDecimal.ZERO) > 0 ? "Abono inicial" : "Pago total"));
                em.persist(p);

                // Movimiento de caja solo si el medio pasa por el cajón (efectivo).
                if (MedioPago.afectaCaja(p.getFormaPago())) {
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

        // 8) Auditoría, ya con la transacción confirmada.
        auditoriaService.registrarAccion(usuario, "REGISTRAR_COMPRA",
            "compras", "Compra #" + compra.getId() +
            " | Total: $" + total + " | Abonado: $" + abono + " | Saldo: $" + saldo +
            " | Pagos: " + pagos.size());
    }

    /**
     * Variante con un solo abono y una única forma de pago.
     * Si el abono es null o cero se registra sin pagos y toda la compra queda a deber (crédito).
     * Delega en {@link #registrarCompra(Compra, List, Usuario)}, donde están las validaciones.
     *
     * @param abono     monto pagado en el acto (puede ser null)
     * @param formaPago forma del abono (EFECTIVO, DEBITO, TRANSFERENCIA, etc.)
     */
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