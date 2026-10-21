package com.kiosco.service;

import com.kiosco.constants.MedioPago;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;

import com.kiosco.dao.CajaMovimientoDAO;
import com.kiosco.dao.CompraDAO;
import com.kiosco.dao.CompraPagoDAO;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/**
 * Cuentas a pagar: lo que el kiosco le debe a sus proveedores por compras hechas a crédito.
 * Permite registrar pagos (parciales o totales) y anularlos.
 *
 * <p>Cómo funciona:</p>
 * <ul>
 *   <li>Cada operación exige el permiso {@code CUENTAS_PAGAR}; si falta, lanza
 *       {@code SinPermisoException}. El control está en el service y no en la pantalla
 *       para que valga desde cualquier lugar que lo invoque.</li>
 *   <li>Cada pago o anulación se hace en una única transacción JPA (un bloque de cambios
 *       que se guarda completo o no se guarda: ante cualquier error se hace rollback, es
 *       decir, se deshace todo). Así nunca queda un pago sin su movimiento de caja, ni al revés.</li>
 *   <li>Si el pago es en efectivo, sale plata real de la caja: se asienta un EGRESO en el
 *       turno abierto a través de {@code CajaService}. Si se anula, se asienta el INGRESO inverso.</li>
 *   <li>Colabora con {@code CompraDAO}, {@code CompraPagoDAO} y {@code CajaMovimientoDAO}
 *       (DAO: clase que lee y escribe una tabla) y con {@code UsuarioService} para los permisos.</li>
 * </ul>
 *
 * <p>IMPORTANTE: el pago NO modifica {@code compras.estado}. Ese estado es puramente
 * logístico (PENDIENTE/RECIBIDA/CANCELADA); el estado de PAGO se deriva de
 * {@code saldo_pendiente} (ver {@code Compra.getEstadoPago()}). El saldo pendiente es la
 * única fuente de verdad de la deuda a proveedores.</p>
 */
public class CuentaPagarService {

    /** Consultas de compras (deudas pendientes e historial). */
    private final CompraDAO compraDAO;
    /** Lectura de los pagos ya registrados de una compra. */
    private final CompraPagoDAO compraPagoDAO;
    /** Guarda los movimientos de caja dentro de la transacción del pago. */
    private final CajaMovimientoDAO cajaMovimientoDAO;
    /** Informa cuál es el turno de caja abierto, donde se asientan los pagos en efectivo. */
    private final CajaService cajaService;
    /** Verifica que el usuario tenga el permiso CUENTAS_PAGAR. */
    private final UsuarioService usuarioService;

    public CuentaPagarService() {
        this.compraDAO = new CompraDAO();
        this.compraPagoDAO = new CompraPagoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
    }

    /**
     * Compras a crédito con saldo pendiente mayor a cero (sin contar las canceladas).
     * El DAO las ordena por urgencia de vencimiento: primero las vencidas, luego las que
     * vencen en la semana y al final las que no tienen vencimiento.
     */
    public List<Compra> getComprasPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    /** Historial completo de compras, para ver también las ya saldadas. */
    public List<Compra> getAllCompras() throws SQLException {
        return compraDAO.findAll();
    }

    /** Pagos registrados de una compra, para mostrar su historial y poder anular alguno. */
    public List<CompraPago> getPagosDeCompra(Integer compraId) throws SQLException {
        return compraPagoDAO.findByCompra(compraId);
    }

