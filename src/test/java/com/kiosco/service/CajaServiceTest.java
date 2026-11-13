package com.kiosco.service;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.infra.HibernateUtil;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.persistence.EntityManager;
import java.math.BigDecimal;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code CajaService}, el servicio que maneja la caja del kiosco
 * (apertura y cierre de turno, ingresos y egresos manuales y arqueo).
 *
 * <p>Cubren cuatro cosas:</p>
 * <ul>
 *   <li>Apertura y cierre de turno: solo puede haber una caja abierta a la vez
 *       y ambas acciones exigen el permiso {@code CAJA_APERTURA_CIERRE}.</li>
 *   <li>Arqueo: el efectivo esperado es apertura + ventas en efectivo + ingresos
 *       manuales - egresos, y la diferencia es lo contado menos lo esperado
 *       (el arqueo es el conteo del dinero físico al cerrar el turno).</li>
 *   <li>Validación de importes en el service: sin negativos, con hasta dos
 *       decimales y sin superar el máximo que entra en la columna.</li>
 *   <li>Permiso {@code CAJA_REPORTES} para consultar el historial de turnos.</li>
 * </ul>
 *
 * <p>Escenario: H2 es una base de datos en memoria que reemplaza a MySQL en las
 * pruebas (se activa con la propiedad {@code kiosco.env=test}). Se usan los roles
 * y permisos reales de la base. Antes de cada test se vacían las tablas que toca
 * caja (ventas, pagos, movimientos, turnos, clientes, productos, usuarios) y los
 * roles creados por los tests, para que ninguna prueba dependa de otra.</p>
 */
public class CajaServiceTest {

    /** Id del rol ADMIN en los datos iniciales: tiene todos los permisos de caja. */
    private static final int ROL_ADMIN = 1;

    /** Servicio bajo prueba. */
    private final CajaService cajaService = new CajaService();
    /** Se usa para registrar ventas en efectivo y anularlas, y ver su efecto en la caja. */
    private final VentaService ventaService = new VentaService();

    /** Hace que {@code HibernateUtil} se conecte a H2 (memoria) en lugar de MySQL. */
    @BeforeClass
    public static void activarH2() {
        System.setProperty("kiosco.env", "test");
    }

