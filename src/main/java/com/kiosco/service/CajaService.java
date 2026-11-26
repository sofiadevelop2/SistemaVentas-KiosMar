package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.dao.CajaMovimientoDAO;
import com.kiosco.dao.CajaTurnoDAO;
import com.kiosco.infra.GestorDePermisos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.CajaMovimiento;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MANEJA la caja: abrirla, cerrarla, meter y sacar efectivo, y calcular cuánto tiene que haber.
//
// Ejemplo: se abre con $5.000 de cambio, se vende $20.000 en efectivo y se retiran $3.000 →
// tiene que haber $22.000. Al cerrar se cuentan $21.900 → faltan $100 (queda anotado).
//
// Palabras:
// - Turno: desde que se abre la caja hasta que se cierra. Hay uno solo abierto a la vez.
// - Movimiento: cada entrada o salida de efectivo (apertura, venta, ingreso, egreso, cierre).
// - Arqueo: contar la plata del cajón y compararla con la que tendría que haber.
//
// La cuenta de lo que tiene que haber es siempre la misma:
// apertura + ventas en efectivo + ingresos − egresos.
// Está en un solo lugar (calcularEfectivoEsperado) y todas las pantallas la usan, así
// muestran el mismo número.
//
// Mapa del archivo:
// - abrirCaja / cerrarCaja: abrir y cerrar el turno (permiso CAJA_APERTURA_CIERRE).
// - registrarIngreso / registrarEgreso: meter o sacar efectivo a mano (permiso CAJA_MOVIMIENTOS).
// - calcular...: ventas, ingresos, egresos y lo que tiene que haber.
// - movimientosConSaldo / resumirTurno / resumirTurnos: lo que muestran las pantallas.
// - getHistorialTurnos: los turnos viejos (permiso CAJA_REPORTES).
// - asentar: el único lugar por donde entra o sale plata de la caja.
//
// Quién lo usa:
//   - pantallas: AperturaCajaDialog, CierreCajaDialog, ControlCajaPanel, DetalleTurnoDialog y otras.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: CompraService, CuentaCorrienteService, CuentaPagarService, UsuarioService y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.getReference(Clase, número): usar algo solo por su número, sin leerlo entero.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// ═══════════════════════════════════════════════════════════════════════════════
public class CajaService {

    // Lee y escribe los turnos de caja.
    private final CajaTurnoDAO cajaTurnoDAO;
    // Lee y escribe los movimientos, y los suma por turno.
    private final CajaMovimientoDAO cajaMovimientoDAO;
    // Deja en Logs quién abrió, cerró, metió o sacó plata.
    private final AuditoriaService auditoriaService;

    // Crea el service con sus ayudantes.
    public CajaService() {
        this.cajaTurnoDAO = new CajaTurnoDAO();
        this.cajaMovimientoDAO = new CajaMovimientoDAO();
        this.auditoriaService = new AuditoriaService();
    }

    // El turno abierto ahora, o null si la caja está cerrada.
    public CajaTurno getTurnoActivo() throws SQLException {
        return cajaTurnoDAO.findTurnoActivo();
    }

    // true si hay un turno abierto (de hoy, o de otro día que nunca se cerró).
    // Para saber de qué día es: getTurnoActivo().seAbrioHoy().
    public boolean hayCajaAbierta() throws SQLException {
        return getTurnoActivo() != null;
    }
    

    // Revisa un importe de caja: no negativo, hasta 2 decimales y no más del máximo.
    // permiteCero = true para abrir o cerrar (una caja puede abrirse o contarse en $0).
    private static void validarMonto(BigDecimal monto, String nombre, boolean permiteCero) {
        com.kiosco.util.Montos.validar(monto, nombre, permiteCero);
    }

    // Abre un turno de caja con el efectivo para dar cambio.
    // Ejemplo: abrirCaja(rocio, 5000) → turno ABIERTO y primer movimiento "Apertura de Caja $5.000".
    // 1) Permiso CAJA_APERTURA_CIERRE.
    // 2) Monto válido (puede ser $0).
    // 3) No puede haber otra caja abierta.
    // 4) Crea el turno y su movimiento APERTURA, juntos (o los dos o ninguno).
    // 5) Logs.
    public void abrirCaja(Usuario usuario, BigDecimal montoInicial) throws SQLException {
        // 1) Permiso.
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_APERTURA_CIERRE,
            "No tiene permiso para abrir caja.");
        // 2) Monto.
        validarMonto(montoInicial, "El monto de apertura", true);
        // 3) ¿Ya hay una abierta?
        if (hayCajaAbierta()) {
            throw new IllegalStateException("Ya existe una caja abierta.");
        }

