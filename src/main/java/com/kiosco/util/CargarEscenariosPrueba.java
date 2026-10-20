package com.kiosco.util;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.dao.CuentaCorrienteDAO;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.CajaService;
import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.VentaService;

import javax.persistence.EntityManager;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/**
 * Herramienta de línea de comandos que deja armadas, en una base de PRUEBA, las ventas que
 * hacen falta para verificar a mano las anulaciones y devoluciones (tanda 35), así no hay
 * que fabricarlas una por una desde el punto de venta.
 *
 * <p>Las ventas se registran con los mismos services que usa la aplicación (no con SQL a
 * mano), así la caja, el stock y las cuentas corrientes quedan coherentes entre sí.</p>
 *
 * <p>Requisitos: una base sin ventas ni movimientos de cuenta corriente, por ejemplo recién
 * vaciada con {@code database/limpiar_datos.sql} o recién creada con {@code schema.sql}.
 * Usa los clientes Ana Martínez y Carlos Rodríguez y dos productos de {@code seed.sql}, y
 * los crea si no están. Se niega a correr si la base ya tiene ventas, para no ensuciar
 * nunca una base en uso.</p>
 *
 * <p>Cómo correrla (desde la raíz del proyecto, con el .jar ya compilado):</p>
 * <pre>
 *   java -cp target/sistema-ventas-1.0.0-jar-with-dependencies.jar ^
 *        com.kiosco.util.CargarEscenariosPrueba
 * </pre>
 * Al terminar imprime qué venta usar en cada prueba y qué resultado esperar.
 */
public final class CargarEscenariosPrueba {

