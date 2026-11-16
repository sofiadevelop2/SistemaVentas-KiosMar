package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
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
import com.kiosco.infra.HibernateUtil;

/**
 * Reglas de negocio de la cuenta corriente (CC) de clientes, es decir el fiado: saldo,
 * límite de crédito, deudas y pagos. Cada movimiento actualiza en una misma transacción
 * JPA (API estándar de persistencia) el saldo de la cuenta y su historial, e impacta en
 * caja si el pago es en efectivo. Las escrituras exigen el permiso
 * CUENTAS_CORRIENTES_GESTION y se registran en AuditoriaService.
 * <p>
 * Cómo funciona el fiado: un cliente con cuenta corriente puede llevarse mercadería sin pagar
 * en el momento. Cada compra a cuenta suma deuda y cada cobro la resta, y la cuenta guarda
 * el saldo actual ({@code saldo_deuda}).
 * <ul>
 *   <li>Cada cambio de saldo deja un movimiento ({@code CcMovimiento}) con el saldo anterior y el
 *       nuevo, de modo que se puede reconstruir la historia de la cuenta.</li>
 *   <li>Una deuda nueva no puede superar el límite de crédito de la cuenta (si el límite es 0 o
 *       está vacío, no hay tope).</li>
 *   <li>Un cobro en efectivo suma un INGRESO al turno de caja abierto; con otras formas de pago
 *       (tarjeta, transferencia) no se toca la caja porque no entra plata al cajón.</li>
 * </ul>
 * Las lecturas no exigen permiso (ver {@link #exigirGestionCC}). Todos los importes son
 * {@code BigDecimal}, para no acumular errores de redondeo con los centavos.
 */
public class CuentaCorrienteService {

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
     * trabajo. Lo que se restringe es ajustar el límite y dar de baja cuentas; cobrar pide
     * CAJA_MOVIMIENTOS (ver {@link #registrarPagoDeuda}).
     */
    private void exigirGestionCC(Usuario usuario, String accion) {
        usuarioService.exigirPermiso(usuario, Permisos.CUENTAS_CORRIENTES_GESTION,
            "No tiene permiso para " + accion + ".");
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

    /** @return las cuentas que tienen deuda pendiente. */
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        return ccDAO.findConDeuda();
    }

    /**
     * Registra un pago de deuda (CC + Historial + Caja si es efectivo) en una
     * única transacción JPA.
     * <p>
     * Pasos: 1) verificar el permiso y validar el monto (mayor a cero, hasta 2 decimales y dentro
     * del máximo), 2) en una transacción: verificar que el monto no supere la deuda actual, bajar el
     * saldo de la cuenta y guardar el movimiento PAGO,
     * 3) si la forma de pago es EFECTIVO, registrar un INGRESO en el turno de caja abierto (si no hay
     * caja abierta se lanza un error y se deshace todo, incluido el pago), 4) confirmar y auditar.
     * <p>
     * Se guarda todo junto para que el saldo del cliente y el efectivo del cajón siempre
     * coincidan: no puede quedar el cobro anotado sin su ingreso de caja ni al revés.
     *
     * @param formaPago forma en que el cliente pagó (EFECTIVO, débito, transferencia, etc.); solo EFECTIVO afecta la caja
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_MOVIMIENTOS
     * @throws IllegalArgumentException si el monto es inválido, la cuenta no existe o el monto supera la deuda
     * @throws IllegalStateException si el pago es en efectivo y la caja está cerrada
     */
    public void registrarPagoDeuda(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws SQLException {
        // Cobrar fiado es un movimiento de caja de todos los días: lo hace quien atiende la caja,
        // también el Vendedor. Es el mismo permiso que pide el punto de venta para cobrar deuda
        // vieja junto con una venta (decisión de Sofia, diagnóstico R2-05). Fijar el límite de
        // crédito sigue pidiendo CUENTAS_CORRIENTES_GESTION.
        usuarioService.exigirPermiso(usuario, Permisos.CAJA_MOVIMIENTOS,
            "No tiene permiso para cobrar deuda de cuenta corriente.");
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
                    "El monto (" + com.kiosco.util.Formato.moneda(monto) + ") supera la deuda actual (" + com.kiosco.util.Formato.moneda(cc.getSaldoDeuda()) + ").");

            // Se baja la deuda y se deja el movimiento PAGO.
            aplicarMovimiento(cc, TipoMovimientoCC.PAGO, monto, null,
                "Pago de Deuda (" + com.kiosco.constants.FormaPago.etiqueta(formaPago) + ")", u, em);

            em.getTransaction().commit();

            auditoriaService.registrarAccion(usuario, AccionAuditoria.CC_PAGO, "cc_movimientos",
                "CC #" + ccId + " | Monto: " + com.kiosco.util.Formato.moneda(monto) + " | Forma: " + formaPago);

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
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

        // Se lee el límite de antes, para que Logs diga "de cuánto a cuánto" (igual que las ediciones).
        String cliente;
        BigDecimal limiteAnterior;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId);
            if (cc == null) throw new IllegalArgumentException("Cuenta Corriente no encontrada ID: " + ccId);
            cliente = cc.toString();
            limiteAnterior = cc.getLimiteCredito();
        } finally {
            em.close();
        }

        ccDAO.actualizarLimite(ccId, nuevoLimite);

        auditoriaService.registrarAccion(usuario, AccionAuditoria.UPDATE_LIMITE_CC, "cuentas_corrientes",
            "Cliente: " + cliente + " | Límite: " + textoDeLimite(limiteAnterior) + " → " + textoDeLimite(nuevoLimite));

    }

