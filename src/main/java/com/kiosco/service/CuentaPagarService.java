package com.kiosco.service;

import com.kiosco.constants.FormaPago;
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
 * Pagos y anulaciones de pago de compras (cuentas a pagar) — JPA.
 *
 * IMPORTANTE: el pago NO toca compras.estado. El estado queda puramente
 * logístico (PENDIENTE/RECIBIDA/CANCELADA); el estado de PAGO se deriva de
 * saldo_pendiente (ver Compra.getEstadoPago()). El saldo pendiente es la única
 * fuente de verdad de la deuda a proveedores.
 */
public class CuentaPagarService {

    private final CompraDAO compraDAO;
    private final CompraPagoDAO compraPagoDAO;
    private final CajaMovimientoDAO cajaMovimientoDAO;
    private final CajaService cajaService;
    private final UsuarioService usuarioService;

    public CuentaPagarService() {
        this.compraDAO = new CompraDAO();
        this.compraPagoDAO = new CompraPagoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
    }

    public List<Compra> getComprasPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    public List<Compra> getAllCompras() throws SQLException {
        return compraDAO.findAll();
    }

    public List<CompraPago> getPagosDeCompra(Integer compraId) throws SQLException {
        return compraPagoDAO.findByCompra(compraId);
    }

    /**
     * Registra un pago (parcial o total) de una compra en una única transacción JPA.
     * Actualiza saldo_pendiente y, si es efectivo, un EGRESO de caja. NO toca estado.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_PAGAR
     */
    public void registrarPago(Integer compraId, BigDecimal monto, String formaPago, String referencia, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CUENTAS_PAGAR)) {
            throw new SinPermisoException(Permisos.CUENTAS_PAGAR,
                "No tiene permiso para registrar pagos a proveedores.");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Compra compra = em.find(Compra.class, compraId);
            if (compra == null) throw new IllegalArgumentException("La compra no existe");

            BigDecimal saldo = compra.getSaldoPendiente();
            if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("El monto del pago debe ser mayor a cero.");
            if (monto.compareTo(saldo) > 0)
                throw new IllegalArgumentException("El pago excede la deuda pendiente ($" + saldo + ")");

            Usuario u = em.merge(usuario);

            // EGRESO de caja solo si sale dinero real (efectivo)
            if (formaPago != null && FormaPago.EFECTIVO.equalsIgnoreCase(formaPago)) {
                registrarMovimientoCaja(em, u, TipoMovimientoCaja.EGRESO, monto,
                    "Pago Prov. Fac: " + compra.getNumeroFactura(), compraId);
            }

            // Registrar el pago en el historial
            CompraPago pago = new CompraPago();
            pago.setCompra(compra);
            pago.setFormaPago(formaPago);
            pago.setMonto(monto);
            pago.setReferencia(referencia);
            pago.setUsuario(u);
            em.persist(pago);

            // Actualizar SOLO el saldo (estado no se toca)
            BigDecimal nuevoSaldo = saldo.subtract(monto);
            if (nuevoSaldo.compareTo(BigDecimal.ZERO) < 0) nuevoSaldo = BigDecimal.ZERO;
            compra.setSaldoPendiente(nuevoSaldo);

            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    /**
     * Anula un pago: revierte el saldo (+monto), hace contra-asiento INGRESO en caja
     * si fue efectivo, y borra el CompraPago. Todo en una transacción JPA. NO toca estado.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CUENTAS_PAGAR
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

            Compra compra = pago.getCompra();
            if (compra == null) throw new IllegalStateException("Inconsistencia: La compra asociada al pago no existe.");

            Usuario u = em.merge(usuario);

            // Contra-asiento INGRESO si el pago original fue efectivo
            if (FormaPago.EFECTIVO.equalsIgnoreCase(pago.getFormaPago())) {
                registrarMovimientoCaja(em, u, TipoMovimientoCaja.INGRESO, pago.getMonto(),
                    "ANULACIÓN Pago Fac: " + compra.getNumeroFactura(), compra.getId());
            }

            // Revertir saldo (estado no se toca)
            compra.setSaldoPendiente(compra.getSaldoPendiente().add(pago.getMonto()));

            // Eliminar el pago
            em.remove(pago);

            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    /**
     * Registra un movimiento de caja dentro de la transacción del caller.
     * Todo movimiento de caja necesita un turno abierto (a diferencia del código
     * JDBC anterior, que solo lo validaba para EGRESO y hacía NPE en el INGRESO
     * de anularPago). Acá se resuelve el turno para cualquier dirección.
     */
    private void registrarMovimientoCaja(EntityManager em, Usuario usuario, String tipo,
                                         BigDecimal monto, String descripcion, Integer compraId) throws SQLException {
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException("Caja cerrada. Abra caja para registrar el movimiento.");
        CajaTurno turnoGest = em.merge(turno);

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