    private CargarEscenariosPrueba() {}

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        try {
            cargar();
            System.exit(0);
        } catch (Exception e) {
            System.err.println("No se cargaron los escenarios: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void cargar() throws Exception {
        // Se mira también la cuenta corriente: una corrida que falló a mitad de camino pudo
        // dejar la deuda de prueba sin ninguna venta, y repetirla la duplicaría.
        if (contar("SELECT COUNT(v) FROM Venta v") > 0 || contar("SELECT COUNT(m) FROM CcMovimiento m") > 0)
            throw new IllegalStateException("la base ya tiene ventas o movimientos de cuenta corriente. "
                + "Vaciala antes con database/limpiar_datos.sql (solo en una base de prueba).");

        Usuario admin = new UsuarioDAO().findByUsername("admin");
        if (admin == null) throw new IllegalStateException("no existe el usuario admin (¿se aplicó schema.sql?).");

        // Los mismos clientes y productos que trae seed.sql; si no están (por ejemplo, después
        // de limpiar_datos.sql) se crean.
        Cliente ana = asegurarCliente("20000001", "Ana", "Martínez", new BigDecimal("50000.00"), admin);
        Cliente carlos = asegurarCliente("20000002", "Carlos", "Rodríguez", new BigDecimal("30000.00"), admin);
        Producto gaseosa = asegurarProducto("7790000000011", "Gaseosa Cola 2L", new BigDecimal("1200.00"));
        Producto leche = asegurarProducto("7790000000035", "Leche Entera 1L", new BigDecimal("950.00"));

        CajaService caja = new CajaService();
        VentaService ventas = new VentaService();
        CuentaCorrienteService cuentas = new CuentaCorrienteService();
        CuentaCorrienteDAO ccDAO = new CuentaCorrienteDAO();

        if (caja.getTurnoActivo() == null) caja.abrirCaja(admin, new BigDecimal("10000.00"));

        // Escenario 1: Ana debe $500 de antes; compra una gaseosa y paga todo junto en efectivo.
        CuentaCorriente ccAna = ccDAO.findByClienteId(ana.getId());
        cuentas.registrarMovimiento(ccAna.getId(), new BigDecimal("500.00"), TipoMovimientoCC.DEUDA,
            null, "Deuda anterior (escenario de prueba)", admin);
        Venta v1 = new Venta();
        v1.setCliente(ana);
        v1.agregarDetalle(gaseosa, 1);
        v1.setDeudaPreviaAgregada(new BigDecimal("500.00"));
        v1.agregarPago(new Pago(FormaPago.EFECTIVO, v1.getTotalFinal())); // 1200 + 500
        ventas.procesarVentaCompleta(v1, admin);

        // Escenario 2: Carlos compra una gaseosa de $1200: $1000 en efectivo y $200 fiado.
        Venta v2 = new Venta();
        v2.setCliente(carlos);
        v2.agregarDetalle(gaseosa, 1);
        v2.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("1000.00")));
        v2.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, new BigDecimal("200.00")));
        ventas.procesarVentaCompleta(v2, admin);

        // Escenario 3: Ana se lleva una leche de $950 fiada y después la paga en efectivo.
        Venta v3 = new Venta();
        v3.setCliente(ana);
        v3.agregarDetalle(leche, 1);
        v3.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, v3.getTotalFinal()));
        ventas.procesarVentaCompleta(v3, admin);
        cuentas.registrarPagoDeuda(ccAna.getId(), new BigDecimal("950.00"), FormaPago.EFECTIVO, admin);

        com.kiosco.model.CajaTurno turno = caja.getTurnoActivo();
        BigDecimal efectivo = caja.calcularEfectivoEsperado(turno);
        // Las cifras de la guía parten del efectivo real del turno: si la caja ya estaba
        // abierta (con otra apertura u otros movimientos), los números cambian.
        BigDecimal tras1 = efectivo.subtract(new BigDecimal("950"));
        BigDecimal tras2 = tras1.subtract(new BigDecimal("1000"));
        BigDecimal tras3 = tras2.subtract(new BigDecimal("1700"));
        System.out.println();
        System.out.println("==================================================================");
        System.out.println(" Escenarios cargados. Caja abierta, efectivo esperado: $" + efectivo);
        System.out.println(" (incluye 1700 de la venta 1 + 1000 de la venta 2 + 950 del cobro a Ana)");
        System.out.println();
        System.out.println(" Hacelas EN ESTE ORDEN (cada resultado parte del anterior):");
        System.out.println(" 1) DEVOLVER la leche de la venta " + v3.getNumeroVenta() + " (Ana, fiada y ya pagada)");
        System.out.println("    Esperado: la deuda de Ana sigue en $0 y salen $950 de la caja ($" + tras1 + ").");
        System.out.println(" 2) DEVOLVER la gaseosa de la venta " + v2.getNumeroVenta() + " (Carlos, $1000 efectivo + $200 fiado)");
        System.out.println("    Esperado: la deuda de Carlos pasa de $200 a $0 y salen $1000 de la caja ($" + tras2 + ").");
        System.out.println(" 3) ANULAR la venta " + v1.getNumeroVenta() + " (Ana, gaseosa + deuda vieja, $1700 efectivo)");
        System.out.println("    Esperado: salen $1700 de la caja ($" + tras3 + ") y la deuda de Ana vuelve a $500.");
        System.out.println("==================================================================");
    }

    private static long contar(String jpql) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(jpql, Long.class).getSingleResult();
        } finally {
            em.close();
        }
    }

    /** Devuelve el cliente con ese documento; si no existe, lo crea con su cuenta corriente activa. */
    private static Cliente asegurarCliente(String documento, String nombre, String apellido,
                                           BigDecimal limite, Usuario admin) throws Exception {
        Cliente c = cliente(documento);
        if (c != null && new CuentaCorrienteDAO().findByClienteId(c.getId()) != null) return c;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            if (c == null) {
                c = new Cliente(nombre, apellido);
                c.setDocumento(documento);
                em.persist(c);
            }
            CuentaCorriente cc = new CuentaCorriente();
            cc.setCliente(em.getReference(Cliente.class, c.getId()));
            cc.setUsuario(em.getReference(Usuario.class, admin.getId()));
            cc.setLimiteCredito(limite);
            cc.setSaldoDeuda(BigDecimal.ZERO);
            cc.setActiva(true);
            em.persist(cc);
            em.getTransaction().commit();
            return c;
        } finally {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    /** Devuelve el producto con ese código de barras; si no existe, lo crea con stock 50. */
    private static Producto asegurarProducto(String codigo, String nombre, BigDecimal precio) {
        Producto p = producto(codigo);
        if (p != null) return p;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            p = new Producto();
            p.setCodigoBarras(codigo);
            p.setNombre(nombre);
            p.setPrecioVenta(precio);
            p.setStockActual(50);
            p.setStockMinimo(5);
            p.setControlaStock(true);
            p.setControlaVencimiento(false);
            p.setActivo(true);
            em.persist(p);
            em.getTransaction().commit();
            return p;
        } finally {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    private static Cliente cliente(String documento) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery("SELECT c FROM Cliente c WHERE c.documento = :d", Cliente.class)
                .setParameter("d", documento).getResultStream().findFirst().orElse(null);
        } finally {
            em.close();
        }
    }

    private static Producto producto(String codigo) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery("SELECT p FROM Producto p WHERE p.codigoBarras = :c", Producto.class)
                .setParameter("c", codigo).getResultStream().findFirst().orElse(null);
        } finally {
            em.close();
        }
    }
}
