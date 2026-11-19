package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.dao.CompraDAO;
import com.kiosco.dao.CompraDetalleDAO;
import com.kiosco.dao.ProductoDAO;
import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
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
 *
 * Flujo de una compra: el kiosco le compra mercadería a un proveedor, la mercadería entra al
 * stock en el momento de registrar (la compra queda RECIBIDA) y se paga de una o varias formas
 * (efectivo, débito, transferencia o crédito). Lo que no se paga en el acto es deuda con el
 * proveedor (saldo_pendiente) y se cancela después desde Cuentas a Pagar.
 * - Solo los pagos en efectivo sacan plata del cajón, por eso solo ellos generan un EGRESO
 *   en el turno de caja abierto (si la caja está cerrada, la compra no se registra).
 * - Cada entrada de stock deja un movimiento de stock (MovimientoStock) con
 *   el stock anterior y el nuevo, para poder reconstruir el historial.
 * - El precio unitario de la compra pasa a ser el costo de compra vigente del producto.
 * - Los importes son BigDecimal (decimal exacto): con double los centavos
 *   se acumularían con error.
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
    private void validarPrevioAGuardar(Compra compra) throws SQLException {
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

        // N° de factura obligatorio y sin repetir para el mismo proveedor: evita cargar
        // dos veces la misma compra (stock y deuda duplicados). Las anuladas no cuentan.
        String factura = compra.getNumeroFactura() == null ? "" : compra.getNumeroFactura().trim();
        if (factura.isEmpty())
            throw new IllegalArgumentException("Ingresá el número de factura.");
        compra.setNumeroFactura(factura);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(factura, "N° de factura", 50);
        if (compraDAO.existeFactura(proveedor.getId(), factura))
            throw new IllegalArgumentException(
                "Ya hay una compra con la factura " + factura + " de " + proveedor.getNombre() + ".");

        // Fecha obligatoria
        if (compra.getFechaCompra() == null)
            throw new IllegalArgumentException("La fecha de compra es obligatoria.");

        // Validar cada detalle
        for (CompraDetalle detalle : compra.getDetalles()) {
            if (detalle.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad debe ser mayor a cero para todos los productos.");
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException(
                    "El precio unitario debe ser mayor a cero.");

            Producto producto = productoDAO.findById(detalle.getProductoId());
            if (producto == null)
                throw new IllegalArgumentException(
                    "Producto no encontrado: ID " + detalle.getProductoId());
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
     * Rechaza un medio que no se ofrece para pagar a proveedores (ver MedioPago.paraCompras()).
     * Lo que no se paga queda "a crédito": no es un pago, es el saldo de la compra.
     */
    static MedioPago exigirMedioDeCompras(String formaPago) {
        MedioPago medio = MedioPago.desdeCodigo(formaPago);
        if (medio == null || !MedioPago.paraCompras().contains(medio))
            throw new IllegalArgumentException(
                "Forma de pago no disponible para pagar a un proveedor: " + FormaPago.etiqueta(formaPago));
        return medio;
    }

    // El pago de compras se hace en CuentaPagarService.registrarPago. El estado de pago
    // ("Pagada"/"Pago parcial"/"Sin pagos") se deriva de saldo_pendiente en la consulta
    // y no se persiste como estado 'PAGADA': el campo estado es puramente logístico
    // (PENDIENTE/RECIBIDA/CANCELADA).

    /**
     * Cancela una compra y revierte el stock si ya fue recibida.
     *
     * Pasos: 1) verificar el permiso, 2) cargar la compra y rechazarla si no existe o ya está
     * cancelada (una compra pagada sí se puede cancelar: se informa lo pagado), 3) en una transacción pasarla a CANCELADA y, si había sido
     * recibida, descontar del stock lo que había ingresado (con movimientos SALIDA),
     * 4) auditar. Si la transacción falla, se deshace y se relanza el error.
     *
     * Una compra cancelada ya no se le debe al proveedor: el saldo pendiente queda en cero. Los
     * pagos registrados no se tocan y NO se genera ningún movimiento de caja: lo que ya se
     * pagó lo reintegra el proveedor (efectivo, transferencia o saldo a favor), y quien lo reciba
     * lo registra a mano en caja como ingreso. Por eso el método devuelve cuánto se había pagado,
     * para que la pantalla le avise al usuario.
     *
     * @return monto ya pagado al proveedor por esta compra (cero si no se pagó nada)
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_ANULAR
     * @throws IllegalArgumentException si la compra no existe
     * @throws IllegalStateException si ya estaba cancelada
     */
    public BigDecimal cancelarCompra(Integer compraId, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_ANULAR,
            "No tiene permiso para cancelar compras.");
        Compra compra = compraDAO.findById(compraId);

        if (compra == null)
            throw new IllegalArgumentException("Compra no encontrada.");

        if (EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()))
            throw new IllegalStateException("La compra ya está cancelada.");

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

        auditoriaService.registrarAccion(usuario, AccionAuditoria.CANCELAR_COMPRA,
            "compras", "Compra #" + compraId +
            (fueRecibida ? " (stock revertido)" : "") +
            (pagado.signum() > 0 ? " | pagado " + com.kiosco.util.Formato.moneda(pagado) + ": pendiente de reintegro por el proveedor" : ""));
        return pagado;
    }

    // --- Búsquedas ---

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
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_HISTORIAL,
            "No tiene permiso para ver el historial de compras.");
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

    // --- Métodos privados auxiliares ---

    /**
     * Ingresa stock por compra: modifica el stock del Producto gestionado
     * (JPA hace el UPDATE por dirty-checking) y persiste el MovimientoStock.
     *
     * Por cada línea: suma la cantidad comprada al stock actual, actualiza el costo de compra
     * del producto si el precio de esta compra es distinto del que tenía, y guarda un
     * movimiento ENTRADA con el stock anterior y el nuevo, referido a esta compra. Las líneas
     * cuyo producto ya no se encuentra se omiten. Corre dentro de la transacción del llamador.
     *
     * "Dirty-checking": JPA detecta que un objeto gestionado cambió y genera el UPDATE solo,
     * al confirmar la transacción, sin llamar a un método de guardado.
     */
    private void ingresarStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle detalle : detalles) {
            // Se bloquea la fila hasta el commit: el stock se lee y se reescribe, y una venta
            // simultánea del mismo producto no puede colarse en el medio.
            Producto producto = em.find(Producto.class,
                detalle.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            int stockNuevo    = stockAnterior + detalle.getCantidad();
            producto.setStockActual(stockNuevo); // dirty → UPDATE al flush

            // El último precio pagado queda como costo de compra del producto.
            // Se actualiza solo si cambió respecto al actual.
            BigDecimal nuevoCosto = detalle.getPrecioUnitario();
            if (nuevoCosto != null &&
                (producto.getPrecioCompra() == null || producto.getPrecioCompra().compareTo(nuevoCosto) != 0)) {
                producto.setPrecioCompra(nuevoCosto); // dirty → UPDATE al flush
            }

            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.ENTRADA, detalle.getCantidad(),
                stockAnterior, stockNuevo,
                "Compra #" + compra.getId(),
                usuario, compra.getId(), ReferenciaTipo.COMPRA);
            em.persist(mov);
        }
    }

    /**
     * Revierte stock por cancelación de compra recibida (movimientos SALIDA).
     *
     * Resta del stock de cada producto la cantidad que había ingresado la compra, sin dejarlo
     * en negativo (si ya se había vendido parte de esa mercadería, el stock queda en cero),
     * y guarda un movimiento SALIDA de tipo compra cancelada con el stock anterior y el nuevo.
     * Las líneas cuyo producto ya no se encuentra se omiten. Corre en la transacción del llamador.
     */
    private void revertirStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle detalle : detalles) {
            // Se bloquea la fila hasta el commit: el stock se lee y se reescribe, y una venta
            // simultánea del mismo producto no puede colarse en el medio.
            Producto producto = em.find(Producto.class,
                detalle.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            int stockAnterior = producto.getStockActual();
            // Si ya se vendió parte de lo que entró, no se puede sacar todo: dejar el stock en 0
            // haría que el movimiento registre una cantidad distinta de la que realmente salió.
            if (stockAnterior < detalle.getCantidad())
                throw new IllegalStateException("No se puede cancelar la compra: de '" + producto.getNombre()
                    + "' entraron " + detalle.getCantidad() + " y quedan " + stockAnterior
                    + " (ya se vendieron " + (detalle.getCantidad() - stockAnterior) + "). "
                    + "Si hace falta, corregí el stock con un ajuste.");
            int stockNuevo    = stockAnterior - detalle.getCantidad();
            producto.setStockActual(stockNuevo);

            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.SALIDA, detalle.getCantidad(),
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
     * llamador se deshace y la compra no se registra
     */
    private void registrarMovimientoCajaCompra(Compra compra, BigDecimal monto,
                                               String tipo, String descripcion,
                                               Usuario usuario, EntityManager em) throws SQLException {
        cajaService.asentar(tipo, monto, descripcion, compra.getId(), ReferenciaTipo.COMPRA,
            "pagar", usuario, em);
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
     * Pasos: 1) verificar el permiso, 2) validar precios de las líneas, 3) calcular subtotales y
     * total, 4) validar y sumar los pagos (la suma no puede superar el total), 5) determinar la
     * forma de pago de la compra, 6) validar las reglas de negocio, 7) en una transacción guardar
     * la compra con sus detalles, ingresar el stock y registrar cada pago (con su egreso de caja
     * si es en efectivo), 8) auditar. Si algo falla en la transacción, se deshace todo.
     *
     * Los importes se validan antes de calcular para dar un mensaje claro al usuario y no
     * dejar que un valor inválido termine en un error técnico de la base.
     *
     * @param compra la compra con su proveedor, fecha y detalles ya cargados
     * @param pagos pagos hechos en el acto; vacío o null significa que todo queda a deber
     * @throws SinPermisoException si el usuario no tiene el permiso COMPRAS_NUEVA
     * @throws IllegalArgumentException si un precio o monto es inválido, los pagos superan el total
     * o faltan datos obligatorios
     * @throws IllegalStateException si el proveedor o un producto está inactivo, o si hay un pago
     * en efectivo y la caja está cerrada
     */
    public void registrarCompra(Compra compra, List<CompraPago> pagos, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_NUEVA,
            "No tiene permiso para registrar compras.");
        if (pagos == null) pagos = new ArrayList<>();

        // 2) y 3) Precios válidos y total a partir de los detalles
        validarPrecios(compra);
        BigDecimal total = calcularTotal(compra);

        // 4) Suma de los abonos (no puede pasar el total)
        BigDecimal abono = sumarAbonos(pagos, total);

        // El saldo es lo que queda a deber al proveedor.
        BigDecimal saldo = total.subtract(abono);

        // 5) Forma de pago para mostrar: única, MIXTO, o CREDITO si no se abonó nada.
        compra.setFormaPago(formaDePagoDeLaCompra(pagos));

        // 6) Validaciones de negocio (proveedor/productos activos, cantidades, precios,
        // y fecha de vencimiento si es crédito puro).
        validarPrevioAGuardar(compra);
        // Toda deuda con el proveedor necesita vencimiento, también si se pagó una parte (antes
        // solo se exigía cuando no se había pagado nada; la pantalla lo cubría, el service no).
        if (saldo.signum() > 0 && compra.getFechaVencimiento() == null)
            throw new IllegalArgumentException(
                "Queda un saldo de $" + com.kiosco.util.Formato.numero(saldo)
                + " a deber al proveedor: indicá la fecha de vencimiento.");

        compra.setSaldoPendiente(saldo);
        compra.setEstadoCompra(EstadoCompra.RECIBIDA); // la mercadería ingresa al stock al registrar
        compra.setUsuario(usuario);

        // 7) Todo en UNA transacción: compra + detalles + stock + pagos + egresos de caja.
        //    El EntityManager es la "sesión" de JPA con la base de datos.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Usuario usuarioGestionado = prepararCompraEnTransaccion(compra, usuario, em);

            em.persist(compra); // cascade ALL → persiste también los detalles
            em.flush();         // popula compra.id (y los ids de detalle)

            // La mercadería llegó: ingresa al stock siempre.
            ingresarStockPorCompra(compra, compra.getDetalles(), usuarioGestionado, em);

            registrarPagosDeCompra(compra, pagos, saldo, usuarioGestionado, em);

            em.getTransaction().commit();

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        // 8) Auditoría, ya con la transacción confirmada.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.REGISTRAR_COMPRA,
            "compras", "Compra #" + compra.getId() +
            " | Total: " + com.kiosco.util.Formato.moneda(total) + " | Abonado: " + com.kiosco.util.Formato.moneda(abono) + " | Saldo: " + com.kiosco.util.Formato.moneda(saldo) +
            " | Pagos: " + pagos.size());
    }

    /**
     * Los precios se validan antes de calcular nada: uno null provocaría NPE más abajo y uno
     * con 3 decimales o fuera de rango se redondearía o fallaría en la base.
     */
    private void validarPrecios(Compra compra) {
        for (CompraDetalle detalle : compra.getDetalles()) {
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().signum() <= 0)
                throw new IllegalArgumentException("El precio unitario debe ser mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(detalle.getPrecioUnitario(), "El precio unitario", com.kiosco.util.Montos.MAXIMO_PRECIO);
        }
    }

    /** Subtotal de cada detalle (precio unitario × cantidad) y total de la compra. */
    private BigDecimal calcularTotal(Compra compra) {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle detalle : compra.getDetalles()) {
            detalle.setSubtotal(detalle.getPrecioUnitario().multiply(new BigDecimal(detalle.getCantidad())));
            total = total.add(detalle.getSubtotal());
        }
        com.kiosco.util.Montos.validarEscalaYMaximo(total, "El total de la compra", com.kiosco.util.Montos.MAXIMO);
        compra.setTotalCompra(total);
        return total;
    }

    /**
     * Suma los abonos. Cada pago tiene un medio válido para compras (uno solo por medio), un
     * monto mayor a cero y la suma no puede pasar el total.
     */
    private BigDecimal sumarAbonos(List<CompraPago> pagos, BigDecimal total) {
        BigDecimal abono = BigDecimal.ZERO;
        java.util.Set<MedioPago> usados = java.util.EnumSet.noneOf(MedioPago.class);
        for (CompraPago pago : pagos) {
            MedioPago medio = exigirMedioDeCompras(pago.getFormaPago());
            // Una forma por pago: dos de efectivo se controlarían por separado contra la caja
            // (ninguno ve al otro dentro de la transacción) y podría salir más de lo que hay.
            if (!usados.add(medio))
                throw new IllegalArgumentException("Hay dos pagos en " + medio.getEtiqueta()
                    + " en la misma compra: sumalos en uno solo.");
            pago.setFormaPago(medio.getCodigo()); // siempre el código exacto ("efectivo" → EFECTIVO)
            if (pago.getMonto() == null || pago.getMonto().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(pago.getMonto(), "El monto del pago", com.kiosco.util.Montos.MAXIMO);
            abono = abono.add(pago.getMonto());
        }
        if (abono.compareTo(total) > 0)
            throw new IllegalArgumentException(
                "La suma de los pagos ($" + com.kiosco.util.Formato.numero(abono) +
                ") no puede superar el total ($" + com.kiosco.util.Formato.numero(total) + ").");
        return abono;
    }

    /** Forma de pago para mostrar: la única que se usó, MIXTO si hubo varias o CREDITO si no se abonó nada. */
    private String formaDePagoDeLaCompra(List<CompraPago> pagos) {
        if (pagos.isEmpty())   return FormaPago.CREDITO;
        if (pagos.size() == 1) return pagos.get(0).getFormaPago();
        return FormaPago.MIXTO;
    }

    /**
     * Usuario, proveedor y productos se leen por id dentro de la transacción (no merge): los
     * objetos de la pantalla pueden estar viejos y copiarlos pisaría, por ejemplo, el stock
     * vendido mientras se armaba la compra. Cada detalle queda vinculado a la compra.
     */
    private Usuario prepararCompraEnTransaccion(Compra compra, Usuario usuario, EntityManager em) {
        compra.setUsuario(em.find(Usuario.class, usuario.getId()));
        compra.setProveedor(em.find(Proveedor.class, compra.getProveedor().getId()));
        Usuario usuarioGestionado = compra.getUsuario();

        for (CompraDetalle detalle : compra.getDetalles()) {
            detalle.setCompra(compra);
            Producto prod = (detalle.getProducto() != null && detalle.getProducto().getId() != null)
                ? em.find(Producto.class, detalle.getProducto().getId())
                : em.find(Producto.class, detalle.getProductoId());
            detalle.setProducto(prod);
        }
        return usuarioGestionado;
    }

    /**
     * Guarda cada pago con su forma real. La referencia es un texto descriptivo: "Pago mixto" si
     * hay varios pagos, "Abono inicial" si quedó saldo, "Pago total" si no. El efectivo sale
     * de la caja con un egreso.
     */
    private void registrarPagosDeCompra(Compra compra, List<CompraPago> pagos, BigDecimal saldo,
                                        Usuario usuarioGestionado, EntityManager em) throws SQLException {
        for (CompraPago pago : pagos) {
            pago.setCompra(compra);
            pago.setUsuario(usuarioGestionado);
            pago.setReferencia(pagos.size() > 1 ? "Pago mixto"
                : (saldo.compareTo(BigDecimal.ZERO) > 0 ? "Abono inicial" : "Pago total"));
            em.persist(pago);

            // Movimiento de caja solo si el medio pasa por el cajón (efectivo).
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                registrarMovimientoCajaCompra(
                    compra, pago.getMonto(), TipoMovimientoCaja.EGRESO,
                    "Compra #" + compra.getId() + " - Prov: " + compra.getNombreProveedor(),
                    usuarioGestionado, em);
            }
        }
    }
}