package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

import com.kiosco.dao.CajaMovimientoDAO;
import com.kiosco.dao.CcMovimientoDAO;
import com.kiosco.dao.CuentaCorrienteDAO;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.CcMovimiento;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.util.HibernateUtil;

public class CuentaCorrienteService {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(CuentaCorrienteService.class);

    private final CuentaCorrienteDAO ccDAO;
    private final CcMovimientoDAO movDAO;
    private final CajaMovimientoDAO cajaMovimientoDAO;
    private final CajaService cajaService;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;
    private final ConfiguracionService configuracionService;

    public CuentaCorrienteService() {
        this.ccDAO = new CuentaCorrienteDAO();
        this.movDAO = new CcMovimientoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.cajaService = new CajaService();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        // Sin ciclo: ConfiguracionService solo construye UsuarioService, que no
        // vuelve acá. Ver el ciclo que hubo entre Services al agregar permisos.
        this.configuracionService = new ConfiguracionService();
    }

    /**
     * Exige CUENTAS_CORRIENTES_GESTION para las ESCRITURAS de cuenta corriente.
     *
     * Las lecturas (findAll, findById, findByClienteId, getMovimientos, findConDeuda)
     * NO se validan a propósito: el POS consulta la cuenta del cliente para vender
     * fiado (VentaPresenter:163) y gatearlas dejaría a Vendedor sin poder fiar, que es
     * justamente parte de su trabajo. Lo que se restringe es cobrar, ajustar el límite
     * y dar de baja cuentas.
     */
    private void exigirGestionCC(Usuario usuario, String accion) {
        if (!usuarioService.hasPermission(usuario, Permisos.CUENTAS_CORRIENTES_GESTION)) {
            throw new SinPermisoException(Permisos.CUENTAS_CORRIENTES_GESTION,
                "No tiene permiso para " + accion + ".");
        }
    }

    public List<CuentaCorriente> findAll() throws SQLException {
        return ccDAO.findAll();
    }

