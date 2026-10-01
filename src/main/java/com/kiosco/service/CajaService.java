package com.kiosco.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.kiosco.dao.CajaMovimientoDAO;
import com.kiosco.dao.CajaTurnoDAO;
import com.kiosco.dao.VentaPagoDAO;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

public class CajaService {

    private final CajaTurnoDAO cajaTurnoDAO;
    private final CajaMovimientoDAO cajaMovimientoDAO;
    private final VentaPagoDAO ventaPagoDAO;
    private final com.kiosco.dao.VentaDAO ventaDAO;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;

    public CajaService() {
        this.cajaTurnoDAO = new CajaTurnoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.ventaPagoDAO = new VentaPagoDAO();
        this.ventaDAO = new com.kiosco.dao.VentaDAO();
        this.auditoriaService = new AuditoriaService();
        // Seguro desde que UsuarioService crea su CajaService de forma perezosa; antes
        // esto era una recursión infinita entre los dos constructores.
        this.usuarioService = new UsuarioService();
    }

    public CajaTurno getTurnoActivo() throws SQLException {
        return cajaTurnoDAO.findTurnoActivo();
    }

    public boolean isCajaAbierta() throws SQLException {
        return getTurnoActivo() != null;
    }

    public boolean hayCajaAbierta() throws SQLException {
        return isCajaAbierta();
    }

