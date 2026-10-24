package com.kiosco.service;

import com.kiosco.constants.MedioPago;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;

import com.kiosco.dao.CcMovimientoDAO;
import com.kiosco.dao.CuentaCorrienteDAO;
import com.kiosco.model.CcMovimiento;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.util.HibernateUtil;

/**
 * Reglas de negocio de la cuenta corriente (CC) de clientes, es decir el fiado: saldo,
 * límite de crédito, deudas y pagos. Cada movimiento actualiza en una misma transacción
 * JPA (API estándar de persistencia) el saldo de la cuenta y el espejo deuda_total del
 * cliente, e impacta en caja si el pago es en efectivo. Las escrituras exigen el permiso
 * CUENTAS_CORRIENTES_GESTION y se registran en AuditoriaService.
 * <p>
 * Cómo funciona el fiado: un cliente con cuenta corriente puede llevarse mercadería sin pagar
 * en el momento. Cada compra a cuenta suma deuda y cada cobro la resta, y la cuenta guarda
 * el saldo actual ({@code saldo_deuda}).
 * <ul>
 *   <li>Cada cambio de saldo deja un movimiento ({@code CcMovimiento}) con el saldo anterior y el
 *       nuevo, de modo que se puede reconstruir la historia de la cuenta.</li>
 *   <li>El saldo se copia también en {@code deuda_total} del cliente (un espejo, para mostrarlo
 *       sin consultar la cuenta). Se actualizan los dos en la misma transacción, así nunca difieren.</li>
 *   <li>Una deuda nueva no puede superar el límite de crédito de la cuenta (si el límite es 0 o
 *       está vacío, no hay tope).</li>
 *   <li>Un cobro en efectivo suma un INGRESO al turno de caja abierto; con otras formas de pago
 *       (tarjeta, transferencia) no se toca la caja porque no entra plata al cajón.</li>
 * </ul>
 * Las lecturas no exigen permiso (ver {@link #exigirGestionCC}). Todos los importes son
 * {@code BigDecimal}, para no acumular errores de redondeo con los centavos.
 */
public class CuentaCorrienteService {

    /** Registro técnico (logs) de la aplicación. */
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(CuentaCorrienteService.class);

    /** Acceso a las cuentas corrientes. */
    private final CuentaCorrienteDAO ccDAO;
    /** Acceso a los movimientos (deudas y pagos) de cada cuenta. */
    private final CcMovimientoDAO movDAO;
    /** Para obtener el turno de caja abierto. */
    private final CajaService cajaService;
    /** Deja constancia de cobros, deudas, límites y bajas. */
    private final AuditoriaService auditoriaService;
    /** Consulta de permisos del usuario. */
    private final UsuarioService usuarioService;
    /** Lee parámetros del sistema, como el plazo del fiado. */
    private final ConfiguracionService configuracionService;

    public CuentaCorrienteService() {
        this.ccDAO = new CuentaCorrienteDAO();
        this.movDAO = new CcMovimientoDAO();
        this.cajaService = new CajaService();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        // No hay ciclo de construcción: ConfiguracionService solo construye
        // UsuarioService, que no vuelve a CuentaCorrienteService.
        this.configuracionService = new ConfiguracionService();
    }

    /**
     * Exige CUENTAS_CORRIENTES_GESTION para las ESCRITURAS de cuenta corriente.
     *
     * Las lecturas (findAll, findById, findByClienteId, getMovimientos, findConDeuda)
     * NO se validan a propósito: el POS consulta la cuenta del cliente para vender
     * fiado, y bloquearlas dejaría a Vendedor sin poder fiar, que es parte de su
     * trabajo. Lo que se restringe es cobrar, ajustar el límite y dar de baja cuentas.
     */
    private void exigirGestionCC(Usuario usuario, String accion) {
        if (!usuarioService.hasPermission(usuario, Permisos.CUENTAS_CORRIENTES_GESTION)) {
            throw new SinPermisoException(Permisos.CUENTAS_CORRIENTES_GESTION,
                "No tiene permiso para " + accion + ".");
        }
    }