    /** Historial de movimientos de una cuenta corriente (pass-through al DAO). */
    public List<CcMovimiento> getMovimientos(Integer ccId) throws SQLException {
        return movDAO.findByCuentaCorriente(ccId);
    }

    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        return ccDAO.findByClienteId(clienteId);
    }

    public void saveConfiguracion(CuentaCorriente cc) throws SQLException {
        ccDAO.update(cc);
    }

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
     * Resume la deuda de clientes que pasó el plazo de fiado.
     *
     * Vencida = la cuenta lleva más de {@code dias_plazo_fiado} días sin quedar
     * saldada. La antigüedad NO se cuenta desde el último movimiento (un pago
     * parcial la rejuvenecería) sino desde que arrancó la racha de deuda actual.
     *
     * El día número {@code diasPlazo} todavía está a tiempo: vence al pasarlo.
     */
    public ResumenVencidas resumenVencidas() throws SQLException {
        int diasPlazo = configuracionService.getInt(
            ConfiguracionService.DIAS_PLAZO_FIADO,
            ConfiguracionService.DIAS_PLAZO_FIADO_DEFAULT);

        java.time.LocalDate hoy = java.time.LocalDate.now();
        int cantidad = 0;
        int sinOrigen = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<Integer> idsSinOrigen = new java.util.ArrayList<>();

        for (CuentaCorrienteDAO.DeudaVigente d : ccDAO.findDeudasVigentes()) {
            if (!d.tieneOrigen()) {
                sinOrigen++;
                idsSinOrigen.add(d.ccId);
                continue;
            }
            long dias = java.time.temporal.ChronoUnit.DAYS.between(
                d.inicio.toLocalDate(), hoy);
            if (dias > diasPlazo) {
                cantidad++;
                total = total.add(d.saldo != null ? d.saldo : BigDecimal.ZERO);
            }
        }

        if (sinOrigen > 0) {
            // Solo los ids: el monto y el nombre del cliente juntos no van al log.
            log.warn("Cuentas con saldo y sin fecha de origen, excluidas del resumen "
                   + "de vencidas: {} (ids {})", sinOrigen, idsSinOrigen);
        }

        return new ResumenVencidas(cantidad, total, sinOrigen, diasPlazo);
    }

    public void save(CuentaCorriente cuenta) throws SQLException {
        validateCuenta(cuenta);
        ccDAO.save(cuenta);
    }

    public void update(CuentaCorriente cuenta) throws SQLException {
        validateCuenta(cuenta);
        ccDAO.update(cuenta);
    }

    public void actualizarSaldo(Integer id, BigDecimal monto) throws SQLException {
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) return;
        ccDAO.actualizarSaldo(id, monto);
    }

    /**
     * Elimina una cuenta corriente si no tiene saldo pendiente ni historial.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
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
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     */
    public void registrarMovimiento(
            Integer ccId,
            BigDecimal monto,
            String tipoMovimiento,
            Integer ventaId,
            String descripcion,
            Usuario usuario) throws Exception {

        exigirGestionCC(usuario, "registrar movimientos en cuenta corriente");

        // Validación previa fuera de transacción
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

            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId);
            Usuario u = em.merge(usuario);

            BigDecimal saldoAnterior = cc.getSaldoDeuda();
            BigDecimal saldoNuevo = esDeuda ? saldoAnterior.add(monto) : saldoAnterior.subtract(monto);
            if (saldoNuevo.compareTo(BigDecimal.ZERO) < 0) saldoNuevo = BigDecimal.ZERO;

            CcMovimiento ccm = new CcMovimiento();
            ccm.setCuentaCorriente(cc);
            if (ventaId != null) ccm.setVenta(em.getReference(Venta.class, ventaId));
            ccm.setTipoMovimiento(tipoMovimiento);
            ccm.setMonto(monto);
            ccm.setSaldoAnterior(saldoAnterior);
            ccm.setSaldoNuevo(saldoNuevo);
            ccm.setDescripcion(descripcion);
            ccm.setUsuario(u);
            movDAO.save(ccm, em);

            // saldo real + espejo deuda_total (entidades gestionadas → dirty checking)
            cc.setSaldoDeuda(saldoNuevo);
            cc.getCliente().setDeudaTotal(saldoNuevo);
            if (esDeuda) cc.setFechaUltimaCompra(java.time.LocalDateTime.now());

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
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     */
    public void registrarPagoDeuda(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws Exception {
        exigirGestionCC(usuario, "cobrar deuda de cuenta corriente");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto debe ser mayor a cero.");

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId);
            if (cc == null) throw new IllegalArgumentException("Cuenta Corriente no encontrada ID: " + ccId);

            if (monto.compareTo(cc.getSaldoDeuda()) > 0)
                throw new IllegalArgumentException(
                    "El monto ($" + monto + ") supera la deuda actual ($" + cc.getSaldoDeuda() + ").");

            Usuario u = em.merge(usuario);

            BigDecimal saldoAnterior = cc.getSaldoDeuda();
            BigDecimal saldoNuevo = saldoAnterior.subtract(monto);
            if (saldoNuevo.compareTo(BigDecimal.ZERO) < 0) saldoNuevo = BigDecimal.ZERO;

            CcMovimiento ccm = new CcMovimiento();
            ccm.setCuentaCorriente(cc);
            ccm.setTipoMovimiento(TipoMovimientoCC.PAGO);
            ccm.setMonto(monto);
            ccm.setSaldoAnterior(saldoAnterior);
            ccm.setSaldoNuevo(saldoNuevo);
            ccm.setDescripcion("Pago de Deuda (" + formaPago + ")");
            ccm.setUsuario(u);
            movDAO.save(ccm, em);

            cc.setSaldoDeuda(saldoNuevo);
            cc.getCliente().setDeudaTotal(saldoNuevo);

            // Si es efectivo, impacta en caja (ingreso)
            if (FormaPago.EFECTIVO.equals(formaPago)) {
                CajaTurno turno = cajaService.getTurnoActivo();
                if (turno == null) throw new IllegalStateException("Caja cerrada. No se puede recibir efectivo.");
                CajaTurno turnoGest = em.merge(turno);

                CajaMovimiento cm = new CajaMovimiento();
                cm.setCajaTurno(turnoGest);
                cm.setCajaTurnoId(turnoGest.getId());
                cm.setTipoMovimiento(TipoMovimientoCaja.INGRESO);
                cm.setMonto(monto);
                cm.setDescripcion("Cobro a " + cc.getCliente().getNombreCompleto());
                cm.setUsuario(u);
                cm.setReferenciaId(ccId);
                cm.setReferenciaTipo(ReferenciaTipo.CUENTA_CORRIENTE);
                cajaMovimientoDAO.save(cm, em);
            }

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

    // Unificado con registrarPagoDeuda.
    public void registrarPago(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws Exception {
        registrarPagoDeuda(ccId, monto, formaPago, usuario);
    }

    private void validateCuenta(CuentaCorriente cuenta) {
        if (cuenta.getCliente() == null || cuenta.getCliente().getId() == null) {
            throw new IllegalArgumentException("La cuenta debe estar asociada a un Cliente válido.");
        }
        if (cuenta.getLimiteCredito() == null || cuenta.getLimiteCredito().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El límite de crédito no puede ser negativo.");
        }
    }

    /**
     * Actualiza el límite de crédito de una cuenta.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_CORRIENTES_GESTION
     */
    public void actualizarConfiguracion(Integer ccId, BigDecimal nuevoLimite, Usuario usuario) throws SQLException {
        exigirGestionCC(usuario, "modificar el límite de crédito");
        if (nuevoLimite == null || nuevoLimite.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El límite de crédito no puede ser negativo.");
        }

        ccDAO.actualizarLimite(ccId, nuevoLimite);

        auditoriaService.registrarAccion(usuario, "UPDATE_LIMITE_CC", "cuentas_corrientes",
            "Nuevo límite: $" + nuevoLimite + " para CC ID: " + ccId);

    }
}
