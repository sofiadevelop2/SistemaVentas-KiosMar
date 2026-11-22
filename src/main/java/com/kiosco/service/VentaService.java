package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.dao.*;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.*;
import com.kiosco.util.Montos;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * Reglas de negocio de las ventas del POS (punto de venta, la pantalla de cobro).
 * Es el corazón del sistema: una venta toca varias tablas a la vez (venta, detalles,
 * pagos, stock, caja y cuenta corriente) y este service garantiza que queden coherentes.
 *
 * Qué resuelve:
 * - Registro de ventas con pagos mixtos (por ejemplo, parte en efectivo y parte
 *   fiado) y con descuento, con tope según la configuración y el rol.
 * - Venta a cuenta corriente ("fiado": el cliente se lleva la mercadería y paga
 *   después), con control del límite de crédito.
 * - Anulación de una venta entera y devolución de ítems sueltos.
 * - Armado del texto del ticket y consulta del historial.
 *
 * Reglas generales:
 * - Permisos: VENTAS_NUEVA (vender), VENTAS_HISTORIAL (ver el
 *   historial), VENTAS_ANULAR y DEVOLVER_VENTAS. Si falta alguno se
 *   lanza SinPermisoException.
 * - Todo se valida acá y no solo en la pantalla: cualquier otro llamador que se
 *   salte la interfaz no podría registrar, por ejemplo, una cantidad negativa.
 * - Las escrituras en varias tablas corren en UNA transacción JPA (JPA es la API
 *   estándar de acceso a base de datos). Una transacción es todo o nada: si algo
 *   falla se hace rollback, es decir, se deshace todo lo hecho hasta ese punto, y no
 *   queda, por ejemplo, stock descontado sin venta.
 * - Las acciones relevantes quedan en la auditoría (AuditoriaService).
 * - Colabora con los DAO (clases que leen y escriben cada tabla), con
 *   CajaService (turno de caja abierto) y con UsuarioService (permisos).
 *
 * Mapa del archivo (los métodos públicos, en el orden en que aparecen, con sus ayudantes):
 * - Tope de descuento: porcentajeDescuentoMaximo, descuentoMaximoPermitido.
 * - Validaciones antes de cobrar: validarPrevioATransaccion y sus partes (validarRenglones,
 *   validarDeudaPrevia, validarDescuento, validarPagos, validarStockSuficiente,
 *   validarCuentaCorriente).
 * - COBRAR: procesarVentaCompleta → guardarEnTransaccion (prepararCabecera,
 *   guardarRenglonYDescontarStock, leerCuentaCorrienteBloqueada, registrarPagos).
 * - Ticket e historial: generarTextoTicket, findByFecha, getDetallesDeVenta.
 * - ANULAR: anularVenta (validarQueSePuedaAnular, revertirPagosDeLaVenta,
 *   devolverStockDeLaVenta).
 * - DEVOLVER: devolverItem (validarRenglonADevolver, registrarDevueltoYReponerStock,
 *   recalcularTotal, repartirReembolso, reembolsar).
 */
public class VentaService {

    /** Cabecera de la venta (tabla ventas). */
    private final VentaDAO ventaDAO;
    /** Renglones de la venta: producto, cantidad y precio. */
    private final VentaDetalleDAO ventaDetalleDAO;
    /** Pagos de la venta (una venta puede tener varios, uno por forma de pago). */
    private final VentaPagoDAO ventaPagoDAO;
    /** Productos y su stock. */
    private final ProductoDAO productoDAO;
    /** Movimientos de la cuenta corriente del cliente (deudas y pagos). */
    private final CcMovimientoDAO ccMovimientoDAO;
    /** Cuenta corriente del cliente: saldo de deuda y límite de crédito. */
    private final CuentaCorrienteDAO cuentaCorrienteDAO;
    /** Registro de quién hizo cada acción. */
    private final AuditoriaService auditoriaService;
    /** Informa cuál es el turno de caja abierto. */
    private final CajaService cajaService;
    /** Para saber cuánto efectivo ya se devolvió de una venta. */
    private final CajaMovimientoDAO cajaMovimientoDAO = new CajaMovimientoDAO();
    /** Dueño del saldo de las cuentas corrientes: todo fiado, cobro o reversa pasa por él. */
    private final CuentaCorrienteService cuentaCorrienteService;
    /** Verifica los permisos del usuario. */
    private final UsuarioService usuarioService;

    public VentaService() {
        this.ventaDAO = new VentaDAO();
        this.ventaDetalleDAO = new VentaDetalleDAO();
        this.ventaPagoDAO = new VentaPagoDAO();
        this.productoDAO = new ProductoDAO();
        this.ccMovimientoDAO = new CcMovimientoDAO();
        this.cuentaCorrienteDAO = new CuentaCorrienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
        this.cuentaCorrienteService = new CuentaCorrienteService();
        this.usuarioService = new UsuarioService();
    }

    // === VALIDACIONES PREVIAS A LA TRANSACCIÓN ===
    /**
     * Tope de descuento (% del subtotal) vigente, leído de la configuración y acotado entre
     * 0 y 100. Es protected para poder fijarlo en tests sin base de configuración.
     */
    protected int porcentajeDescuentoMaximo() {
        int porcentaje = new ConfiguracionService().getInt(
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE,
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT);
        return Math.max(0, Math.min(100, porcentaje));
    }

    /**
     * Monto máximo de descuento que usuario puede aplicar sobre subtotal,
     * o null si no tiene tope (administrador, o tope configurado en 100 %).
     * Misma cuenta y redondeo que usa la pantalla para convertir un porcentaje en monto,
     * así un descuento "10 %" con tope 10 % nunca queda 1 centavo por encima.
     * Se usa BigDecimal (decimal exacto) y redondeo HALF_UP (0,5 sube) a 2 decimales.
     * El administrador queda exento: puede dar descuentos sin tope.
     */
    public BigDecimal descuentoMaximoPermitido(Usuario usuario, BigDecimal subtotal) {
        boolean esAdmin = usuario != null && usuario.isAdmin();
        int pct = porcentajeDescuentoMaximo();
        if (esAdmin || pct >= 100) return null;
        return Montos.porcentaje(subtotal, BigDecimal.valueOf(pct));
    }

    /** Porcentaje de tope que rige para este usuario (100 = sin tope), para mostrarlo en mensajes. */
    public int porcentajeTopeParaMostrar(Usuario usuario) {
        return descuentoMaximoPermitido(usuario, BigDecimal.ONE) == null ? 100 : porcentajeDescuentoMaximo();
    }

    /**
     * Todas las comprobaciones que no necesitan escribir en la base, hechas ANTES de abrir
     * la transacción: si algo está mal se avisa sin haber tocado nada. En orden:
     * 1) Que haya productos y que cada renglón sea válido (producto, cantidad mayor a cero,
     *    precio no negativo).
     * 2) La deuda vieja que se cobra, el descuento (dentro del tope del rol) y los pagos
     *    (que sumen el total).
     * 3) Que haya una caja abierta.
     * 4) Que alcance el stock de cada producto (salvo administrador).
     * 5) Que cada pago use un medio que se ofrece al vender.
     * 6) Si algo se paga fiado, que el cliente y su cuenta lo permitan.
     * Estas reglas se repiten bajo transacción donde hay riesgo de concurrencia (ver el
     * descuento de stock en procesarVentaCompleta).
     *
     * @throws IllegalArgumentException si los datos de la venta son inválidos
     * @throws IllegalStateException si no hay caja abierta, no alcanza el stock o la cuenta corriente no lo permite
     */
    private void validarPrevioATransaccion(Venta venta, Usuario usuario) throws SQLException {
        // 1) Que haya productos y que cada renglón sea válido.
        if (venta.getDetalles() == null || venta.getDetalles().isEmpty())
            throw new IllegalArgumentException("La venta no tiene productos.");
        validarRenglones(venta);

        // 2) Deuda vieja, descuento y pagos.
        validarDeudaPrevia(venta);
        validarDescuento(venta, usuario);
        validarPagos(venta);

        // 3) Caja abierta: toda venta se imputa a un turno de caja (arqueo).
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException(
                "Debe abrir la caja antes de registrar ventas.");
        
        // 4) Stock suficiente para cada producto (el administrador puede vender en negativo).
        for (VentaDetalle detalle : venta.getDetalles()) {
            validarStockSuficiente(detalle, usuario);
        }
        
        // 5) Solo medios que se ofrecen al vender.
        normalizarMediosDePago(venta);

        // 6) Cuenta corriente válida si algún pago es fiado.
        boolean tienePagoCC = venta.getPagos().stream()
            .anyMatch(pago -> MedioPago.generaDeuda(pago.getFormaPago()));
        
        if (tienePagoCC) {
            validarCuentaCorriente(venta);
        }
    }

