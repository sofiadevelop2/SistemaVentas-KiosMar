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
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * Reglas de negocio de la caja: apertura y cierre de turnos, ingresos y retiros de
 * efectivo, arqueo (comparar el efectivo esperado contra el contado a mano) y consultas
 * del historial. Hay un único turno abierto a la vez. Los permisos que exige son
 * CAJA_APERTURA_CIERRE, CAJA_MOVIMIENTOS y CAJA_REPORTES, y la apertura y el cierre se
 * auditan en AuditoriaService. Las operaciones de varias tablas corren en una sola
 * transacción JPA (API estándar de persistencia).
 * <p>
 * Conceptos:
 * <ul>
 *   <li><b>Turno:</b> período entre que se abre y se cierra la caja ({@code caja_turnos}).
 *       Cada turno guarda con cuánto efectivo se abrió y con cuánto se cerró.</li>
 *   <li><b>Movimiento:</b> cada entrada o salida de efectivo del turno ({@code caja_movimientos}):
 *       apertura, venta en efectivo, ingreso manual, retiro, egreso, pago a proveedor y cierre.</li>
 *   <li><b>Arqueo:</b> contar el efectivo real del cajón y compararlo con el que el sistema
 *       espera. La diferencia (sobrante o faltante) queda registrada al cerrar.</li>
 * </ul>
 * Fórmula del efectivo esperado: apertura + ventas en efectivo + ingresos manuales - egresos.
 * Existe una sola implementación de esa cuenta ({@link #calcularEfectivoEsperado}) y el resto
 * de las pantallas y métodos se apoyan en ella, para que todas muestren el mismo número.
 * Todos los importes son {@code BigDecimal}: con {@code double} los centavos acumularían
 * errores de redondeo.
 */
public class CajaService {

    /** Acceso a la tabla de turnos (DAO: clase que encapsula las consultas a una tabla). */
    private final CajaTurnoDAO cajaTurnoDAO;
    /** Acceso a los movimientos de caja y a sus sumas por turno. */
    private final CajaMovimientoDAO cajaMovimientoDAO;
    /** Acceso a los pagos de venta, para los totales por método de pago. */
    private final VentaPagoDAO ventaPagoDAO;
    /** Se usa solo para contar las ventas de un turno. */
    private final com.kiosco.dao.VentaDAO ventaDAO;
    /** Deja constancia de quién abrió y cerró la caja. */
    private final AuditoriaService auditoriaService;
    /** Consulta de permisos del usuario. */
    private final UsuarioService usuarioService;

    public CajaService() {
        this.cajaTurnoDAO = new CajaTurnoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.ventaPagoDAO = new VentaPagoDAO();
        this.ventaDAO = new com.kiosco.dao.VentaDAO();
        this.auditoriaService = new AuditoriaService();
        // No hay ciclo de construcción porque UsuarioService crea su CajaService de forma
        // perezosa.
        this.usuarioService = new UsuarioService();
    }

    /** @return el turno abierto en este momento, o null si la caja está cerrada. */
    public CajaTurno getTurnoActivo() throws SQLException {
        return cajaTurnoDAO.findTurnoActivo();
    }

    /** @return true si hay un turno abierto (de hoy o de un día anterior que nunca se cerró). */
    public boolean isCajaAbierta() throws SQLException {
        return getTurnoActivo() != null;
    }

    /** Mismo resultado que {@link #isCajaAbierta()}; es un nombre alternativo que usan algunas pantallas. */
    public boolean hayCajaAbierta() throws SQLException {
        return isCajaAbierta();
    }

    /**
     * @return true si hay un turno abierto Y se abrió en la fecha de hoy. Un turno que quedó
     *         abierto de un día anterior devuelve false, lo que permite avisar que falta cerrarlo.
     */
    public boolean hayCajaAbiertaHoy() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno == null) return false;
        return turno.getFechaApertura().toLocalDate().equals(LocalDate.now());
    }

    /** @return el turno abierto solo si se abrió hoy; null si no hay turno o es de un día anterior. */
    public CajaTurno getTurnoActivoHoy() throws SQLException {
        CajaTurno turno = getTurnoActivo();
        if (turno != null && turno.getFechaApertura().toLocalDate().equals(LocalDate.now())) {
            return turno;
        }
        return null;
    }
    

    /**
     * Valida un importe de caja: rechaza negativos, importes con más de dos decimales
     * (que se redondearían en silencio) y valores fuera de rango que terminarían en un
     * error técnico de Hibernate.
     *
     * @param permiteCero true para apertura/cierre (una caja puede abrir o contarse en $0)
     */
    private static void validarMonto(BigDecimal monto, String nombre, boolean permiteCero) {
        com.kiosco.util.Montos.validar(monto, nombre, permiteCero);
    }

    /**
     * Abre un turno de caja. Falla si ya hay uno abierto: el sistema admite un único turno activo a la vez.
     * <p>
     * Pasos: 1) verificar el permiso, 2) validar el monto inicial (puede ser $0), 3) verificar que
     * no haya otra caja abierta, 4) en una transacción crear el turno en estado ABIERTO y su
     * movimiento APERTURA, 5) auditar. El movimiento APERTURA deja el efectivo inicial como primera
     * fila del listado de movimientos del turno.
     *
     * @param montoInicial efectivo con el que arranca el cajón (el "cambio" o fondo de caja)
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_APERTURA_CIERRE
     * @throws IllegalArgumentException si el monto es nulo, negativo, con más de 2 decimales o excede el máximo
     * @throws IllegalStateException si ya existe una caja abierta
     * @throws SQLException si falla la base; en ese caso se deshace todo (rollback)
     */
    public void abrirCaja(Usuario usuario, BigDecimal montoInicial) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_APERTURA_CIERRE)) {
            throw new SinPermisoException(Permisos.CAJA_APERTURA_CIERRE,
                "No tiene permiso para abrir caja.");
        }
        validarMonto(montoInicial, "El monto de apertura", true);
        if (isCajaAbierta()) {
            throw new IllegalStateException("Ya existe una caja abierta.");
        }

        // Turno + movimiento de apertura en UNA sola transacción JPA (atómica en InnoDB, el motor
        // de tablas de MySQL que soporta transacciones): se guardan los dos o ninguno, así que si
        // falla el movimiento el turno no queda ABIERTO sin su registro de apertura.
        // El EntityManager es la "sesión" de JPA con la base; se abre y se cierra en cada operación.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // Se lee el usuario por id (no merge): copiar el objeto de la sesión pisaría datos
            // que cambiaron después del login (activo, contraseña, rol).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            CajaTurno turno = new CajaTurno();
            turno.setUsuario(usuarioGestionado);
            turno.setFechaApertura(LocalDateTime.now());
            turno.setMontoApertura(montoInicial);
            turno.setEstado(EstadoCaja.ABIERTO);
            em.persist(turno);
            em.flush(); // popula turno.id para el movimiento

            cajaMovimientoDAO.save(nuevoMovimiento(turno, TipoMovimientoCaja.APERTURA, montoInicial,
                "Apertura de Caja", usuarioGestionado, null, null), em);

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            // rollback: deshace lo hecho en la transacción para no dejar datos a medias.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            // Se envuelve para preservar el contrato throws SQLException que capturan los diálogos
            throw new SQLException("Error al abrir caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "ABRIR_CAJA", "caja_turnos", "Monto inicial: " + montoInicial);
    }
    
    /**
     * Cierra el turno activo con el efectivo contado a mano y deja registrada la diferencia contra lo esperado.
     * <p>
     * Pasos: 1) verificar permiso y validar el monto contado, 2) calcular el efectivo esperado con la
     * fórmula única, 3) obtener los totales de ventas y egresos para guardarlos en el turno, 4) en
     * una transacción marcar el turno como CERRADO (fecha, monto contado, observaciones con la
     * diferencia, totales) y registrar el movimiento CIERRE, 5) auditar con esperado, contado y diferencia.
     * <p>
     * La diferencia es contado menos esperado: negativa significa faltante en el cajón y positiva, sobrante.
     * Cerrar con diferencia no está prohibido; queda asentada para que se pueda revisar después.
     *
     * @param montoFisico   efectivo contado a mano al cerrar (puede ser $0)
     * @param observaciones nota opcional del cajero; se le agrega la diferencia calculada
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_APERTURA_CIERRE
     * @throws IllegalArgumentException si el monto contado es inválido
     * @throws IllegalStateException si no hay una caja abierta
     * @throws SQLException si falla la base; se deshace todo (rollback)
     */
    public void cerrarCaja(BigDecimal montoFisico, String observaciones, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_APERTURA_CIERRE)) {
            throw new SinPermisoException(Permisos.CAJA_APERTURA_CIERRE,
                "No tiene permiso para cerrar caja.");
        }
        validarMonto(montoFisico, "El efectivo contado", true);
        CajaTurno turno = getTurnoActivo();
        if (turno == null) {
            throw new IllegalStateException("No hay caja abierta para cerrar.");
        }

        BigDecimal saldoEsperado;
        BigDecimal diferencia;

        // UPDATE del turno + movimiento de cierre en UNA sola transacción JPA.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            // El turno se relee BLOQUEADO hasta el commit y tiene que seguir abierto: si dos
            // ventanas cierran el mismo turno, la segunda se rechaza en vez de pisar el primer
            // cierre; y una venta que llega en el medio espera (también bloquea el turno).
            CajaTurno managed = em.find(CajaTurno.class, turno.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (!EstadoCaja.ABIERTO.equals(managed.getEstado()))
                throw new IllegalStateException("La caja ya fue cerrada (quizás desde otra ventana).");

            // 1. Efectivo esperado: fuente única (calcularEfectivoEsperado), para no contar dos
            //    veces. Se calcula con el turno ya bloqueado, así no queda afuera nada.
            saldoEsperado = calcularEfectivoEsperado(managed);
            diferencia = montoFisico.subtract(saldoEsperado);

            // 2. Contadores para guardar en el turno (display / auditoría)
            BigDecimal ventas  = cajaMovimientoDAO.sumarVentasEfectivoPorTurno(managed.getId());
            BigDecimal egresos = cajaMovimientoDAO.sumarEgresosPorTurno(managed.getId());

            managed.setFechaCierre(LocalDateTime.now());
            managed.setMontoCierre(montoFisico); // lo que hay físicamente
            managed.setEstado(EstadoCaja.CERRADO);
            // El " | " separa la nota del cajero de la diferencia calculada; sin nota no hay
            // nada que separar, así que no se agrega para no dejar un pipe colgando.
            // La diferencia se formatea con Formato.moneda para coincidir con el resto de la pantalla.
            String nota = observaciones == null ? "" : observaciones.trim();
            String detalleDif = "Diferencia: " + com.kiosco.util.Formato.moneda(diferencia);
            managed.setObservaciones(nota.isEmpty() ? detalleDif : nota + " | " + detalleDif);
            // Contadores finales (valor autoritativo, calculado en este cierre)
            managed.setMontoVentas(ventas);
            managed.setMontoRetiros(egresos);
            // dirty-checking: JPA detecta los cambios y hace el UPDATE al flush

            cajaMovimientoDAO.save(nuevoMovimiento(managed, TipoMovimientoCaja.CIERRE, montoFisico,
                "Cierre de Caja. Dif: " + diferencia, usuarioGestionado, null, null), em);

            em.getTransaction().commit();
        } catch (IllegalStateException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al cerrar caja: " + e.getMessage(), e);
        } finally {
            // Cubre también una SQLException del cálculo del esperado: no deja el bloqueo tomado.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "CERRAR_CAJA", "caja_turnos",
            "Cierre ID: " + turno.getId() + 
            " | Sistema: $" + com.kiosco.util.Formato.numero(saldoEsperado) +
            " | Reportado: $" + com.kiosco.util.Formato.numero(montoFisico) +
            " | Diferencia: $" + com.kiosco.util.Formato.numero(diferencia));
        
    }

    /**
     * Ventas en efectivo del turno (solo VENTA_EFECTIVO), calculadas en vivo.
     * Las ventas con tarjeta, transferencia o cuenta corriente no mueven el cajón y no se incluyen.
     *
     * Existe para que la UI no lea caja_turnos.monto_ventas: esa columna solo se escribe
     * al CERRAR el turno, así que con el turno abierto está en cero.
     *
     * Misma fuente que usa cerrarCaja, para que el número que se ve durante el turno sea
     * el mismo que queda guardado al cerrarlo.
     */
    public BigDecimal calcularVentasEfectivo(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarVentasEfectivoPorTurno(turno.getId());
    }

    /**
     * Egresos del turno (RETIRO + EGRESO + PAGO_PROVEEDOR), calculados en vivo: todo el efectivo que salió del cajón.
     * Incluye PAGO_PROVEEDOR para que "Retiros" y "Efectivo esperado" cierren entre sí
     * en el diálogo de cierre.
     */
    public BigDecimal calcularEgresos(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());
    }

    /**
     * Ingresos MANUALES del turno (INGRESO), sin las ventas en efectivo.
     * Se muestran aparte porque es plata real en el cajón que no es una venta, y sin
     * ella el arqueo no cierra.
     */
    public BigDecimal calcularIngresosManuales(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarIngresosManualesPorTurno(turno.getId());
    }

    /**
     * Efectivo esperado en caja para un turno: monto de apertura
     * + ingresos en efectivo (VENTA_EFECTIVO + INGRESO)
     * − egresos (RETIRO + EGRESO + PAGO_PROVEEDOR).
     * FUENTE ÚNICA de verdad: la usan el cierre de caja y el panel de control,
     * para que el número no pueda divergir entre la UI y el service.
     * Es lo que debería haber en el cajón: se compara con lo contado a mano al cerrar.
     *
     * @return el efectivo esperado, o cero si el turno es null
     */
    public BigDecimal calcularEfectivoEsperado(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        BigDecimal ingresos = cajaMovimientoDAO.sumarIngresosPorTurno(turno.getId()); // VENTA_EFECTIVO + INGRESO
        BigDecimal egresos  = cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());  // RETIRO + EGRESO + PAGO_PROVEEDOR
        return turno.getMontoApertura().add(ingresos).subtract(egresos);
    }

    /**
     * La diferencia de arqueo de un turno, o null si todavía no la tiene.
     *
     * FUENTE ÚNICA: se apoya en {@link #calcularEfectivoEsperado}, la misma cuenta que
     * usa el cierre, de modo que todas las pantallas muestren el mismo número.
     *
     * DEVUELVE NULL SEGÚN EL ESTADO del turno, no según monto_cierre: el constructor de
     * CajaTurno hace {@code montoCierre = BigDecimal.ZERO}, así que <b>esa columna nunca
     * está en NULL</b>, ni en turnos abiertos ni cerrados. Usarla para decidir si hay
     * arqueo mostraría, por ejemplo, "Diferencia: $-1.000,00" en un turno recién abierto
     * con $1.000 que todavía no se contó.
     *
     * @return contado menos esperado (negativo = faltante, positivo = sobrante); null si el turno está
     *         abierto o es null
     */
    public BigDecimal calcularDiferencia(CajaTurno turno) throws SQLException {
        return resumirTurno(turno).diferencia;
    }

    /**
     * El día del turno más viejo, o hoy si todavía no hay ninguno.
     *
     * Lo usa el botón "Limpiar" del historial para poner el "Desde" en una fecha que
     * abarque todo el historial, de modo que el rango de los selectores coincida con
     * lo que muestra la tabla.
     */
    public LocalDate fechaPrimerTurno() throws SQLException {
        LocalDateTime primera = cajaTurnoDAO.findFechaAperturaMasAntigua();
        return primera != null ? primera.toLocalDate() : LocalDate.now();
    }

    /**
     * Turnos cuya fecha de apertura cae entre dos fechas, ambas inclusive (estén abiertos o cerrados).
     * Si falta alguna de las dos fechas devuelve el historial completo.
     *
     * El {@code hasta} se estira al final del día antes de consultar: si no, buscar
     * "del 1 al 26" con las fechas a medianoche dejaría afuera todos los turnos del
     * día 26 salvo uno abierto exactamente a las 00:00.
     *
     * @throws SinPermisoException si el usuario no tiene CAJA_REPORTES.
     * @throws IllegalArgumentException si {@code desde} es posterior a {@code hasta}
     */
    public List<CajaTurno> getHistorialTurnos(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_REPORTES)) {
            throw new SinPermisoException(Permisos.CAJA_REPORTES,
                "No tiene permiso para ver el historial de caja.");
        }
        if (desde == null || hasta == null) return getHistorialTurnos(usuario);
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException(
                "La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        return cajaTurnoDAO.findByFechaApertura(desde.atStartOfDay(), hasta.atTime(23, 59, 59));
    }

    /**
     * Cuántas ventas lleva el turno, sin contar las anuladas.
     *
     * Indica cuánto trabajo hubo en el turno. Cuenta TODAS las ventas, no solo las que
     * entraron en efectivo: cuánta plata hay en el cajón lo contesta el recuadro
     * "En Caja".
     */
    public long contarVentasDelTurno(CajaTurno turno) throws SQLException {
        if (turno == null) return 0;
        return ventaDAO.contarPorTurno(turno.getId());
    }

    /** Un movimiento del turno con cuánta plata quedó en el cajón después de él (una fila de la grilla de movimientos). */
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
     * cajón después de aplicarlo, para que el cajero no tenga que sumar de memoria.
     *
     * <b>La invariante:</b> el saldo de la última fila tiene que ser igual a
     * {@link #calcularEfectivoEsperado}. Esta lista es esa misma fórmula descompuesta
     * paso a paso; si dejaran de coincidir, la pantalla contaría la plata de una manera
     * y el arqueo de otra.
     *
     * Detalles que hacen que la cuenta cierre:
     *
     * <ol>
     * <li><b>La fila APERTURA no suma.</b> Su monto ES el monto de apertura, del
     *     que ya se parte; sumarla contaría la plata inicial dos veces. Se muestra
     *     igual, con el saldo inicial, porque es el punto de partida de la columna.
     * <li><b>La fila CIERRE tampoco.</b> No es plata moviéndose: es el recuento
     *     final. Deja el saldo como estaba.
     * <li><b>El orden desempata por id.</b> Una venta y su movimiento de caja
     *     pueden caer en el mismo segundo; sin el desempate el orden sería
     *     arbitrario y la columna de saldo podría variar para los mismos datos.
     * </ol>
     */
    public List<MovimientoConSaldo> movimientosConSaldo(CajaTurno turno) throws SQLException {
        List<MovimientoConSaldo> out = new ArrayList<>();
        if (turno == null) return out;

        // 1) Orden cronológico estable (fecha, y a igual fecha por id).
        List<CajaMovimiento> movs = new ArrayList<>(cajaMovimientoDAO.findByTurno(turno.getId()));
        movs.sort(Comparator
            .comparing(CajaMovimiento::getFechaMovimiento,
                       Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(CajaMovimiento::getId,
                       Comparator.nullsFirst(Comparator.naturalOrder())));

        // 2) El saldo arranca en el monto de apertura y se va acumulando fila por fila.
        BigDecimal saldo = turno.getMontoApertura() != null
            ? turno.getMontoApertura() : BigDecimal.ZERO;

        for (CajaMovimiento m : movs) {
            BigDecimal monto = m.getMonto() != null ? m.getMonto() : BigDecimal.ZERO;
            String tipo = m.getTipoMovimiento();

            // Entran al cajón: ventas en efectivo e ingresos manuales. Salen: retiros, egresos
            // y pagos a proveedores.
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
     * Se calculan juntas para que la tabla del historial, el cuadro de detalle y el
     * diálogo de cierre muestren las mismas cifras, y por costo: calcularEfectivoEsperado
     * y calcularDiferencia hacen dos consultas cada una, y por separado el esperado se
     * calcularía dos veces por turno.
     * <p>
     * Campos: ventas en efectivo, ingresos manuales, egresos, efectivo esperado y diferencia
     * (esta última solo existe cuando el turno ya está cerrado).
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

        /** @return true si el turno ya se cerró y por lo tanto hay una diferencia de arqueo. */
        public boolean tieneArqueo() { return diferencia != null; }
    }

    /**
     * El arqueo completo de un turno, con una sola pasada por los movimientos.
     *
     * Sirve tanto para un turno abierto como cerrado: las cifras salen siempre de
     * los movimientos, no de las columnas {@code monto_ventas}/{@code monto_retiros},
     * que solo se escriben al cerrar.
     * La diferencia solo se calcula si el turno está CERRADO (contado menos esperado); en un turno
     * abierto queda en null. Un turno null devuelve todo en cero.
     */
    public ResumenTurno resumirTurno(CajaTurno turno) throws SQLException {
        if (turno == null) return new ResumenTurno(BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, null);

        BigDecimal ventas   = calcularVentasEfectivo(turno);
        BigDecimal ingresos = calcularIngresosManuales(turno);
        BigDecimal egresos  = calcularEgresos(turno);
        BigDecimal apertura = turno.getMontoApertura() != null
            ? turno.getMontoApertura() : BigDecimal.ZERO;

        // Misma cuenta que calcularEfectivoEsperado, con los sumandos ya traídos:
        // apertura + (VENTA_EFECTIVO + INGRESO) − (RETIRO + EGRESO + PAGO_PROVEEDOR).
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
     * Qué tan sano viene el arqueo, en dos números que se pueden accionar: CUÁNTOS
     * turnos no cerraron exactos, y CUÁL fue el peor (con su id, para ir a buscarlo).
     *
     * NO es la suma de las diferencias: sumar importes con signo a lo largo de muchos
     * turnos se cancela solo o queda dominado por un único turno con un dato absurdo,
     * y el número termina ignorándose y tapando los turnos con problemas reales.
     */
    public static class ResumenDiferencias {
        /** Turnos cerrados considerados (los abiertos no tienen arqueo todavía). */
        public final int turnosCerrados;
        /** Cuántos de esos cerraron con diferencia distinta de cero (faltante o sobrante). */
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

        /** @return true si al menos un turno cerrado tuvo diferencia. */
        public boolean hayDiferencias() { return conDiferencia > 0; }
    }

    /**
     * Resume una lista de turnos ya cargada: así el contador refleja los filtros
     * que el usuario tenga puestos, y no el historial entero. Misma forma que
     * {@code CompraService.resumirSaldos} y {@code ProductoService.resumirStock}.
     * Recorre los turnos: ignora los abiertos, cuenta los cerrados y, entre los que tienen
     * diferencia, se queda con la de mayor valor absoluto (con su signo y el id del turno).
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

    // --- Gestión de movimientos ---

    /**
     * Ingreso de dinero al cajón que no viene de una venta (por ejemplo, el dueño deja cambio).
     * Suma al efectivo esperado al cierre. Exige una caja abierta y un monto mayor a cero.
     *
     * @param descripcion motivo del ingreso, que queda visible en el listado de movimientos
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_MOVIMIENTOS
     * @throws IllegalArgumentException si el monto es nulo, cero, negativo o inválido
     * @throws IllegalStateException si la caja está cerrada
     */
    public void registrarIngreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_MOVIMIENTOS)) {
            throw new SinPermisoException(Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para registrar movimientos de caja.");
        }
        // Primero el mensaje de signo propio de esta operación; después escala (2 decimales) y máximo.
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del ingreso debe ser mayor a $0.");
        validarMonto(monto, "El monto del ingreso", false);
        registrarMovimientoInterno(TipoMovimientoCaja.INGRESO, monto, descripcion, usuario, "registrar ingresos");
    }

    /**
     * Retiro de dinero del cajón (por ejemplo, gastos menores o retiro del dueño). Se descuenta del
     * efectivo esperado al cierre. Exige una caja abierta y un monto mayor a cero.
     *
     * @param descripcion motivo del egreso, que queda visible en el listado de movimientos
     * @throws SinPermisoException si el usuario no tiene el permiso CAJA_MOVIMIENTOS
     * @throws IllegalArgumentException si el monto es nulo, cero, negativo o inválido
     * @throws IllegalStateException si la caja está cerrada
     */
    public void registrarEgreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_MOVIMIENTOS)) {
            throw new SinPermisoException(Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para registrar movimientos de caja.");
        }
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del egreso debe ser mayor a $0.");
        validarMonto(monto, "El monto del egreso", false);
        registrarMovimientoInterno(TipoMovimientoCaja.EGRESO, monto, descripcion, usuario, "retirar");
    }

    /**
     * Rechaza sacar de la caja más efectivo del que hay: el cajón no puede quedar en negativo.
     * La usan todos los egresos de efectivo (retiros, devoluciones, anulaciones y pagos a
     * proveedores), con la misma cuenta del arqueo ({@link #calcularEfectivoEsperado}).
     *
     * @param accion qué se intenta hacer, para el mensaje (por ejemplo "devolver")
     * @throws IllegalStateException si el monto supera el efectivo disponible
     */
    public void exigirEfectivoDisponible(CajaTurno turno, BigDecimal monto, String accion) throws SQLException {
        BigDecimal disponible = calcularEfectivoEsperado(turno);
        if (monto.compareTo(disponible) > 0)
            throw new IllegalStateException("No alcanza el efectivo de la caja para " + accion + " $"
                + com.kiosco.util.Formato.numero(monto) + ": hay disponible $"
                + com.kiosco.util.Formato.numero(disponible) + ".");
    }

    /**
     * Historial completo de turnos, sin filtro de fechas.
     *
     * @throws SinPermisoException si el usuario no tiene CAJA_REPORTES (ver el overload con fechas).
     */
    public List<CajaTurno> getHistorialTurnos(Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CAJA_REPORTES)) {
            throw new SinPermisoException(Permisos.CAJA_REPORTES,
                "No tiene permiso para ver el historial de caja.");
        }
        return cajaTurnoDAO.findAll();
    }

    /**
     * Busca un turno por su identificador.
     *
     * @return el turno, o null si no existe ese id.
     */
    public CajaTurno findById(Integer id) throws SQLException {
        return cajaTurnoDAO.findById(id);
    }
    
    /**
     * Ingreso o egreso manual (botones de Control de Caja), en su propia transacción. Los
     * permisos y el monto ya los validó quien lo llama; el resto lo hace {@link #asentar}.
     */
    private void registrarMovimientoInterno(String tipo, BigDecimal monto, String desc, Usuario usr,
                                            String accion) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            asentar(tipo, monto, desc, null, null, accion, usr, em);
            em.getTransaction().commit();
        } catch (IllegalStateException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e; // caja cerrada o sin efectivo: es un aviso para el usuario, no una falla
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al registrar movimiento de caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Único lugar que mueve dinero de la caja desde una operación: venta, cobro de fiado,
     * compra, pago a proveedor, anulación, devolución, o un ingreso o retiro manual. Corre
     * dentro de la transacción de quien llama: si esa operación falla, el movimiento se deshace
     * con ella.
     * <ul>
     *   <li>Exige una caja abierta.</li>
     *   <li>Un EGRESO exige además que alcance el efectivo (el cajón no queda en negativo).</li>
     *   <li>El turno queda bloqueado hasta el commit: dos salidas simultáneas no pueden pasar
     *       las dos el control de efectivo disponible.</li>
     * </ul>
     *
     * @param referenciaId   id de lo que originó el movimiento (venta, compra, cuenta), o null
     * @param referenciaTipo de qué tipo es esa referencia ({@code ReferenciaTipo}), o null
     * @param accion         qué se está haciendo, para los avisos: "devolver", "pagar"...
     * @throws IllegalStateException si la caja está cerrada o no alcanza el efectivo
     */
    public void asentar(String tipo, BigDecimal monto, String descripcion, Integer referenciaId,
                        String referenciaTipo, String accion, Usuario usuario,
                        EntityManager em) throws SQLException {
        CajaTurno activo = getTurnoActivo();
        if (activo == null)
            throw new IllegalStateException("Caja cerrada: abrí la caja para " + accion + ".");
        CajaTurno turno = em.find(CajaTurno.class, activo.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (TipoMovimientoCaja.EGRESO.equals(tipo)) exigirEfectivoDisponible(turno, monto, accion);
        Usuario u = usuario != null ? em.getReference(Usuario.class, usuario.getId()) : null;
        cajaMovimientoDAO.save(nuevoMovimiento(turno, tipo, monto, descripcion, u, referenciaId, referenciaTipo), em);
    }

    /** Arma un movimiento de caja (sin guardarlo). La fecha la pone la base al insertarlo. */
    private static CajaMovimiento nuevoMovimiento(CajaTurno turno, String tipo, BigDecimal monto,
                                                  String descripcion, Usuario usuario,
                                                  Integer referenciaId, String referenciaTipo) {
        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turno);
        mov.setCajaTurnoId(turno.getId()); // @Transient: campo no persistido, por compatibilidad
        mov.setTipoMovimiento(tipo);
        mov.setMonto(monto);
        mov.setDescripcion(descripcion);
        mov.setUsuario(usuario);
        mov.setReferenciaId(referenciaId);
        mov.setReferenciaTipo(referenciaTipo);
        return mov;
    }

    /**
     * Totales cobrados en el turno agrupados por método de pago (efectivo, tarjeta, transferencia, etc.),
     * para el arqueo. La consulta vive en {@code VentaPagoDAO}.
     *
     * @param turnoId identificador del turno
     * @return mapa método de pago a total
     */
    public Map<String, BigDecimal> calcularTotalesPorMetodo(Integer turnoId) throws SQLException {
        return ventaPagoDAO.sumarPorFormaPagoPorTurno(turnoId);
    }

}