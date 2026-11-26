package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;

import com.kiosco.dao.CompraDAO;
import com.kiosco.dao.CompraPagoDAO;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Cuentas a pagar: lo que el kiosco les debe a los proveedores por compras a crédito.
// Ejemplo: se compró a Distribuidora Norte $50.000 a crédito → se le pagan $20.000 en efectivo →
// la compra queda debiendo $30.000 y salen $20.000 de la caja.
//
// Mapa del archivo:
// - getComprasPendientes / getAllCompras / getPagosDeCompra: lo que se debe y lo que se pagó.
// - registrarPago: pagar una parte o todo.
// - anularPago: deshacer un pago.
// - registrarMovimientoCaja: la salida (o vuelta) de plata en la caja.
//
// Cómo funciona:
// - Todo pide el permiso CUENTAS_PAGAR.
// - Cada pago o anulación se guarda en una transacción: o se guarda todo (pago, deuda y caja)
//   o nada. Así nunca queda un pago sin su movimiento de caja.
// - Si se paga en efectivo, sale plata de la caja (EGRESO). Si se anula, vuelve (INGRESO).
//
// El pago NO cambia el estado de la compra (PENDIENTE/RECIBIDA/CANCELADA): ese estado dice si
// llegó la mercadería. Lo que se debe está en saldo_pendiente.
//
// Quién lo usa:
//   - pantallas: CuentasPagarFrame, DetalleCompraDialog, ProveedorHistorialDialog.
//   - herramientas de consola: CargarDatosDemo.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.remove(x): borrar x de la base.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// ═══════════════════════════════════════════════════════════════════════════════
public class CuentaPagarService {

    // Lee las compras (las que se deben y todas).
    private final CompraDAO compraDAO;
    // Lee los pagos de una compra.
    private final CompraPagoDAO compraPagoDAO;
    // Para sacar (o devolver) plata de la caja abierta.
    private final CajaService cajaService;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;
    // Deja en Logs cada pago y cada anulación.
    private final AuditoriaService auditoriaService;

    // Crea el service con sus ayudantes.
    public CuentaPagarService() {
        this.compraDAO = new CompraDAO();
        this.compraPagoDAO = new CompraPagoDAO();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
    }

    // Las compras a crédito que todavía se deben (sin las canceladas).
    // Primero las vencidas, después las que vencen esta semana y al final las sin vencimiento.
    public List<Compra> getComprasPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    // Todas las compras, también las ya pagadas.
    public List<Compra> getAllCompras() throws SQLException {
        return compraDAO.findAll();
    }

    // Los pagos de una compra, para ver el historial y poder anular alguno.
    public List<CompraPago> getPagosDeCompra(Integer compraId) throws SQLException {
        return compraPagoDAO.findByCompra(compraId);
    }