    public boolean hayCajaAbiertaHoy() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno == null) return false;
        return turno.getFechaApertura().toLocalDate().equals(LocalDate.now());
    }

    public CajaTurno getTurnoActivoHoy() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno != null && turno.getFechaApertura().toLocalDate().equals(LocalDate.now())) {
            return turno;
        }
        return null;
    }
    
    /**
     * Abre un turno de caja. Falla si ya hay uno abierto: el sistema admite un unico turno activo a la vez.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_APERTURA_CIERRE
     */
    public void abrirCaja(Usuario usuario, BigDecimal montoInicial) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_APERTURA_CIERRE)) {
            throw new SinPermisoException(Permisos.CAJA_APERTURA_CIERRE,
                "No tiene permiso para abrir caja.");
        }
        if (isCajaAbierta()) {
            throw new IllegalStateException("Ya existe una caja abierta.");
        }

        // Turno + movimiento de apertura en UNA sola transacción JPA (atómico en InnoDB):
        // si falla el movimiento, el turno NO queda ABIERTO huérfano.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario usuarioGestionado = em.merge(usuario);

            CajaTurno turno = new CajaTurno();
            turno.setUsuario(usuarioGestionado);
            turno.setFechaApertura(LocalDateTime.now());
            turno.setMontoApertura(montoInicial);
            turno.setEstado(EstadoCaja.ABIERTO);
            em.persist(turno);
            em.flush(); // popula turno.id para el movimiento

            CajaMovimiento mov = new CajaMovimiento();
            mov.setCajaTurno(turno);          // relación gestionada → caja_turno_id
            mov.setTipoMovimiento(TipoMovimientoCaja.APERTURA);
            mov.setMonto(montoInicial);
            mov.setDescripcion("Apertura de Caja");
            mov.setUsuario(usuarioGestionado);
            em.persist(mov);

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            // Envolver para preservar el contrato throws SQLException que los diálogos capturan
            throw new SQLException("Error al abrir caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "ABRIR_CAJA", "caja_turnos", "Monto inicial: " + montoInicial);
    }
    
    /**
     * Cierra el turno activo con el efectivo contado a mano y deja registrada la diferencia contra lo esperado.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_APERTURA_CIERRE
     */
    public void cerrarCaja(BigDecimal montoFisico, String observaciones, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_APERTURA_CIERRE)) {
            throw new SinPermisoException(Permisos.CAJA_APERTURA_CIERRE,
                "No tiene permiso para cerrar caja.");
        }
        CajaTurno turno = getTurnoActivo();
        if (turno == null) {
            throw new IllegalStateException("No hay caja abierta para cerrar.");
        }

        // 1. Efectivo esperado — FUENTE ÚNICA. (El cálculo viejo sumaba ventas + ingresos
        //    siendo la MISMA query → doble conteo. Ahora pasa por calcularEfectivoEsperado.)
        BigDecimal saldoEsperado = calcularEfectivoEsperado(turno);
        BigDecimal diferencia = montoFisico.subtract(saldoEsperado);

        // 2. Contadores para guardar en el turno (display / auditoría)
        BigDecimal ventas  = cajaMovimientoDAO.sumarVentasEfectivoPorTurno(turno.getId());
        BigDecimal egresos = cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());

        // 3. UPDATE del turno + movimiento de cierre en UNA sola transacción JPA.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario usuarioGestionado = em.merge(usuario);

            CajaTurno managed = em.find(CajaTurno.class, turno.getId());
            managed.setFechaCierre(LocalDateTime.now());
            managed.setMontoCierre(montoFisico); // lo que hay físicamente
            managed.setEstado(EstadoCaja.CERRADO);
            // El " | " separa la nota del cajero de la diferencia calculada, asi que
            // sin nota no hay nada que separar: quedaba un pipe colgando al principio
            // ("| Diferencia: -900.00") en todo cierre sin observaciones, que son casi
            // todos. Y la diferencia iba por el toString del BigDecimal —"-900.00"—
            // mientras el resto de la pantalla muestra "$-900,00".
            String nota = observaciones == null ? "" : observaciones.trim();
            String detalleDif = "Diferencia: " + com.kiosco.util.Formato.moneda(diferencia);
            managed.setObservaciones(nota.isEmpty() ? detalleDif : nota + " | " + detalleDif);
            // Contadores finales por seguridad (valor autoritativo, sobre el running del trigger)
            managed.setMontoVentas(ventas);
            managed.setMontoRetiros(egresos);
            // dirty-checking → UPDATE al flush

            CajaMovimiento mov = new CajaMovimiento();
            mov.setCajaTurno(managed);
            mov.setTipoMovimiento(TipoMovimientoCaja.CIERRE);
            mov.setMonto(montoFisico);
            mov.setDescripcion("Cierre de Caja. Dif: " + diferencia);
            mov.setUsuario(usuarioGestionado);
            em.persist(mov);

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al cerrar caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "CERRAR_CAJA", "caja_turnos",
            "Cierre ID: " + turno.getId() + 
            " | Sistema: $" + com.kiosco.util.Formato.numero(saldoEsperado) +
            " | Reportado: $" + com.kiosco.util.Formato.numero(montoFisico) +
            " | Diferencia: $" + com.kiosco.util.Formato.numero(diferencia));
        
    }

    /**
     * Efectivo esperado en caja para un turno: monto de apertura
     * + ingresos en efectivo (VENTA_EFECTIVO + INGRESO)
     * − egresos (RETIRO + EGRESO + PAGO_PROVEEDOR).
     * FUENTE ÚNICA de verdad: la usan el cierre de caja y el panel de control,
     * para que el número no pueda divergir entre la UI y el service.
     */
    /**
     * Ventas en efectivo del turno (solo VENTA_EFECTIVO), calculadas en vivo.
     *
     * Existe para que la UI no tenga que leer caja_turnos.monto_ventas: esa columna solo
     * se escribe al CERRAR el turno, así que con el turno abierto está en cero. Antes la
     * mantenía un trigger de MySQL, pero con una definición distinta a la del cierre
     * (sumaba también los INGRESO manuales), y el trigger fue eliminado.
     *
     * Misma fuente que usa cerrarCaja, para que el número que se ve durante el turno sea
     * el mismo que queda guardado al cerrarlo.
     */
    public BigDecimal calcularVentasEfectivo(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarVentasEfectivoPorTurno(turno.getId());
    }

    /**
     * Egresos del turno (RETIRO + EGRESO + PAGO_PROVEEDOR), calculados en vivo.
     * Incluye PAGO_PROVEEDOR, que el trigger eliminado ignoraba: era la causa de que
     * "Retiros" y "Efectivo esperado" no cerraran entre sí en el diálogo de cierre.
     */
    public BigDecimal calcularEgresos(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());
    }

    /**
     * Ingresos MANUALES del turno (INGRESO), sin las ventas en efectivo.
     * Sin esta línea el arqueo no cierra: es plata real en el cajón que no es una venta,
     * y hasta ahora no aparecía en ninguna parte del resumen del turno.
     */
    public BigDecimal calcularIngresosManuales(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarIngresosManualesPorTurno(turno.getId());
    }

    public BigDecimal calcularEfectivoEsperado(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        BigDecimal ingresos = cajaMovimientoDAO.sumarIngresosPorTurno(turno.getId()); // VENTA_EFECTIVO + INGRESO
        BigDecimal egresos  = cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());  // RETIRO + EGRESO + PAGO_PROVEEDOR
        return turno.getMontoApertura().add(ingresos).subtract(egresos);
    }

    /**
     * La diferencia de arqueo de un turno, o null si todavía no la tiene.
     *
     * FUENTE ÚNICA. Antes esta resta estaba escrita en cuatro lugares y una de
     * las cuatro —{@code CajaTurno.getDiferencia()}, ya eliminada— usaba
     * apertura + monto_ventas − monto_retiros, que deja afuera los INGRESO
     * manuales. Acá se apoya en {@link #calcularEfectivoEsperado}, la misma que
     * usa el cierre.
     *
     * DEVUELVE NULL SEGÚN EL ESTADO, no según monto_cierre. Es la corrección de
     * un bug que llevaba escondido desde siempre: el constructor de CajaTurno
     * hace {@code montoCierre = BigDecimal.ZERO}, así que <b>esa columna nunca
     * está en NULL</b> —para ningún turno, abierto o cerrado— y las tres pantallas
     * que preguntaban {@code getMontoCierre() != null} para decidir si mostrar la
     * diferencia nunca atajaron nada. Un turno recién abierto con $1.000 mostraba
     * "Diferencia: $-1.000,00" en rojo: el arqueo de un turno que todavía no se
     * contó. Verificado en la base: 0 filas con monto_cierre NULL sobre 44.
     */
    public BigDecimal calcularDiferencia(CajaTurno turno) throws SQLException {
        return resumirTurno(turno).diferencia;
    }

    /**
     * El día del turno más viejo, o hoy si todavía no hay ninguno.
     *
     * Lo usa el botón "Limpiar" del historial para poner el "Desde" en una fecha
     * que de verdad abarque todo. Sin esto, Limpiar dejaba los spinners
     * mostrando un rango y la tabla mostrando otro — el mismo desajuste que
     * tenía la carga inicial.
     */
    public LocalDate fechaPrimerTurno() throws SQLException {
        LocalDateTime primera = cajaTurnoDAO.findFechaAperturaMasAntigua();
        return primera != null ? primera.toLocalDate() : LocalDate.now();
    }

    /**
     * Turnos abiertos entre dos fechas, ambas inclusive.
     *
     * El {@code hasta} se estira al final del día antes de consultar. Sin eso,
     * buscar "del 1 al 26" con las fechas a medianoche dejaría afuera todos los
     * turnos del día 26 salvo uno abierto exactamente a las 00:00.
     */
    public List<CajaTurno> getHistorialTurnos(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) return getHistorialTurnos();
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException(
                "La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        return cajaTurnoDAO.findByFechaApertura(desde.atStartOfDay(), hasta.atTime(23, 59, 59));
    }

    /**
     * Cuántas ventas lleva el turno, sin contar las anuladas.
     *
     * Es lo primero que mira un cajero para saber si el turno viene cargado o
     * tranquilo, y el recuadro de arriba solo mostraba el importe. Cuenta TODAS
     * las ventas del turno, no solo las que entraron en efectivo: la pregunta es
     * cuánto trabajo hubo, no cuánta plata hay en el cajón — eso lo contesta el
     * recuadro "En Caja".
     */
    public long contarVentasDelTurno(CajaTurno turno) throws SQLException {
        if (turno == null) return 0;
        return ventaDAO.contarPorTurno(turno.getId());
    }

    /** Un movimiento del turno con cuánta plata quedó en el cajón después de él. */
    public static class MovimientoConSaldo {
        public final CajaMovimiento movimiento;
        /** Saldo del cajón DESPUÉS de aplicar este movimiento. */
        public final BigDecimal saldo;

        MovimientoConSaldo(CajaMovimiento movimiento, BigDecimal saldo) {
            this.movimiento = movimiento;
            this.saldo = saldo;
        }
    }

    /**
     * Los movimientos del turno en orden cronológico, cada uno con el saldo del
     * cajón después de aplicarlo.
     *
     * Sin esto, cada fila de la tabla de caja es un movimiento aislado y el
     * cajero tiene que sumar de memoria para saber cuánta plata hay después de
     * cada retiro.
     *
     * <b>La invariante:</b> el saldo de la última fila tiene que ser igual a
     * {@link #calcularEfectivoEsperado}. Esta lista es esa misma fórmula
     * descompuesta paso a paso, así que si las dos dejaran de coincidir, la
     * pantalla estaría contando la plata de una manera y el arqueo de otra.
     *
     * Tres detalles que hacen que la cuenta cierre:
     *
     * <ol>
     * <li><b>La fila APERTURA no suma.</b> Su monto ES el monto de apertura, del
     *     que ya se parte; sumarla contaría la plata inicial dos veces. Se muestra
     *     igual, con el saldo inicial, porque es el punto de partida de la columna.
     * <li><b>La fila CIERRE tampoco.</b> No es plata moviéndose: es el recuento
     *     final. Deja el saldo como estaba.
     * <li><b>El orden desempata por id.</b> Una venta y su movimiento de caja
     *     pueden caer en el mismo segundo; sin el desempate, cuál va primero es
     *     azar y la columna de saldo mostraría dos recorridos distintos para los
     *     mismos datos.
     * </ol>
     *
     * Verificado contra un turno real (el 40): 1,00 → +165 → +650 → −650 → +515
     * → −95 = 586,00, que es exactamente su monto_cierre y su diferencia 0,00.
     */
    public List<MovimientoConSaldo> movimientosConSaldo(CajaTurno turno) throws SQLException {
        List<MovimientoConSaldo> out = new ArrayList<>();
        if (turno == null) return out;

        List<CajaMovimiento> movs = new ArrayList<>(cajaMovimientoDAO.findByTurno(turno.getId()));
        movs.sort(Comparator
            .comparing(CajaMovimiento::getFechaMovimiento,
                       Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(CajaMovimiento::getId,
                       Comparator.nullsFirst(Comparator.naturalOrder())));

        BigDecimal saldo = turno.getMontoApertura() != null
            ? turno.getMontoApertura() : BigDecimal.ZERO;

        for (CajaMovimiento m : movs) {
            BigDecimal monto = m.getMonto() != null ? m.getMonto() : BigDecimal.ZERO;
            String tipo = m.getTipoMovimiento();

            if (TipoMovimientoCaja.VENTA_EFECTIVO.equals(tipo)
             || TipoMovimientoCaja.INGRESO.equals(tipo)) {
                saldo = saldo.add(monto);
            } else if (TipoMovimientoCaja.RETIRO.equals(tipo)
                    || TipoMovimientoCaja.EGRESO.equals(tipo)
                    || TipoMovimientoCaja.PAGO_PROVEEDOR.equals(tipo)) {
                saldo = saldo.subtract(monto);
            }
            // APERTURA y CIERRE: el saldo no cambia (ver el javadoc).

            out.add(new MovimientoConSaldo(m, saldo));
        }
        return out;
    }

    /**
     * Las cinco líneas del arqueo de un turno, calculadas de una sola vez.
     *
     * Existe por dos razones. La primera es que estas cinco cifras se venían
     * calculando por separado en la tabla del historial, en el cuadro de detalle
     * y en el diálogo de cierre, cada uno con su propia tanda de llamadas al
     * service. La segunda es de costo: {@code calcularEfectivoEsperado} y
     * {@code calcularDiferencia} hacen dos consultas cada una, y la tabla las
     * llamaba a las dos por fila — el esperado terminaba calculándose dos veces
     * por turno.
     */
    public static class ResumenTurno {
        public final BigDecimal ventasEfectivo;
        public final BigDecimal ingresosManuales;
        public final BigDecimal egresos;
        public final BigDecimal esperado;
        /** Null mientras el turno no esté cerrado: todavía no hubo arqueo. */
        public final BigDecimal diferencia;

        ResumenTurno(BigDecimal ventasEfectivo, BigDecimal ingresosManuales,
                     BigDecimal egresos, BigDecimal esperado, BigDecimal diferencia) {
            this.ventasEfectivo = ventasEfectivo;
            this.ingresosManuales = ingresosManuales;
            this.egresos = egresos;
            this.esperado = esperado;
            this.diferencia = diferencia;
        }

        public boolean tieneArqueo() { return diferencia != null; }
    }

    /**
     * El arqueo completo de un turno, con una sola pasada por los movimientos.
     *
     * Sirve tanto para un turno abierto como cerrado: las cifras salen siempre de
     * los movimientos, no de las columnas {@code monto_ventas}/{@code monto_retiros},
     * que solo se escriben al cerrar.
     */
    public ResumenTurno resumirTurno(CajaTurno turno) throws SQLException {
        if (turno == null) return new ResumenTurno(BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, null);

        BigDecimal ventas   = calcularVentasEfectivo(turno);
        BigDecimal ingresos = calcularIngresosManuales(turno);
        BigDecimal egresos  = calcularEgresos(turno);
        BigDecimal apertura = turno.getMontoApertura() != null
            ? turno.getMontoApertura() : BigDecimal.ZERO;

        // Misma cuenta que calcularEfectivoEsperado, con los sumandos que ya se
        // trajeron: apertura + (VENTA_EFECTIVO + INGRESO) − (RETIRO+EGRESO+PAGO_PROVEEDOR).
        BigDecimal esperado = apertura.add(ventas).add(ingresos).subtract(egresos);

        BigDecimal diferencia = null;
        if (EstadoCaja.CERRADO.equals(turno.getEstado())) {
            BigDecimal cierre = turno.getMontoCierre() != null
                ? turno.getMontoCierre() : BigDecimal.ZERO;
            diferencia = cierre.subtract(esperado);
        }
        return new ResumenTurno(ventas, ingresos, egresos, esperado, diferencia);
    }

    /**
     * Qué tan sano viene el arqueo, en dos números que se pueden accionar.
     *
     * NO es la suma de las diferencias. Esa era la métrica anterior y no servía
     * para nada: sumar importes con signo a lo largo de decenas de turnos o se
     * cancela solo, o —como pasaba acá— queda dominado por un único turno con un
     * dato absurdo, y en los dos casos el número se lee como error de la pantalla
     * y se ignora entero, tapando los turnos con problemas reales.
     *
     * Lo que sí sirve: CUÁNTOS turnos no cerraron exactos, y CUÁL fue el peor —
     * con su id, para poder ir a buscarlo.
     */
    public static class ResumenDiferencias {
        /** Turnos cerrados considerados (los abiertos no tienen arqueo todavía). */
        public final int turnosCerrados;
        /** Cuántos de esos cerraron con diferencia distinta de cero. */
        public final int conDiferencia;
        /** La diferencia más grande en valor absoluto, con su signo. Null si no hubo ninguna. */
        public final BigDecimal peorDiferencia;
        /** El turno de esa diferencia, para poder ir directo. Null si no hubo ninguna. */
        public final Integer peorTurnoId;

        ResumenDiferencias(int turnosCerrados, int conDiferencia,
                           BigDecimal peorDiferencia, Integer peorTurnoId) {
            this.turnosCerrados = turnosCerrados;
            this.conDiferencia = conDiferencia;
            this.peorDiferencia = peorDiferencia;
            this.peorTurnoId = peorTurnoId;
        }

        public boolean hayDiferencias() { return conDiferencia > 0; }
    }

    /**
     * Resume una lista de turnos ya cargada: así el contador refleja los filtros
     * que el usuario tenga puestos, y no el historial entero.
     *
     * Misma forma que {@code CompraService.resumirSaldos} y
     * {@code ProductoService.resumirStock}.
     */
    public ResumenDiferencias resumirDiferencias(List<CajaTurno> turnos) throws SQLException {
        int cerrados = 0, con = 0;
        BigDecimal peor = null;
        Integer peorId = null;

        for (CajaTurno t : turnos) {
            BigDecimal dif = resumirTurno(t).diferencia;
            if (dif == null) continue;      // turno abierto: todavía no hay arqueo
            cerrados++;
            if (dif.signum() == 0) continue;
            con++;
            if (peor == null || dif.abs().compareTo(peor.abs()) > 0) {
                peor = dif;
                peorId = t.getId();
            }
        }
        return new ResumenDiferencias(cerrados, con, peor, peorId);
    }

    /** El resumen sobre todo el historial. */
    public ResumenDiferencias resumenDiferencias() throws SQLException {
        return resumirDiferencias(getHistorialTurnos());
    }

    // --- GESTIÓN DE MOVIMIENTOS ---

    /**
     * Ingreso de dinero al cajon que no viene de una venta.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_MOVIMIENTOS
     */
    public void registrarIngreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_MOVIMIENTOS)) {
            throw new SinPermisoException(Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para registrar movimientos de caja.");
        }
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del ingreso debe ser mayor a $0.");
        CajaTurno turno = getTurnoActivo();
        if (turno == null) throw new IllegalStateException("Caja cerrada. No se pueden registrar ingresos.");
        registrarMovimientoInterno(turno.getId(), TipoMovimientoCaja.INGRESO, monto, descripcion, usuario);
    }

    /**
     * Retiro de dinero del cajon. Se descuenta del efectivo esperado al cierre.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_MOVIMIENTOS
     */
    public void registrarEgreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_MOVIMIENTOS)) {
            throw new SinPermisoException(Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para registrar movimientos de caja.");
        }
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del egreso debe ser mayor a $0.");
        CajaTurno turno = getTurnoActivo();
        if (turno == null) throw new IllegalStateException("Caja cerrada. No se pueden registrar egresos.");
        registrarMovimientoInterno(turno.getId(), TipoMovimientoCaja.EGRESO, monto, descripcion, usuario);
    }
    public List<CajaMovimiento> getMovimientosDelTurnoActual() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno == null) return List.of();

        return cajaMovimientoDAO.findByTurno(turno.getId());
    }

    public List<CajaTurno> getHistorialTurnos() throws SQLException {
        return cajaTurnoDAO.findAll();
    }

    /**
     * @return el turno, o null si no existe ese id.
     */
    public CajaTurno findById(Integer id) throws SQLException {
        return cajaTurnoDAO.findById(id);
    }
    
    private void registrarMovimientoInterno(Integer turnoId, String tipo, BigDecimal monto, String desc, Usuario usr) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            CajaMovimiento mov = new CajaMovimiento();
            mov.setCajaTurno(em.getReference(CajaTurno.class, turnoId)); // relación gestionada (FK)
            mov.setCajaTurnoId(turnoId);                                 // @Transient — compat
            mov.setTipoMovimiento(tipo);
            mov.setMonto(monto);
            mov.setDescripcion(desc);
            if (usr != null) mov.setUsuario(em.getReference(Usuario.class, usr.getId()));
            cajaMovimientoDAO.save(mov, em); // em.persist; fecha_movimiento la pone la BD (insertable=false)
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al registrar movimiento de caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // Totales por método de pago para el arqueo de caja (la consulta vive en VentaPagoDAO).
    public Map<String, BigDecimal> calcularTotalesPorMetodo(Integer turnoId) throws SQLException {
        return ventaPagoDAO.sumarPorFormaPagoPorTurno(turnoId);
    }

    // Versión convenience para el turno actual
    public Map<String, BigDecimal> calcularTotalesPorMetodoActual() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno == null) return Map.of();
        return calcularTotalesPorMetodo(turno.getId());
    }

}