    /**
     * Registra un pago (parcial o total) de una compra en una única transacción JPA.
     * Actualiza {@code saldo_pendiente} y, si es efectivo, asienta un EGRESO de caja.
     * NO toca el estado de la compra.
     *
     * <p>Validaciones: permiso, monto mayor a cero con hasta 2 decimales y dentro del
     * máximo, compra existente, y que el monto no supere la deuda pendiente (no se puede
     * pagar de más).</p>
     *
     * @param compraId   compra que se paga
     * @param monto      importe del pago, en {@code BigDecimal} para no perder centavos
     * @param formaPago  uno de {@link MedioPago#paraCompras()}: el efectivo se descuenta de la
     *                   caja; la transferencia / QR solo queda en el historial
     * @param referencia dato libre para identificar el pago (por ejemplo, nro. de transferencia)
     * @param usuario    quien registra el pago; queda guardado en el pago y en el movimiento de caja
     * @throws SinPermisoException      si el usuario no tiene el permiso CUENTAS_PAGAR
     * @throws IllegalArgumentException si el monto es inválido, la compra no existe o el pago excede la deuda
     * @throws IllegalStateException    si el pago es en efectivo y no hay un turno de caja abierto
     */
    public void registrarPago(Integer compraId, BigDecimal monto, String formaPago, String referencia, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CUENTAS_PAGAR)) {
            throw new SinPermisoException(Permisos.CUENTAS_PAGAR,
                "No tiene permiso para registrar pagos a proveedores.");
        }
        // 1) Validar el importe antes de abrir la transacción: no hace falta tocar la base para saber que no sirve.
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del pago debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(monto, "El monto del pago", com.kiosco.util.Montos.MAXIMO);
        CompraService.exigirMedioDeCompras(formaPago);

        // EntityManager: objeto de JPA que representa una "conversación" con la base;
        // se abre uno por operación y se cierra siempre en el finally.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 2) Buscar la compra y comprobar que el pago no supere lo que se debe.
            // Bloqueada hasta el commit: dos pagos simultáneos no pueden superar entre los dos el saldo.
            Compra compra = em.find(Compra.class, compraId, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (compra == null) throw new IllegalArgumentException("La compra no existe");

            BigDecimal saldo = compra.getSaldoPendiente();
            if (monto.compareTo(saldo) > 0)
                throw new IllegalArgumentException("El pago excede la deuda pendiente ($" + saldo + ")");

            // Se lee el usuario por id (no merge: pisaría datos que cambiaron desde el login).
            Usuario u = em.find(Usuario.class, usuario.getId());

            // 3) EGRESO de caja solo si sale dinero real (efectivo).
            // Si no hay caja abierta se lanza excepción y se deshace todo el pago.
            if (MedioPago.afectaCaja(formaPago)) {
                registrarMovimientoCaja(em, u, TipoMovimientoCaja.EGRESO, monto,
                    "Pago Prov. Fac: " + compra.getNumeroFactura(), compraId);
            }

            // 4) Registrar el pago en el historial
            CompraPago pago = new CompraPago();
            pago.setCompra(compra);
            pago.setFormaPago(formaPago);
            pago.setMonto(monto);
            pago.setReferencia(referencia);
            pago.setUsuario(u);
            em.persist(pago);

            // 5) Actualizar SOLO el saldo (el estado no se toca). El piso en cero es una
            // defensa extra: la validación de arriba ya impide que el saldo quede negativo.
            BigDecimal nuevoSaldo = saldo.subtract(monto);
            if (nuevoSaldo.compareTo(BigDecimal.ZERO) < 0) nuevoSaldo = BigDecimal.ZERO;
            compra.setSaldoPendiente(nuevoSaldo);

            // 6) Confirmar: recién acá se guardan juntos pago, saldo y movimiento de caja.
            em.getTransaction().commit();
        } catch (Exception e) {
            // Ante cualquier error se deshace todo y se re-lanza para que la pantalla lo muestre.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    /**
     * Anula un pago: devuelve el monto al saldo pendiente, hace un contra-asiento
     * (INGRESO) en caja si el pago había sido en efectivo, y borra el {@code CompraPago}.
     * Todo en una transacción JPA. NO toca el estado de la compra.
     *
     * <p>Se borra el pago en lugar de marcarlo como anulado; la huella de la anulación
     * queda en la caja, con la descripción "ANULACIÓN Pago Fac: ..." (solo si fue efectivo).</p>
     *
     * @param pagoId  pago a anular
     * @param usuario quien anula; se registra en el contra-asiento de caja
     * @throws SinPermisoException      si el usuario no tiene el permiso CUENTAS_PAGAR
     * @throws IllegalArgumentException si el pago no existe
     * @throws IllegalStateException    si el pago no tiene compra asociada, o si fue en
     *                                  efectivo y no hay turno de caja abierto
     */
    public void anularPago(Integer pagoId, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CUENTAS_PAGAR)) {
            throw new SinPermisoException(Permisos.CUENTAS_PAGAR,
                "No tiene permiso para anular pagos a proveedores.");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            CompraPago pago = em.find(CompraPago.class, pagoId);
            if (pago == null) throw new IllegalArgumentException("El pago con ID " + pagoId + " no existe.");

            // Un pago siempre debería tener compra; si no la tiene, los datos están inconsistentes.
            Compra compra = pago.getCompra();
            if (compra == null) throw new IllegalStateException("Inconsistencia: La compra asociada al pago no existe.");
            em.refresh(compra, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            // Una compra cancelada ya no se le debe al proveedor: anular uno de sus pagos le
            // volvería a poner deuda. Lo pagado lo reintegra el proveedor (ver cancelarCompra).
            if (com.kiosco.constants.EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()))
                throw new IllegalStateException("La compra está cancelada: sus pagos ya no se pueden anular.");

            Usuario u = em.find(Usuario.class, usuario.getId());

            // 1) Contra-asiento INGRESO si el pago original fue efectivo: la plata vuelve a la caja.
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                registrarMovimientoCaja(em, u, TipoMovimientoCaja.INGRESO, pago.getMonto(),
                    "ANULACIÓN Pago Fac: " + compra.getNumeroFactura(), compra.getId());
            }

            // 2) Revertir el saldo: la deuda vuelve a ser la de antes del pago (el estado no se toca).
            compra.setSaldoPendiente(compra.getSaldoPendiente().add(pago.getMonto()));

            // 3) Eliminar el pago del historial.
            em.remove(pago);

            // 4) Confirmar todo junto; si algo falló antes, el catch deshace los cambios.
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    /**
     * Registra un movimiento de caja dentro de la transacción del llamador (usa su mismo
     * {@code EntityManager}, por eso se guarda o se deshace junto con el pago).
     * Todo movimiento de caja, de ingreso o egreso, requiere un turno de caja abierto;
     * acá se resuelve el turno para cualquier dirección.
     * El movimiento queda vinculado a la compra ({@code ReferenciaTipo.COMPRA} + id) para
     * poder rastrear de qué compra salió o volvió la plata.
     *
     * @param tipo        {@code TipoMovimientoCaja.EGRESO} o {@code INGRESO}
     * @param descripcion texto que se ve en el detalle de caja
     * @throws IllegalStateException si no hay turno de caja abierto
     */
    private void registrarMovimientoCaja(EntityManager em, Usuario usuario, String tipo,
                                         BigDecimal monto, String descripcion, Integer compraId) throws SQLException {
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException("Caja cerrada. Abra caja para registrar el movimiento.");
        if (TipoMovimientoCaja.EGRESO.equals(tipo))
            cajaService.exigirEfectivoDisponible(turno, monto, "pagar");
        CajaTurno turnoGest = em.find(CajaTurno.class, turno.getId());

        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turnoGest);
        mov.setCajaTurnoId(turnoGest.getId());
        mov.setTipoMovimiento(tipo);
        mov.setMonto(monto);
        mov.setDescripcion(descripcion);
        mov.setUsuario(usuario);
        mov.setReferenciaId(compraId);
        mov.setReferenciaTipo(ReferenciaTipo.COMPRA);
        cajaMovimientoDAO.save(mov, em);
    }
}
