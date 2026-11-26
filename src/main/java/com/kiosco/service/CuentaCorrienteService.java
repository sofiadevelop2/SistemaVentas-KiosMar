package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;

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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El fiado de los clientes (cuenta corriente): cuánto debe cada uno, su tope y sus pagos.
// Ejemplo: Ana Pérez fía $3.000 → debe $3.000. Después paga $1.000 en efectivo → debe $2.000
// y entran $1.000 a la caja.
//
// Mapa del archivo:
// - findAll / findByClienteId / findConDeuda / getMovimientos: consultar (no piden permiso:
//   la vendedora tiene que poder ver la cuenta para fiar).
// - registrarPagoDeuda: el cliente paga lo que debe.
// - actualizarConfiguracion: cambiar el tope de fiado (límite de crédito).
// - aplicarMovimiento: el único lugar que cambia lo que debe un cliente.
//
// Reglas:
// - Cada cambio de deuda deja un movimiento con cuánto debía antes y cuánto después, así se
//   puede ver la historia completa.
// - Una deuda nueva no puede pasar el tope del cliente (tope 0 o vacío = sin tope).
// - Un pago en efectivo entra a la caja; por transferencia no (no entra plata al cajón).
//
// Quién lo usa:
//   - pantallas: CuentasCorrientesFrame, ExportacionFrame, PointOfSaleFrame, VentaPresenter.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: VentaService.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.getReference(Clase, número): usar algo solo por su número, sin leerlo entero.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// ═══════════════════════════════════════════════════════════════════════════════
public class CuentaCorrienteService {

    // Lee y escribe las cuentas corrientes.
    private final CuentaCorrienteDAO ccDAO;
    // Lee y escribe los movimientos (deudas y pagos) de cada cuenta.
    private final CcMovimientoDAO movDAO;
    // Para que un pago en efectivo entre a la caja abierta.
    private final CajaService cajaService;
    // Deja en Logs los cobros y los cambios de tope.
    private final AuditoriaService auditoriaService;
    // Para revisar los permisos.
    private final UsuarioService usuarioService;
    // Para leer el plazo del fiado (días).
    private final ConfiguracionService configuracionService;

    // Crea el service con sus ayudantes.
    public CuentaCorrienteService() {
        this.ccDAO = new CuentaCorrienteDAO();
        this.movDAO = new CcMovimientoDAO();
        this.cajaService = new CajaService();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        this.configuracionService = new ConfiguracionService();
    }

    // Si el usuario no tiene CUENTAS_CORRIENTES_GESTION, corta con un error.
    // Ejemplo: exigirGestionCC(lucia, "modificar el límite de crédito") → "No tiene permiso para ...".
    // Solo para cambiar el tope. Las consultas no lo piden: la vendedora tiene que ver la cuenta para fiar.
    private void exigirGestionCC(Usuario usuario, String accion) {
        usuarioService.exigirPermiso(usuario, Permisos.CUENTAS_CORRIENTES_GESTION,
            "No tiene permiso para " + accion + ".");
    }

    // Todas las cuentas corrientes.
    public List<CuentaCorriente> findAll() throws SQLException {
        return ccDAO.findAll();
    }

    // La historia de una cuenta: cada deuda y cada pago, con cuánto debía antes y después.
    public List<CcMovimiento> getMovimientos(Integer ccId) throws SQLException {
        return movDAO.findByCuentaCorriente(ccId);
    }

