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
 * <p>Qué resuelve:</p>
 * <ul>
 *   <li>Registro de ventas con pagos mixtos (por ejemplo, parte en efectivo y parte
 *       fiado) y con descuento, con tope según la configuración y el rol.</li>
 *   <li>Venta a cuenta corriente ("fiado": el cliente se lleva la mercadería y paga
 *       después), con control del límite de crédito.</li>
 *   <li>Anulación de una venta entera y devolución de ítems sueltos.</li>
 *   <li>Armado del texto del ticket y consulta del historial.</li>
 * </ul>
 *
 * <p>Reglas generales:</p>
 * <ul>
 *   <li>Permisos: {@code VENTAS_NUEVA} (vender), {@code VENTAS_HISTORIAL} (ver el
 *       historial), {@code VENTAS_ANULAR} y {@code DEVOLVER_VENTAS}. Si falta alguno se
 *       lanza {@code SinPermisoException}.</li>
 *   <li>Todo se valida acá y no solo en la pantalla: cualquier otro llamador que se
 *       salte la interfaz no podría registrar, por ejemplo, una cantidad negativa.</li>
 *   <li>Las escrituras en varias tablas corren en UNA transacción JPA (JPA es la API
 *       estándar de acceso a base de datos). Una transacción es todo o nada: si algo
 *       falla se hace rollback, es decir, se deshace todo lo hecho hasta ese punto, y no
 *       queda, por ejemplo, stock descontado sin venta.</li>
 *   <li>Las acciones relevantes quedan en la auditoría ({@code AuditoriaService}).</li>
 *   <li>Colabora con los DAO (clases que leen y escriben cada tabla), con
 *       {@code CajaService} (turno de caja abierto) y con {@code UsuarioService} (permisos).</li>
 * </ul>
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
     * 0 y 100. Es {@code protected} para poder fijarlo en tests sin base de configuración.
     */
    protected int porcentajeDescuentoMaximo() {
        int p = new ConfiguracionService().getInt(
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE,
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT);
        return Math.max(0, Math.min(100, p));
    }

    /**
     * Monto máximo de descuento que {@code usuario} puede aplicar sobre {@code subtotal},
     * o {@code null} si no tiene tope (administrador, o tope configurado en 100 %).
     * Misma cuenta y redondeo que usa la pantalla para convertir un porcentaje en monto,
     * así un descuento "10 %" con tope 10 % nunca queda 1 centavo por encima.
     * Se usa {@code BigDecimal} (decimal exacto) y redondeo HALF_UP (0,5 sube) a 2 decimales.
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
     * la transacción: si algo está mal se avisa sin haber tocado nada. Verifica, en orden:
     * <ul>
     *   <li>que haya renglones válidos (producto, cantidad mayor a cero, precio no negativo);</li>
     *   <li>el descuento (no negativo, no mayor al subtotal, dentro del tope del rol);</li>
     *   <li>que el total sea mayor a cero y que haya pagos válidos que sumen el total;</li>
     *   <li>que haya una caja abierta;</li>
     *   <li>que alcance el stock (salvo administrador);</li>
     *   <li>si hay pago en cuenta corriente, que el cliente y su cuenta lo permitan.</li>
     * </ul>
     * Estas reglas se repiten bajo transacción donde hay riesgo de concurrencia (ver el
     * descuento de stock en {@link #procesarVentaCompleta}).
     *
     * @throws IllegalArgumentException si los datos de la venta son inválidos
     * @throws IllegalStateException    si no hay caja abierta, no alcanza el stock o la cuenta corriente no lo permite
     */
    private void validarPrevioATransaccion(Venta venta, Usuario usuario) throws SQLException {
        // 0. Datos mínimos de la venta
        if (venta.getDetalles() == null || venta.getDetalles().isEmpty())
            throw new IllegalArgumentException("La venta no tiene productos.");

        validarRenglones(venta);

        validarDeudaPrevia(venta);
        validarDescuento(venta, usuario);
        validarPagos(venta);

        // 1. Caja abierta: toda venta se imputa a un turno de caja (arqueo).
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException(
                "Debe abrir la caja antes de registrar ventas.");
        
        // 2. Stock suficiente para cada producto (el administrador puede vender en negativo)
        for (VentaDetalle d : venta.getDetalles()) {
            validarStockSuficiente(d, usuario);
        }
        
        // 3. Solo medios que se ofrecen al vender.
        normalizarMediosDePago(venta);

        // 4. Cuenta corriente (CC) válida si algún pago es a fiado
        boolean tienePagoCC = venta.getPagos().stream()
            .anyMatch(p -> MedioPago.generaDeuda(p.getFormaPago()));
        
        if (tienePagoCC) {
            validarCuentaCorriente(venta);
        }
    }

    /** Cada renglón tiene producto, cantidad mayor a cero, precio no negativo y descuento entre 0 % y 100 %. */
    private static void validarRenglones(Venta venta) {
        // El service no confía en lo que armó la pantalla: las reglas se validan acá
        // para que cualquier otro llamador no pueda registrar una venta con cantidad
        // negativa (sumaría stock de la nada), pago insuficiente o sin pagos.
        for (VentaDetalle d : venta.getDetalles()) {
            if (d.getProducto() == null || d.getProducto().getId() == null)
                throw new IllegalArgumentException("Hay un renglón de la venta sin producto.");
            if (d.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad de '" + d.getProducto().getNombre() + "' debe ser mayor a cero.");
            if (d.getPrecioUnitario() == null || d.getPrecioUnitario().signum() < 0)
                throw new IllegalArgumentException(
                    "El precio de '" + d.getProducto().getNombre() + "' no puede ser negativo.");
            BigDecimal pctLinea = d.getDescuentoPorcentaje();
            if (pctLinea != null && (pctLinea.signum() < 0 || pctLinea.compareTo(new BigDecimal("100")) > 0))
                throw new IllegalArgumentException(
                    "El descuento de '" + d.getProducto().getNombre() + "' debe estar entre 0 % y 100 %.");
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
        for (Pago p : venta.getPagos()) {
            if (p.getMonto() == null || p.getMonto().signum() <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            Montos.validarEscalaYMaximo(p.getMonto(), "El monto del pago", Montos.MAXIMO);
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
        for (Pago p : venta.getPagos()) {
            MedioPago medio = MedioPago.desdeCodigo(p.getFormaPago());
            if (medio == null || !MedioPago.paraVentas().contains(medio))
                throw new IllegalArgumentException(
                    "Forma de pago no disponible para vender: " + FormaPago.etiqueta(p.getFormaPago()));
            // Se guarda el código exacto: un "efectivo" en minúscula sería una fila aparte en
            // reportes y arqueo.
            p.setFormaPago(medio.getCodigo());
        }
    }
    
    /**
     * Comprueba que el stock cubra la cantidad pedida. Si no alcanza, solo un administrador
     * puede continuar (la venta deja el stock en negativo, por ejemplo cuando se vendió
     * algo que todavía no se cargó); cualquier otro rol recibe un error con el stock actual.
     * Es una lectura previa: el control definitivo, frente a ventas simultáneas, se hace
     * al descontar dentro de la transacción.
     *
     * @throws IllegalArgumentException si el producto no existe
     * @throws IllegalStateException    si no alcanza el stock y el usuario no es administrador
     */
    private void validarStockSuficiente(VentaDetalle detalle, Usuario usuario) throws SQLException {
        Producto producto = productoDAO.findById(detalle.getProducto().getId());
        
        if (producto == null)
            throw new IllegalArgumentException(
                "Producto no encontrado: " + detalle.getProducto().getId());
        
        int stockResultante = producto.getStockActual() - detalle.getCantidad();
        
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
     * Reglas de la venta fiada: debe haber un cliente, con cuenta corriente existente y
     * activa, y la parte que se fía no puede superar el crédito disponible
     * (límite de crédito menos la deuda actual). Un límite vacío o en cero significa
     * "sin límite".
     *
     * @throws IllegalArgumentException si no se eligió cliente
     * @throws IllegalStateException    si no tiene cuenta, está inactiva o se supera el límite
     */
    private void validarCuentaCorriente(Venta venta) throws SQLException {
        // Primero verificar que hay cliente
        if (venta.getCliente() == null || venta.getCliente().getId() == null)
            throw new IllegalArgumentException(
                "Debe seleccionar un cliente para ventas en cuenta corriente.");
        
        CuentaCorriente cc = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId());

        if (cc == null)
            throw new IllegalStateException(
                "El cliente no tiene cuenta corriente habilitada.");

        if (!cc.isActiva())
            throw new IllegalStateException(
                "La cuenta corriente del cliente está inactiva.");

        // Verificar límite de crédito si está definido: se suman todos los pagos a fiado de la venta.
        BigDecimal pagoCC = venta.getPagos().stream()
            .filter(p -> MedioPago.generaDeuda(p.getFormaPago()))
            .map(Pago::getMonto)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (cc.tieneTope()) {
            BigDecimal saldoDisponible = cc.getCreditoDisponible();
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
     * <p>Efectos, todos en una misma transacción (si algo falla no queda nada guardado):</p>
     * <ul>
     *   <li>Guarda la cabecera de la venta y sus renglones.</li>
     *   <li>Descuenta el stock de cada producto.</li>
     *   <li>Guarda cada pago. El pago en efectivo suma a la caja (movimiento
     *       {@code VENTA_EFECTIVO}); el pago a cuenta corriente aumenta la deuda del
     *       cliente y deja un movimiento de cuenta corriente.</li>
     *   <li>Si la venta incluye el cobro de una deuda previa del cliente, la descuenta
     *       de su cuenta corriente.</li>
     * </ul>
     * Después de confirmar arma el ticket (si falla no se revierte la venta) y audita
     * la acción {@code PROCESAR_VENTA}.
     *
     * @param venta   venta armada por la pantalla, con detalles, pagos, descuento y cliente opcional
     * @param usuario quien vende; queda como vendedor de la venta
     * @return el texto del ticket, o {@code null} si no se pudo armar
     * @throws SinPermisoException      si el usuario no tiene el permiso VENTAS_NUEVA
     * @throws IllegalArgumentException si los datos de la venta no son válidos
     * @throws IllegalStateException    si no hay caja abierta, no alcanza el stock o falla la regla de cuenta corriente
     */
    public String procesarVentaCompleta(Venta venta, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_NUEVA,
            "No tiene permiso para registrar ventas.");
        // Cobrar deuda vieja junto con la venta es un cobro de fiado: pide el mismo permiso que
        // "Registrar Pago de Deuda" en la pantalla de Fiado, así hay una sola regla (R2-05).
        if (venta.getDeudaPreviaAgregada() != null && venta.getDeudaPreviaAgregada().signum() > 0) {
            usuarioService.exigirPermiso(usuario, Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para cobrar deuda de cuenta corriente.");
        }
        // 1. Validaciones previas, FUERA de la transacción
        validarPrevioATransaccion(venta, usuario);

        // Mismo criterio que validarStockSuficiente(): un administrador puede vender en
        // negativo adrede (usa restarStock, sin guarda). Cualquier otro rol usa
        // restarStockSiAlcanza (con guarda) en el punto 3: la validación previa ya chequeó
        // el stock, pero entre esa lectura y el commit puede haberse vendido el mismo
        // producto en otra operación, y la guarda es la que realmente protege.
        boolean esAdmin = usuario != null && usuario.isAdmin();

        CajaTurno turnoActual = cajaService.getTurnoActivo();

        // Sincronizar el objeto CajaTurno en la venta (JPA necesita el objeto, no solo el id).
        // Es el turno abierto en este momento: la venta queda asociada a él para el arqueo.
        venta.setCajaTurno(turnoActual);
        venta.setCajaTurnoId(turnoActual.getId()); // se mantiene por compatibilidad con campos @Transient (no persistidos)

        guardarEnTransaccion(venta, usuario, turnoActual, esAdmin);
        Integer ventaId = venta.getId();

        // 7. Ticket DESPUÉS del commit (un fallo no revierte la venta)
        String textoTicket = null;
        if (ventaId != null) {
            textoTicket = construirTextoTicket(ventaId, venta, usuario);
        }

        // 8. Auditoría
        auditoriaService.registrarAccion(usuario, AccionAuditoria.PROCESAR_VENTA,
            "ventas", "VentaId: " + ventaId);

        return textoTicket;
    }

    /**
     * Guarda la venta en una sola transacción: cabecera, renglones con su descuento de stock,
     * pagos y cobro de deuda vieja. Si algo falla se deshace todo y se re-lanza el error.
     * Los avisos de stock negativo quedan en la venta después del commit.
     */
    private void guardarEnTransaccion(Venta venta, Usuario usuario, CajaTurno turnoActual,
                                      boolean esAdmin) throws SQLException {
        // EntityManager: objeto de JPA que representa la "conversación" con la base; la
        // transacción se abre sobre él y se cierra siempre en el finally.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // Usuario y CajaTurno ya existen en la base: se leen por id dentro de esta
            // transacción. NO se usa em.merge(): copiaría sobre la base el objeto que trae la
            // pantalla o la sesión, con datos viejos (por ejemplo, reactivaría a un usuario
            // dado de baja o le devolvería una contraseña ya cambiada).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());
            CajaTurno turnoGestionado = bloquearTurnoAbierto(turnoActual, em);

            // 2. Cabecera de la venta, con sus productos bloqueados antes de guardarla
            prepararCabecera(venta, usuarioGestionado, turnoGestionado, em);
            bloquearProductos(venta, em);
            ventaDAO.insert(venta, em);   // persist + flush → venta.id queda seteado

            // 3. Renglones + stock. Los avisos de stock negativo se acumulan en "advertencias".
            StringBuilder advertencias = new StringBuilder();
            for (VentaDetalle d : venta.getDetalles()) {
                guardarRenglonYDescontarStock(venta, d, esAdmin, advertencias, usuario, em);
            }

            // 4. Cuenta corriente del cliente, bloqueada (fiado y cobro de deuda previa)
            CuentaCorriente cc = leerCuentaCorrienteBloqueada(venta, em);

            // 5. Pagos: cada medio decide su efecto (caja, deuda o solo registro)
            registrarPagos(venta, cc, usuarioGestionado, em);

            // 6. Cobro de deuda anterior: si el cliente aprovechó la venta para pagar deuda
            //    vieja, ese importe se descuenta de su cuenta corriente.
            if (venta.getDeudaPreviaAgregada() != null &&
                venta.getDeudaPreviaAgregada().compareTo(java.math.BigDecimal.ZERO) > 0) {
                registrarCobroDeudaVieja(venta, cc, usuarioGestionado, em);
            }

            // Confirmar: recién acá se guarda todo junto.
            em.getTransaction().commit();
            // La advertencia se pone después del commit: solo informa, no impide la venta.
            if (advertencias.length() > 0) {
                venta.setAdvertenciaStockNegativo(advertencias.toString());
            }

        } catch (Exception e) {
            // Ante cualquier error se deshace todo y se re-lanza para que la pantalla lo muestre.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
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
     * Cabecera de la venta: vendedor, turno y fecha del servidor. Del cliente se guarda el nombre
     * tal como está hoy, para que el ticket no cambie si después se edita la ficha.
     */
    private void prepararCabecera(Venta venta, Usuario usuarioGestionado, CajaTurno turnoGestionado,
                                  EntityManager em) {
        venta.setUsuario(usuarioGestionado);
        venta.setCajaTurno(turnoGestionado);
        venta.setFechaVenta(java.time.LocalDateTime.now());
        if (venta.getCliente() != null) {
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
        venta.getDetalles().stream().map(d -> d.getProducto().getId()).distinct().sorted()
            .forEach(id -> em.find(Producto.class, id, javax.persistence.LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Un renglón: lo valida, lo guarda, descuenta el stock y deja el movimiento SALIDA.
     * Un administrador puede dejar el stock en negativo (queda en "advertencias"); cualquier
     * otro rol no, y si otra venta se llevó el stock mientras tanto se aborta la venta entera.
     */
    private void guardarRenglonYDescontarStock(Venta venta, VentaDetalle d, boolean esAdmin,
                                               StringBuilder advertencias, Usuario usuario,
                                               EntityManager em) throws SQLException {
        d.setVenta(venta);
        // Se lee por id (no merge): el producto del carrito es como estaba al escanearlo,
        // y copiarlo pisaría el stock y el precio que cambiaron mientras tanto.
        d.setProducto(em.find(Producto.class, d.getProducto().getId()));
        // Un producto dado de baja no se vende, aunque haya llegado al carrito
        // (escaneando su código o porque lo desactivaron mientras se cobraba).
        // Misma regla que CompraService para las compras.
        if (!d.getProducto().isActivo())
            throw new IllegalStateException("El producto '" + d.getProducto().getNombre()
                + "' está desactivado: no se puede vender. Quitalo de la venta.");
        // El precio del renglón es el que vio el cliente al escanear. Si en el medio
        // cambió en la base, cobrarlo así no coincide con el precio vigente: se rechaza
        // y se pide volver a agregarlo (el POS no tiene edición manual de precio).
        BigDecimal precioVigente = d.getProducto().getPrecioVenta();
        if (precioVigente != null && d.getPrecioUnitario().compareTo(precioVigente) != 0)
            throw new IllegalStateException(
                "El precio de '" + d.getProducto().getNombre() + "' cambió de $"
                + com.kiosco.util.Formato.numero(d.getPrecioUnitario()) + " a $"
                + com.kiosco.util.Formato.numero(precioVigente)
                + ". Quitalo de la venta y volvé a agregarlo.");
        ventaDetalleDAO.insert(d, em);
        // Stock antes de descontar, para dejar el movimiento SALIDA con anterior y nuevo.
        int stockAntesDeVender = productoDAO.getStockActual(d.getProducto().getId(), em);

        if (esAdmin) {
            productoDAO.restarStock(d.getProducto().getId(), d.getCantidad(), em);
            // restarStock() no rechaza nada: el admin puede forzar una venta sin stock
            // suficiente a propósito. Por eso se avisa DESPUÉS si el stock quedó en
            // negativo (incluida una carrera con otra venta del mismo producto, que
            // ningún chequeo previo a la transacción puede detectar).
            int stockResultante = productoDAO.getStockActual(d.getProducto().getId(), em);
            if (stockResultante < 0) {
                advertencias.append(advertencias.length() > 0 ? "\n" : "")
                    .append("• ").append(d.getProducto().getNombre())
                    .append(": quedó en ").append(stockResultante);
            }
        } else {
            int filas = productoDAO.restarStockSiAlcanza(
                d.getProducto().getId(), d.getCantidad(), em);
            if (filas == 0) {
                // Otra operación vendió este producto entre la validación previa y
                // este punto y ya no alcanza. Se aborta la venta entera (el catch de
                // abajo hace rollback), con la misma regla de "no vender en negativo"
                // de validarStockSuficiente() pero evaluada en el momento que importa.
                throw new IllegalStateException(
                    "Stock insuficiente para '" + d.getProducto().getNombre() +
                    "': se vendió en otra operación mientras se procesaba esta venta.");
            }
        }
        registrarMovimientoStock(d.getProducto().getId(), TipoMovimientoStock.SALIDA, d.getCantidad(),
            stockAntesDeVender, "Venta " + venta.getNumeroVenta(), venta.getId(),
            ReferenciaTipo.VENTA, usuario, em);
    }

    /**
     * Cuenta corriente del cliente (si hay cliente), leída dentro de la transacción porque
     * se usa para el fiado y para el cobro de deuda previa.
     * Si se cobra deuda previa, comprueba que no sea mayor que la deuda real de ahora.
     */
    private CuentaCorriente leerCuentaCorrienteBloqueada(Venta venta, EntityManager em) {
        CuentaCorriente cc = null;
        if (venta.getCliente() != null) {
            cc = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
            // Bloqueada hasta el commit: su saldo se usa para el fiado y el cobro de deuda,
            // y un cobro hecho en otra ventana no puede colarse en el medio.
            if (cc != null) em.refresh(cc, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        BigDecimal deudaPrevia = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
        if (deudaPrevia.signum() > 0 && cc != null && deudaPrevia.compareTo(cc.getSaldoDeuda()) > 0)
            throw new IllegalStateException(
                "La deuda de " + venta.getClienteNombre() + " cambió: ahora es $"
                + com.kiosco.util.Formato.numero(cc.getSaldoDeuda())
                + ". Volvé a elegir el cliente para cobrar la deuda actual.");
        return cc;
    }

    /**
     * Cada pago se guarda y su medio decide el efecto (ver MedioPago): el efectivo entra a la
     * caja, el fiado suma deuda y la transferencia solo queda registrada.
     */
    private void registrarPagos(Venta venta, CuentaCorriente cc, Usuario usuarioGestionado,
                                EntityManager em) throws SQLException {
        for (Pago p : venta.getPagos()) {
            ventaPagoDAO.insert(p, venta, usuarioGestionado, em);

            if (MedioPago.afectaCaja(p.getFormaPago()))
                cajaService.asentar(TipoMovimientoCaja.VENTA_EFECTIVO, p.getMonto(),
                    "Venta #" + venta.getNumeroVenta(), venta.getId(), ReferenciaTipo.VENTA,
                    "cobrar", usuarioGestionado, em);
            if (MedioPago.generaDeuda(p.getFormaPago()))
                registrarMovimientoFiado(venta, p.getMonto(), cc, usuarioGestionado, em);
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
     *
     * @param ventaId id de la venta
     * @param usuario se usa como vendedor del ticket solo si la venta no tiene uno registrado
     * @throws SinPermisoException      si el usuario no tiene el permiso VENTAS_HISTORIAL
     * @throws IllegalArgumentException si no se indica la venta
     * @throws SQLException             si la venta no existe o falla la lectura.
     */
    public String generarTextoTicket(Integer ventaId, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver tickets de ventas.");
        if (ventaId == null) {
            throw new IllegalArgumentException("Seleccione una venta para ver el ticket.");
        }

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // JOIN FETCH: trae la venta con sus relaciones en una sola consulta, porque al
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

            List<VentaPago> pagosPersistidos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id = :id ORDER BY vp.id",
                    VentaPago.class)
                .setParameter("id", ventaId)
                .getResultList();

            // El ticket trabaja con objetos Pago: se convierten los pagos guardados.
            List<Pago> pagosTicket = new ArrayList<>();
            for (VentaPago vp : pagosPersistidos) {
                Pago pago = new Pago(vp.getFormaPago(), vp.getMonto());
                pago.setReferencia(vp.getReferencia());
                pago.setTipoTarjeta(vp.getTipoTarjeta());
                pago.setCuotas(vp.getCuotas());
                pago.setBanco(vp.getBanco());
                pago.setCuit(vp.getCuit());
                pago.setCbu(vp.getCbu());
                pagosTicket.add(pago);
            }
            venta.setPagos(pagosTicket);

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
    private void registrarMovimientoFiado(Venta v, BigDecimal monto,
                                          CuentaCorriente cc, Usuario u,
                                          EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cc, TipoMovimientoCC.DEUDA, monto, v,
            "Fiado en Venta #" + v.getNumeroVenta(), u, em);
    }

    /** Texto con que se registra en la cuenta corriente el cobro de deuda vieja hecho junto con una venta (lo sigue el número de venta). */
    /** Ver {@link TipoMovimientoCC#DESC_COBRO_DEUDA_PREVIA}: el texto vive allá, en un solo lugar. */
    private static final String DESCRIPCION_COBRO_DEUDA_PREVIA = TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA;

    /**
     * Registra el cobro de deuda previa incluido en la venta: resta ese importe del saldo
     * del cliente y deja un movimiento de cuenta corriente tipo PAGO con saldo antes y
     * después. Se hace dentro de la transacción del llamador.
     */
    private void registrarCobroDeudaVieja(Venta v, CuentaCorriente cc,
                                          Usuario u, EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cc, TipoMovimientoCC.PAGO, v.getDeudaPreviaAgregada(), v,
            DESCRIPCION_COBRO_DEUDA_PREVIA + v.getNumeroVenta(), u, em);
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
     * Renglones de una venta, en orden. Incluye {@code cantidad_devuelta} (cuántas unidades ya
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
     * <p>Reglas:</p>
     * <ul>
     *   <li>Solo se anula una venta cuyo turno de caja siga abierto: anular devuelve dinero
     *       (egreso de caja o baja de deuda) y eso solo puede imputarse a un turno abierto.
     *       Para ventas de turnos cerrados se usa la devolución de ítems.</li>
     *   <li>No se anula una venta que ya tiene ítems devueltos: sus pagos no reflejan lo ya
     *       reembolsado y se pagaría de más.</li>
     *   <li>Cada pago se revierte según su forma: el efectivo sale de la caja y el fiado
     *       baja la deuda del cliente. Se admite pago mixto.</li>
     *   <li>Si con la venta se cobró deuda vieja, esa deuda se restituye: el cobro viajó en el
     *       mismo pago que se devuelve entero.</li>
     *   <li>Se devuelve al stock solo lo que no se había devuelto antes.</li>
     * </ul>
     *
     * @param motivo texto libre que explica por qué se anula
     * @throws SinPermisoException      si el usuario no tiene el permiso VENTAS_ANULAR
     * @throws IllegalArgumentException si falta el id de la venta o el usuario, o la venta no existe
     * @throws IllegalStateException    si la venta ya estaba anulada, es de un turno cerrado o
     *                                  tiene ítems devueltos; se hace rollback y no cambia nada
     * @throws SQLException             si falla la base; se hace rollback y no cambia nada
     */
    public String anularVenta(Integer ventaId, Usuario usuario, String motivo) throws SQLException {
        if (ventaId == null || usuario == null) {
            throw new IllegalArgumentException("Datos insuficientes para anular la venta.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_ANULAR,
            "No tiene permiso para anular ventas.");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Venta venta = em.find(Venta.class, ventaId);
            validarQueSePuedaAnular(venta, ventaId);
            String resumen = revertirPagosDeLaVenta(venta, usuario, em);

            venta.setEstadoVenta(EstadoVenta.ANULADA);
            venta.setMotivoAnulacion(motivo);
            venta.setUsuarioAnulacion(em.getReference(Usuario.class, usuario.getId()));

            devolverStockDeLaVenta(venta, usuario, em);

            // Queda en la auditoría siempre que se anula, desde cualquier pantalla, y en la
            // misma transacción: si no se puede registrar, la anulación no se hace.
            auditoriaService.registrarAnulacionVenta(em, usuario, ventaId, motivo);

            em.getTransaction().commit();
            return resumen;
        } catch (IllegalArgumentException | IllegalStateException e) {
            // Regla de negocio (ya anulada, turno cerrado, ítems devueltos...): se deshace y
            // llega tal cual, para que la pantalla la muestre como aviso con su motivo.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al anular la venta: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Reglas para anular: la venta existe, no está anulada, su turno de caja sigue abierto y no
     * tiene ítems devueltos.
     *
     * @throws IllegalArgumentException si la venta no existe
     * @throws IllegalStateException    si no se cumple alguna de las otras reglas
     */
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

    private static void validarQueSePuedaAnular(Venta venta, Integer ventaId) {
        if (venta == null) throw new IllegalArgumentException("Venta no encontrada: " + ventaId);
        if (EstadoVenta.ANULADA.equals(venta.getEstadoVenta())) {
            throw new IllegalStateException("La venta ya está anulada.");
        }

        // REGLA: solo se puede anular una venta cuyo turno de caja siga ABIERTO (el único
        // turno abierto es el actual). Anular reembolsa el dinero (egreso en caja o baja
        // de deuda) y eso solo puede imputarse a un turno abierto. Para ventas de turnos
        // cerrados corresponde "Devolver".
        CajaTurno turnoVenta = venta.getCajaTurno();
        if (turnoVenta == null || !EstadoCaja.ABIERTO.equals(turnoVenta.getEstado())) {
            throw new IllegalStateException(
                "No se puede anular una venta de un turno de caja cerrado. " +
                "Para ventas de turnos cerrados, usá 'Devolver'.");
        }

        // Guarda anti doble reembolso: si la venta ya tiene ítems devueltos, sus pagos NO
        // reflejan lo ya reembolsado, así que revertirlos enteros pagaría de más. Se
        // bloquea; los ítems restantes se manejan con "Devolver".
        boolean tieneDevoluciones = venta.getDetalles().stream()
            .anyMatch(d -> d.getCantidadDevuelta() != null && d.getCantidadDevuelta() > 0);
        if (tieneDevoluciones) {
            throw new IllegalStateException(
                "No se puede anular una venta que ya tiene ítems devueltos. " +
                "Completá la devolución de los ítems restantes con 'Devolver'.");
        }
    }

    /**
     * Devuelve el dinero de cada pago de la venta y, si con ella se cobró deuda vieja, se la
     * vuelve a cargar al cliente.
     *
     * @return qué pasó con la plata, para que el cajero sepa qué devolver
     */
    private String revertirPagosDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        // Revertir el DINERO de cada pago (contempla pago mixto: efectivo + fiado), con el
        // mismo criterio que al cobrar: el medio de cada pago decide si toca caja o deuda.
        // Reutiliza las mismas primitivas que devolverItem.
        String desc = TipoMovimientoCC.DESC_ANULACION + venta.getNumeroVenta();
        BigDecimal aCuenta = BigDecimal.ZERO, aEfectivo = BigDecimal.ZERO, aTransferencia = BigDecimal.ZERO;
        for (VentaPago vp : venta.getVentaPagos()) {
            if (MedioPago.afectaCaja(vp.getFormaPago())) {
                reembolsarEfectivo(venta, vp.getMonto(), usuario, desc, ReferenciaTipo.ANULACION, em);
                aEfectivo = aEfectivo.add(vp.getMonto());
            } else if (MedioPago.generaDeuda(vp.getFormaPago())) {
                // Misma regla que la devolución: la deuda baja hasta lo que el cliente debe hoy.
                // Si ya pagó parte de ese fiado, esa parte se le devuelve en efectivo; antes se
                // perdía, porque la deuda no puede quedar negativa (diagnóstico, ensayo de la demo).
                CuentaCorriente cc = venta.getCliente() != null
                    ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
                BigDecimal saldo = cc != null && cc.getSaldoDeuda() != null ? cc.getSaldoDeuda() : BigDecimal.ZERO;
                BigDecimal bajaDeuda = vp.getMonto().min(saldo).max(BigDecimal.ZERO);
                BigDecimal yaPagado = vp.getMonto().subtract(bajaDeuda);
                if (bajaDeuda.signum() > 0) reembolsarFiado(venta, bajaDeuda, usuario, desc, em);
                if (yaPagado.signum() > 0)
                    reembolsarEfectivo(venta, yaPagado, usuario, desc + " (fiado que ya había pagado)",
                        ReferenciaTipo.ANULACION, em);
                aCuenta = aCuenta.add(bajaDeuda);
                aEfectivo = aEfectivo.add(yaPagado);
            } else {
                aTransferencia = aTransferencia.add(vp.getMonto());   // no pasa por la caja
            }
        }

        // El cobro de deuda vieja hecho con la venta viaja en el mismo pago: al devolver
        // todo el efectivo, esa deuda tiene que volver a la cuenta del cliente.
        BigDecimal deudaPrevia = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
        if (deudaPrevia.signum() > 0) {
            restaurarDeudaPrevia(venta, deudaPrevia, usuario, em);
        }
        return resumenDeReembolso("Venta anulada.", aCuenta, aEfectivo, aTransferencia);
    }

    /** Devuelve al stock las unidades vendidas que no se habían devuelto antes. */
    private void devolverStockDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        // Revertir SOLO el stock no devuelto previamente de cada ítem. La guarda de arriba
        // ya impide anular con devoluciones; el cálculo protege de sumar stock dos veces.
        for (VentaDetalle d : venta.getDetalles()) {
            int yaDevuelto = d.getCantidadDevuelta() != null ? d.getCantidadDevuelta() : 0;
            int aRevertir = d.getCantidad() - yaDevuelto;
            if (aRevertir > 0) {
                int stockAntes = productoDAO.getStockActual(d.getProducto().getId(), em);
                productoDAO.sumarStock(d.getProducto().getId(), aRevertir, em);
                registrarMovimientoStock(d.getProducto().getId(), TipoMovimientoStock.ENTRADA, aRevertir,
                    stockAntes, "Anulación venta " + venta.getNumeroVenta(), venta.getId(),
                    ReferenciaTipo.ANULACION, usuario, em);
            }
        }
    }

    /**
     * Reembolso en EFECTIVO: egreso de caja en el turno activo, por {@link CajaService#asentar}
     * (exige caja abierta y efectivo suficiente).
     * refTipo distingue el origen: "ANULACION" / "DEVOLUCION".
     * El movimiento queda vinculado a la venta y registra quién lo hizo.
     */
    private void reembolsarEfectivo(Venta v, BigDecimal monto, Usuario u, String descripcion,
                                    String refTipo, EntityManager em) {
        try {
            cajaService.asentar(TipoMovimientoCaja.EGRESO, monto, descripcion, v.getId(), refTipo,
                "devolver", u, em);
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
    private void reembolsarFiado(Venta v, BigDecimal monto, Usuario u, String descripcion,
                                 EntityManager em) {
        if (v.getCliente() == null) return;
        CuentaCorriente cc = cuentaCorrienteDAO.findByClienteId(v.getCliente().getId(), em);
        if (cc == null) return;
        cuentaCorrienteService.aplicarMovimiento(cc, TipoMovimientoCC.PAGO, monto, v, descripcion, u, em);
    }

    /**
     * Restituye la deuda vieja que se había cobrado junto con una venta que ahora se anula:
     * suma el monto al saldo del cliente y deja un movimiento DEUDA con el saldo antes y
     * después. Es la reversa de {@code registrarCobroDeudaVieja}.
     */
    private void restaurarDeudaPrevia(Venta v, BigDecimal monto, Usuario u, EntityManager em) {
        if (v.getCliente() == null) return;
        CuentaCorriente cc = cuentaCorrienteDAO.findByClienteId(v.getCliente().getId(), em);
        if (cc == null) return;
        cuentaCorrienteService.aplicarMovimiento(cc, TipoMovimientoCC.DEUDA, monto, v,
            "Anulación - restituye deuda previa - Venta #" + v.getNumeroVenta(), u, em);
    }

    /** Texto de los reembolsos por devolución (lo sigue el número de venta); sirve para sumar lo ya reembolsado. */
    /** Ver {@link TipoMovimientoCC#DESC_DEVOLUCION}: el texto vive allá, en un solo lugar. */
    private static final String DESCRIPCION_DEVOLUCION_ITEM = TipoMovimientoCC.DESC_DEVOLUCION;

    /**
     * Devolución parcial de un ítem: revierte stock, marca cantidad_devuelta,
     * recalcula el total de la venta y reembolsa (primero a la CC lo fiado, el resto por caja).
     * Todo en una sola transacción JPA.
     *
     * <p>Reglas:</p>
     * <ul>
     *   <li>La cantidad debe ser mayor a cero y no superar lo que queda por devolver del ítem.</li>
     *   <li>No se devuelven ítems de una venta anulada (el stock ya se revirtió).</li>
     *   <li>El reembolso es lo que realmente se pagó por las unidades devueltas (precio con
     *       su descuento de línea y la parte proporcional del descuento general de la venta).
     *       Fiado primero: baja la deuda hasta lo fiado en esta venta que todavía no se
     *       reembolsó, sin dejarla negativa; el resto sale de la caja (si la venta fue en
     *       efectivo o fiado) y exige turno abierto (si no, se cancela todo).</li>
     *   <li>Sirve también para ventas de turnos ya cerrados, pero solo para quien puede anular
     *       (Encargado y Administrador); el Vendedor devuelve ventas del turno abierto.</li>
     * </ul>
     * Al terminar audita la acción {@code DEVOLUCION_ITEM}.
     *
     * @param ventaId          venta a la que pertenece el ítem
     * @param detalleId        renglón de la venta que se devuelve
     * @param cantidadADevolver unidades a devolver
     * @throws SinPermisoException      si el usuario no tiene el permiso DEVOLVER_VENTAS, o si la
     *                                  venta es de un turno cerrado y no tiene VENTAS_ANULAR
     * @throws IllegalArgumentException si la cantidad es inválida o el renglón no existe
     * @throws IllegalStateException    si la venta está anulada, la cantidad excede lo disponible
     *                                  o falta caja abierta para un reembolso en efectivo
     */
    public String devolverItem(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                             Usuario usuario) throws SQLException {
        if (cantidadADevolver == null || cantidadADevolver <= 0) {
            throw new IllegalArgumentException("La cantidad a devolver debe ser mayor a cero.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.DEVOLVER_VENTAS,
            "No tiene permiso para registrar devoluciones.");

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 1) Cargar el renglón y validar que se pueda devolver
            VentaDetalle detalle = validarRenglonADevolver(ventaId, detalleId, cantidadADevolver, em);
            exigirPuedeDevolverEsteTurno(detalle.getVenta(), usuario);

            // 2) y 3) Acumular lo devuelto y reponer el stock
            registrarDevueltoYReponerStock(detalle, cantidadADevolver, ventaId, usuario, em);

            // 4) Recalcular el total de la venta y lo que se reembolsa por las unidades devueltas
            Venta venta = em.find(Venta.class, ventaId);
            BigDecimal factor = factorDescuentoGeneral(venta);
            recalcularTotal(venta, factor, em);
            // Monto a reembolsar por las unidades devueltas: lo que realmente se pagó por ellas
            // (importe neto de la línea, con el descuento general repartido en proporción).
            BigDecimal montoDevuelto = importeNetoUnitario(detalle)
                .multiply(new BigDecimal(cantidadADevolver)).multiply(factor)
                .setScale(2, java.math.RoundingMode.HALF_UP);

            // 5) Reembolso: fiado primero, después efectivo y el resto por transferencia
            RepartoDevolucion reparto = repartirReembolso(venta, montoDevuelto, em);
            reembolsar(venta, reparto, usuario, em);
            BigDecimal aCuentaCorriente = reparto.aCuentaCorriente;
            BigDecimal aEfectivo = reparto.aEfectivo;
            BigDecimal aTransferencia = reparto.aTransferencia;

            // Auditoría en la misma transacción: devolución y registro quedan juntos o ninguno.
            auditoriaService.registrarEnLaTransaccion(em, usuario, AccionAuditoria.DEVOLUCION_ITEM, "venta_detalles",
                "Venta #" + venta.getNumeroVenta() + " | detalle " + detalleId +
                " | x" + cantidadADevolver + " | " + com.kiosco.util.Formato.moneda(montoDevuelto) +
                " (CC " + com.kiosco.util.Formato.moneda(aCuentaCorriente) + " | Efectivo " + com.kiosco.util.Formato.moneda(aEfectivo)
                + " | Transferencia " + com.kiosco.util.Formato.moneda(aTransferencia) + ")");

            em.getTransaction().commit();
            return resumenDeReembolso("Devolución registrada.", aCuentaCorriente, aEfectivo, aTransferencia);

        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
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
     * El renglón existe, es de esa venta, la venta no está anulada (anularVenta ya revirtió el
     * stock de todos sus ítems, así que devolver además lo sumaría dos veces) y se pide devolver
     * como mucho lo que todavía queda sin devolver.
     */
    private VentaDetalle validarRenglonADevolver(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                                                 EntityManager em) {
        VentaDetalle detalle = em.find(VentaDetalle.class, detalleId);
        if (detalle == null) throw new IllegalArgumentException("Detalle no encontrado: " + detalleId);

        Venta ventaDelDetalle = detalle.getVenta();
        if (ventaDelDetalle == null || !ventaDelDetalle.getId().equals(ventaId))
            throw new IllegalArgumentException("El renglón " + detalleId + " no pertenece a la venta " + ventaId + ".");
        if (ventaDelDetalle != null && EstadoVenta.ANULADA.equals(ventaDelDetalle.getEstadoVenta())) {
            throw new IllegalStateException(
                "Esta venta ya está anulada — no se pueden devolver ítems de una venta anulada.");
        }

        if (cantidadADevolver > detalle.getCantidadDisponible()) {
            throw new IllegalStateException(
                "No se puede devolver " + cantidadADevolver +
                ": disponible " + detalle.getCantidadDisponible() + ".");
        }
        return detalle;
    }

    /** Suma lo devuelto al renglón, repone el stock y lo deja en Movimientos de Stock (ENTRADA). */
    private void registrarDevueltoYReponerStock(VentaDetalle detalle, int cantidadADevolver, Integer ventaId,
                                                Usuario usuario, EntityManager em) {
        Venta ventaDelDetalle = detalle.getVenta();
        int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
        detalle.setCantidadDevuelta(yaDevuelto + cantidadADevolver);

        int stockAntes = productoDAO.getStockActual(detalle.getProducto().getId(), em);
        productoDAO.sumarStock(detalle.getProducto().getId(), cantidadADevolver, em);
        registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.ENTRADA, cantidadADevolver,
            stockAntes, "Devolución venta " + ventaDelDetalle.getNumeroVenta(), ventaId,
            ReferenciaTipo.DEVOLUCION, usuario, em);
    }

    /**
     * Recalcular total_venta = Σ(importe neto de lo que queda) × factor de descuento
     * + deudaPrevia (clamp ≥ 0). El importe neto de cada línea ya tiene su
     * descuento porcentual; el descuento general de la venta se reparte en
     * proporción (factor), así lo reembolsado coincide con lo realmente cobrado.
     */
    private void recalcularTotal(Venta venta, BigDecimal factor, EntityManager em) {
        BigDecimal nuevoSubtotal = BigDecimal.ZERO;
        for (VentaDetalle d : venta.getDetalles()) {
            nuevoSubtotal = nuevoSubtotal.add(
                importeNetoUnitario(d).multiply(new BigDecimal(d.getCantidadDisponible())));
        }
        // La deuda previa cobrada con la venta no se guarda en la venta (es transitoria): se
        // reconstruye desde el movimiento PAGO que quedó en la cuenta corriente del cliente.
        BigDecimal deudaPrev = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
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
     * Reembolso, fiado primero: baja la deuda hasta lo que se fió en esta venta y
     * todavía no se reembolsó, sin dejarla negativa (si el cliente ya pagó, no hay
     * deuda que bajar). Lo que sobra sale en efectivo de la caja.
     */
    private RepartoDevolucion repartirReembolso(Venta venta, BigDecimal montoDevuelto, EntityManager em) {
        BigDecimal fiadoVenta = BigDecimal.ZERO;
        BigDecimal efectivoVenta = BigDecimal.ZERO;
        for (VentaPago vp : venta.getVentaPagos()) {
            if (MedioPago.generaDeuda(vp.getFormaPago())) fiadoVenta = fiadoVenta.add(vp.getMonto());
            if (MedioPago.afectaCaja(vp.getFormaPago())) efectivoVenta = efectivoVenta.add(vp.getMonto());
        }
        BigDecimal fiadoYaReembolsado = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_DEVOLUCION_ITEM, em);
        BigDecimal aCuentaCorriente = BigDecimal.ZERO;
        CuentaCorriente cc = venta.getCliente() != null
            ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
        if (fiadoVenta.signum() > 0 && cc != null) {
            BigDecimal saldo = cc.getSaldoDeuda() != null ? cc.getSaldoDeuda() : BigDecimal.ZERO;
            aCuentaCorriente = montoDevuelto.min(fiadoVenta.subtract(fiadoYaReembolsado)).min(saldo)
                .max(BigDecimal.ZERO);
        }
        // Lo que no se pudo bajar de la deuda sale en efectivo, pero solo hasta lo que el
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
        BigDecimal aTransferencia = montoDevuelto.subtract(aCuentaCorriente).subtract(aEfectivo);
        return new RepartoDevolucion(aCuentaCorriente, aEfectivo, aTransferencia);
    }

    /** Hace el reembolso: baja la deuda del fiado y, si corresponde, saca el efectivo de la caja. */
    private void reembolsar(Venta venta, RepartoDevolucion reparto, Usuario usuario, EntityManager em)
            throws SQLException {
        // Reutiliza las mismas primitivas que anularVenta (misma lógica de reversión).
        String descDev = DESCRIPCION_DEVOLUCION_ITEM + venta.getNumeroVenta();
        if (reparto.aCuentaCorriente.signum() > 0) {
            // No necesita turno abierto: funciona también para ventas de turnos ya cerrados.
            reembolsarFiado(venta, reparto.aCuentaCorriente, usuario, descDev, em);
        }
        if (reparto.aEfectivo.signum() > 0) {
            // Efectivo: hay que sacar plata del cajón, así que requiere una caja abierta.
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
    private static BigDecimal importeNetoUnitario(VentaDetalle d) {
        BigDecimal subtotal = d.getSubtotal() != null
            ? d.getSubtotal()
            : d.getPrecioUnitario().multiply(new BigDecimal(d.getCantidad()));
        return subtotal.divide(new BigDecimal(d.getCantidad()), 10, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Fracción que se cobró de lo que sumaban las líneas: 1 si la venta no tuvo descuento
     * general; 0,9 si se descontó el 10 % del subtotal. Sirve para devolver solo lo que se
     * pagó realmente cuando la venta tuvo descuento.
     */
    private static BigDecimal factorDescuentoGeneral(Venta venta) {
        BigDecimal descuento = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
        BigDecimal sumaLineas = BigDecimal.ZERO;
        for (VentaDetalle d : venta.getDetalles()) {
            BigDecimal neto = importeNetoUnitario(d).multiply(new BigDecimal(d.getCantidad()));
            sumaLineas = sumaLineas.add(neto);
        }
        if (descuento.signum() <= 0 || sumaLineas.signum() <= 0) return BigDecimal.ONE;
        if (descuento.compareTo(sumaLineas) > 0) descuento = sumaLineas;
        return BigDecimal.ONE.subtract(descuento.divide(sumaLineas, 10, java.math.RoundingMode.HALF_UP));
    }

}