    /** Cada renglón tiene producto, cantidad mayor a cero, precio no negativo y descuento entre 0 % y 100 %. */
    private static void validarRenglones(Venta venta) {
        // El service no confía en lo que armó la pantalla: las reglas se validan acá
        // para que cualquier otro llamador no pueda registrar una venta con cantidad
        // negativa (sumaría stock de la nada), pago insuficiente o sin pagos.
        for (VentaDetalle detalle : venta.getDetalles()) {
            if (detalle.getProducto() == null || detalle.getProducto().getId() == null)
                throw new IllegalArgumentException("Hay un renglón de la venta sin producto.");
            if (detalle.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad de '" + detalle.getProducto().getNombre() + "' debe ser mayor a cero.");
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().signum() < 0)
                throw new IllegalArgumentException(
                    "El precio de '" + detalle.getProducto().getNombre() + "' no puede ser negativo.");
            BigDecimal pctLinea = detalle.getDescuentoPorcentaje();
            if (pctLinea != null && (pctLinea.signum() < 0 || pctLinea.compareTo(new BigDecimal("100")) > 0))
                throw new IllegalArgumentException(
                    "El descuento de '" + detalle.getProducto().getNombre() + "' debe estar entre 0 % y 100 %.");
        }
    }

    /** La deuda vieja que se cobra con la venta no es negativa y solo se cobra a un cliente con cuenta corriente. */
    private void validarDeudaPrevia(Venta venta) throws SQLException {
        // Deuda previa (deuda vieja del cliente que se cobra junto con esta venta): nunca
        // negativa (sería un descuento escondido que esquiva el tope) y solo con un cliente
        // que tenga cuenta corriente. Que no supere la deuda real se controla dentro de la
        // transacción, con la cuenta bloqueada.
        BigDecimal deudaPrevia = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
        if (deudaPrevia.signum() < 0)
            throw new IllegalArgumentException("La deuda anterior a cobrar no puede ser negativa.");
        if (deudaPrevia.signum() > 0) {
            if (venta.getCliente() == null || venta.getCliente().getId() == null)
                throw new IllegalArgumentException("Para cobrar deuda anterior hay que elegir el cliente.");
            if (cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId()) == null)
                throw new IllegalArgumentException("El cliente no tiene cuenta corriente: no hay deuda anterior que cobrar.");
        }
    }

    /** El descuento no es negativo, no supera el subtotal y respeta el tope del rol. */
    private void validarDescuento(Venta venta, Usuario usuario) {
        // Descuento: no negativo (sería un recargo escondido), no mayor al subtotal, y
        // dentro del tope que el administrador fijó en Configuración (salvo que el
        // que vende sea administrador). Se valida acá y no solo en la pantalla.
        BigDecimal descuento = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
        if (descuento.signum() < 0)
            throw new IllegalArgumentException("El descuento no puede ser negativo.");
        if (descuento.compareTo(venta.getSubtotal()) > 0)
            throw new IllegalArgumentException("El descuento no puede superar el subtotal de la venta.");
        BigDecimal maximo = descuentoMaximoPermitido(usuario, venta.getSubtotal());
        if (maximo != null && descuento.compareTo(maximo) > 0)
            throw new IllegalArgumentException(
                "El descuento ($" + com.kiosco.util.Formato.numero(descuento) + ") supera el máximo permitido ("
                + porcentajeDescuentoMaximo() + " % = $" + com.kiosco.util.Formato.numero(maximo)
                + "). Pedile a un administrador que lo autorice o que cambie el tope en Configuración.");
    }

    /** El total es mayor a cero y los pagos, cada uno positivo, suman el total. */
    private static void validarPagos(Venta venta) {
        if (venta.getTotalFinal() == null || venta.getTotalFinal().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El total de la venta debe ser mayor a $0.");

        if (venta.getPagos() == null || venta.getPagos().isEmpty())
            throw new IllegalArgumentException("La venta no tiene pagos registrados.");
        for (Pago pago : venta.getPagos()) {
            if (pago.getMonto() == null || pago.getMonto().signum() <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            Montos.validarEscalaYMaximo(pago.getMonto(), "El monto del pago", Montos.MAXIMO);
        }
        // Los pagos deben sumar el total: misma regla que usa la pantalla para habilitar
        // COBRAR (tolerancia de 1 centavo, tanto por falta como por exceso).
        if (!venta.esPagada())
            throw new IllegalArgumentException(
                "Los pagos ($" + com.kiosco.util.Formato.numero(venta.getTotalPagado()) +
                ") no coinciden con el total ($" + com.kiosco.util.Formato.numero(venta.getTotalFinal()) + ").");
    }

    /**
     * Cada pago usa un medio que se ofrece al vender (los códigos viejos, como DEBITO, quedan
     * para el historial pero no se aceptan en una venta nueva) y se guarda con su código exacto.
     */
    private static void normalizarMediosDePago(Venta venta) {
        for (Pago pago : venta.getPagos()) {
            MedioPago medio = MedioPago.desdeCodigo(pago.getFormaPago());
            if (medio == null || !MedioPago.paraVentas().contains(medio))
                throw new IllegalArgumentException(
                    "Forma de pago no disponible para vender: " + FormaPago.etiqueta(pago.getFormaPago()));
            // Se guarda el código exacto: un "efectivo" en minúscula sería una fila aparte en
            // reportes y arqueo.
            pago.setFormaPago(medio.getCodigo());
        }
    }
    
    /**
     * Comprueba que el stock cubra la cantidad pedida. Es una lectura previa: el control
     * definitivo, frente a ventas simultáneas, se hace al descontar dentro de la transacción.
     * 1) Leer el producto de la base (si no existe, error).
     * 2) Calcular cuánto quedaría después de la venta.
     * 3) Si queda negativo: un administrador puede seguir (por ejemplo, vendió algo que
     *    todavía no se cargó); cualquier otro rol recibe un error con el stock actual.
     *
     * @throws IllegalArgumentException si el producto no existe
     * @throws IllegalStateException si no alcanza el stock y el usuario no es administrador
     */
    private void validarStockSuficiente(VentaDetalle detalle, Usuario usuario) throws SQLException {
        // 1) Leer el producto.
        Producto producto = productoDAO.findById(detalle.getProducto().getId());
        if (producto == null)
            throw new IllegalArgumentException(
                "Producto no encontrado: " + detalle.getProducto().getId());
        
        // 2) Cuánto quedaría.
        int stockResultante = producto.getStockActual() - detalle.getCantidad();

        // 3) Si queda negativo, solo el administrador puede seguir.
        if (stockResultante < 0) {
            boolean esAdmin = usuario != null && usuario.isAdmin();
            
            if (!esAdmin)
                throw new IllegalStateException(
                    "Stock insuficiente para '" + producto.getNombre() + "'. " +
                    "Stock actual: " + producto.getStockActual() + " unidades.");
            
            // Un administrador puede continuar: la venta queda con stock negativo
            // y no se lanza excepción.
        }
    }
    
    /**
     * Reglas de la venta fiada, en orden:
     * 1) Tiene que haber un cliente elegido.
     * 2) El cliente tiene que tener cuenta corriente, y activa.
     * 3) Lo que se fía (la suma de los pagos a fiado) no puede superar el crédito disponible
     *    (límite menos deuda actual). Un límite en cero significa "sin tope".
     *
     * @throws IllegalArgumentException si no se eligió cliente
     * @throws IllegalStateException si no tiene cuenta, está inactiva o se supera el límite
     */
    private void validarCuentaCorriente(Venta venta) throws SQLException {
        // 1) Que haya cliente.
        if (venta.getCliente() == null || venta.getCliente().getId() == null)
            throw new IllegalArgumentException(
                "Debe seleccionar un cliente para ventas en cuenta corriente.");
        
        // 2) Que tenga cuenta corriente, y activa.
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId());
        if (cuenta == null)
            throw new IllegalStateException(
                "El cliente no tiene cuenta corriente habilitada.");

        if (!cuenta.isActiva())
            throw new IllegalStateException(
                "La cuenta corriente del cliente está inactiva.");

        // 3) Que lo fiado no supere el crédito disponible: se suman todos los pagos a fiado.
        BigDecimal pagoCC = venta.getPagos().stream()
            .filter(pago -> MedioPago.generaDeuda(pago.getFormaPago()))
            .map(Pago::getMonto)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (cuenta.tieneTope()) {
            BigDecimal saldoDisponible = cuenta.getCreditoDisponible();
            if (pagoCC.compareTo(saldoDisponible) > 0)
                throw new IllegalStateException(
                    "El monto supera el límite de crédito disponible " +
                    "($" + com.kiosco.util.Formato.numero(saldoDisponible) + ").");
        }
    }
    
    /**
     * Si la base responde ahora. El punto de venta lo pregunta antes de cobrar: sin base,
     * avisa al instante en lugar de esperar consulta por consulta (y de terminar con un
     * engañoso "no tiene permiso", porque el permiso tampoco se puede leer).
     */
    public boolean hayConexion() {
        return HibernateUtil.baseResponde();
    }

    /**
     * Registra la venta completa y devuelve el texto del ticket, o null si la
     * venta se guardó pero el ticket no se pudo armar. Mostrarlo es decisión de
     * la UI: este método no abre ninguna ventana.
     *
     * Es el patrón de todo service: permiso, validar, transacción y auditoría.
     * 1) Permiso: VENTAS_NUEVA; si además cobra deuda vieja, también CAJA_MOVIMIENTOS.
     * 2) Validar todo antes de tocar la base (validarPrevioATransaccion).
     * 3) Asociar la venta al turno de caja abierto.
     * 4) Guardar todo en una sola transacción (guardarEnTransaccion): la venta, sus
     *    renglones, el stock que baja, los pagos (el efectivo suma a la caja, el fiado suma
     *    deuda) y el cobro de deuda vieja. Si algo falla no queda nada guardado.
     * 5) Armar el ticket, ya con la venta guardada (si falla, la venta no se deshace).
     * 6) Dejar PROCESAR_VENTA en Logs.
     *
     * @param venta venta armada por la pantalla, con detalles, pagos, descuento y cliente opcional
     * @param usuario quien vende; queda como vendedor de la venta
     * @return el texto del ticket, o null si no se pudo armar
     * @throws SinPermisoException si el usuario no tiene el permiso VENTAS_NUEVA
     * @throws IllegalArgumentException si los datos de la venta no son válidos
     * @throws IllegalStateException si no hay caja abierta, no alcanza el stock o falla la regla de cuenta corriente
     */
    public String procesarVentaCompleta(Venta venta, Usuario usuario) throws SQLException {
        // 1) Permiso para vender.
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_NUEVA,
            "No tiene permiso para registrar ventas.");
        // ...y para cobrar. Cobrar deuda vieja junto con la venta es un cobro de fiado: pide el mismo permiso que
        // "Registrar Pago de Deuda" en la pantalla de Fiado, así hay una sola regla (R2-05).
        if (venta.getDeudaPreviaAgregada() != null && venta.getDeudaPreviaAgregada().signum() > 0) {
            usuarioService.exigirPermiso(usuario, Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para cobrar deuda de cuenta corriente.");
        }
        // 2) Validar todo, FUERA de la transacción.
        validarPrevioATransaccion(venta, usuario);

        // Mismo criterio que validarStockSuficiente(): un administrador puede vender en
        // negativo adrede (usa restarStock, sin guarda). Cualquier otro rol usa
        // restarStockSiAlcanza (con guarda) al descontar: la validación previa ya chequeó
        // el stock, pero entre esa lectura y el commit puede haberse vendido el mismo
        // producto en otra operación, y la guarda es la que realmente protege.
        boolean esAdmin = usuario != null && usuario.isAdmin();

        // 3) Asociar la venta al turno de caja abierto (para el arqueo). JPA necesita el
        //    objeto CajaTurno, no solo su id.
        CajaTurno turnoActual = cajaService.getTurnoActivo();
        venta.setCajaTurno(turnoActual);
        venta.setCajaTurnoId(turnoActual.getId()); // se mantiene por compatibilidad con campos @Transient (no persistidos)

        // 4) Guardar todo junto (transacción).
        guardarEnTransaccion(venta, usuario, turnoActual, esAdmin);
        Integer ventaId = venta.getId();

        // 5) Ticket DESPUÉS del commit (si falla, la venta no se deshace).
        String textoTicket = null;
        if (ventaId != null) {
            textoTicket = construirTextoTicket(ventaId, venta, usuario);
        }

        // 6) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.PROCESAR_VENTA,
            "ventas", "VentaId: " + ventaId);

        return textoTicket;
    }

    /**
     * Guarda la venta en una sola transacción: o se guarda todo o nada.
     * 1) Abrir la transacción y leer el usuario y el turno desde la base (el turno, bloqueado).
     * 2) Guardar la cabecera de la venta, con sus productos bloqueados.
     * 3) Guardar cada renglón y bajar el stock.
     * 4) Leer la cuenta corriente del cliente, bloqueada (para el fiado).
     * 5) Registrar los pagos: el efectivo entra a la caja; el fiado suma deuda.
     * 6) Si el cliente aprovechó para pagar deuda vieja, descontarla de su cuenta.
     * 7) Confirmar (commit). Los avisos de stock negativo se agregan recién después.
     * Si algo falla: rollback (se deshace todo) y se re-lanza el error para que la pantalla
     * lo muestre. Siempre: cerrar la conexión.
     */
    private void guardarEnTransaccion(Venta venta, Usuario usuario, CajaTurno turnoActual,
                                      boolean esAdmin) throws SQLException {
        // EntityManager: objeto de JPA que representa la "conversación" con la base; la
        // transacción se abre sobre él y se cierra siempre en el finally.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 1) Abrir la transacción.
            em.getTransaction().begin();

            // ...y leer usuario y turno. Ya existen en la base: se leen por id dentro de esta
            // transacción. NO se usa em.merge(): copiaría sobre la base el objeto que trae la
            // pantalla o la sesión, con datos viejos (por ejemplo, reactivaría a un usuario
            // dado de baja o le devolvería una contraseña ya cambiada).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());
            CajaTurno turnoGestionado = bloquearTurnoAbierto(turnoActual, em);

            // 2) Cabecera de la venta, con sus productos bloqueados antes de guardarla.
            prepararCabecera(venta, usuarioGestionado, turnoGestionado, em);
            bloquearProductos(venta, em);
            ventaDAO.insert(venta, em);   // persist + flush → venta.id queda seteado

            // 3) Renglones + stock. Los avisos de stock negativo se acumulan en "advertencias".
            StringBuilder advertencias = new StringBuilder();
            for (VentaDetalle detalle : venta.getDetalles()) {
                guardarRenglonYDescontarStock(venta, detalle, esAdmin, advertencias, usuario, em);
            }

            // 4) Cuenta corriente del cliente, bloqueada (fiado y cobro de deuda previa).
            CuentaCorriente cuenta = leerCuentaCorrienteBloqueada(venta, em);

            // 5) Pagos: cada medio decide su efecto (caja, deuda o solo registro).
            registrarPagos(venta, cuenta, usuarioGestionado, em);

            // 6) Cobro de deuda anterior: si el cliente aprovechó la venta para pagar deuda
            //    vieja, ese importe se descuenta de su cuenta corriente.
            if (venta.getDeudaPreviaAgregada() != null &&
                venta.getDeudaPreviaAgregada().compareTo(java.math.BigDecimal.ZERO) > 0) {
                registrarCobroDeudaVieja(venta, cuenta, usuarioGestionado, em);
            }

            // 7) Confirmar: recién acá se guarda todo junto.
            em.getTransaction().commit();
            // La advertencia se pone después del commit: solo informa, no impide la venta.
            if (advertencias.length() > 0) {
                venta.setAdvertenciaStockNegativo(advertencias.toString());
            }

        } catch (Exception e) {
            // Si algo falla: deshacer todo y re-lanzar para que la pantalla lo muestre.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    /**
     * Bloquea el turno hasta el commit (cerrarCaja también lo bloquea) y exige que siga
     * abierto: una venta no puede quedar cargada en un turno que se cerró mientras se cobraba.
     */
    private CajaTurno bloquearTurnoAbierto(CajaTurno turnoActual, EntityManager em) {
        CajaTurno turnoGestionado = em.find(CajaTurno.class, turnoActual.getId(),
            javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!EstadoCaja.ABIERTO.equals(turnoGestionado.getEstado()))
            throw new IllegalStateException("La caja se cerró mientras se cobraba. Abrí la caja y volvé a cobrar.");
        return turnoGestionado;
    }

    /**
     * Cabecera de la venta.
     * 1) Vendedor, turno de caja y fecha y hora actuales.
     * 2) Si hay cliente: guardar su nombre tal como está hoy (así el ticket no cambia si
     *    después se edita la ficha), leerlo de la base y rechazarlo si está desactivado.
     * 3) Si no hay cliente: es "Consumidor Final" (nombre vacío).
     */
    private void prepararCabecera(Venta venta, Usuario usuarioGestionado, CajaTurno turnoGestionado,
                                  EntityManager em) {
        // 1) Vendedor, turno y fecha.
        venta.setUsuario(usuarioGestionado);
        venta.setCajaTurno(turnoGestionado);
        venta.setFechaVenta(java.time.LocalDateTime.now());
        if (venta.getCliente() != null) {
            // 2) Con cliente: nombre de hoy, cliente leído de la base y activo.
            venta.setClienteNombre(
                venta.getCliente().getNombre() + " " +
                venta.getCliente().getApellido());
            // Se lee por id (no merge): la ficha del cliente en pantalla puede estar vieja.
            venta.setCliente(em.find(Cliente.class, venta.getCliente().getId()));
            // Un cliente dado de baja no compra (ni fiado ni a su nombre); misma regla
            // que la búsqueda del POS, que solo ofrece clientes activos.
            if (!venta.getCliente().isActivo())
                throw new IllegalStateException("El cliente " + venta.getClienteNombre()
                    + " está desactivado: no se le puede vender. Quitalo de la venta.");
        } else {
            // 3) Sin cliente: Consumidor Final.
            venta.setClienteNombre(null);
        }
    }

    /**
     * Los productos de la venta se bloquean ANTES de guardarla, de menor a mayor id
     * (siempre en el mismo orden). Guardar la venta guarda también sus renglones
     * (cascada), y cada renglón toma el producto en modo compartido: si el bloqueo
     * exclusivo se pidiera después, una edición de la ficha del producto o otra venta
     * con los mismos productos podía trabarse con esta (deadlock: MySQL corta una).
     * Medido en MariaDB: con ventas y fichas simultáneas, 8-12 fichas cortadas de 150.
     */
    private void bloquearProductos(Venta venta, EntityManager em) {
        venta.getDetalles().stream().map(detalle -> detalle.getProducto().getId()).distinct().sorted()
            .forEach(id -> em.find(Producto.class, id, javax.persistence.LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Un renglón de la venta, dentro de la transacción.
     * 1) Leer el producto de la base y rechazarlo si está desactivado.
     * 2) Rechazarlo si el precio cambió desde que se agregó al carrito.
     * 3) Guardar el renglón y anotar el stock de antes.
     * 4) Bajar el stock. El administrador puede dejarlo en negativo (se avisa en
     *    "advertencias"); cualquier otro rol no: si otra venta se llevó el stock mientras
     *    tanto, se cancela la venta entera.
     * 5) Dejar el movimiento SALIDA con el stock de antes y el de después.
     */
    private void guardarRenglonYDescontarStock(Venta venta, VentaDetalle detalle, boolean esAdmin,
                                               StringBuilder advertencias, Usuario usuario,
                                               EntityManager em) throws SQLException {
        // 1) Producto leído de la base, y activo.
        detalle.setVenta(venta);
        // Se lee por id (no merge): el producto del carrito es como estaba al escanearlo,
        // y copiarlo pisaría el stock y el precio que cambiaron mientras tanto.
        detalle.setProducto(em.find(Producto.class, detalle.getProducto().getId()));
        // Un producto dado de baja no se vende, aunque haya llegado al carrito
        // (escaneando su código o porque lo desactivaron mientras se cobraba).
        // Misma regla que CompraService para las compras.
        if (!detalle.getProducto().isActivo())
            throw new IllegalStateException("El producto '" + detalle.getProducto().getNombre()
                + "' está desactivado: no se puede vender. Quitalo de la venta.");
        // 2) Precio: el del renglón es el que vio el cliente al escanear. Si en el medio
        // cambió en la base, cobrarlo así no coincide con el precio vigente: se rechaza
        // y se pide volver a agregarlo (el POS no tiene edición manual de precio).
        BigDecimal precioVigente = detalle.getProducto().getPrecioVenta();
        if (precioVigente != null && detalle.getPrecioUnitario().compareTo(precioVigente) != 0)
            throw new IllegalStateException(
                "El precio de '" + detalle.getProducto().getNombre() + "' cambió de $"
                + com.kiosco.util.Formato.numero(detalle.getPrecioUnitario()) + " a $"
                + com.kiosco.util.Formato.numero(precioVigente)
                + ". Quitalo de la venta y volvé a agregarlo.");
        // 3) Guardar el renglón y anotar el stock antes de descontar (para el movimiento).
        ventaDetalleDAO.insert(detalle, em);
        int stockAntesDeVender = productoDAO.getStockActual(detalle.getProducto().getId(), em);

        // 4) Bajar el stock: sin control para el administrador, con control para el resto.
        if (esAdmin) {
            productoDAO.restarStock(detalle.getProducto().getId(), detalle.getCantidad(), em);
            // restarStock() no rechaza nada: el admin puede forzar una venta sin stock
            // suficiente a propósito. Por eso se avisa DESPUÉS si el stock quedó en
            // negativo (incluida una carrera con otra venta del mismo producto, que
            // ningún chequeo previo a la transacción puede detectar).
            int stockResultante = productoDAO.getStockActual(detalle.getProducto().getId(), em);
            if (stockResultante < 0) {
                advertencias.append(advertencias.length() > 0 ? "\n" : "")
                    .append("• ").append(detalle.getProducto().getNombre())
                    .append(": quedó en ").append(stockResultante);
            }
        } else {
            int filas = productoDAO.restarStockSiAlcanza(
                detalle.getProducto().getId(), detalle.getCantidad(), em);
            if (filas == 0) {
                // Otra operación vendió este producto entre la validación previa y
                // este punto y ya no alcanza. Se aborta la venta entera (el catch de
                // abajo hace rollback), con la misma regla de "no vender en negativo"
                // de validarStockSuficiente() pero evaluada en el momento que importa.
                throw new IllegalStateException(
                    "Stock insuficiente para '" + detalle.getProducto().getNombre() +
                    "': se vendió en otra operación mientras se procesaba esta venta.");
            }
        }
        // 5) Movimiento SALIDA.
        registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.SALIDA, detalle.getCantidad(),
            stockAntesDeVender, "Venta " + venta.getNumeroVenta(), venta.getId(),
            ReferenciaTipo.VENTA, usuario, em);
    }

    /**
     * Cuenta corriente del cliente, leída dentro de la transacción (se usa para el fiado y
     * para el cobro de deuda vieja).
     * 1) Si hay cliente, leer su cuenta y bloquearla hasta el commit.
     * 2) Si se cobra deuda vieja, controlar que no sea mayor que la deuda real de ahora.
     */
    private CuentaCorriente leerCuentaCorrienteBloqueada(Venta venta, EntityManager em) {
        // 1) Leer la cuenta y bloquearla.
        CuentaCorriente cuenta = null;
        if (venta.getCliente() != null) {
            cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
            // Bloqueada hasta el commit: su saldo se usa para el fiado y el cobro de deuda,
            // y un cobro hecho en otra ventana no puede colarse en el medio.
            if (cuenta != null) em.refresh(cuenta, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        // 2) La deuda vieja que se cobra no puede ser mayor que la deuda de ahora.
        BigDecimal deudaPrevia = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
        if (deudaPrevia.signum() > 0 && cuenta != null && deudaPrevia.compareTo(cuenta.getSaldoDeuda()) > 0)
            throw new IllegalStateException(
                "La deuda de " + venta.getClienteNombre() + " cambió: ahora es $"
                + com.kiosco.util.Formato.numero(cuenta.getSaldoDeuda())
                + ". Volvé a elegir el cliente para cobrar la deuda actual.");
        return cuenta;
    }

    /**
     * Para cada pago de la venta (su medio decide el efecto, ver MedioPago):
     * 1) Guardarlo.
     * 2) Si es efectivo, sumarlo a la caja (movimiento VENTA_EFECTIVO).
     * 3) Si es fiado, sumarlo a la deuda del cliente. La transferencia solo queda guardada.
     */
    private void registrarPagos(Venta venta, CuentaCorriente cuenta, Usuario usuarioGestionado,
                                EntityManager em) throws SQLException {
        for (Pago pago : venta.getPagos()) {
            // 1) Guardar el pago.
            ventaPagoDAO.insert(pago, venta, usuarioGestionado, em);

            // 2) Efectivo: entra a la caja.
            if (MedioPago.afectaCaja(pago.getFormaPago()))
                cajaService.asentar(TipoMovimientoCaja.VENTA_EFECTIVO, pago.getMonto(),
                    "Venta #" + venta.getNumeroVenta(), venta.getId(), ReferenciaTipo.VENTA,
                    "cobrar", usuarioGestionado, em);
            // 3) Fiado: suma a la deuda del cliente. (La transferencia solo queda guardada.)
            if (MedioPago.generaDeuda(pago.getFormaPago()))
                registrarMovimientoFiado(venta, pago.getMonto(), cuenta, usuarioGestionado, em);
        }
    }

    /**
     * Arma el texto del ticket con las entidades ya cargadas, después del commit.
     *
     * Devuelve null si no se pudo armar: el ticket es accesorio a la venta, que
     * en este punto ya está confirmada, así que un fallo acá se audita pero no
     * se propaga. Quien llame decide si muestra algo.
     */
    private String construirTextoTicket(Integer ventaId, Venta venta, Usuario usuario) {
        try {
            return TicketTexto.armar(venta, usuario);
        } catch (Exception e) {
            auditoriaService.registrarAccion(usuario, AccionAuditoria.ERROR_TICKET,
                "ventas", "No se pudo generar ticket para venta #" + ventaId + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Devuelve el texto del ticket de una venta ya registrada (para reimprimirlo o verlo
     * desde el historial). Lee la venta con su vendedor, cliente y renglones, y reconstruye
     * los pagos desde la tabla de pagos guardados.
     *
     * La capa de negocio solo devuelve el texto; es la UI la que decide qué hacer con él
     * (por ejemplo mostrar la vista previa).
     * 1) Permiso VENTAS_HISTORIAL y que se haya elegido una venta.
     * 2) Leer la venta con su vendedor, cliente y renglones en una sola consulta.
     * 3) Leer los pagos guardados y pasarlos al formato del ticket.
     * 4) Armar el texto con TicketTexto.
     *
     * @param ventaId id de la venta
     * @param usuario se usa como vendedor del ticket solo si la venta no tiene uno registrado
     * @throws SinPermisoException si el usuario no tiene el permiso VENTAS_HISTORIAL
     * @throws IllegalArgumentException si no se indica la venta
     * @throws SQLException si la venta no existe o falla la lectura.
     */
    public String generarTextoTicket(Integer ventaId, Usuario usuario) throws SQLException {
        // 1) Permiso y venta elegida.
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver tickets de ventas.");
        if (ventaId == null) {
            throw new IllegalArgumentException("Seleccione una venta para ver el ticket.");
        }

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) La venta con sus relaciones. JOIN FETCH: trae todo en una sola consulta, porque al
            // cerrar el EntityManager ya no se podrían cargar después (carga diferida / LAZY).
            Venta venta = em.createQuery(
                    "SELECT DISTINCT v FROM Venta v " +
                    "LEFT JOIN FETCH v.usuario " +
                    "LEFT JOIN FETCH v.cliente " +
                    "LEFT JOIN FETCH v.detalles d " +
                    "LEFT JOIN FETCH d.producto " +
                    "WHERE v.id = :id", Venta.class)
                .setParameter("id", ventaId)
                .getSingleResult();

            // 3) Los pagos guardados, convertidos al formato del ticket.
            List<VentaPago> pagosPersistidos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id = :id ORDER BY vp.id",
                    VentaPago.class)
                .setParameter("id", ventaId)
                .getResultList();

            List<Pago> pagosTicket = new ArrayList<>();
            for (VentaPago pagoGuardado : pagosPersistidos) {
                Pago pago = new Pago(pagoGuardado.getFormaPago(), pagoGuardado.getMonto());
                pago.setReferencia(pagoGuardado.getReferencia());
                pago.setTipoTarjeta(pagoGuardado.getTipoTarjeta());
                pago.setCuotas(pagoGuardado.getCuotas());
                pago.setBanco(pagoGuardado.getBanco());
                pago.setCuit(pagoGuardado.getCuit());
                pago.setCbu(pagoGuardado.getCbu());
                pagosTicket.add(pago);
            }
            venta.setPagos(pagosTicket);

            // 4) Armar el texto (vendedor: el de la venta, o quien lo pide si no hay).
            Usuario usuarioTicket = venta.getUsuario() != null ? venta.getUsuario() : usuario;
            return TicketTexto.armar(venta, usuarioTicket);
        } catch (javax.persistence.NoResultException e) {
            throw new SQLException("Venta no encontrada: " + ventaId, e);
        } catch (RuntimeException e) {
            throw new SQLException("Error al generar el ticket: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Deja el cambio de stock en Movimientos de Stock, dentro de la transacción de la venta,
     * anulación o devolución (si esa operación se deshace, el movimiento también). Mismo
     * criterio que las compras: tipo, cantidad, stock anterior y nuevo, motivo y referencia.
     */
    private void registrarMovimientoStock(Integer productoId, String tipo, int cantidad, int stockAnterior,
                                          String motivo, Integer ventaId, String referenciaTipo,
                                          Usuario usuario, EntityManager em) {
        int stockNuevo = TipoMovimientoStock.SALIDA.equals(tipo) ? stockAnterior - cantidad : stockAnterior + cantidad;
        em.persist(new MovimientoStock(em.getReference(Producto.class, productoId), tipo, cantidad,
            stockAnterior, stockNuevo, motivo, em.getReference(Usuario.class, usuario.getId()),
            ventaId, referenciaTipo));
    }

    /**
     * Registra la parte fiada de una venta: suma el monto a la deuda del cliente y deja un
     * movimiento de cuenta corriente tipo DEUDA con el saldo antes y después (para poder
     * reconstruir la historia de la cuenta). Se hace dentro de la transacción del llamador.
     */
    private void registrarMovimientoFiado(Venta venta, BigDecimal monto,
                                          CuentaCorriente cuenta, Usuario usuario,
                                          EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.DEUDA, monto, venta,
            "Fiado en Venta #" + venta.getNumeroVenta(), usuario, em);
    }

    /** Texto con que se registra en la cuenta corriente el cobro de deuda vieja hecho junto con una venta (lo sigue el número de venta). */
    /** Ver TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA: el texto vive allá, en un solo lugar. */
    private static final String DESCRIPCION_COBRO_DEUDA_PREVIA = TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA;

    /**
     * Registra el cobro de deuda previa incluido en la venta: resta ese importe del saldo
     * del cliente y deja un movimiento de cuenta corriente tipo PAGO con saldo antes y
     * después. Se hace dentro de la transacción del llamador.
     */
    private void registrarCobroDeudaVieja(Venta venta, CuentaCorriente cuenta,
                                          Usuario usuario, EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.PAGO, venta.getDeudaPreviaAgregada(), venta,
            DESCRIPCION_COBRO_DEUDA_PREVIA + venta.getNumeroVenta(), usuario, em);
    }

    /**
     * Ventas entre dos fechas (inclusive), para el historial.
     *
     * @throws SinPermisoException si el usuario no tiene VENTAS_HISTORIAL (ver findAll).
     */
    public List<Venta> findByFecha(java.time.LocalDate desde, java.time.LocalDate hasta, Usuario usuario)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver el historial de ventas.");
        return ventaDAO.findByFecha(desde, hasta);
    }

    /**
     * Pagos de varias ventas a la vez (una sola consulta), agrupados por venta. Lo usa el
     * historial para mostrar la forma de pago principal de cada fila. Pasa por el service, y
     * no directo al DAO, para que se exija el mismo permiso que el historial.
     *
     * @throws SinPermisoException si el usuario no tiene VENTAS_HISTORIAL
     */
    public java.util.Map<Integer, List<VentaPago>> pagosPorVentas(List<Integer> ventaIds, Usuario usuario)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver el historial de ventas.");
        return ventaPagoDAO.findByVentaIds(ventaIds);
    }

    /**
     * Renglones de una venta, en orden. Incluye cantidad_devuelta (cuántas unidades ya
     * se devolvieron) y el producto, que se carga junto con el renglón (EAGER: carga
     * inmediata, sin esperar a que se lo pida). No exige permiso: la pantalla de historial
     * ya llegó hasta acá con VENTAS_HISTORIAL.
     */
    public List<VentaDetalle> getDetallesDeVenta(Integer ventaId) throws SQLException {
        return BaseDeDatos.leer("Error al cargar detalles de la venta", em ->
            em.createQuery(
                    "SELECT d FROM VentaDetalle d WHERE d.venta.id = :id ORDER BY d.id", VentaDetalle.class)
                .setParameter("id", ventaId)
                .getResultList());
    }

    /**
     * Anula la venta entera: devuelve el stock, revierte el movimiento de caja y la deuda si fue fiado.
     * Todo en una transacción; la venta no se borra, queda en estado ANULADA con su motivo y
     * quién la anuló, y no entra en los reportes de ventas.
     *
     * 1) Datos y permiso: venta, usuario y permiso VENTAS_ANULAR.
     * 2) Abrir la transacción y leer la venta.
     * 3) Controlar que se pueda anular (validarQueSePuedaAnular): no anulada, de un turno de
     *    caja abierto y sin ítems devueltos.
     * 4) Devolver la plata de cada pago (revertirPagosDeLaVenta): el efectivo sale de la caja
     *    y el fiado baja la deuda. Si con la venta se cobró deuda vieja, se restituye.
     * 5) Marcarla ANULADA, con el motivo y quién la anuló.
     * 6) Devolver al stock lo vendido (devolverStockDeLaVenta).
     * 7) Logs, en la misma transacción: si no se puede registrar, no se anula.
     * 8) Confirmar y devolver el resumen de qué pasó con la plata.
     * Si falla una regla: rollback y el aviso llega tal cual a la pantalla. Si falla la base:
     * rollback y SQLException. Siempre: cerrar la conexión.
     *
     * @param motivo texto libre que explica por qué se anula
     * @throws SinPermisoException si el usuario no tiene el permiso VENTAS_ANULAR
     * @throws IllegalArgumentException si falta el id de la venta o el usuario, o la venta no existe
     * @throws IllegalStateException si la venta ya estaba anulada, es de un turno cerrado o
     * tiene ítems devueltos; se hace rollback y no cambia nada
     * @throws SQLException si falla la base; se hace rollback y no cambia nada
     */
    public String anularVenta(Integer ventaId, Usuario usuario, String motivo) throws SQLException {
        // 1) Datos y permiso.
        if (ventaId == null || usuario == null) {
            throw new IllegalArgumentException("Datos insuficientes para anular la venta.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_ANULAR,
            "No tiene permiso para anular ventas.");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) Transacción y venta.
            em.getTransaction().begin();
            Venta venta = em.find(Venta.class, ventaId);

            // 3) ¿Se puede anular?
            validarQueSePuedaAnular(venta, ventaId);

            // 4) Devolver la plata.
            String resumen = revertirPagosDeLaVenta(venta, usuario, em);

            // 5) Marcarla ANULADA.
            venta.setEstadoVenta(EstadoVenta.ANULADA);
            venta.setMotivoAnulacion(motivo);
            venta.setUsuarioAnulacion(em.getReference(Usuario.class, usuario.getId()));

            // 6) Devolver el stock.
            devolverStockDeLaVenta(venta, usuario, em);

            // 7) Logs. Queda en la auditoría siempre que se anula, desde cualquier pantalla, y en la
            // misma transacción: si no se puede registrar, la anulación no se hace.
            auditoriaService.registrarAnulacionVenta(em, usuario, ventaId, motivo);

            // 8) Confirmar y devolver el resumen.
            em.getTransaction().commit();
            return resumen;
        } catch (IllegalArgumentException | IllegalStateException e) {
            // Si falla una regla de negocio (ya anulada, turno cerrado, ítems devueltos...): se deshace y
            // llega tal cual, para que la pantalla la muestre como aviso con su motivo.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            // Si falla la base: deshacer y avisar como error técnico.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al anular la venta: " + e.getMessage(), e);
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    /**
     * Devolver una venta de un turno de caja ya cerrado saca plata de la caja de hoy por una
     * venta de otro día, igual que anularla fuera de su turno. Por eso lo puede hacer solo quien
     * tiene permiso para anular (Encargado y Administrador). El Vendedor devuelve únicamente
     * ventas del turno abierto (decisión de Sofia, diagnóstico R2-04).
     *
     * @throws SinPermisoException si la venta es de un turno cerrado y el usuario no puede anular
     */
    private void exigirPuedeDevolverEsteTurno(Venta venta, Usuario usuario) {
        CajaTurno turnoVenta = venta.getCajaTurno();
        boolean delTurnoAbierto = turnoVenta != null && EstadoCaja.ABIERTO.equals(turnoVenta.getEstado());
        if (!delTurnoAbierto && !usuarioService.tienePermiso(usuario, Permisos.VENTAS_ANULAR)) {
            throw new SinPermisoException(Permisos.VENTAS_ANULAR,
                "Solo podés devolver ventas del turno de caja abierto. "
              + "Para una venta de un turno anterior, pedíselo al encargado.");
        }
    }

    /**
     * Reglas para anular, en orden:
     * 1) La venta existe y no está anulada.
     * 2) Su turno de caja sigue abierto: anular devuelve plata y eso solo se puede anotar en
     *    la caja abierta. Para ventas de turnos cerrados se usa "Devolver".
     * 3) No tiene ítems devueltos: sus pagos no reflejan lo ya devuelto y se pagaría de más.
     *
     * @throws IllegalArgumentException si la venta no existe
     * @throws IllegalStateException si no se cumple alguna de las otras reglas
     */
    private static void validarQueSePuedaAnular(Venta venta, Integer ventaId) {
        // 1) Existe y no está anulada.
        if (venta == null) throw new IllegalArgumentException("Venta no encontrada: " + ventaId);
        if (EstadoVenta.ANULADA.equals(venta.getEstadoVenta())) {
            throw new IllegalStateException("La venta ya está anulada.");
        }

        // 2) Turno de caja abierto. Solo se puede anular una venta cuyo turno siga ABIERTO (el único
        // turno abierto es el actual). Anular reembolsa el dinero (egreso en caja o baja
        // de deuda) y eso solo puede imputarse a un turno abierto. Para ventas de turnos
        // cerrados corresponde "Devolver".
        CajaTurno turnoVenta = venta.getCajaTurno();
        if (turnoVenta == null || !EstadoCaja.ABIERTO.equals(turnoVenta.getEstado())) {
            throw new IllegalStateException(
                "No se puede anular una venta de un turno de caja cerrado. " +
                "Para ventas de turnos cerrados, usá 'Devolver'.");
        }

        // 3) Sin ítems devueltos (guarda anti doble reembolso): si ya tiene devueltos, sus pagos NO
        // reflejan lo ya reembolsado, así que revertirlos enteros pagaría de más. Se
        // bloquea; los ítems restantes se manejan con "Devolver".
        boolean tieneDevoluciones = venta.getDetalles().stream()
            .anyMatch(detalle -> detalle.getCantidadDevuelta() != null && detalle.getCantidadDevuelta() > 0);
        if (tieneDevoluciones) {
            throw new IllegalStateException(
                "No se puede anular una venta que ya tiene ítems devueltos. " +
                "Completá la devolución de los ítems restantes con 'Devolver'.");
        }
    }

    /**
     * Devuelve la plata de cada pago de la venta (sirve también para pago mixto).
     * 1) Efectivo: sale de la caja.
     * 2) Fiado: baja la deuda, hasta lo que el cliente debe hoy. Si ya había pagado parte
     *    de ese fiado, esa parte se le devuelve en efectivo.
     * 3) Transferencia: no pasa por la caja; el resumen avisa que hay que devolverla así.
     * 4) Si con la venta se cobró deuda vieja, se la vuelve a cargar al cliente.
     * 5) Armar el resumen de qué pasó con la plata.
     *
     * @return qué pasó con la plata, para que el cajero sepa qué devolver
     */
    private String revertirPagosDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        // Revertir el DINERO de cada pago (contempla pago mixto: efectivo + fiado), con el
        // mismo criterio que al cobrar: el medio de cada pago decide si toca caja o deuda.
        // Reutiliza las mismas primitivas que devolverItem.
        String desc = TipoMovimientoCC.DESC_ANULACION + venta.getNumeroVenta();
        BigDecimal aCuenta = BigDecimal.ZERO, aEfectivo = BigDecimal.ZERO, aTransferencia = BigDecimal.ZERO;
        for (VentaPago pago : venta.getVentaPagos()) {
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                // 1) Efectivo: sale de la caja.
                reembolsarEfectivo(venta, pago.getMonto(), usuario, desc, ReferenciaTipo.ANULACION, em);
                aEfectivo = aEfectivo.add(pago.getMonto());
            } else if (MedioPago.generaDeuda(pago.getFormaPago())) {
                // 2) Fiado. Misma regla que la devolución: la deuda baja hasta lo que el cliente debe hoy.
                // Si ya pagó parte de ese fiado, esa parte se le devuelve en efectivo; antes se
                // perdía, porque la deuda no puede quedar negativa (diagnóstico, ensayo de la demo).
                CuentaCorriente cuenta = venta.getCliente() != null
                    ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
                BigDecimal saldo = cuenta != null && cuenta.getSaldoDeuda() != null ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
                BigDecimal bajaDeuda = pago.getMonto().min(saldo).max(BigDecimal.ZERO);
                BigDecimal yaPagado = pago.getMonto().subtract(bajaDeuda);
                if (bajaDeuda.signum() > 0) reembolsarFiado(venta, bajaDeuda, usuario, desc, em);
                if (yaPagado.signum() > 0)
                    reembolsarEfectivo(venta, yaPagado, usuario, desc + " (fiado que ya había pagado)",
                        ReferenciaTipo.ANULACION, em);
                aCuenta = aCuenta.add(bajaDeuda);
                aEfectivo = aEfectivo.add(yaPagado);
            } else {
                // 3) Transferencia: no pasa por la caja.
                aTransferencia = aTransferencia.add(pago.getMonto());
            }
        }

        // 4) Deuda vieja. El cobro de deuda vieja hecho con la venta viaja en el mismo pago: al devolver
        // todo el efectivo, esa deuda tiene que volver a la cuenta del cliente.
        BigDecimal deudaPrevia = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
        if (deudaPrevia.signum() > 0) {
            restaurarDeudaPrevia(venta, deudaPrevia, usuario, em);
        }
        // 5) Resumen.
        return resumenDeReembolso("Venta anulada.", aCuenta, aEfectivo, aTransferencia);
    }

    /**
     * Devuelve al stock las unidades vendidas que no se habían devuelto antes. Para cada renglón:
     * 1) Calcular cuánto falta devolver (vendido menos ya devuelto).
     * 2) Si hay algo, sumarlo al stock y dejar el movimiento ENTRADA.
     */
    private void devolverStockDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        // Revertir SOLO el stock no devuelto previamente de cada ítem. La guarda de arriba
        // ya impide anular con devoluciones; el cálculo protege de sumar stock dos veces.
        for (VentaDetalle detalle : venta.getDetalles()) {
            // 1) Cuánto falta devolver.
            int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
            int aRevertir = detalle.getCantidad() - yaDevuelto;
            // 2) Sumarlo al stock y dejar el movimiento.
            if (aRevertir > 0) {
                int stockAntes = productoDAO.getStockActual(detalle.getProducto().getId(), em);
                productoDAO.sumarStock(detalle.getProducto().getId(), aRevertir, em);
                registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.ENTRADA, aRevertir,
                    stockAntes, "Anulación venta " + venta.getNumeroVenta(), venta.getId(),
                    ReferenciaTipo.ANULACION, usuario, em);
            }
        }
    }

    /**
     * Reembolso en EFECTIVO: egreso de caja en el turno activo, por CajaService.asentar
     * (exige caja abierta y efectivo suficiente).
     * refTipo distingue el origen: "ANULACION" / "DEVOLUCION".
     * El movimiento queda vinculado a la venta y registra quién lo hizo.
     */
    private void reembolsarEfectivo(Venta venta, BigDecimal monto, Usuario usuario, String descripcion,
                                    String refTipo, EntityManager em) {
        try {
            cajaService.asentar(TipoMovimientoCaja.EGRESO, monto, descripcion, venta.getId(), refTipo,
                "devolver", usuario, em);
        } catch (SQLException e) {
            // Se convierte la excepción checked en unchecked para que el catch(RuntimeException)
            // del llamador (anularVenta/devolverItem) la envuelva como SQLException con mensaje legible.
            throw new RuntimeException("Error al registrar el reembolso en caja: " + e.getMessage(), e);
        }
    }

    /**
     * Reembolso a FIADO: baja la deuda del cliente por el monto y registra el
     * CcMovimiento (tipo PAGO). No-op si la venta no tiene cliente o cuenta corriente.
     * Guarda el saldo antes y después del movimiento. No necesita turno de caja abierto,
     * porque no mueve dinero físico.
     */
    private void reembolsarFiado(Venta venta, BigDecimal monto, Usuario usuario, String descripcion,
                                 EntityManager em) {
        if (venta.getCliente() == null) return;
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
        if (cuenta == null) return;
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.PAGO, monto, venta, descripcion, usuario, em);
    }

    /**
     * Restituye la deuda vieja que se había cobrado junto con una venta que ahora se anula:
     * suma el monto al saldo del cliente y deja un movimiento DEUDA con el saldo antes y
     * después. Es la reversa de registrarCobroDeudaVieja.
     */
    private void restaurarDeudaPrevia(Venta venta, BigDecimal monto, Usuario usuario, EntityManager em) {
        if (venta.getCliente() == null) return;
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
        if (cuenta == null) return;
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.DEUDA, monto, venta,
            "Anulación - restituye deuda previa - Venta #" + venta.getNumeroVenta(), usuario, em);
    }

    /** Texto de los reembolsos por devolución (lo sigue el número de venta); sirve para sumar lo ya reembolsado. */
    /** Ver TipoMovimientoCC.DESC_DEVOLUCION: el texto vive allá, en un solo lugar. */
    private static final String DESCRIPCION_DEVOLUCION_ITEM = TipoMovimientoCC.DESC_DEVOLUCION;

    /**
     * Devolución parcial de un ítem: revierte stock, marca cantidad_devuelta,
     * recalcula el total de la venta y reembolsa (primero a la CC lo fiado, el resto por caja).
     * Todo en una sola transacción JPA.
     *
     * 1) Cantidad mayor a cero y permiso DEVOLVER_VENTAS.
     * 2) Abrir la transacción, leer el renglón y controlar que se pueda devolver: es de esa
     *    venta, la venta no está anulada y no se devuelve más de lo que queda. Si la venta es
     *    de un turno cerrado, solo puede quien tiene VENTAS_ANULAR (el Vendedor devuelve
     *    solo ventas del turno abierto).
     * 3) Sumar lo devuelto al renglón y reponer el stock.
     * 4) Recalcular el total de la venta y cuánto se devuelve: lo que realmente se pagó por
     *    esas unidades (con su descuento y la parte del descuento general).
     * 5) Devolver la plata, fiado primero: baja la deuda (sin dejarla negativa); el resto sale
     *    en efectivo de la caja, y lo pagado por transferencia se devuelve por transferencia.
     * 6) Logs (DEVOLUCION_ITEM), en la misma transacción.
     * 7) Confirmar y devolver el resumen de qué pasó con la plata.
     * Si algo falla: rollback y se re-lanza el error. Siempre: cerrar la conexión.
     *
     * @param ventaId venta a la que pertenece el ítem
     * @param detalleId renglón de la venta que se devuelve
     * @param cantidadADevolver unidades a devolver
     * @throws SinPermisoException si el usuario no tiene el permiso DEVOLVER_VENTAS, o si la
     * venta es de un turno cerrado y no tiene VENTAS_ANULAR
     * @throws IllegalArgumentException si la cantidad es inválida o el renglón no existe
     * @throws IllegalStateException si la venta está anulada, la cantidad excede lo disponible
     * o falta caja abierta para un reembolso en efectivo
     */
    public String devolverItem(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                             Usuario usuario) throws SQLException {
        // 1) Cantidad y permiso.
        if (cantidadADevolver == null || cantidadADevolver <= 0) {
            throw new IllegalArgumentException("La cantidad a devolver debe ser mayor a cero.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.DEVOLVER_VENTAS,
            "No tiene permiso para registrar devoluciones.");

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 2) Renglón y controles (incluido el del turno cerrado).
            VentaDetalle detalle = validarRenglonADevolver(ventaId, detalleId, cantidadADevolver, em);
            exigirPuedeDevolverEsteTurno(detalle.getVenta(), usuario);

            // 3) Acumular lo devuelto y reponer el stock.
            registrarDevueltoYReponerStock(detalle, cantidadADevolver, ventaId, usuario, em);

            // 4) Recalcular el total de la venta y lo que se devuelve por estas unidades.
            Venta venta = em.find(Venta.class, ventaId);
            BigDecimal factor = factorDescuentoGeneral(venta);
            recalcularTotal(venta, factor, em);
            // Monto a reembolsar por las unidades devueltas: lo que realmente se pagó por ellas
            // (importe neto de la línea, con el descuento general repartido en proporción).
            BigDecimal montoDevuelto = importeNetoUnitario(detalle)
                .multiply(new BigDecimal(cantidadADevolver)).multiply(factor)
                .setScale(2, java.math.RoundingMode.HALF_UP);

            // 5) Devolver la plata: fiado primero, después efectivo y el resto por transferencia.
            RepartoDevolucion reparto = repartirReembolso(venta, montoDevuelto, em);
            reembolsar(venta, reparto, usuario, em);
            BigDecimal aCuentaCorriente = reparto.aCuentaCorriente;
            BigDecimal aEfectivo = reparto.aEfectivo;
            BigDecimal aTransferencia = reparto.aTransferencia;

            // 6) Logs, en la misma transacción: devolución y registro quedan juntos o ninguno.
            auditoriaService.registrarEnLaTransaccion(em, usuario, AccionAuditoria.DEVOLUCION_ITEM, "venta_detalles",
                "Venta #" + venta.getNumeroVenta() + " | detalle " + detalleId +
                " | x" + cantidadADevolver + " | " + com.kiosco.util.Formato.moneda(montoDevuelto) +
                " (CC " + com.kiosco.util.Formato.moneda(aCuentaCorriente) + " | Efectivo " + com.kiosco.util.Formato.moneda(aEfectivo)
                + " | Transferencia " + com.kiosco.util.Formato.moneda(aTransferencia) + ")");

            // 7) Confirmar y devolver el resumen.
            em.getTransaction().commit();
            return resumenDeReembolso("Devolución registrada.", aCuentaCorriente, aEfectivo, aTransferencia);

        } catch (RuntimeException e) {
            // Si algo falla: deshacer y re-lanzar.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    /** Texto para avisarle al usuario cómo se reembolsó (y qué tiene que devolver por fuera de la caja). */
    private static String resumenDeReembolso(String encabezado, BigDecimal aCuenta, BigDecimal aEfectivo,
                                             BigDecimal aTransferencia) {
        StringBuilder sb = new StringBuilder(encabezado);
        if (aCuenta.signum() > 0) sb.append("\n- Se descontaron ").append(com.kiosco.util.Formato.moneda(aCuenta)).append(" de la deuda del cliente.");
        if (aEfectivo.signum() > 0) sb.append("\n- Salen ").append(com.kiosco.util.Formato.moneda(aEfectivo)).append(" en efectivo de la caja.");
        if (aTransferencia.signum() > 0) sb.append("\n- Devolvele ").append(com.kiosco.util.Formato.moneda(aTransferencia))
            .append(" por transferencia (se había pagado así; no sale de la caja).");
        return sb.toString();
    }

    /**
     * Controles del renglón a devolver, en orden:
     * 1) El renglón existe.
     * 2) Es de esa venta.
     * 3) La venta no está anulada (anularVenta ya devolvió todo el stock: devolver además lo
     *    sumaría dos veces).
     * 4) No se devuelve más de lo que queda sin devolver.
     */
    private VentaDetalle validarRenglonADevolver(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                                                 EntityManager em) {
        // 1) Existe.
        VentaDetalle detalle = em.find(VentaDetalle.class, detalleId);
        if (detalle == null) throw new IllegalArgumentException("Detalle no encontrado: " + detalleId);

        // 2) Es de esa venta.
        Venta ventaDelDetalle = detalle.getVenta();
        if (ventaDelDetalle == null || !ventaDelDetalle.getId().equals(ventaId))
            throw new IllegalArgumentException("El renglón " + detalleId + " no pertenece a la venta " + ventaId + ".");
        // 3) No está anulada.
        if (ventaDelDetalle != null && EstadoVenta.ANULADA.equals(ventaDelDetalle.getEstadoVenta())) {
            throw new IllegalStateException(
                "Esta venta ya está anulada — no se pueden devolver ítems de una venta anulada.");
        }

        // 4) No más de lo que queda.
        if (cantidadADevolver > detalle.getCantidadDisponible()) {
            throw new IllegalStateException(
                "No se puede devolver " + cantidadADevolver +
                ": disponible " + detalle.getCantidadDisponible() + ".");
        }
        return detalle;
    }

    /**
     * 1) Suma lo devuelto al renglón.
     * 2) Repone el stock y lo deja en Movimientos de Stock (ENTRADA).
     */
    private void registrarDevueltoYReponerStock(VentaDetalle detalle, int cantidadADevolver, Integer ventaId,
                                                Usuario usuario, EntityManager em) {
        Venta ventaDelDetalle = detalle.getVenta();
        // 1) Sumar lo devuelto al renglón.
        int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
        detalle.setCantidadDevuelta(yaDevuelto + cantidadADevolver);

        // 2) Reponer el stock y dejar el movimiento ENTRADA.
        int stockAntes = productoDAO.getStockActual(detalle.getProducto().getId(), em);
        productoDAO.sumarStock(detalle.getProducto().getId(), cantidadADevolver, em);
        registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.ENTRADA, cantidadADevolver,
            stockAntes, "Devolución venta " + ventaDelDetalle.getNumeroVenta(), ventaId,
            ReferenciaTipo.DEVOLUCION, usuario, em);
    }

    /**
     * Recalcula el total de la venta después de una devolución:
     * total = (suma de lo que queda, con el descuento de cada línea) × factor del descuento
     * general + la deuda vieja cobrada con la venta (nunca menos de cero).
     * 1) Sumar lo que queda de cada renglón.
     * 2) Reconstruir la deuda vieja cobrada (no se guarda en la venta: sale del movimiento PAGO
     *    de la cuenta corriente).
     * 3) Calcular el total, que no baje de cero, y guardarlo.
     */
    private void recalcularTotal(Venta venta, BigDecimal factor, EntityManager em) {
        // 1) Lo que queda de cada renglón.
        BigDecimal nuevoSubtotal = BigDecimal.ZERO;
        for (VentaDetalle detalle : venta.getDetalles()) {
            nuevoSubtotal = nuevoSubtotal.add(
                importeNetoUnitario(detalle).multiply(new BigDecimal(detalle.getCantidadDisponible())));
        }
        // 2) Deuda vieja. La deuda previa cobrada con la venta no se guarda en la venta (es transitoria): se
        // reconstruye desde el movimiento PAGO que quedó en la cuenta corriente del cliente.
        BigDecimal deudaPrev = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
        // 3) Total, nunca negativo.
        BigDecimal nuevoTotal = nuevoSubtotal.multiply(factor).add(deudaPrev)
            .setScale(2, java.math.RoundingMode.HALF_UP);
        if (nuevoTotal.compareTo(BigDecimal.ZERO) < 0) nuevoTotal = BigDecimal.ZERO;
        venta.setTotalVenta(nuevoTotal);
    }

    /** Cómo se reparte lo que se reembolsa por una devolución. */
    private static final class RepartoDevolucion {
        final BigDecimal aCuentaCorriente;
        final BigDecimal aEfectivo;
        final BigDecimal aTransferencia;

        RepartoDevolucion(BigDecimal aCuentaCorriente, BigDecimal aEfectivo, BigDecimal aTransferencia) {
            this.aCuentaCorriente = aCuentaCorriente;
            this.aEfectivo = aEfectivo;
            this.aTransferencia = aTransferencia;
        }
    }

    /**
     * Reparte lo que se devuelve entre deuda, efectivo y transferencia (no mueve plata: solo
     * calcula; la mueve reembolsar).
     * 1) Sumar cuánto se pagó fiado y cuánto en efectivo en esta venta.
     * 2) A la deuda: hasta lo fiado que todavía no se devolvió, y sin pasar la deuda de hoy
     *    (si el cliente ya pagó, no hay deuda que bajar).
     * 3) En efectivo: lo que no bajó de la deuda, hasta lo que el cliente puso en efectivo o
     *    fiado menos lo ya devuelto de esta venta.
     * 4) Por transferencia: lo que queda (se había pagado así; no sale de la caja).
     */
    private RepartoDevolucion repartirReembolso(Venta venta, BigDecimal montoDevuelto, EntityManager em) {
        // 1) Cuánto se pagó fiado y cuánto en efectivo.
        BigDecimal fiadoVenta = BigDecimal.ZERO;
        BigDecimal efectivoVenta = BigDecimal.ZERO;
        for (VentaPago pago : venta.getVentaPagos()) {
            if (MedioPago.generaDeuda(pago.getFormaPago())) fiadoVenta = fiadoVenta.add(pago.getMonto());
            if (MedioPago.afectaCaja(pago.getFormaPago())) efectivoVenta = efectivoVenta.add(pago.getMonto());
        }
        // 2) A la deuda.
        BigDecimal fiadoYaReembolsado = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_DEVOLUCION_ITEM, em);
        BigDecimal aCuentaCorriente = BigDecimal.ZERO;
        CuentaCorriente cuenta = venta.getCliente() != null
            ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
        if (fiadoVenta.signum() > 0 && cuenta != null) {
            BigDecimal saldo = cuenta.getSaldoDeuda() != null ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
            aCuentaCorriente = montoDevuelto.min(fiadoVenta.subtract(fiadoYaReembolsado)).min(saldo)
                .max(BigDecimal.ZERO);
        }
        // 3) En efectivo. Lo que no se pudo bajar de la deuda sale en efectivo, pero solo hasta lo que el
        // cliente puso en efectivo o en fiado (un fiado ya saldado es plata que puso) menos
        // lo ya devuelto de esta venta: la reversa espeja lo cobrado. Lo pagado por
        // transferencia se devuelve por transferencia, por fuera de la caja; antes, en una
        // venta mixta, todo salía de la caja aunque casi todo se hubiera transferido.
        BigDecimal efectivoYaDevuelto = cajaMovimientoDAO.sumarPorReferencia(
            venta.getId(), ReferenciaTipo.DEVOLUCION, TipoMovimientoCaja.EGRESO, em);
        BigDecimal topeEfectivo = efectivoVenta.add(fiadoVenta)
            .subtract(efectivoYaDevuelto).subtract(fiadoYaReembolsado).subtract(aCuentaCorriente)
            .max(BigDecimal.ZERO);
        BigDecimal aEfectivo = montoDevuelto.subtract(aCuentaCorriente).min(topeEfectivo);
        // 4) Por transferencia, el resto.
        BigDecimal aTransferencia = montoDevuelto.subtract(aCuentaCorriente).subtract(aEfectivo);
        return new RepartoDevolucion(aCuentaCorriente, aEfectivo, aTransferencia);
    }

    /**
     * Mueve la plata que calculó repartirReembolso.
     * 1) Si hay parte a la deuda: bajarla (no hace falta caja abierta).
     * 2) Si hay parte en efectivo: sacarla de la caja, que tiene que estar abierta; si no lo
     *    está, se cancela toda la devolución.
     */
    private void reembolsar(Venta venta, RepartoDevolucion reparto, Usuario usuario, EntityManager em)
            throws SQLException {
        // Reutiliza las mismas primitivas que anularVenta (misma lógica de reversión).
        String descDev = DESCRIPCION_DEVOLUCION_ITEM + venta.getNumeroVenta();
        if (reparto.aCuentaCorriente.signum() > 0) {
            // 1) A la deuda. No necesita turno abierto: funciona también para ventas de turnos ya cerrados.
            reembolsarFiado(venta, reparto.aCuentaCorriente, usuario, descDev, em);
        }
        if (reparto.aEfectivo.signum() > 0) {
            // 2) En efectivo: hay que sacar plata del cajón, así que requiere una caja abierta.
            // Sin turno se BLOQUEA con un mensaje claro. El throw va dentro de la
            // transacción: el catch(RuntimeException) hace rollback y todo se deshace
            // (ni stock revertido, ni cantidad_devuelta, ni total, ni deuda tocados).
            if (cajaService.getTurnoActivo() == null) {
                throw new IllegalStateException(
                    "No se puede registrar la devolución en efectivo (" + com.kiosco.util.Formato.moneda(reparto.aEfectivo) +
                    ") sin una caja abierta. Abrí un turno de caja para poder reembolsar.");
            }
            reembolsarEfectivo(venta, reparto.aEfectivo, usuario, descDev, ReferenciaTipo.DEVOLUCION, em);
        }
    }

    /**
     * Importe que realmente se cobró por UNA unidad de la línea: el subtotal de la línea
     * (precio x cantidad menos su descuento porcentual) dividido por la cantidad vendida.
     */
    private static BigDecimal importeNetoUnitario(VentaDetalle detalle) {
        BigDecimal subtotal = detalle.getSubtotal() != null
            ? detalle.getSubtotal()
            : detalle.getPrecioUnitario().multiply(new BigDecimal(detalle.getCantidad()));
        return subtotal.divide(new BigDecimal(detalle.getCantidad()), 10, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Fracción que se cobró de lo que sumaban las líneas: 1 si la venta no tuvo descuento
     * general; 0,9 si se descontó el 10 % del subtotal. Sirve para devolver solo lo que se
     * pagó realmente cuando la venta tuvo descuento.
     */
    private static BigDecimal factorDescuentoGeneral(Venta venta) {
        BigDecimal descuento = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
        BigDecimal sumaLineas = BigDecimal.ZERO;
        for (VentaDetalle detalle : venta.getDetalles()) {
            BigDecimal neto = importeNetoUnitario(detalle).multiply(new BigDecimal(detalle.getCantidad()));
            sumaLineas = sumaLineas.add(neto);
        }
        if (descuento.signum() <= 0 || sumaLineas.signum() <= 0) return BigDecimal.ONE;
        if (descuento.compareTo(sumaLineas) > 0) descuento = sumaLineas;
        return BigDecimal.ONE.subtract(descuento.divide(sumaLineas, 10, java.math.RoundingMode.HALF_UP));
    }

}