    // La cuenta de un cliente, o null si nunca fió.
    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        return ccDAO.findByClienteId(clienteId);
    }

    // Solo las cuentas que deben algo.
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        return ccDAO.findConDeuda();
    }

    // El cliente paga lo que debe (una parte o todo).
    // Ejemplo: Ana debe $3.000 y paga $1.000 en efectivo → debe $2.000 y entran $1.000 a la caja.
    // 1) Permiso CAJA_MOVIMIENTOS (cobrar es trabajo de caja: también lo hace la vendedora).
    //    Monto mayor a cero, hasta 2 decimales, y una forma de pago válida.
    // 2) Busca la cuenta.
    // 3) Si es efectivo, entra a la caja (si está cerrada, error y no se guarda nada).
    // 4) Bloquea la cuenta y revisa que no pague más de lo que debe.
    // 5) Baja la deuda y deja el movimiento PAGO.
    // 6) Confirma todo junto y lo deja en Logs.
    // Todo junto: así lo que debe el cliente y la plata del cajón siempre coinciden.
    public void registrarPagoDeuda(Integer ccId, BigDecimal monto, String formaPago, Usuario usuario) throws SQLException {
        // 1) Permiso (el mismo que usa ventas para cobrar deuda vieja), monto y forma de pago.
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

            // 2) La cuenta.
            CuentaCorriente cuenta = em.find(CuentaCorriente.class, ccId);
            if (cuenta == null) throw new IllegalArgumentException("Cuenta Corriente no encontrada ID: " + ccId);
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            // 3) Efectivo: entra a la caja. Primero la caja y después la cuenta, en el mismo
            //    orden que una venta: si no, una venta fiada y un cobro a la vez al mismo cliente
            //    se podrían trabar esperándose uno al otro.
            if (MedioPago.afectaCaja(formaPago)) {
                cajaService.asentar(TipoMovimientoCaja.INGRESO, monto,
                    "Cobro a " + cuenta.getCliente().getNombreCompleto(), ccId,
                    ReferenciaTipo.CUENTA_CORRIENTE, "recibir efectivo", usuarioGestionado, em);
            }

            // 4) Cuenta bloqueada hasta el final (otro cobro a la vez no se pierde). ¿Paga de más?
            em.refresh(cuenta, LockModeType.PESSIMISTIC_WRITE);
            if (monto.compareTo(cuenta.getSaldoDeuda()) > 0)
                throw new IllegalArgumentException(
                    "El monto (" + com.kiosco.util.Formato.moneda(monto) + ") supera la deuda actual (" + com.kiosco.util.Formato.moneda(cuenta.getSaldoDeuda()) + ").");

            // 5) Bajar la deuda y dejar el movimiento PAGO.
            aplicarMovimiento(cuenta, TipoMovimientoCC.PAGO, monto, null,
                "Pago de Deuda (" + com.kiosco.constants.FormaPago.etiqueta(formaPago) + ")", usuarioGestionado, em);

            // 6) Confirmar y Logs.
            em.getTransaction().commit();

            auditoriaService.registrarAccion(usuario, AccionAuditoria.CC_PAGO, "cc_movimientos",
                "CC #" + ccId + " | Monto: " + com.kiosco.util.Formato.moneda(monto) + " | Forma: " + formaPago);

        } catch (Exception e) {
            // Algo falló: se deshace todo y el error sigue hasta la pantalla.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

    // Cambia el tope de fiado de un cliente (límite de crédito). 0 = sin tope.
    // Ejemplo: tope de Ana de $5.000 a $10.000 → Logs: "Cliente: Ana Pérez | Límite: $5.000,00 → $10.000,00".
    // Bajarlo por debajo de lo que ya debe no la obliga a pagar: solo no puede fiar más.
    // 1) Permiso CUENTAS_CORRIENTES_GESTION. No negativo, hasta 2 decimales.
    // 2) Lee el tope de antes (para Logs).
    // 3) Guarda el nuevo y lo deja en Logs.
    public void actualizarConfiguracion(Integer ccId, BigDecimal nuevoLimite, Usuario usuario) throws SQLException {
        // 1) Permiso y monto.
        exigirGestionCC(usuario, "modificar el límite de crédito");
        if (nuevoLimite == null || nuevoLimite.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El límite de crédito no puede ser negativo.");
        }
        com.kiosco.util.Montos.validarEscalaYMaximo(nuevoLimite, "El límite de crédito", com.kiosco.util.Montos.MAXIMO);

        // 2) El tope de antes.
        String cliente;
        BigDecimal limiteAnterior;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            CuentaCorriente cuenta = em.find(CuentaCorriente.class, ccId);
            if (cuenta == null) throw new IllegalArgumentException("Cuenta Corriente no encontrada ID: " + ccId);
            cliente = cuenta.toString();
            limiteAnterior = cuenta.getLimiteCredito();
        } finally {
            em.close();
        }

        // 3) Guardar y Logs.
        ccDAO.actualizarLimite(ccId, nuevoLimite);

        auditoriaService.registrarAccion(usuario, AccionAuditoria.UPDATE_LIMITE_CC, "cuentas_corrientes",
            "Cliente: " + cliente + " | Límite: " + textoDeLimite(limiteAnterior) + " → " + textoDeLimite(nuevoLimite));

    }

    // El tope como se lee en Logs. Ejemplo: 5000 → "$5.000,00"; 0 o vacío → "Sin tope".
    private static String textoDeLimite(BigDecimal limite) {
        if (limite == null || limite.signum() == 0) return "Sin tope";
        return com.kiosco.util.Formato.moneda(limite);
    }

    // El único lugar que cambia lo que debe un cliente. Lo usan: fiar en una venta, cobrar deuda
    // vieja en una venta, anular o devolver, y cobrar desde Cuentas Corrientes.
    // Ejemplo: debe $2.000 y se aplica DEUDA de $500 → debe $2.500, y queda el movimiento "2.000 → 2.500".
    // 1) Bloquea la cuenta y lee lo que debe ahora en la base (dos operaciones a la vez no se pisan).
    // 2) DEUDA suma; PAGO resta. Nunca queda menos de cero.
    // 3) Actualiza el vencimiento (empieza con la primera deuda, se borra al pagar todo).
    // 4) Guarda el movimiento con lo que debía antes y después.
    // Usa la transacción de quien llama. No es public a propósito: no pide permiso, así que solo
    // lo pueden llamar los services de este paquete, que ya pidieron el suyo.
    CcMovimiento aplicarMovimiento(CuentaCorriente cuenta, String tipo, BigDecimal monto, Venta venta,
                                   String descripcion, Usuario usuario, EntityManager em) {
        // 1) Bloquear y leer. (flush: manda antes lo pendiente, para que refresh no lo pierda.)
        boolean esDeuda = TipoMovimientoCC.DEUDA.equals(tipo);
        em.flush();
        em.refresh(cuenta, LockModeType.PESSIMISTIC_WRITE);

        // 2) Sumar o restar.
        BigDecimal saldoAnterior = cuenta.getSaldoDeuda();
        BigDecimal saldoNuevo = (esDeuda ? saldoAnterior.add(monto) : saldoAnterior.subtract(monto))
            .max(BigDecimal.ZERO);
        cuenta.setSaldoDeuda(saldoNuevo);
        // 3) Vencimiento.
        cuenta.actualizarVencimiento(saldoAnterior, diasPlazoFiado());

        // 4) El movimiento.
        CcMovimiento ccm = new CcMovimiento();
        ccm.setCuentaCorriente(cuenta);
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

    // Los días de plazo del fiado según Configuración (30 si no está cargado).
    private int diasPlazoFiado() {
        return Math.max(0, configuracionService.getInt(
            ConfiguracionService.DIAS_PLAZO_FIADO, ConfiguracionService.DIAS_PLAZO_FIADO_DEFAULT));
    }
}