    /** @return todas las cuentas corrientes. */
    public List<CuentaCorriente> findAll() throws SQLException {
        return ccDAO.findAll();
    }

    /** Historial de movimientos de una cuenta corriente (pass-through al DAO). */
    public List<CcMovimiento> getMovimientos(Integer ccId) throws SQLException {
        return movDAO.findByCuentaCorriente(ccId);
    }

    /** @return la cuenta corriente de un cliente, o null si el cliente no tiene. */
    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        return ccDAO.findByClienteId(clienteId);
    }

    /**
     * Busca cuentas por datos del cliente (el criterio lo define el DAO). Con filtro vacío o
     * null devuelve todas las cuentas.
     */
    public List<CuentaCorriente> findByCliente(String filtro) throws SQLException {
        if (filtro == null || filtro.trim().isEmpty()) {
            return findAll();
        }
        return ccDAO.findByCliente(filtro);
    }

    /**
     * @return la cuenta, o null si no existe ese id.
     */
    public CuentaCorriente findById(Integer id) throws SQLException {
        return ccDAO.findById(id);
    }

    /** @return las cuentas que tienen deuda pendiente. */
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        return ccDAO.findConDeuda();
    }

    /**
     * Cuánta plata por cobrar está vencida, y cuánta no se puede clasificar.
     *
     * Tres números y no dos, a propósito. Una cuenta con saldo pero sin fecha de
     * origen (ver {@link CuentaCorrienteDAO#findDeudasVigentes()}) no es "vencida"
     * ni "al día", y meterla a la fuerza en cualquiera de las dos daría una cifra
     * que no coincide con lo que la cuenta corriente dice que se debe. Queda
     * afuera de {@code cantidad} y de {@code total}, pero contada en
     * {@code sinOrigen} —y logueada— para que la diferencia sea visible en vez de
     * silenciosa.
     * <p>
     * Esta clase solo agrupa los cuatro valores del resumen; en esta clase de servicio no hay un
     * método que la construya.
     */
    public static class ResumenVencidas {
        /** Cuentas cuya deuda superó el plazo. */
        public final int cantidad;
        /** Suma de esas deudas. */
        public final BigDecimal total;
        /** Cuentas con saldo que no se pudieron clasificar: NO están en las de arriba. */
        public final int sinOrigen;
        /** El plazo con el que se calculó, para poder mostrarlo ("vencidas +30 días"). */
        public final int diasPlazo;

        ResumenVencidas(int cantidad, BigDecimal total, int sinOrigen, int diasPlazo) {
            this.cantidad = cantidad;
            this.total = total;
            this.sinOrigen = sinOrigen;
            this.diasPlazo = diasPlazo;
        }
    }

    /**
     * Elimina una cuenta corriente si no tiene saldo pendiente ni historial.
     * Es un borrado definitivo: se bloquea si hay deuda o si existe cualquier movimiento, para no
     * perder el registro de lo que el cliente compró o pagó. Queda constancia en la auditoría.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     * @throws IllegalStateException si la cuenta tiene saldo pendiente o historial de movimientos
     */
    public void delete(Integer ccId, Usuario usuario) throws Exception {
        exigirGestionCC(usuario, "eliminar cuentas corrientes");
        if (ccDAO.tieneSaldoPendiente(ccId))
            throw new IllegalStateException(
                "No se puede eliminar: la cuenta tiene saldo pendiente.");

        if (ccDAO.tieneMovimientos(ccId))
            throw new IllegalStateException(
                "No se puede eliminar: la cuenta tiene historial de movimientos.");

        ccDAO.delete(ccId);

        auditoriaService.registrarAccion(usuario, "ELIMINAR_CC", "cuentas_corrientes",
            "CC ID: " + ccId);

    }

    /**
     * Valida el límite de crédito antes de permitir una deuda.
     * Un límite vacío o menor o igual a cero significa "sin tope" y siempre se permite. Si no,
     * se calcula el saldo que quedaría (deuda actual + monto nuevo) y se rechaza si supera el límite;
     * el mensaje informa cuánto crédito disponible queda y cuánto se pidió.
     * @throws IllegalStateException si se excedería el límite
     */
    private void validarLimiteCredito(CuentaCorriente cc, BigDecimal montoNuevo) {
        BigDecimal limiteCredito = cc.getLimiteCredito();

        if (limiteCredito == null || limiteCredito.compareTo(BigDecimal.ZERO) <= 0)
            return;

        BigDecimal saldoProyectado = cc.getSaldoDeuda().add(montoNuevo);

        if (saldoProyectado.compareTo(limiteCredito) > 0) {
            BigDecimal disponible = limiteCredito.subtract(cc.getSaldoDeuda());
            throw new IllegalStateException(
                "Límite de crédito insuficiente. " +
                "Disponible: $" + com.kiosco.util.Formato.numero(disponible) + " | " +
                "Solicitado: $" + com.kiosco.util.Formato.numero(montoNuevo));
        }
    }

    /**
     * Registra un movimiento (DEUDA o PAGO) en cuenta corriente.
     * Actualiza saldo (cuenta + cliente.deuda_total) de forma atómica (JPA).
     * <p>
     * DEUDA (y COMPRA, que se trata igual) suma al saldo; PAGO resta. El saldo nunca queda
     * negativo: si un pago superara la deuda, el saldo se deja en cero. Los datos del movimiento
     * guardan el saldo anterior y el nuevo. Este método NO toca la caja: para cobrar una deuda
     * en efectivo se usa {@link #registrarPagoDeuda}.
     * <p>
     * Pasos: 1) verificar el permiso, 2) validar fuera de la transacción (la cuenta existe y está
     * activa, el monto es mayor a cero, el tipo es válido y, si es deuda, no supera el límite),
     * 3) en una transacción guardar el movimiento y actualizar los saldos, 4) auditar.
     *
     * @param ccId           cuenta corriente afectada
     * @param tipoMovimiento DEUDA, COMPRA o PAGO (constantes de {@code TipoMovimientoCC})
     * @param ventaId        venta que origina el movimiento, o null si no viene de una venta
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     * @throws IllegalArgumentException si la cuenta no existe, el monto no es positivo o el tipo es inválido
     * @throws IllegalStateException si la cuenta está inactiva o la deuda superaría el límite de crédito
     */
    public void registrarMovimiento(
            Integer ccId,
            BigDecimal monto,
            String tipoMovimiento,
            Integer ventaId,
            String descripcion,
            Usuario usuario) throws Exception {

        exigirGestionCC(usuario, "registrar movimientos en cuenta corriente");

        // Validación previa, fuera de la transacción
        CuentaCorriente ccPrevio = ccDAO.findById(ccId);
        if (ccPrevio == null)
            throw new IllegalArgumentException("Cuenta corriente no encontrada.");
        if (!ccPrevio.isActiva())
            throw new IllegalStateException("La cuenta corriente está inactiva.");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto debe ser mayor a cero.");

        boolean esDeuda = TipoMovimientoCC.DEUDA.equals(tipoMovimiento)
                       || TipoMovimientoCC.COMPRA.equals(tipoMovimiento);
        if (esDeuda)
            validarLimiteCredito(ccPrevio, monto);
        else if (!TipoMovimientoCC.PAGO.equals(tipoMovimiento))
            throw new IllegalArgumentException("Tipo de movimiento inválido: " + tipoMovimiento);

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // Se vuelve a leer la cuenta dentro de la transacción: el valor de arriba solo servía para validar.
            // Bloqueada hasta el commit: el saldo se lee, se calcula y se reescribe, y otro cobro
            // o fiado simultáneo sobre la misma cuenta no puede perderse en el medio.
            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId, LockModeType.PESSIMISTIC_WRITE);
            Usuario u = em.find(Usuario.class, usuario.getId());

            aplicarMovimiento(cc, tipoMovimiento, monto,
                ventaId != null ? em.getReference(Venta.class, ventaId) : null, descripcion, u, em);

            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        String accion = esDeuda ? "CC_DEUDA" : "CC_PAGO";
        auditoriaService.registrarAccion(usuario, accion, "cc_movimientos",
            "CC #" + ccId + " | Monto: $" + monto);

    }

    /**
     * Registra un pago de deuda (CC + Historial + Caja si es efectivo) en una
     * única transacción JPA.
     * <p>
     * Pasos: 1) verificar el permiso y validar el monto (mayor a cero, hasta 2 decimales y dentro
     * del máximo), 2) en una transacción: verificar que el monto no supere la deuda actual, bajar el
     * saldo de la cuenta y el espejo {@code deuda_total} del cliente y guardar el movimiento PAGO,
     * 3) si la forma de pago es EFECTIVO, registrar un INGRESO en el turno de caja abierto (si no hay
     * caja abierta se lanza un error y se deshace todo, incluido el pago), 4) confirmar y auditar.
     * <p>
     * Se guarda todo junto para que el saldo del cliente y el efectivo del cajón siempre
     * coincidan: no puede quedar el cobro anotado sin su ingreso de caja ni al revés.
     *
     * @param formaPago forma en que el cliente pagó (EFECTIVO, débito, transferencia, etc.); solo EFECTIVO afecta la caja
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     * @throws IllegalArgumentException si el monto es inválido, la cuenta no existe o el monto supera la deuda
     * @throws IllegalStateException si el pago es en efectivo y la caja está cerrada
     */
    public void registrarPagoDeuda(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws Exception {
        exigirGestionCC(usuario, "cobrar deuda de cuenta corriente");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(monto, "El monto del pago", com.kiosco.util.Montos.MAXIMO);
        MedioPago medio = MedioPago.desdeCodigo(formaPago);
        if (medio == null || !MedioPago.paraCobrarDeuda().contains(medio))
            throw new IllegalArgumentException("Forma de pago no válida para cobrar una deuda: "
                + com.kiosco.constants.FormaPago.etiqueta(formaPago));
        formaPago = medio.getCodigo(); // se guarda siempre el código exacto

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId);
            if (cc == null) throw new IllegalArgumentException("Cuenta Corriente no encontrada ID: " + ccId);
            Usuario u = em.find(Usuario.class, usuario.getId());

            // Orden de bloqueo: primero la caja y después la cuenta, igual que en una venta
            // (VentaService bloquea el turno y después la cuenta). En el orden inverso, una venta
            // fiada y un cobro simultáneos al mismo cliente podían trabarse (deadlock). De paso,
            // "caja cerrada" se detecta antes de tocar la cuenta. Si es efectivo, entra a la caja
            // referido a la cuenta, para rastrear de dónde vino esa plata.
            if (MedioPago.afectaCaja(formaPago)) {
                cajaService.asentar(TipoMovimientoCaja.INGRESO, monto,
                    "Cobro a " + cc.getCliente().getNombreCompleto(), ccId,
                    ReferenciaTipo.CUENTA_CORRIENTE, "recibir efectivo", u, em);
            }

            // Bloqueada hasta el commit: el saldo se lee, se calcula y se reescribe, y otro cobro
            // o fiado simultáneo sobre la misma cuenta no puede perderse en el medio.
            em.refresh(cc, LockModeType.PESSIMISTIC_WRITE);
            if (monto.compareTo(cc.getSaldoDeuda()) > 0)
                throw new IllegalArgumentException(
                    "El monto ($" + monto + ") supera la deuda actual ($" + cc.getSaldoDeuda() + ").");

            // Se baja la deuda y se deja el movimiento PAGO.
            aplicarMovimiento(cc, TipoMovimientoCC.PAGO, monto, null,
                "Pago de Deuda (" + com.kiosco.constants.FormaPago.etiqueta(formaPago) + ")", u, em);

            em.getTransaction().commit();

            auditoriaService.registrarAccion(usuario, "CC_PAGO", "cc_movimientos",
                "CC #" + ccId + " | Monto: $" + monto + " | Forma: " + formaPago);

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    /** Mismo comportamiento que {@link #registrarPagoDeuda}; es un nombre alternativo para quien lo invoca. */
    public void registrarPago(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws Exception {
        registrarPagoDeuda(ccId, monto, formaPago, usuario);
    }

    /**
     * Actualiza el límite de crédito de una cuenta: el tope de deuda que se le permite al cliente.
     * Cero significa sin tope. Bajar el límite por debajo de la deuda actual no obliga al cliente a
     * pagar: solo impide nuevas deudas que lo superen.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     */
    public void actualizarConfiguracion(Integer ccId, BigDecimal nuevoLimite, Usuario usuario) throws SQLException {
        exigirGestionCC(usuario, "modificar el límite de crédito");
        if (nuevoLimite == null || nuevoLimite.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El límite de crédito no puede ser negativo.");
        }
        com.kiosco.util.Montos.validarEscalaYMaximo(nuevoLimite, "El límite de crédito", com.kiosco.util.Montos.MAXIMO);

        ccDAO.actualizarLimite(ccId, nuevoLimite);

        auditoriaService.registrarAccion(usuario, "UPDATE_LIMITE_CC", "cuentas_corrientes",
            "Nuevo límite: $" + nuevoLimite + " para CC ID: " + ccId);

    }

    /**
     * Único lugar que cambia el saldo de una cuenta corriente: el fiado y el cobro de deuda
     * vieja de una venta, sus reversas al anular o devolver, y los cobros y cargos manuales.
     * Corre dentro de la transacción de quien llama.
     * <ul>
     *   <li>Bloquea la cuenta hasta el commit y parte de su saldo actual en la base: dos
     *       operaciones simultáneas sobre el mismo cliente no se pisan.</li>
     *   <li>DEUDA (o COMPRA) suma; PAGO resta. El saldo nunca queda negativo.</li>
     *   <li>Actualiza el vencimiento (empieza al nacer la deuda, se borra al saldarla), el
     *       espejo {@code clientes.deuda_total} y, si es deuda, la fecha de última compra.</li>
     *   <li>Deja el movimiento con el saldo antes y después.</li>
     * </ul>
     *
     * @param venta venta que lo origina, o null (cobro o cargo manual)
     * @return el movimiento guardado
     */
    public CcMovimiento aplicarMovimiento(CuentaCorriente cc, String tipo, BigDecimal monto, Venta venta,
                                          String descripcion, Usuario usuario, EntityManager em) {
        boolean esDeuda = TipoMovimientoCC.DEUDA.equals(tipo) || TipoMovimientoCC.COMPRA.equals(tipo);
        em.flush(); // que el refresh no descarte cambios todavía no enviados de esta transacción
        em.refresh(cc, LockModeType.PESSIMISTIC_WRITE);

        BigDecimal saldoAnterior = cc.getSaldoDeuda();
        BigDecimal saldoNuevo = (esDeuda ? saldoAnterior.add(monto) : saldoAnterior.subtract(monto))
            .max(BigDecimal.ZERO);
        cc.setSaldoDeuda(saldoNuevo);
        cc.actualizarVencimiento(saldoAnterior, diasPlazoFiado());
        cc.getCliente().setDeudaTotal(saldoNuevo);
        if (esDeuda) cc.setFechaUltimaCompra(java.time.LocalDateTime.now());

        CcMovimiento ccm = new CcMovimiento();
        ccm.setCuentaCorriente(cc);
        ccm.setVenta(venta);
        ccm.setTipoMovimiento(tipo);
        ccm.setMonto(monto);
        ccm.setSaldoAnterior(saldoAnterior);
        ccm.setSaldoNuevo(saldoNuevo);
        ccm.setDescripcion(descripcion);
        ccm.setUsuario(usuario != null ? em.getReference(Usuario.class, usuario.getId()) : null);
        movDAO.save(ccm, em);
        return ccm;
    }

    /** Días de plazo de fiado de la configuración (30 si no está cargado). */
    private int diasPlazoFiado() {
        return Math.max(0, configuracionService.getInt(
            ConfiguracionService.DIAS_PLAZO_FIADO, ConfiguracionService.DIAS_PLAZO_FIADO_DEFAULT));
    }
}