    /** El límite como se lee en Logs: cero (o vacío) es "Sin tope". */
    private static String textoDeLimite(BigDecimal limite) {
        if (limite == null || limite.signum() == 0) return "Sin tope";
        return com.kiosco.util.Formato.moneda(limite);
    }

    /**
     * Único lugar que cambia el saldo de una cuenta corriente: el fiado y el cobro de deuda
     * vieja de una venta, sus reversas al anular o devolver, y el cobro de deuda desde Cuentas Corrientes.
     * Corre dentro de la transacción de quien llama.
     * <ul>
     *   <li>Bloquea la cuenta hasta el commit y parte de su saldo actual en la base: dos
     *       operaciones simultáneas sobre el mismo cliente no se pisan.</li>
     *   <li>DEUDA (o COMPRA) suma; PAGO resta. El saldo nunca queda negativo.</li>
     *   <li>Actualiza el vencimiento (empieza al nacer la deuda, se borra al saldarla).</li>
     *   <li>Deja el movimiento con el saldo antes y después.</li>
     * </ul>
     *
     * @param venta venta que lo origina, o null (cobro o cargo manual)
     * @return el movimiento guardado
     * <p>Sin {@code public} a propósito: mueve dinero o deuda sin pedir permiso, así que solo
     * lo pueden llamar los services de este paquete, que ya exigieron el permiso de su operación.</p>
     */
    CcMovimiento aplicarMovimiento(CuentaCorriente cc, String tipo, BigDecimal monto, Venta venta,
                                   String descripcion, Usuario usuario, EntityManager em) {
        boolean esDeuda = TipoMovimientoCC.DEUDA.equals(tipo) || TipoMovimientoCC.COMPRA.equals(tipo);
        em.flush(); // que el refresh no descarte cambios todavía no enviados de esta transacción
        em.refresh(cc, LockModeType.PESSIMISTIC_WRITE);

        BigDecimal saldoAnterior = cc.getSaldoDeuda();
        BigDecimal saldoNuevo = (esDeuda ? saldoAnterior.add(monto) : saldoAnterior.subtract(monto))
            .max(BigDecimal.ZERO);
        cc.setSaldoDeuda(saldoNuevo);
        cc.actualizarVencimiento(saldoAnterior, diasPlazoFiado());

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