    // Paga una parte o todo lo que se debe de una compra.
    // Ejemplo: registrarPago(compra 7, 20000, "EFECTIVO", "", admin) → debe $20.000 menos y salen
    // $20.000 de la caja.
    // 1) Permiso CUENTAS_PAGAR. Monto mayor a cero, hasta 2 decimales. Forma de pago válida.
    // 2) Busca la compra y la bloquea (así dos pagos a la vez no pueden pagar de más).
    //    El pago no puede pasar lo que se debe.
    // 3) Si es efectivo, sale la plata de la caja (hace falta la caja abierta).
    // 4) Guarda el pago.
    // 5) Baja la deuda (el estado de la compra no se toca).
    // 6) Confirma todo junto y lo deja en Logs.
    // Si algo falla, se deshace todo.
    public void registrarPago(Integer compraId, BigDecimal monto, String formaPago, String referencia, Usuario usuario) throws SQLException {
        // 1) Permiso, monto y forma de pago (antes de ir a la base).
        usuarioService.exigirPermiso(usuario, Permisos.CUENTAS_PAGAR,
            "No tiene permiso para registrar pagos a proveedores.");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del pago debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(monto, "El monto del pago", com.kiosco.util.Montos.MAXIMO);
        formaPago = CompraService.exigirMedioDeCompras(formaPago).getCodigo(); // código exacto

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 2) La compra, bloqueada hasta el final. El pago no puede pasar lo que se debe.
            Compra compra = em.find(Compra.class, compraId, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (compra == null) throw new IllegalArgumentException("La compra no existe");

            BigDecimal saldo = compra.getSaldoPendiente();
            if (monto.compareTo(saldo) > 0)
                throw new IllegalArgumentException("El pago excede la deuda pendiente (" + com.kiosco.util.Formato.moneda(saldo) + ")");

            // El usuario se lee de la base por su id (no se copia el de la sesión, que puede estar viejo).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            // 3) Efectivo: sale de la caja (si no está abierta, error y se deshace todo).
            if (MedioPago.afectaCaja(formaPago)) {
                registrarMovimientoCaja(em, usuarioGestionado, TipoMovimientoCaja.EGRESO, monto,
                    "Pago Prov. Fac: " + compra.getNumeroFactura(), compraId);
            }

            // 4) Guardar el pago.
            CompraPago pago = new CompraPago();
            pago.setCompra(compra);
            pago.setFormaPago(formaPago);
            pago.setMonto(monto);
            pago.setReferencia(referencia);
            pago.setUsuario(usuarioGestionado);
            em.persist(pago);

            // 5) Bajar la deuda (nunca menos de cero). El estado de la compra no se toca.
            BigDecimal nuevoSaldo = saldo.subtract(monto);
            if (nuevoSaldo.compareTo(BigDecimal.ZERO) < 0) nuevoSaldo = BigDecimal.ZERO;
            compra.setSaldoPendiente(nuevoSaldo);

            // 6) Confirmar todo junto, y Logs.
            em.getTransaction().commit();
            auditoriaService.registrarAccion(usuario, AccionAuditoria.PAGO_PROVEEDOR, "compra_pagos",
                "Factura " + compra.getNumeroFactura() + " | Monto: " + com.kiosco.util.Formato.moneda(monto)
                + " | Forma: " + com.kiosco.constants.FormaPago.etiqueta(formaPago));
        } catch (Exception e) {
            // Algo falló: se deshace todo y el error sigue hasta la pantalla.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    // Deshace un pago a un proveedor.
    // Ejemplo: se anula el pago de $20.000 en efectivo → la compra vuelve a deber $20.000 y entran
    // $20.000 a la caja ("ANULACIÓN Pago Fac: ...").
    // 1) Permiso CUENTAS_PAGAR. Busca el pago y su compra (bloqueada).
    //    Si la compra está cancelada, no se puede (le volvería a poner deuda).
    // 2) Si fue en efectivo, la plata vuelve a la caja.
    // 3) La deuda vuelve a ser la de antes del pago.
    // 4) Borra el pago (lo que queda es el movimiento de caja de la anulación).
    // 5) Confirma todo junto y lo deja en Logs.
    public void anularPago(Integer pagoId, Usuario usuario) throws SQLException {
        // 1) Permiso, pago y compra.
        usuarioService.exigirPermiso(usuario, Permisos.CUENTAS_PAGAR,
            "No tiene permiso para anular pagos a proveedores.");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            CompraPago pago = em.find(CompraPago.class, pagoId);
            if (pago == null) throw new IllegalArgumentException("El pago con ID " + pagoId + " no existe.");

            // Un pago siempre tiene compra; si no, los datos están rotos.
            Compra compra = pago.getCompra();
            if (compra == null) throw new IllegalStateException("Inconsistencia: La compra asociada al pago no existe.");
            em.refresh(compra, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            // Compra cancelada: ya no se le debe nada; anular un pago le volvería a poner deuda.
            if (com.kiosco.constants.EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()))
                throw new IllegalStateException("La compra está cancelada: sus pagos ya no se pueden anular.");

            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            // 2) Si fue efectivo, la plata vuelve a la caja.
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                registrarMovimientoCaja(em, usuarioGestionado, TipoMovimientoCaja.INGRESO, pago.getMonto(),
                    "ANULACIÓN Pago Fac: " + compra.getNumeroFactura(), compra.getId());
            }

            // 3) La deuda vuelve a ser la de antes (el estado no se toca).
            compra.setSaldoPendiente(compra.getSaldoPendiente().add(pago.getMonto()));

            // 4) Borrar el pago.
            em.remove(pago);

            // 5) Confirmar todo junto, y Logs.
            em.getTransaction().commit();
            auditoriaService.registrarAccion(usuarioGestionado, AccionAuditoria.ANULAR_PAGO_PROVEEDOR, "compra_pagos",
                "Factura " + compra.getNumeroFactura() + " | Monto: " + com.kiosco.util.Formato.moneda(pago.getMonto())
                + " | Forma: " + com.kiosco.constants.FormaPago.etiqueta(pago.getFormaPago()));
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    // Anota la salida (EGRESO, al pagar) o la vuelta (INGRESO, al anular) de plata en la caja abierta.
    // Ejemplo: EGRESO $20.000 "Pago Prov. Fac: A-0001-123".
    // Usa la misma transacción que el pago: se guarda o se deshace junto con él.
    // Queda unido a la compra (COMPRA + id) para saber de dónde salió la plata.
    // Si no hay caja abierta, lanza un error.
    private void registrarMovimientoCaja(EntityManager em, Usuario usuario, String tipo,
                                         BigDecimal monto, String descripcion, Integer compraId) throws SQLException {
        cajaService.asentar(tipo, monto, descripcion, compraId, ReferenciaTipo.COMPRA,
            TipoMovimientoCaja.EGRESO.equals(tipo) ? "pagar" : "devolver el pago", usuario, em);
    }
}