        // 4) Turno y movimiento de apertura, juntos.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // El usuario se lee de la base por id (el de la sesión puede estar viejo).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            CajaTurno turno = new CajaTurno();
            turno.setUsuario(usuarioGestionado);
            turno.setFechaApertura(LocalDateTime.now());
            turno.setMontoApertura(montoInicial);
            turno.setEstado(EstadoCaja.ABIERTO);
            em.persist(turno);
            em.flush(); // ahora el turno tiene su id

            cajaMovimientoDAO.save(nuevoMovimiento(turno, TipoMovimientoCaja.APERTURA, montoInicial,
                "Apertura de Caja", usuarioGestionado, null, null), em);

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            // Algo falló: se deshace todo.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            // Dos aperturas a la vez: la base deja abrir una sola y la otra llega acá.
            if (esChoqueDeClaveUnica(e)) throw new IllegalStateException("Ya existe una caja abierta.");
            // Otra falla de la base: se avisa como SQLException, que es lo que esperan las pantallas.
            throw new SQLException("Error al abrir caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        // 5) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ABRIR_CAJA, "caja_turnos", "Monto inicial: " + montoInicial);
    }

    // ¿El error fue por repetir algo que tiene que ser único en la base? (código SQL "23000")
    // Ejemplo: dos ventanas abren la caja a la vez → la segunda choca → true.
    private static boolean esChoqueDeClaveUnica(Throwable error) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            if (causa instanceof java.sql.SQLIntegrityConstraintViolationException) return true;
            if (causa instanceof java.sql.SQLException
                    && "23000".equals(((java.sql.SQLException) causa).getSQLState())) return true;
        }
        return false;
    }
    
    // Cierra el turno con el efectivo contado a mano y anota la diferencia.
    // Ejemplo: tiene que haber $22.000, se cuentan $21.900 → diferencia -$100 (faltan $100).
    // Diferencia = contado − lo que tiene que haber: negativa = falta plata; positiva = sobra.
    // Se puede cerrar con diferencia: queda anotada para revisarla después.
    // 1) Permiso CAJA_APERTURA_CIERRE, monto válido y que haya caja abierta.
    // 2) Lee el turno bloqueado y que siga abierto (si se cerró desde otra ventana, avisa).
    // 3) Calcula lo que tiene que haber y la diferencia.
    // 4) Guarda en el turno: CERRADO, lo contado, la nota con la diferencia, ventas y egresos.
    // 5) Movimiento CIERRE y Logs, todo junto (si Logs falla, no se cierra).
    public void cerrarCaja(BigDecimal montoFisico, String observaciones, Usuario usuario) throws SQLException {
        // 1) Permiso, monto y caja abierta.
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_APERTURA_CIERRE,
            "No tiene permiso para cerrar caja.");
        validarMonto(montoFisico, "El efectivo contado", true);
        CajaTurno turno = getTurnoActivo();
        if (turno == null) {
            throw new IllegalStateException("No hay caja abierta para cerrar.");
        }

        BigDecimal saldoEsperado;
        BigDecimal diferencia;

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());

            // 2) El turno, bloqueado hasta el final. Si dos ventanas cierran a la vez, la segunda
            //    se rechaza; una venta que llega en el medio espera.
            CajaTurno managed = em.find(CajaTurno.class, turno.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (!EstadoCaja.ABIERTO.equals(managed.getEstado()))
                throw new IllegalStateException("La caja ya fue cerrada (quizás desde otra ventana).");

            // 3) Lo que tiene que haber (con el turno ya bloqueado, no se escapa nada) y la diferencia.
            saldoEsperado = calcularEfectivoEsperado(managed);
            diferencia = montoFisico.subtract(saldoEsperado);

            // 4) Guardar en el turno: ventas, egresos, lo contado y la nota.
            BigDecimal ventas  = cajaMovimientoDAO.sumarVentasEfectivoPorTurno(managed.getId());
            BigDecimal egresos = cajaMovimientoDAO.sumarEgresosPorTurno(managed.getId());

            managed.setFechaCierre(LocalDateTime.now());
            managed.setMontoCierre(montoFisico); // lo que hay físicamente
            managed.setEstado(EstadoCaja.CERRADO);
            // Nota: "lo que escribió el cajero | Diferencia: -$100,00" (sin nota, solo la diferencia).
            String nota = observaciones == null ? "" : observaciones.trim();
            String detalleDif = "Diferencia: " + com.kiosco.util.Formato.moneda(diferencia);
            managed.setObservaciones(nota.isEmpty() ? detalleDif : nota + " | " + detalleDif);
            managed.setMontoVentas(ventas);
            managed.setMontoRetiros(egresos);
            // (JPA ve que el turno cambió y lo guarda solo al confirmar.)

            // 5) Movimiento CIERRE y Logs, juntos.
            cajaMovimientoDAO.save(nuevoMovimiento(managed, TipoMovimientoCaja.CIERRE, montoFisico,
                "Cierre de Caja. Dif: " + diferencia, usuarioGestionado, null, null), em);

            auditoriaService.registrarEnLaTransaccion(em, usuario, AccionAuditoria.CERRAR_CAJA, "caja_turnos",
                "Cierre ID: " + turno.getId() +
                " | Sistema: " + com.kiosco.util.Formato.moneda(saldoEsperado) +
                " | Reportado: " + com.kiosco.util.Formato.moneda(montoFisico) +
                " | Diferencia: " + com.kiosco.util.Formato.moneda(diferencia));

            em.getTransaction().commit();
        } catch (IllegalStateException e) {
            // Ya estaba cerrada: es un aviso para el usuario.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            // Falla de la base.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al cerrar caja: " + e.getMessage(), e);
        } finally {
            // Siempre: si quedó algo a medias, se deshace (así no queda el turno bloqueado).
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    // Lo vendido en efectivo en el turno, calculado ahora. Ejemplo: $20.000.
    // Transferencia y fiado no cuentan (no entra plata al cajón).
    // Se calcula de los movimientos porque la columna del turno recién se llena al cerrar.
    public BigDecimal calcularVentasEfectivo(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarVentasEfectivoPorTurno(turno.getId());
    }

    // Todo el efectivo que salió en el turno: retiros, gastos, pagos a proveedores y devoluciones.
    // Ejemplo: $3.000.
    public BigDecimal calcularEgresos(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());
    }

    // El efectivo que se metió a mano (no ventas). Ejemplo: el dueño deja $2.000 de cambio.
    // Se muestra aparte: es plata en el cajón que no es una venta, y sin él no cierra el arqueo.
    public BigDecimal calcularIngresosManuales(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        return cajaMovimientoDAO.sumarIngresosManualesPorTurno(turno.getId());
    }

    // Cuánta plata tiene que haber en el cajón:
    // apertura + ventas en efectivo + ingresos − egresos.
    // Ejemplo: 5.000 + 20.000 + 0 − 3.000 = 22.000.
    // Es la única cuenta: la usan el cierre y el panel de caja, así nunca dan distinto.
    // Sin turno → 0.
    public BigDecimal calcularEfectivoEsperado(CajaTurno turno) throws SQLException {
        if (turno == null) return BigDecimal.ZERO;
        BigDecimal ingresos = cajaMovimientoDAO.sumarIngresosPorTurno(turno.getId()); // VENTA_EFECTIVO + INGRESO
        BigDecimal egresos  = cajaMovimientoDAO.sumarEgresosPorTurno(turno.getId());  // EGRESO
        return turno.getMontoApertura().add(ingresos).subtract(egresos);
    }

    // El día del primer turno (o hoy si no hay ninguno). Lo usa el botón "Limpiar" del historial,
    // para que el "Desde" abarque todo.
    public LocalDate fechaPrimerTurno() throws SQLException {
        LocalDateTime primera = cajaTurnoDAO.findFechaAperturaMasAntigua();
        return primera != null ? primera.toLocalDate() : LocalDate.now();
    }

    // Los turnos abiertos entre dos fechas (las dos incluidas). Sin alguna fecha → todos.
    // Ejemplo: del 1/11 al 23/11 → incluye los del 23/11 (se busca hasta las 23:59:59).
    // Pide el permiso CAJA_REPORTES. "Desde" no puede ser después que "hasta".
    public List<CajaTurno> getHistorialTurnos(LocalDate desde, LocalDate hasta, Usuario usuario) throws SQLException {
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_REPORTES,
            "No tiene permiso para ver el historial de caja.");
        if (desde == null || hasta == null) return getHistorialTurnos(usuario);
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException(
                "La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        return cajaTurnoDAO.findByFechaApertura(desde.atStartOfDay(), hasta.atTime(23, 59, 59));
    }

    // Una fila de la tabla de movimientos: el movimiento y cuánta plata quedó después.
    // Ejemplo: "Venta $1.500 → saldo $6.500".
    public static class MovimientoConSaldo {
        public final CajaMovimiento movimiento;
        // La plata del cajón después de este movimiento.
        public final BigDecimal saldo;

        MovimientoConSaldo(CajaMovimiento movimiento, BigDecimal saldo) {
            this.movimiento = movimiento;
            this.saldo = saldo;
        }
    }

    // Los movimientos del turno en orden, cada uno con la plata que quedó después.
    // Ejemplo: Apertura $5.000 → 5.000; Venta $1.500 → 6.500; Egreso $500 → 6.000.
    // El saldo de la última fila tiene que dar igual que calcularEfectivoEsperado.
    // 1) Ordena por fecha (y si dos tienen la misma hora, por id, así el orden no cambia).
    // 2) Arranca en la apertura y va sumando o restando.
    // APERTURA no suma (ya se partió de ese monto: se contaría dos veces) y CIERRE tampoco (es
    // solo el recuento final).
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

        for (CajaMovimiento movimiento : movs) {
            BigDecimal monto = movimiento.getMonto() != null ? movimiento.getMonto() : BigDecimal.ZERO;
            String tipo = movimiento.getTipoMovimiento();

            // Qué suma y qué resta lo dice TipoMovimientoCaja (ENTRAN / SALEN).
            if (TipoMovimientoCaja.entra(tipo)) {
                saldo = saldo.add(monto);
            } else if (TipoMovimientoCaja.sale(tipo)) {
                saldo = saldo.subtract(monto);
            }
            // APERTURA y CIERRE: el saldo no cambia.

            out.add(new MovimientoConSaldo(movimiento, saldo));
        }
        return out;
    }

    // Las 5 cifras del arqueo de un turno: ventas en efectivo, ingresos, egresos, lo que tiene
    // que haber y la diferencia. Se calculan juntas para que el historial, el detalle y el cierre
    // muestren lo mismo.
    public static class ResumenTurno {
        public final BigDecimal ventasEfectivo;
        public final BigDecimal ingresosManuales;
        public final BigDecimal egresos;
        public final BigDecimal esperado;
        // Contado − lo que tenía que haber. null mientras el turno está abierto (todavía no se contó).
        public final BigDecimal diferencia;

        ResumenTurno(BigDecimal ventasEfectivo, BigDecimal ingresosManuales,
                     BigDecimal egresos, BigDecimal esperado, BigDecimal diferencia) {
            this.ventasEfectivo = ventasEfectivo;
            this.ingresosManuales = ingresosManuales;
            this.egresos = egresos;
            this.esperado = esperado;
            this.diferencia = diferencia;
        }

        // true si el turno ya se cerró (hay diferencia).
        public boolean tieneArqueo() { return diferencia != null; }
    }

    // El arqueo de un turno, abierto o cerrado. Sale de los movimientos (las columnas del turno
    // recién se llenan al cerrar). Sin turno → todo en cero.
    public ResumenTurno resumirTurno(CajaTurno turno) throws SQLException {
        if (turno == null) return new ResumenTurno(BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, null);

        return armarResumen(turno, calcularVentasEfectivo(turno), calcularIngresosManuales(turno),
            calcularEgresos(turno));
    }

    // Lo mismo, para muchos turnos a la vez, con una sola consulta (el historial puede tener
    // años de turnos). Devuelve {id del turno → su resumen}.
    // 1) Junta los ids. 2) Pide las sumas de todos juntos. 3) Arma el resumen de cada uno.
    public java.util.Map<Integer, ResumenTurno> resumirTurnos(List<CajaTurno> turnos) throws SQLException {
        java.util.Map<Integer, ResumenTurno> resumenes = new java.util.LinkedHashMap<>();
        if (turnos == null || turnos.isEmpty()) return resumenes;
        // 1) Los ids.
        List<Integer> ids = new ArrayList<>();
        for (CajaTurno turno : turnos) ids.add(turno.getId());
        // 2) Las sumas, de una vez.
        java.util.Map<Integer, java.util.Map<String, BigDecimal>> sumas = cajaMovimientoDAO.sumarPorTurnoYTipo(ids);
        // 3) El resumen de cada uno.
        for (CajaTurno cadaTurno : turnos) {
            java.util.Map<String, BigDecimal> porTipo = sumas.getOrDefault(cadaTurno.getId(), java.util.Map.of());
            BigDecimal ventas = porTipo.getOrDefault(TipoMovimientoCaja.VENTA_EFECTIVO, BigDecimal.ZERO);
            BigDecimal ingresos = porTipo.getOrDefault(TipoMovimientoCaja.INGRESO, BigDecimal.ZERO);
            BigDecimal egresos = BigDecimal.ZERO;
            for (String tipo : TipoMovimientoCaja.SALEN)
                egresos = egresos.add(porTipo.getOrDefault(tipo, BigDecimal.ZERO));
            resumenes.put(cadaTurno.getId(), armarResumen(cadaTurno, ventas, ingresos, egresos));
        }
        return resumenes;
    }

    // Arma el resumen con las sumas ya hechas.
    // Lo que tiene que haber = apertura + ventas + ingresos − egresos (la misma cuenta de siempre).
    // Si el turno está cerrado: diferencia = contado − lo que tenía que haber.
    private static ResumenTurno armarResumen(CajaTurno turno, BigDecimal ventas, BigDecimal ingresos,
                                            BigDecimal egresos) {
        BigDecimal apertura = turno.getMontoApertura() != null
            ? turno.getMontoApertura() : BigDecimal.ZERO;

        BigDecimal esperado = apertura.add(ventas).add(ingresos).subtract(egresos);

        BigDecimal diferencia = null;
        if (EstadoCaja.CERRADO.equals(turno.getEstado())) {
            BigDecimal cierre = turno.getMontoCierre() != null
                ? turno.getMontoCierre() : BigDecimal.ZERO;
            diferencia = cierre.subtract(esperado);
        }
        return new ResumenTurno(ventas, ingresos, egresos, esperado, diferencia);
    }

    // ─── Meter y sacar plata ───

    // Mete efectivo a mano en la caja (no es una venta).
    // Ejemplo: registrarIngreso(2000, "Cambio que dejó el dueño", rocio).
    // Pide CAJA_MOVIMIENTOS, monto mayor a cero y caja abierta. Queda en Logs.
    public void registrarIngreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_MOVIMIENTOS,
            "No tiene permiso para registrar movimientos de caja.");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del ingreso debe ser mayor a $0.");
        validarMonto(monto, "El monto del ingreso", false);
        registrarMovimientoInterno(TipoMovimientoCaja.INGRESO, monto, descripcion, usuario, "registrar ingresos");
    }

    // Saca efectivo a mano de la caja.
    // Ejemplo: registrarEgreso(800, "Bolsas", rocio).
    // Pide CAJA_MOVIMIENTOS, monto mayor a cero, caja abierta y que alcance la plata. Queda en Logs.
    public void registrarEgreso(BigDecimal monto, String descripcion, Usuario usuario) throws SQLException {
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_MOVIMIENTOS,
            "No tiene permiso para registrar movimientos de caja.");
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El monto del egreso debe ser mayor a $0.");
        validarMonto(monto, "El monto del egreso", false);
        registrarMovimientoInterno(TipoMovimientoCaja.EGRESO, monto, descripcion, usuario, "retirar");
    }

    // No deja sacar más plata de la que hay (el cajón no puede quedar en negativo).
    // Ejemplo: hay $2.000 y se quieren devolver $3.000 → "No alcanza el efectivo de la caja para
    // devolver $3.000,00: hay disponible $2.000,00."
    // La usan todas las salidas de efectivo.
    public void exigirEfectivoDisponible(CajaTurno turno, BigDecimal monto, String accion) throws SQLException {
        BigDecimal disponible = calcularEfectivoEsperado(turno);
        if (monto.compareTo(disponible) > 0)
            throw new IllegalStateException("No alcanza el efectivo de la caja para " + accion + " $"
                + com.kiosco.util.Formato.numero(monto) + ": hay disponible $"
                + com.kiosco.util.Formato.numero(disponible) + ".");
    }

    // Todos los turnos, sin fechas. Pide el permiso CAJA_REPORTES.
    public List<CajaTurno> getHistorialTurnos(Usuario usuario) throws SQLException {
        GestorDePermisos.instancia().exigir(usuario, Permisos.CAJA_REPORTES,
            "No tiene permiso para ver el historial de caja.");
        return cajaTurnoDAO.findAll();
    }

    // El turno con ese id, o null si no existe.
    public CajaTurno findById(Integer id) throws SQLException {
        return cajaTurnoDAO.findById(id);
    }
    
    // Ingreso o egreso a mano (los botones de Control de Caja), con su Logs, todo junto.
    // Quien lo llama ya revisó el permiso y el monto.
    private void registrarMovimientoInterno(String tipo, BigDecimal monto, String desc, Usuario usr,
                                            String accion) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            asentar(tipo, monto, desc, null, null, accion, usr, em);
            // Logs, junto con el movimiento.
            auditoriaService.registrarEnLaTransaccion(em, usr,
                TipoMovimientoCaja.INGRESO.equals(tipo) ? AccionAuditoria.INGRESO_CAJA : AccionAuditoria.RETIRO_CAJA, "caja_movimientos",
                "Monto: " + com.kiosco.util.Formato.moneda(monto) + " | " + desc);
            em.getTransaction().commit();
        } catch (IllegalStateException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e; // caja cerrada o no alcanza: es un aviso para el usuario
        } catch (Exception e) {
            // Falla de la base.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al registrar movimiento de caja: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // El único lugar por donde entra o sale plata de la caja: ventas, cobros de fiado, compras,
    // pagos a proveedores, anulaciones, devoluciones e ingresos o egresos a mano.
    // Ejemplo: asentar(EGRESO, 500, "Devolución V-00000123", ...) → sale $500 de la caja.
    // 1) Tiene que haber caja abierta.
    // 2) Lee el turno bloqueado (dos salidas a la vez no pueden pasar las dos el control).
    // 3) Si es una salida, tiene que alcanzar la plata.
    // 4) Guarda el movimiento.
    // Usa la transacción de quien llama: si esa operación falla, esto se deshace con ella.
    // No es public a propósito: no pide permiso, así que solo lo usan los services de este
    // paquete, que ya pidieron el suyo.
    void asentar(String tipo, BigDecimal monto, String descripcion, Integer referenciaId,
                 String referenciaTipo, String accion, Usuario usuario,
                 EntityManager em) throws SQLException {
        // 1) ¿Caja abierta?
        CajaTurno activo = getTurnoActivo();
        if (activo == null)
            throw new IllegalStateException("Caja cerrada: abrí la caja para " + accion + ".");
        // 2) Turno bloqueado.
        CajaTurno turno = em.find(CajaTurno.class, activo.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        // 3) Si sale, ¿alcanza?
        if (TipoMovimientoCaja.EGRESO.equals(tipo)) exigirEfectivoDisponible(turno, monto, accion);
        // 4) Guardar.
        Usuario usuarioGestionado = usuario != null ? em.getReference(Usuario.class, usuario.getId()) : null;
        cajaMovimientoDAO.save(nuevoMovimiento(turno, tipo, monto, descripcion, usuarioGestionado, referenciaId, referenciaTipo), em);
    }

    // Arma un movimiento de caja (no lo guarda). La fecha la pone la base al guardarlo.
    private static CajaMovimiento nuevoMovimiento(CajaTurno turno, String tipo, BigDecimal monto,
                                                  String descripcion, Usuario usuario,
                                                  Integer referenciaId, String referenciaTipo) {
        CajaMovimiento mov = new CajaMovimiento();
        mov.setCajaTurno(turno);
        mov.setCajaTurnoId(turno.getId()); // solo en memoria (no es una columna)
        mov.setTipoMovimiento(tipo);
        mov.setMonto(monto);
        mov.setDescripcion(descripcion);
        mov.setUsuario(usuario);
        mov.setReferenciaId(referenciaId);
        mov.setReferenciaTipo(referenciaTipo);
        return mov;
    }
}