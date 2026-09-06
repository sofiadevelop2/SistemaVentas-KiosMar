package com.kiosco.service;

import com.kiosco.dao.*;
import com.kiosco.model.*;
import com.kiosco.util.HibernateUtil;
import com.kiosco.util.Roles;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;

import javax.persistence.EntityManager;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class VentaService {

    private final VentaDAO ventaDAO;
    private final VentaDetalleDAO ventaDetalleDAO;
    private final VentaPagoDAO ventaPagoDAO;
    private final ProductoDAO productoDAO;
    private final CajaMovimientoDAO cajaMovimientoDAO;
    private final CcMovimientoDAO ccMovimientoDAO;
    private final CuentaCorrienteDAO cuentaCorrienteDAO;
    private final AuditoriaService auditoriaService;
    private final CajaService cajaService;
    private final UsuarioService usuarioService;

    public VentaService() {
        this.ventaDAO = new VentaDAO();
        this.ventaDetalleDAO = new VentaDetalleDAO();
        this.ventaPagoDAO = new VentaPagoDAO();
        this.productoDAO = new ProductoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.ccMovimientoDAO = new CcMovimientoDAO();
        this.cuentaCorrienteDAO = new CuentaCorrienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
    }

    // === VALIDACIONES PREVIAS A LA TRANSACCIÓN ===
    private void validarPrevioATransaccion(Venta venta, Usuario usuario) throws Exception {
        // 0. Datos mínimos de la venta
        if (venta.getDetalles() == null || venta.getDetalles().isEmpty())
            throw new IllegalArgumentException("La venta no tiene productos.");
        if (venta.getTotalFinal() == null || venta.getTotalFinal().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El total de la venta debe ser mayor a $0.");

        // 1. Caja abierta
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException(
                "Debe abrir la caja antes de registrar ventas.");
        
        // 2. Stock suficiente para cada producto
        for (VentaDetalle d : venta.getDetalles()) {
            validarStockSuficiente(d, usuario);
        }
        
        // 3. Cuenta corriente válida si hay pago CC
        boolean tienePagoCC = venta.getPagos().stream()
            .anyMatch(p -> FormaPago.CUENTA_CORRIENTE.equals(p.getFormaPago()));
        
        if (tienePagoCC) {
            validarCuentaCorriente(venta);
        }
    }
    
    private void validarStockSuficiente(VentaDetalle detalle, Usuario usuario) throws Exception {
        Producto producto = productoDAO.findById(detalle.getProducto().getId());
        
        if (producto == null)
            throw new IllegalArgumentException(
                "Producto no encontrado: " + detalle.getProducto().getId());
        
        int stockResultante = producto.getStockActual() - detalle.getCantidad();
        
        if (stockResultante < 0) {
            boolean esAdmin = usuario != null && usuario.getRol() != null &&
                Roles.esAdministrador(usuario.getRol().getNombre());
            
            if (!esAdmin)
                throw new IllegalStateException(
                    "Stock insuficiente para '" + producto.getNombre() + "'. " +
                    "Stock actual: " + producto.getStockActual() + " unidades.");
            
            // Admin puede continuar — se registra igualmente como stock negativo
            // No lanzamos excepción, el flujo continúa
        }
    }
    
    private void validarCuentaCorriente(Venta venta) throws Exception {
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

        // Verificar límite de crédito si está definido
        BigDecimal pagoCC = venta.getPagos().stream()
            .filter(p -> FormaPago.CUENTA_CORRIENTE.equals(p.getFormaPago()))
            .map(Pago::getMonto)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (cc.getLimiteCredito() != null && cc.getLimiteCredito().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal saldoDisponible = cc.getLimiteCredito().subtract(cc.getSaldoDeuda() != null ? cc.getSaldoDeuda() : BigDecimal.ZERO);
            if (pagoCC.compareTo(saldoDisponible) > 0)
                throw new IllegalStateException(
                    "El monto supera el límite de crédito disponible " +
                    "($" + com.kiosco.util.Formato.numero(saldoDisponible) + ").");
        }
    }
    
    /**
     * Registra la venta completa y devuelve el texto del ticket, o null si la
     * venta se guardó pero el ticket no se pudo armar. Mostrarlo es decisión de
     * la UI: este método no abre ninguna ventana.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso VENTAS_NUEVA
     */
    public String procesarVentaCompleta(Venta venta, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.VENTAS_NUEVA)) {
            throw new SinPermisoException(Permisos.VENTAS_NUEVA,
                "No tiene permiso para registrar ventas.");
        }
        // 1. Validaciones previas — FUERA de la transacción
        validarPrevioATransaccion(venta, usuario);

        CajaTurno turnoActual = cajaService.getTurnoActivo();

        // Sincronizar el objeto CajaTurno en la venta (JPA necesita el objeto, no solo el id)
        venta.setCajaTurno(turnoActual);
        venta.setCajaTurnoId(turnoActual.getId()); // mantiene compatibilidad con campos @Transient

        EntityManager em = HibernateUtil.getEntityManager();
        Integer ventaId = null;

        try {
            em.getTransaction().begin();

            // Las entidades Usuario y CajaTurno ya existen en BD — las re-adjuntamos al EM
            // para que JPA no intente insertarlas de nuevo.
            Usuario usuarioGestionado = em.merge(usuario);
            CajaTurno turnoGestionado  = em.merge(turnoActual);

            // 2. Cabecera de venta
            venta.setUsuario(usuarioGestionado);
            venta.setCajaTurno(turnoGestionado);
            venta.setFechaVenta(java.time.LocalDateTime.now());
            if (venta.getCliente() != null) {
                venta.setClienteNombre(
                    venta.getCliente().getNombre() + " " +
                    venta.getCliente().getApellido());
                // Re-adjuntar cliente al EM
                venta.setCliente(em.merge(venta.getCliente()));
            } else {
                venta.setClienteNombre(null);
            }
            ventaDAO.insert(venta, em);   // persist + flush → venta.id queda seteado
            ventaId = venta.getId();

            // 3. Detalles + stock
            for (VentaDetalle d : venta.getDetalles()) {
                d.setVenta(venta);
                d.setProducto(em.merge(d.getProducto()));
                ventaDetalleDAO.insert(d, em);
                productoDAO.restarStock(d.getProducto().getId(), d.getCantidad(), em);
            }

            // 4. Cuenta corriente (si aplica)
            CuentaCorriente cc = null;
            if (venta.getCliente() != null) {
                cc = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
            }

            // 5. Pagos y movimientos
            for (Pago p : venta.getPagos()) {
                ventaPagoDAO.insert(p, venta, usuarioGestionado, em);

                if (FormaPago.EFECTIVO.equals(p.getFormaPago())) {
                    registrarMovimientoCaja(venta, p.getMonto(), turnoGestionado, usuarioGestionado, em);
                } else if (FormaPago.CUENTA_CORRIENTE.equals(p.getFormaPago())) {
                    registrarMovimientoFiado(venta, p.getMonto(), cc, usuarioGestionado, em);
                }
            }

            // 6. Cobro de deuda anterior
            if (venta.getDeudaPreviaAgregada() != null &&
                venta.getDeudaPreviaAgregada().compareTo(java.math.BigDecimal.ZERO) > 0) {
                registrarCobroDeudaVieja(venta, cc, usuarioGestionado, em);
            }

            em.getTransaction().commit();

        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        // 7. Ticket DESPUÉS del commit (fallo no revierte la venta)
        String textoTicket = null;
        if (ventaId != null) {
            textoTicket = construirTextoTicket(ventaId, venta, usuario);
        }

        // 8. Auditoría y observer
        auditoriaService.registrarAccion(usuario, "PROCESAR_VENTA",
            "ventas", "VentaId: " + ventaId);

        return textoTicket;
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
            return com.kiosco.util.TicketPrinter.buildTicket(venta, usuario);
        } catch (Exception e) {
            auditoriaService.registrarAccion(usuario, "ERROR_TICKET",
                "ventas", "No se pudo generar ticket para venta #" + ventaId + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Devuelve el texto del ticket de una venta ya registrada.
     *
     * Antes este método se llamaba mostrarTicket() y abría el diálogo de preview
     * él mismo, o sea que la capa de negocio abría ventanas. Ahora devuelve el
     * texto y es la UI la que decide qué hacer con él.
     *
     * @throws SQLException si la venta no existe o falla la lectura.
     */
    public String generarTextoTicket(Integer ventaId, Usuario usuario) throws SQLException {
        if (ventaId == null) {
            throw new IllegalArgumentException("Seleccione una venta para ver el ticket.");
        }

        EntityManager em = HibernateUtil.getEntityManager();
        try {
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
            return com.kiosco.util.TicketPrinter.buildTicket(venta, usuarioTicket);
        } catch (javax.persistence.NoResultException e) {
            throw new SQLException("Venta no encontrada: " + ventaId, e);
        } catch (RuntimeException e) {
            throw new SQLException("Error al generar el ticket: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    private void registrarMovimientoCaja(Venta v, BigDecimal monto,
                                         CajaTurno turno, Usuario u,
                                         EntityManager em) {
        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turno);            // objeto gestionado por JPA
        mov.setCajaTurnoId(turno.getId());  // campo @Transient — compatibilidad
        mov.setTipoMovimiento(TipoMovimientoCaja.VENTA_EFECTIVO);
        mov.setMonto(monto);
        mov.setDescripcion("Venta #" + v.getNumeroVenta());
        mov.setUsuario(u);
        mov.setReferenciaId(v.getId());
        mov.setReferenciaTipo(ReferenciaTipo.VENTA);
        cajaMovimientoDAO.save(mov, em);
    }

    private void registrarMovimientoFiado(Venta v, BigDecimal monto,
                                          CuentaCorriente cc, Usuario u,
                                          EntityManager em) {
        // saldoAnterior: leído del objeto cc en memoria (igual que el original JDBC)
        BigDecimal saldoAnt = cc.getSaldoDeuda();

        // UPDATE incremental en BD
        cuentaCorrienteDAO.actualizarSaldo(cc.getId(), monto, em);

        // Refrescar cc: el bulk update JPQL no sincroniza el caché de 1er nivel,
        // así que sin esto cc.getSaldoDeuda() devolvería el saldo pre-update.
        em.refresh(cc);

        CcMovimiento ccm = new CcMovimiento();
        ccm.setCuentaCorriente(cc);
        ccm.setTipoMovimiento(TipoMovimientoCC.DEUDA);
        ccm.setMonto(monto);
        ccm.setSaldoAnterior(saldoAnt);
        ccm.setSaldoNuevo(saldoAnt.add(monto));
        ccm.setDescripcion("Fiado en Venta #" + v.getNumeroVenta());
        ccm.setVenta(v);
        ccm.setUsuario(u);
        ccMovimientoDAO.save(ccm, em);
    }

    private void registrarCobroDeudaVieja(Venta v, CuentaCorriente cc,
                                          Usuario u, EntityManager em) {
        BigDecimal monto = v.getDeudaPreviaAgregada();

        // cc ya fue refrescado por registrarMovimientoFiado si hubo fiado en esta
        // misma venta; si no hubo, cc tiene el saldo original (correcto). En ambos
        // casos getSaldoDeuda() devuelve el saldo actual real.
        BigDecimal saldoAnt = cc.getSaldoDeuda();

        cuentaCorrienteDAO.actualizarSaldo(cc.getId(), monto.negate(), em);
        em.refresh(cc); // dejar el objeto consistente al salir

        CcMovimiento ccm = new CcMovimiento();
        ccm.setCuentaCorriente(cc);
        ccm.setTipoMovimiento(TipoMovimientoCC.PAGO);
        ccm.setMonto(monto);
        ccm.setSaldoAnterior(saldoAnt);
        ccm.setSaldoNuevo(saldoAnt.subtract(monto));
        ccm.setDescripcion("Cobro deuda previa en Venta #" + v.getNumeroVenta());
        ccm.setVenta(v);
        ccm.setUsuario(u);
        ccMovimientoDAO.save(ccm, em);
    }
    public List<Venta> findAll() throws SQLException {
        return ventaDAO.findAll();
    }

    public List<Venta> findByFecha(java.time.LocalDate desde, java.time.LocalDate hasta) throws SQLException {
        return ventaDAO.findByFecha(desde, hasta);
    }

    /** Detalles de una venta vía JPA (incluye cantidad_devuelta y el Producto EAGER). */
    public List<VentaDetalle> getDetallesDeVenta(Integer ventaId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                    "SELECT d FROM VentaDetalle d WHERE d.venta.id = :id ORDER BY d.id", VentaDetalle.class)
                .setParameter("id", ventaId)
                .getResultList();
        } catch (RuntimeException e) {
            throw new SQLException("Error al cargar detalles de la venta: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Anula la venta entera: devuelve el stock, revierte el movimiento de caja y la deuda si fue fiado.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso VENTAS_ANULAR
     */
    public void anularVenta(Integer ventaId, Usuario usuario, String motivo) throws SQLException {
        if (ventaId == null || usuario == null) {
            throw new IllegalArgumentException("Datos insuficientes para anular la venta.");
        }
        if (!usuarioService.hasPermission(usuario, Permisos.VENTAS_ANULAR)) {
            throw new SinPermisoException(Permisos.VENTAS_ANULAR,
                "No tiene permiso para anular ventas.");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Venta venta = em.find(Venta.class, ventaId);
            if (venta == null) throw new IllegalArgumentException("Venta no encontrada: " + ventaId);
            if (EstadoVenta.ANULADA.equals(venta.getEstadoVenta())) {
                throw new IllegalStateException("La venta ya está anulada.");
            }

            // REGLA: solo se puede anular una venta cuyo turno de caja siga ABIERTO
            // (por construcción, el único turno abierto es el actual). Anular reembolsa
            // el dinero (egreso en caja / baja de deuda), y eso solo puede imputarse a un
            // turno abierto. Para ventas de turnos cerrados corresponde "Devolver".
            CajaTurno turnoVenta = venta.getCajaTurno();
            if (turnoVenta == null || !EstadoCaja.ABIERTO.equals(turnoVenta.getEstado())) {
                throw new IllegalStateException(
                    "No se puede anular una venta de un turno de caja cerrado. " +
                    "Para ventas de turnos cerrados, usá 'Devolver'.");
            }

            // Guarda anti doble-reembolso: si la venta ya tiene ítems devueltos, sus
            // pagos NO reflejan lo ya reembolsado, así que revertirlos enteros pagaría
            // de más. Se bloquea; los ítems restantes se manejan con "Devolver".
            boolean tieneDevoluciones = venta.getDetalles().stream()
                .anyMatch(d -> d.getCantidadDevuelta() != null && d.getCantidadDevuelta() > 0);
            if (tieneDevoluciones) {
                throw new IllegalStateException(
                    "No se puede anular una venta que ya tiene ítems devueltos. " +
                    "Completá la devolución de los ítems restantes con 'Devolver'.");
            }

            // Revertir el DINERO de cada pago (maneja pago mixto: efectivo + fiado).
            // Reutiliza las mismas primitivas que devolverItem.
            String desc = "Anulación - Venta #" + venta.getNumeroVenta();
            for (VentaPago vp : venta.getVentaPagos()) {
                if (FormaPago.EFECTIVO.equals(vp.getFormaPago())) {
                    reembolsarEfectivo(venta, vp.getMonto(), usuario, desc, ReferenciaTipo.ANULACION, em);
                } else if (FormaPago.CUENTA_CORRIENTE.equals(vp.getFormaPago())) {
                    reembolsarFiado(venta, vp.getMonto(), usuario, desc, em);
                }
            }

            venta.setEstadoVenta(EstadoVenta.ANULADA);
            venta.setMotivoAnulacion(motivo);
            venta.setUsuarioAnulacion(em.getReference(Usuario.class, usuario.getId()));

            // Revertir SOLO el stock no devuelto previamente de cada ítem
            for (VentaDetalle d : venta.getDetalles()) {
                int yaDevuelto = d.getCantidadDevuelta() != null ? d.getCantidadDevuelta() : 0;
                int aRevertir = d.getCantidad() - yaDevuelto;
                if (aRevertir > 0) {
                    productoDAO.sumarStock(d.getProducto().getId(), aRevertir, em);
                }
            }

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al anular la venta: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Reembolso en EFECTIVO: egreso de caja en el turno activo. El caller garantiza
     * que hay turno abierto (anularVenta valida la regla; devolverItem chequea != null).
     * refTipo distingue el origen: "ANULACION" / "DEVOLUCION".
     */
    private void reembolsarEfectivo(Venta v, BigDecimal monto, Usuario u, String descripcion,
                                    String refTipo, EntityManager em) {
        CajaTurno turnoActivo;
        try {
            turnoActivo = cajaService.getTurnoActivo();
        } catch (SQLException e) {
            // Convertir el checked a unchecked: así el catch(RuntimeException) del caller
            // (anularVenta/devolverItem) lo envuelve como SQLException con mensaje legible.
            throw new RuntimeException("Error al obtener el turno activo: " + e.getMessage(), e);
        }
        CajaTurno turnoGest = em.merge(turnoActivo);
        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turnoGest);
        mov.setCajaTurnoId(turnoGest.getId());
        mov.setTipoMovimiento(TipoMovimientoCaja.EGRESO);
        mov.setMonto(monto);
        mov.setDescripcion(descripcion);
        mov.setUsuario(em.getReference(Usuario.class, u.getId()));
        mov.setReferenciaId(v.getId());
        mov.setReferenciaTipo(refTipo);
        cajaMovimientoDAO.save(mov, em);
    }

    /**
     * Reembolso a FIADO: baja la deuda del cliente por el monto y registra el
     * CcMovimiento (tipo PAGO). No-op si la venta no tiene cliente o cuenta corriente.
     */
    private void reembolsarFiado(Venta v, BigDecimal monto, Usuario u, String descripcion,
                                 EntityManager em) {
        if (v.getCliente() == null) return;
        CuentaCorriente cc = cuentaCorrienteDAO.findByClienteId(v.getCliente().getId(), em);
        if (cc == null) return;
        BigDecimal saldoAnt = cc.getSaldoDeuda();
        cuentaCorrienteDAO.actualizarSaldo(cc.getId(), monto.negate(), em);
        em.refresh(cc);
        CcMovimiento ccm = new CcMovimiento();
        ccm.setCuentaCorriente(cc);
        ccm.setTipoMovimiento(TipoMovimientoCC.PAGO);
        ccm.setMonto(monto);
        ccm.setSaldoAnterior(saldoAnt);
        ccm.setSaldoNuevo(saldoAnt.subtract(monto));
        ccm.setDescripcion(descripcion);
        ccm.setVenta(v);
        ccm.setUsuario(em.getReference(Usuario.class, u.getId()));
        ccMovimientoDAO.save(ccm, em);
    }

    /**
     * Devolución parcial de un ítem: revierte stock, marca cantidad_devuelta,
     * recalcula el total de la venta y reembolsa (CC si fue fiado, caja si fue efectivo).
     * Todo en una sola transacción JPA.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso DEVOLVER_VENTAS
     */
    public void devolverItem(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                             Usuario usuario) throws Exception {
        if (cantidadADevolver == null || cantidadADevolver <= 0) {
            throw new IllegalArgumentException("La cantidad a devolver debe ser mayor a cero.");
        }
        if (!usuarioService.hasPermission(usuario, Permisos.DEVOLVER_VENTAS)) {
            throw new SinPermisoException(Permisos.DEVOLVER_VENTAS,
                "No tiene permiso para registrar devoluciones.");
        }

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 2-3. Cargar detalle y validar disponibilidad
            VentaDetalle detalle = em.find(VentaDetalle.class, detalleId);
            if (detalle == null) throw new IllegalArgumentException("Detalle no encontrado: " + detalleId);
            if (cantidadADevolver > detalle.getCantidadDisponible()) {
                throw new IllegalStateException(
                    "No se puede devolver " + cantidadADevolver +
                    ": disponible " + detalle.getCantidadDisponible() + ".");
            }

            // 4. cantidad_devuelta += cantidadADevolver
            int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
            detalle.setCantidadDevuelta(yaDevuelto + cantidadADevolver);

            // 5. Revertir stock
            productoDAO.sumarStock(detalle.getProducto().getId(), cantidadADevolver, em);

            // 6. Recalcular total_venta = Σ(disponible × precio) − descuento + deudaPrevia (clamp ≥ 0)
            Venta venta = em.find(Venta.class, ventaId);
            BigDecimal nuevoSubtotal = BigDecimal.ZERO;
            for (VentaDetalle d : venta.getDetalles()) {
                nuevoSubtotal = nuevoSubtotal.add(
                    d.getPrecioUnitario().multiply(new BigDecimal(d.getCantidadDisponible())));
            }
            BigDecimal desc = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
            BigDecimal deudaPrev = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
            BigDecimal nuevoTotal = nuevoSubtotal.subtract(desc).add(deudaPrev);
            if (nuevoTotal.compareTo(BigDecimal.ZERO) < 0) nuevoTotal = BigDecimal.ZERO;
            venta.setTotalVenta(nuevoTotal);

            // Monto a reembolsar por las unidades devueltas (bruto del ítem)
            BigDecimal montoDevuelto = detalle.getPrecioUnitario().multiply(new BigDecimal(cantidadADevolver));

            boolean fueFiado = venta.getVentaPagos().stream()
                .anyMatch(vp -> FormaPago.CUENTA_CORRIENTE.equals(vp.getFormaPago()));
            boolean fueEfectivo = venta.getVentaPagos().stream()
                .anyMatch(vp -> FormaPago.EFECTIVO.equals(vp.getFormaPago()));

            // 7-8. Reembolso: fiado → baja deuda; efectivo → egreso de caja (si hay turno).
            // Reutiliza las mismas primitivas que anularVenta (misma lógica de reversión).
            String descDev = "Devolución ítem - Venta #" + venta.getNumeroVenta();
            if (fueFiado && venta.getCliente() != null) {
                // Fiado: baja la deuda del cliente. NO necesita turno abierto → funciona
                // también para devoluciones de ventas de turnos ya cerrados.
                reembolsarFiado(venta, montoDevuelto, usuario, descDev, em);
            } else if (fueEfectivo) {
                // Efectivo: hay que sacar plata del cajón → requiere una caja abierta.
                // Sin turno se BLOQUEA con mensaje claro (antes se salteaba en silencio,
                // dejando al cliente sin reembolso y sin aviso). El throw va dentro de la
                // TX: el catch(RuntimeException) hace rollback → todo-o-nada (no queda ni
                // stock revertido ni cantidad_devuelta ni total tocados).
                if (cajaService.getTurnoActivo() == null) {
                    throw new IllegalStateException(
                        "No se puede registrar la devolución en efectivo ($" + montoDevuelto +
                        ") sin una caja abierta. Abrí un turno de caja para poder reembolsar.");
                }
                reembolsarEfectivo(venta, montoDevuelto, usuario, descDev, ReferenciaTipo.DEVOLUCION, em);
            }

            em.getTransaction().commit();

            auditoriaService.registrarAccion(usuario, "DEVOLUCION_ITEM", "venta_detalles",
                "Venta #" + venta.getNumeroVenta() + " | detalle " + detalleId +
                " | x" + cantidadADevolver + " | $" + montoDevuelto);

        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }

}