    /**
     * Deja la base vacía antes de cada test. El orden de los DELETE respeta las
     * claves foráneas: primero las tablas hijas (pagos, detalles, movimientos) y
     * al final las padres (usuarios, roles). Los roles 1 a 3 son los de fábrica y
     * se conservan; se borran solo los que crean los tests.
     */
    @Before
    public void limpiarBD() {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.createNativeQuery("DELETE FROM auditoria").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_pagos").executeUpdate();
            em.createNativeQuery("DELETE FROM cc_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM venta_detalles").executeUpdate();
            em.createNativeQuery("DELETE FROM movimientos_stock").executeUpdate();
            em.createNativeQuery("DELETE FROM ventas").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_movimientos").executeUpdate();
            em.createNativeQuery("DELETE FROM caja_turnos").executeUpdate();
            em.createNativeQuery("DELETE FROM cuentas_corrientes").executeUpdate();
            em.createNativeQuery("DELETE FROM clientes").executeUpdate();
            em.createNativeQuery("DELETE FROM productos").executeUpdate();
            em.createNativeQuery("DELETE FROM usuarios").executeUpdate();
            em.createNativeQuery("DELETE FROM roles WHERE id > 3").executeUpdate();
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Crea y guarda un usuario activo con el rol indicado (el hash de clave es de relleno). */
    private Usuario crearUsuario(int rolId, String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = em.find(Rol.class, rolId);
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(rol);
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /**
     * Crea un usuario con un rol nuevo sin ningún permiso asignado, para probar
     * que el service rechaza la acción con {@code SinPermisoException}.
     */
    private Usuario crearUsuarioSinPermisos(String username) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Rol rol = new Rol();
            rol.setNombre("SIN_PERMISOS_" + username);
            em.persist(rol);
            em.flush();
            Usuario u = new Usuario();
            u.setUsername(username);
            u.setPasswordHash("$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
            u.setNombre("Test");
            u.setApellido(username);
            u.setRol(rol);
            u.setActivo(true);
            em.persist(u);
            em.getTransaction().commit();
            return u;
        } finally {
            em.close();
        }
    }

    /** Crea un producto activo que controla stock y no controla vencimiento. */
    private Producto crearProducto(String nombre, BigDecimal precio, int stock) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = new Producto();
            p.setNombre(nombre);
            p.setPrecioVenta(precio);
            p.setStockActual(stock);
            p.setControlaStock(true);
            p.setControlaVencimiento(false);
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            em.close();
        }
    }

    /**
     * Registra una venta pagada entera en efectivo (pasa por el flujo real de
     * {@code VentaService}, que deja un movimiento de caja en el turno abierto).
     *
     * @return id de la venta creada
     */
    private Integer venderEfectivo(Usuario usuario, Producto producto, int cantidad) throws Exception {
        Venta venta = new Venta();
        venta.agregarDetalle(producto, cantidad);
        venta.agregarPago(new Pago(FormaPago.EFECTIVO, venta.getTotalFinal()));
        ventaService.procesarVentaCompleta(venta, usuario);
        return venta.getId();
    }

    /** No se puede retirar más efectivo del que hay en la caja: la caja quedaría en negativo. */
    @Test
    public void registrarEgreso_mayorAlEfectivoDisponible_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_egreso_max");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        try {
            cajaService.registrarEgreso(new BigDecimal("1500.00"), "retiro", admin);
            fail("En la caja hay $1000");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("disponible"));
        }
        assertEquals(0, new BigDecimal("1000.00").compareTo(
            cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
        cajaService.registrarEgreso(new BigDecimal("1000.00"), "retiro de todo", admin); // justo lo que hay: vale
    }

    // ── abrirCaja / cerrarCaja ───────────────────────────────────────────────

    /** Abrir caja crea el turno activo y su monto inicial cuenta como efectivo esperado. */
    @Test
    public void abrirCaja_creaTurnoYMovimientoDeApertura() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin1");
        cajaService.abrirCaja(admin, new BigDecimal("1500.00"));

        CajaTurno turno = cajaService.getTurnoActivo();
        assertNotNull(turno);
        assertEquals(new BigDecimal("1500.00"), turno.getMontoApertura());
        assertEquals(new BigDecimal("1500.00"), cajaService.calcularEfectivoEsperado(turno));
    }

    /** Regla: una sola caja abierta a la vez, para no mezclar el dinero de dos turnos. */
    @Test
    public void abrirCaja_yaHayUnaAbierta_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin2");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        try {
            cajaService.abrirCaja(admin, new BigDecimal("500.00"));
            fail("No se puede abrir una segunda caja");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Ya existe una caja abierta"));
        }
    }

    /** El permiso se exige en el service: un rol sin {@code CAJA_APERTURA_CIERRE} no puede abrir caja. */
    @Test(expected = SinPermisoException.class)
    public void abrirCaja_sinPermiso_rechaza() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos1");
        cajaService.abrirCaja(sinPermisos, new BigDecimal("1000.00"));
    }

    /**
     * Dos aperturas al mismo tiempo (dos PCs o dos clics): abre una sola. La otra recibe
     * "Ya existe una caja abierta" aunque haya pasado la pregunta previa, porque la base
     * no admite dos turnos ABIERTO (índice uq_una_sola_caja_abierta).
     */
    @Test
    public void abrirCaja_dosAlMismoTiempo_abreUnaSola() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_dos_aperturas");
        java.util.concurrent.CyclicBarrier largada = new java.util.concurrent.CyclicBarrier(2);
        java.util.List<String> resultados = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Runnable abrir = () -> {
            try {
                largada.await();
                new CajaService().abrirCaja(admin, new BigDecimal("1000.00"));
                resultados.add("abrió");
            } catch (IllegalStateException e) {
                resultados.add(e.getMessage());
            } catch (Exception e) {
                resultados.add("inesperado: " + e);
            }
        };
        Thread primera = new Thread(abrir);
        Thread segunda = new Thread(abrir);
        primera.start(); segunda.start();
        primera.join(); segunda.join();

        assertTrue("Una sola abre: " + resultados, resultados.contains("abrió"));
        assertTrue("La otra se rechaza: " + resultados, resultados.contains("Ya existe una caja abierta."));
    }

    /** No se puede cerrar una caja que no está abierta. */
    @Test
    public void cerrarCaja_sinTurnoAbierto_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin3");
        try {
            cajaService.cerrarCaja(new BigDecimal("100.00"), "obs", admin);
            fail("No hay caja para cerrar");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("No hay caja abierta"));
        }
    }

    /** Cerrar caja también exige {@code CAJA_APERTURA_CIERRE}: un usuario sin ese permiso no puede cerrar el turno. */
    @Test(expected = SinPermisoException.class)
    public void cerrarCaja_sinPermiso_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin4");
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos2");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        cajaService.cerrarCaja(new BigDecimal("1000.00"), "obs", sinPermisos);
    }

    // ── Matemática del arqueo ────────────────────────────────────────────────

    /**
     * Fórmula del efectivo esperado: apertura + ventas en efectivo + ingresos manuales
     * - egresos. Es el número contra el que se compara el dinero contado al cerrar,
     * así que un error acá se vería como un faltante o sobrante falso.
     */
    @Test
    public void calcularEfectivoEsperado_sumaApertura_ventasEIngresos_restaEgresos() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin5");
        Producto producto = crearProducto("Fernet", new BigDecimal("4000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        venderEfectivo(admin, producto, 1); // +4000
        cajaService.registrarIngreso(new BigDecimal("500.00"), "Vuelto de caja chica", admin); // +500
        cajaService.registrarEgreso(new BigDecimal("300.00"), "Compra de bolsas", admin); // -300

        CajaTurno turno = cajaService.getTurnoActivo();
        // 1000 + 4000 + 500 - 300 = 5200
        assertEquals(new BigDecimal("5200.00"), cajaService.calcularEfectivoEsperado(turno));
        assertEquals(new BigDecimal("4000.00"), cajaService.calcularVentasEfectivo(turno));
        assertEquals(new BigDecimal("500.00"), cajaService.calcularIngresosManuales(turno));
        assertEquals(new BigDecimal("300.00"), cajaService.calcularEgresos(turno));
    }

    /** Anular una venta en efectivo devuelve el efectivo esperado al valor previo a la venta. */
    @Test
    public void calcularEfectivoEsperado_ventaAnulada_laDeshaceDelTodo() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin6");
        Producto producto = crearProducto("Vino", new BigDecimal("6000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        Integer ventaId = venderEfectivo(admin, producto, 1); // +6000 -> esperado 7000
        CajaTurno turno = cajaService.getTurnoActivo();
        assertEquals(new BigDecimal("7000.00"), cajaService.calcularEfectivoEsperado(turno));

        ventaService.anularVenta(ventaId, admin, "no quiso llevarlo");

        // anularVenta reembolsa con un EGRESO por el mismo monto: el saldo
        // esperado tiene que volver exactamente a como estaba antes de vender,
        // aunque el movimiento VENTA_EFECTIVO original siga en la tabla.
        assertEquals(new BigDecimal("1000.00"), cajaService.calcularEfectivoEsperado(turno));
    }

    /**
     * Al cerrar se guarda lo contado; la diferencia es contado - esperado. Acá se
     * esperan 1200 y se cuentan 1150, así que faltan 50 (diferencia negativa).
     */
    @Test
    public void cerrarCaja_calculaDiferenciaContraElFisicoContado() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin8");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        cajaService.registrarIngreso(new BigDecimal("200.00"), "ingreso", admin); // esperado 1200

        cajaService.cerrarCaja(new BigDecimal("1150.00"), "faltan $50", admin);

        CajaTurno turnoCerrado = cajaService.findById(
            cajaService.getHistorialTurnos(admin).get(0).getId());
        assertEquals(new BigDecimal("-50.00"), cajaService.resumirTurno(turnoCerrado).diferencia);
    }

    /** Un turno abierto no tiene arqueo: la diferencia es {@code null}, no cero (cero significaría "cuadró"). */
    @Test
    public void resumenDeTurnoAbierto_noTieneDiferencia() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin9");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        CajaTurno turno = cajaService.getTurnoActivo();
        assertNull("Un turno abierto todavía no tiene arqueo", cajaService.resumirTurno(turno).diferencia);
    }

    // ── Movimientos manuales: validaciones ───────────────────────────────────

    /** Un ingreso manual debe ser mayor a cero: un monto nulo o negativo no representa un ingreso. */
    @Test
    public void registrarIngreso_montoCeroONegativo_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin10");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        for (BigDecimal monto : new BigDecimal[]{BigDecimal.ZERO, new BigDecimal("-10.00")}) {
            try {
                cajaService.registrarIngreso(monto, "desc", admin);
                fail("Monto " + monto + " debía rechazarse");
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage().contains("mayor a $0"));
            }
        }
    }

    /** Los movimientos manuales necesitan un turno abierto donde anotarse. */
    @Test
    public void registrarEgreso_sinCajaAbierta_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin11");
        try {
            cajaService.registrarEgreso(new BigDecimal("100.00"), "desc", admin);
            fail("Caja cerrada, no se puede");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Caja cerrada"));
        }
    }

    // ── Validación de importes en el service ─────────────────────────────────
    // abrirCaja y los movimientos rechazan importes negativos, con más de dos
    // decimales o demasiado grandes, con un mensaje claro y sin tocar la base.
    // Se valida en el service (y no solo en la pantalla) porque es la última
    // barrera antes de guardar: así ninguna pantalla puede saltearla.

    /**
     * Verifica que {@code abrirCaja} lance {@code IllegalArgumentException} con un
     * mensaje que contenga el fragmento indicado y que no quede ningún turno abierto.
     */
    private void assertAbrirRechazado(Usuario admin, String monto, String fragmentoMensaje) throws Exception {
        try {
            cajaService.abrirCaja(admin, new BigDecimal(monto));
            fail("abrirCaja(" + monto + ") debía rechazarse");
        } catch (IllegalArgumentException e) {
            assertTrue("Mensaje: " + e.getMessage(), e.getMessage().contains(fragmentoMensaje));
        }
        assertNull("No debe quedar ninguna caja abierta", cajaService.getTurnoActivo());
    }

    /**
     * Rechaza apertura con monto negativo, con más de 2 decimales (el dinero se
     * guarda en centavos) o por encima del máximo que admite la columna.
     */
    @Test
    public void abrirCaja_importeInvalido_rechazaSinDejarCajaAbierta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h3a");
        assertAbrirRechazado(admin, "-5", "no puede ser negativo");
        assertAbrirRechazado(admin, "0.001", "hasta 2 decimales");
        assertAbrirRechazado(admin, "10.005", "hasta 2 decimales");
        assertAbrirRechazado(admin, "1E+400", "supera el máximo");
        assertAbrirRechazado(admin, "99999999999999.99", "supera el máximo");
    }

    /** Un monto inicial nulo es un error de uso, no se interpreta como cero. */
    @Test(expected = IllegalArgumentException.class)
    public void abrirCaja_importeNull_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h3b");
        cajaService.abrirCaja(admin, null);
    }

    /**
     * Importes límite pero válidos (cero, ceros de más a la derecha, notación
     * científica, el máximo) se aceptan. Se cierra la caja en cada vuelta para
     * poder abrir la siguiente.
     */
    @Test
    public void abrirCaja_importesValidos_seAceptan() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h3c");
        for (String monto : new String[]{"0", "1000", "1000.5", "1000.50", "1000.5000", "1E+3", "9999999999.99"}) {
            cajaService.abrirCaja(admin, new BigDecimal(monto));
            assertNotNull("abrirCaja(" + monto + ") debía aceptarse", cajaService.getTurnoActivo());
            cajaService.cerrarCaja(new BigDecimal(monto), "", admin);
        }
    }

    /** Un monto contado inválido no cierra el turno: la caja sigue abierta para corregirlo. */
    @Test
    public void cerrarCaja_importeInvalido_rechazaYLaCajaSigueAbierta() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h3d");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        for (String monto : new String[]{"-1", "0.001", "1E+15"}) {
            try {
                cajaService.cerrarCaja(new BigDecimal(monto), "obs", admin);
                fail("cerrarCaja(" + monto + ") debía rechazarse");
            } catch (IllegalArgumentException e) {
                // esperado
            }
        }
        assertNotNull("La caja no se cerró con un importe inválido", cajaService.getTurnoActivo());
    }

    /** Ingresos y egresos aplican la misma validación de importes y no dejan movimientos si fallan. */
    @Test
    public void registrarIngresoYEgreso_importeConDemasiadosDecimalesOGigante_rechaza() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_h3e");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        for (String monto : new String[]{"10.005", "1E+15"}) {
            try {
                cajaService.registrarIngreso(new BigDecimal(monto), "x", admin);
                fail("registrarIngreso(" + monto + ") debía rechazarse");
            } catch (IllegalArgumentException e) { /* esperado */ }
            try {
                cajaService.registrarEgreso(new BigDecimal(monto), "x", admin);
                fail("registrarEgreso(" + monto + ") debía rechazarse");
            } catch (IllegalArgumentException e) { /* esperado */ }
        }
        assertEquals("No se registró ningún movimiento",
            0, new BigDecimal("1000.00").compareTo(cajaService.calcularEfectivoEsperado(cajaService.getTurnoActivo())));
    }

    // ── getHistorialTurnos: permiso CAJA_REPORTES (se exige en el service) ───

    /** El historial de turnos muestra diferencias de caja, por eso exige {@code CAJA_REPORTES}. */
    @Test(expected = SinPermisoException.class)
    public void getHistorialTurnos_sinPermiso_rechaza() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos_historial1");
        cajaService.getHistorialTurnos(sinPermisos);
    }

    /** La variante con rango de fechas exige el mismo permiso que la consulta completa. */
    @Test(expected = SinPermisoException.class)
    public void getHistorialTurnosConFechas_sinPermiso_rechaza() throws Exception {
        Usuario sinPermisos = crearUsuarioSinPermisos("sinpermisos_historial2");
        cajaService.getHistorialTurnos(
            java.time.LocalDate.now().minusDays(7), java.time.LocalDate.now(), sinPermisos);
    }

    /** Con permiso, el turno cerrado aparece en el historial (con y sin filtro de fechas). */
    @Test
    public void getHistorialTurnos_conPermiso_devuelveLista() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin12");
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        cajaService.cerrarCaja(new BigDecimal("1000.00"), "obs", admin);

        assertFalse(cajaService.getHistorialTurnos(admin).isEmpty());
        assertFalse(cajaService.getHistorialTurnos(
            java.time.LocalDate.now().minusDays(1), java.time.LocalDate.now(), admin).isEmpty());
    }

    /**
     * El Historial de Caja usa resumirTurnos (una consulta para todos los turnos): tiene que dar
     * exactamente lo mismo que resumirTurno turno por turno, con un turno cerrado y uno abierto.
     */
    @Test
    public void resumirTurnos_daLoMismoQueResumirTurnoPorTurno() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_hist");
        Producto producto = crearProducto("Galletitas Hist", new BigDecimal("700.00"), 20);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));
        venderEfectivo(admin, producto, 2);
        cajaService.registrarIngreso(new BigDecimal("300.00"), "cambio", admin);
        cajaService.registrarEgreso(new BigDecimal("200.00"), "retiro", admin);
        cajaService.cerrarCaja(new BigDecimal("2450.00"), "obs", admin);
        cajaService.abrirCaja(admin, new BigDecimal("500.00"));
        venderEfectivo(admin, producto, 1);

        java.util.List<CajaTurno> turnos = cajaService.getHistorialTurnos(admin);
        java.util.Map<Integer, CajaService.ResumenTurno> todos = cajaService.resumirTurnos(turnos);

        assertEquals(2, todos.size());
        for (CajaTurno t : turnos) {
            CajaService.ResumenTurno uno = cajaService.resumirTurno(t);
            CajaService.ResumenTurno lote = todos.get(t.getId());
            assertEquals(0, uno.ventasEfectivo.compareTo(lote.ventasEfectivo));
            assertEquals(0, uno.ingresosManuales.compareTo(lote.ingresosManuales));
            assertEquals(0, uno.egresos.compareTo(lote.egresos));
            assertEquals(0, uno.esperado.compareTo(lote.esperado));
            assertEquals(uno.diferencia == null, lote.diferencia == null);
            if (uno.diferencia != null) assertEquals(0, uno.diferencia.compareTo(lote.diferencia));
        }
    }

    /**
     * La grilla de Control de Caja: cada fila muestra el saldo del cajón después de ese
     * movimiento, y el de la última fila es el efectivo esperado del arqueo.
     */
    @Test
    public void movimientosConSaldo_acumulaFilaPorFila_yTerminaEnElEfectivoEsperado() throws Exception {
        Usuario admin = crearUsuario(ROL_ADMIN, "admin_grilla");
        Producto producto = crearProducto("Fernet Grilla", new BigDecimal("4000.00"), 10);
        cajaService.abrirCaja(admin, new BigDecimal("1000.00"));

        venderEfectivo(admin, producto, 1);                                                   // +4000
        cajaService.registrarIngreso(new BigDecimal("500.00"), "Cambio", admin);              // +500
        cajaService.registrarEgreso(new BigDecimal("300.00"), "Bolsas", admin);               // -300

        CajaTurno turno = cajaService.getTurnoActivo();
        java.util.List<CajaService.MovimientoConSaldo> filas = cajaService.movimientosConSaldo(turno);

        int n = filas.size();
        assertTrue("Tiene que haber al menos venta, ingreso y egreso", n >= 3);
        assertEquals(new BigDecimal("5000.00"), filas.get(n - 3).saldo);
        assertEquals(new BigDecimal("5500.00"), filas.get(n - 2).saldo);
        assertEquals(new BigDecimal("5200.00"), filas.get(n - 1).saldo);
        // Lo que haya antes de la venta (la fila de apertura) no mueve el saldo inicial.
        for (int i = 0; i < n - 3; i++) {
            assertEquals(0, new BigDecimal("1000.00").compareTo(filas.get(i).saldo));
        }
        assertEquals(cajaService.calcularEfectivoEsperado(turno), filas.get(n - 1).saldo);
    }
}
