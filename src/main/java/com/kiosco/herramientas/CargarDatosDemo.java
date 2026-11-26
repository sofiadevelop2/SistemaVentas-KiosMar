package com.kiosco.herramientas;

import com.kiosco.util.Formato;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.constants.FormaPago;
import com.kiosco.dao.CuentaCorrienteDAO;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Categoria;
import com.kiosco.model.Cliente;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Pago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.service.CajaService;
import com.kiosco.service.CategoriaService;
import com.kiosco.service.ClienteService;
import com.kiosco.service.CompraService;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.service.UsuarioService;
import com.kiosco.service.VentaService;

import javax.persistence.EntityManager;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// LLENA una base de PRUEBA con un mes de movimiento, como si el kiosco se hubiera usado de verdad.
// Ejemplo: después de correrla hay 30 días de ventas, compras, fiados, cobros, devoluciones,
// gastos y cierres de caja con su arqueo.
//
// ¿Cómo? Usa los mismos services que el programa (no SQL a mano), así la caja, el stock, el
// fiado y las cuentas a pagar quedan coherentes. Lo único con SQL es la fecha: después de cada
// operación se le pone la del día simulado (si no, todo tendría la fecha de hoy).
//
// 1) Revisa que la base esté vacía (si ya tiene productos, ventas, compras o turnos, no corre:
//    nunca ensucia una base en uso). Para vaciarla: database/limpiar_datos_de_prueba.sql.
// 2) Carga el catálogo, los clientes y los usuarios.
// 3) Simula cada día (simularDia): compras, ventas, devoluciones, cobros, gastos y cierre.
// 4) Hoy: caja abierta con algunas ventas. Con --hasta-ayer, hoy queda limpio para la demo en
//    vivo.
//
// Cómo correrla en Windows, desde la carpeta del proyecto:
//   mvnw.cmd -q package -DskipTests
//   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.CargarDatosDemo --hasta-ayer
// Los usuarios que crea (una encargada y nueve vendedores) entran con PASSWORD_VENDEDORES y la
// tienen que cambiar la primera vez.
//
// Quién lo usa: se corre a mano desde la consola, para preparar la demo:
//   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.CargarDatosDemo --hasta-ayer
//
// PALABRAS QUE VAS A VER ACÁ
// - main(String[] args): por donde arranca un programa de consola. args = lo que se escribe después del nombre (ej. "admin" o "--hasta-ayer").
// - System.out.println: escribir un texto en la consola (la ventana negra).
// - System.exit(n): terminar el programa (0 = terminó bien; otro número = hubo un problema).
// - SQL a mano: solo para poner la fecha del día simulado (todo lo demás pasa por los services).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.createNativeQuery("..."): una pregunta escrita en el SQL propio de MySQL.
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - setMaxResults(n): traer como mucho n resultados.
// - executeUpdate(): hacer un cambio (UPDATE o DELETE) y devolver cuántas filas cambió.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - WHERE: "solo los que cumplen...".
// - COUNT(...): contar cuántos hay.
// - SUM(...): sumar. Si no hay nada que sumar, la base devuelve null (por eso se cambia por $0).
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - UPDATE ... SET ...: cambiar un dato de las filas que cumplen el WHERE.
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class CargarDatosDemo {

    private CargarDatosDemo() {}

    // Cuántos días hacia atrás se simulan: 30 (hoy aparte).
    private static final int DIAS = 30;
    static final String PASSWORD_VENDEDORES = "Kiosco.Demo26";
    private static final BigDecimal APERTURA = new BigDecimal("20000.00");

    // false con --hasta-ayer: hoy no se abre la caja ni se vende (queda para la demo).
    private boolean conVentasDeHoy = true;

    // El azar con semilla fija (2026): dos corridas sobre bases vacías dan los mismos datos.
    private final Random rnd = new Random(2026);
    // Desde cuándo empezó la carga: lo guardado después de esto se lleva al día simulado.
    private final LocalDateTime inicio = LocalDateTime.now().withNano(0).minusSeconds(2);
    private final int plazoFiado = Math.max(0, new ConfiguracionService().getInt(
        ConfiguracionService.DIAS_PLAZO_FIADO, ConfiguracionService.DIAS_PLAZO_FIADO_DEFAULT));

    private final CajaService caja = new CajaService();
    private final VentaService ventas = new VentaService();
    private final CompraService compras = new CompraService();
    private final CuentaPagarService cuentasPagar = new CuentaPagarService();
    private final CuentaCorrienteService cuentas = new CuentaCorrienteService();
    private final ProductoService productos = new ProductoService();

    private Usuario admin;
    private Usuario lucia;
    private Usuario martin;
    private final List<Proveedor> proveedores = new ArrayList<>();
    private final List<Articulo> catalogo = new ArrayList<>();
    private final List<Cliente> clientes = new ArrayList<>();
    private final List<Cliente> clientesConFiado = new ArrayList<>();
    private int numeroFactura = 1520;
    private int ventasHechas, anuladas, devueltas, cobros, comprasHechas, pagosProveedor;

    // Un producto del catálogo con su proveedor y qué tanto se vende. Ejemplo: Coca 500, Norte, popularidad 9.
    private static final class Articulo {
        Producto producto;
        int proveedor;
        int popularidad;
        int objetivo; // stock al que se repone
    }

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        try {
            CargarDatosDemo cargador = new CargarDatosDemo();
            cargador.conVentasDeHoy = !java.util.Arrays.asList(args).contains("--hasta-ayer");
            cargador.cargar();
            System.exit(0);
        } catch (Exception e) {
            System.err.println("No se cargaron los datos: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    void cargar() throws Exception {
        for (String tabla : new String[] {"productos", "ventas", "compras", "caja_turnos"}) {
            if (contar("SELECT COUNT(*) FROM " + tabla) > 0)
                throw new IllegalStateException("la base ya tiene datos (" + tabla + "). Vaciala antes con "
                    + "database/limpiar_datos_de_prueba.sql (solo en una base de prueba).");
        }
        admin = new UsuarioDAO().findByUsername("admin");
        if (admin == null) throw new IllegalStateException("no existe el usuario admin (¿se aplicó schema.sql?).");

        LocalDate hoy = LocalDate.now();
        LocalDate primerDia = hoy.minusDays(DIAS);

        System.out.println("Cargando catálogo, clientes y vendedores...");
        lucia = asegurarVendedor("lucia", "Lucía", "Gómez");
        martin = asegurarVendedor("martin", "Martín", "Sosa");
        // El resto del personal: existe y puede entrar, pero las ventas simuladas las hacen
        // Lucía y Martín (los dos turnos de todos los días).
        asegurarUsuario("carla", "Carla", "Benítez", ROL_ENCARGADO);
        for (String[] vendedor : new String[][] {{"nicolas", "Nicolás", "Duarte"}, {"florencia", "Florencia", "Ríos"},
                {"matias", "Matías", "Giménez"}, {"camila", "Camila", "Ortiz"}, {"agustin", "Agustín", "Ramírez"},
                {"valentina", "Valentina", "Cabrera"}, {"joaquin", "Joaquín", "Villalba"}}) {
            asegurarVendedor(vendedor[0], vendedor[1], vendedor[2]);
        }
        cargarCatalogo();
        cargarClientes();
        fechar(primerDia.minusDays(1).atTime(18, 30));

        for (LocalDate dia = primerDia; dia.isBefore(hoy); dia = dia.plusDays(1)) {
            simularDia(dia, dia.equals(primerDia));
        }

        // Hoy: caja abierta con las primeras ventas de la mañana (con la hora real),
        // salvo con --hasta-ayer, que deja el día de hoy limpio para la demo en vivo.
        if (conVentasDeHoy) {
            caja.abrirCaja(lucia, APERTURA);
            for (int i = 0; i < 6; i++) venderAlgo(i % 2 == 0 ? lucia : admin);
        }

        imprimirResumen();
    }

    // ═══════════════════════════ Un día de kiosco ═══════════════════════════

    // Un día de kiosco. Ejemplo: el sábado 14/11 → compras si hace falta, unas 60 ventas, algún cobro y el cierre.
    // Pasos marcados abajo: compras, ventas (más el fin de semana), cobros de fiado y cierre de caja.
    private void simularDia(LocalDate dia, boolean primero) throws Exception {
        System.out.println("  " + dia + "...");
        // La caja la abre Lucía (turno mañana) y la cierra Martín (turno tarde), como en el kiosco.
        caja.abrirCaja(lucia, APERTURA);
        fechar(dia.atTime(7, 55));

        if (primero) {
            // La mercadería inicial: a cada proveedor, una compra grande.
            for (int indiceProveedor = 0; indiceProveedor < proveedores.size(); indiceProveedor++)
                comprarA(indiceProveedor, dia.atTime(8, 20 + indiceProveedor), true);
        } else if (dia.getDayOfWeek() == DayOfWeek.MONDAY || dia.getDayOfWeek() == DayOfWeek.THURSDAY) {
            // Reposición dos veces por semana: a los proveedores con productos por debajo del mínimo.
            for (int indiceProveedor = 0; indiceProveedor < proveedores.size(); indiceProveedor++) {
                if (necesitaReponer(indiceProveedor)) comprarA(indiceProveedor, dia.atTime(9, 10 + indiceProveedor * 7), false);
            }
        }
        pagarFacturasQueVencen(dia);

        // Ventas del día, con más movimiento el fin de semana.
        DayOfWeek dow = dia.getDayOfWeek();
        int cantidad = 28 + rnd.nextInt(12)
            + (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY ? 12 : 0)
            - (dow == DayOfWeek.SUNDAY ? 8 : 0);
        List<LocalTime> horas = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) horas.add(LocalTime.of(8, 30).plusMinutes(rnd.nextInt(13 * 60)));
        horas.sort(null);

        Integer ventaParaAnular = null;
        Integer ventaParaDevolver = null;
        for (int i = 0; i < horas.size(); i++) {
            LocalTime hora = horas.get(i);
            // Mañana Lucía, tarde Martín; la dueña atiende a ratos.
            Usuario vendedor = rnd.nextInt(5) == 0 ? admin : (hora.getHour() < 15 ? lucia : martin);
            Integer ventaId = venderAlgo(vendedor);
            fechar(dia.atTime(hora));
            if (ventaId == null) continue;
            if (i == 5) ventaParaAnular = ventaId;
            if (i == 9) ventaParaDevolver = ventaId;

            if (i == horas.size() / 3 && rnd.nextInt(3) == 0 && ventaParaAnular != null) {
                ventas.anularVenta(ventaParaAnular, admin, rnd.nextBoolean()
                    ? "Se cobró dos veces" : "El cliente se arrepintió");
                anuladas++;
                fechar(dia.atTime(hora.plusMinutes(3)));
            }
            if (i == horas.size() / 2 && rnd.nextInt(4) == 0 && ventaParaDevolver != null) {
                if (devolverUno(ventaParaDevolver)) {
                    devueltas++;
                    fechar(dia.atTime(hora.plusMinutes(4)));
                }
            }
            if (i == (horas.size() * 2) / 3) {
                movimientosDeCaja(dia, hora.plusMinutes(2));
            }
        }

        // Casi todos los días alguien viene a pagar lo que fió.
        if (rnd.nextInt(3) != 0) cobrarDeuda(dia.atTime(18, 40));

        // Cierre: casi siempre cuadra; algún día falta o sobra un poco.
        CajaTurno turno = caja.getTurnoActivo();
        BigDecimal esperado = caja.calcularEfectivoEsperado(turno);
        BigDecimal contado = esperado;
        String obs = "Cierre normal";
        int azar = rnd.nextInt(10);
        if (azar == 0) { contado = esperado.subtract(new BigDecimal("500")); obs = "Faltante: vuelto mal dado"; }
        else if (azar == 1) { contado = esperado.add(new BigDecimal("200")); obs = "Sobrante sin identificar"; }
        caja.cerrarCaja(contado.max(BigDecimal.ZERO), obs, martin);
        LocalDateTime cierre = dia.atTime(22, 5);
        fechar(cierre);
        sql("UPDATE caja_turnos SET fecha_cierre = ? WHERE id = ?", cierre, turno.getId());
    }

    // Una venta de 1 a 4 productos con stock, cobrada como en un kiosco (efectivo, transferencia o fiado). Devuelve su id.
    private Integer venderAlgo(Usuario vendedor) throws Exception {
        Venta venta = new Venta();
        int renglones = 1 + (rnd.nextInt(10) < 6 ? 0 : rnd.nextInt(4));
        List<Integer> usados = new ArrayList<>();
        for (int fila = 0; fila < renglones; fila++) {
            Articulo articulo = elegirArticulo();
            if (usados.contains(articulo.producto.getId())) continue;
            int cant = rnd.nextInt(10) < 7 ? 1 : 2 + rnd.nextInt(2);
            if (stock(articulo.producto.getId()) < cant) continue;
            usados.add(articulo.producto.getId());
            venta.agregarDetalle(articulo.producto, cant);
        }
        if (venta.getDetalles().isEmpty()) return null;

        // De vez en cuando, la dueña hace un descuento redondo.
        if (vendedor == admin && rnd.nextInt(8) == 0 && venta.getTotalFinal().compareTo(new BigDecimal("4000")) > 0) {
            venta.setDescuento(new BigDecimal("500.00"));
        }

        BigDecimal total = venta.getTotalFinal();
        int forma = rnd.nextInt(100);
        if (forma < 9 && !clientesConFiado.isEmpty()) {
            Cliente cliente = clientesConFiado.get(rnd.nextInt(clientesConFiado.size()));
            venta.setCliente(cliente);
            if (rnd.nextInt(3) == 0 && total.compareTo(new BigDecimal("2000")) > 0) {
                // Deja algo en efectivo y el resto lo fía.
                BigDecimal efectivo = new BigDecimal("1000.00");
                venta.agregarPago(new Pago(FormaPago.EFECTIVO, efectivo));
                venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, total.subtract(efectivo)));
            } else {
                venta.agregarPago(new Pago(FormaPago.CUENTA_CORRIENTE, total));
            }
        } else if (forma < 36) {
            Pago pago = new Pago(FormaPago.TRANSFERENCIA, total);
            if (rnd.nextBoolean()) pago.setReferencia("MP " + (100000 + rnd.nextInt(900000)));
            venta.agregarPago(pago);
        } else if (forma < 40 && total.compareTo(new BigDecimal("3000")) > 0) {
            BigDecimal efectivo = total.divide(new BigDecimal("2"), 0, RoundingMode.DOWN).setScale(2);
            venta.agregarPago(new Pago(FormaPago.EFECTIVO, efectivo));
            venta.agregarPago(new Pago(FormaPago.TRANSFERENCIA, total.subtract(efectivo)));
        } else {
            // Algún cliente conocido paga en efectivo y queda registrado en la venta.
            if (rnd.nextInt(12) == 0) venta.setCliente(clientes.get(rnd.nextInt(clientes.size())));
            venta.agregarPago(new Pago(FormaPago.EFECTIVO, total));
        }

        try {
            ventas.procesarVentaCompleta(venta, vendedor);
        } catch (IllegalStateException e) {
            // Por ejemplo, el fiado supera el límite del cliente: en el mostrador se le cobraría
            // de otra forma; acá simplemente no se hace esa venta.
            if (e.getMessage() != null && e.getMessage().contains("límite")) return null;
            throw e;
        }
        ventasHechas++;
        return venta.getId();
    }

    // Devuelve una unidad del primer renglón de esa venta, si se puede: que esté vigente y tenga 2 o
    // más unidades (así nunca queda una venta en $0). true si devolvió.
    private boolean devolverUno(Integer ventaId) throws Exception {
        Object id = valor("SELECT id FROM venta_detalles WHERE venta_id = " + ventaId + " ORDER BY id");
        Object estado = valor("SELECT estado_venta FROM ventas WHERE id = " + ventaId);
        // Solo de una venta con 2 o más unidades: si se devolviera la única, la venta quedaría en $0.
        Object unidades = valor("SELECT SUM(cantidad) FROM venta_detalles WHERE venta_id = " + ventaId);
        if (id == null || !"ACTIVA".equals(estado) || unidades == null || ((Number) unidades).intValue() < 2) return false;
        ventas.devolverItem(ventaId, ((Number) id).intValue(), 1, admin);
        return true;
    }

    // Algún ingreso o gasto de caja del día. Ejemplo: EGRESO $800 "Bolsas".
    private void movimientosDeCaja(LocalDate dia, LocalTime hora) throws Exception {
        CajaTurno turno = caja.getTurnoActivo();
        BigDecimal disponible = caja.calcularEfectivoEsperado(turno);
        String[][] gastos = {
            {"Bolsas y papel para el mostrador", "3500"}, {"Artículos de limpieza", "4200"},
            {"Viáticos repartidor", "2500"}, {"Retiro de la dueña", "30000"}, {"Pago al cadete", "6000"}};
        String[] gasto = gastos[rnd.nextInt(gastos.length)];
        BigDecimal monto = new BigDecimal(gasto[1]);
        if (rnd.nextInt(2) == 0 && disponible.compareTo(monto.add(new BigDecimal("5000"))) > 0) {
            caja.registrarEgreso(monto, gasto[0], admin);
            fechar(dia.atTime(hora));
        }
        if (rnd.nextInt(7) == 0) {
            caja.registrarIngreso(new BigDecimal("10000.00"), "Cambio traído del banco", admin);
            fechar(dia.atTime(hora.plusMinutes(1)));
        }
    }

    // Un cliente que debe viene a pagar: todo o una parte redonda.
    private void cobrarDeuda(LocalDateTime cuando) throws Exception {
        List<Cliente> deudores = new ArrayList<>();
        for (Cliente cliente : clientesConFiado) {
            CuentaCorriente cuenta = new CuentaCorrienteDAO().findByClienteId(cliente.getId());
            if (cuenta != null && cuenta.getSaldoDeuda().compareTo(new BigDecimal("1000")) > 0) deudores.add(cliente);
        }
        if (deudores.isEmpty()) return;
        Cliente deudor = deudores.get(rnd.nextInt(deudores.size()));
        CuentaCorriente cuentaDelDeudor = new CuentaCorrienteDAO().findByClienteId(deudor.getId());
        BigDecimal saldo = cuentaDelDeudor.getSaldoDeuda();
        // Unos pagan todo, otros una parte redonda.
        BigDecimal monto = rnd.nextBoolean() ? saldo
            : saldo.divide(new BigDecimal("2"), -3, RoundingMode.DOWN).max(new BigDecimal("1000")).min(saldo);
        cuentas.registrarPagoDeuda(cuentaDelDeudor.getId(), monto,
            rnd.nextInt(3) == 0 ? FormaPago.TRANSFERENCIA : FormaPago.EFECTIVO, admin);
        cobros++;
        fechar(cuando);
    }

    // ═══════════════════════════ Compras ═══════════════════════════

    // ¿Algún producto de este proveedor está en el mínimo o por debajo?
    private boolean necesitaReponer(int proveedor) throws Exception {
        for (Articulo articulo : catalogo) {
            if (articulo.proveedor == proveedor && stock(articulo.producto.getId()) <= articulo.producto.getStockMinimo()) return true;
        }
        return false;
    }

    // Una compra a un proveedor: la inicial (grande) o una reposición. Se paga en efectivo, por
    // transferencia o una parte y el resto a crédito.
    private void comprarA(int proveedor, LocalDateTime cuando, boolean inicial) throws Exception {
        Compra compra = new Compra();
        compra.setProveedor(proveedores.get(proveedor));
        compra.setNumeroFactura("A-0003-" + String.format("%08d", numeroFactura++));
        BigDecimal total = BigDecimal.ZERO;
        for (Articulo articulo : catalogo) {
            if (articulo.proveedor != proveedor) continue;
            int actual = stock(articulo.producto.getId());
            if (!inicial && actual > articulo.producto.getStockMinimo() * 2) continue;
            int cant = articulo.objetivo - actual;
            if (cant <= 0) continue;
            CompraDetalle detalle = new CompraDetalle();
            detalle.setProducto(articulo.producto);
            detalle.setCantidad(cant);
            detalle.setPrecioUnitario(articulo.producto.getPrecioCompra());
            compra.getDetalles().add(detalle);
            total = total.add(articulo.producto.getPrecioCompra().multiply(new BigDecimal(cant)));
        }
        if (compra.getDetalles().isEmpty()) return;

        List<CompraPago> pagos = new ArrayList<>();
        BigDecimal efectivoCaja = caja.calcularEfectivoEsperado(caja.getTurnoActivo());
        int forma = rnd.nextInt(10);
        if (inicial ? proveedor % 2 == 0 : forma < 4) {
            pagos.add(pago(FormaPago.TRANSFERENCIA, total));
            compra.setObservaciones("Pagada por transferencia");
        } else if (!inicial && forma < 6 && efectivoCaja.compareTo(total.add(new BigDecimal("5000"))) > 0) {
            pagos.add(pago(FormaPago.EFECTIVO, total));
            compra.setObservaciones("Pagada al repartidor en efectivo");
        } else if (!inicial && forma < 8) {
            // Una parte por transferencia; el resto queda a crédito.
            BigDecimal entrega = total.divide(new BigDecimal("2"), -2, RoundingMode.DOWN);
            if (entrega.signum() > 0) pagos.add(pago(FormaPago.TRANSFERENCIA, entrega.setScale(2)));
            compra.setFechaVencimiento(cuando.toLocalDate().plusDays(15));
            compra.setObservaciones("Entrega a cuenta, saldo a 15 días");
        } else {
            compra.setFechaVencimiento(cuando.toLocalDate().plusDays(inicial ? 21 : 15));
            compra.setObservaciones("A crédito con el proveedor");
        }
        compras.registrarCompra(compra, pagos, admin);
        comprasHechas++;
        fechar(cuando);
    }

    // Arma un pago a proveedor. Ejemplo: pago("TRANSFERENCIA", 15000).
    private static CompraPago pago(String forma, BigDecimal monto) {
        CompraPago pago = new CompraPago();
        pago.setFormaPago(forma);
        pago.setMonto(monto);
        return pago;
    }

    // Paga por transferencia las facturas a crédito que vencen en los próximos 2 días.
    private void pagarFacturasQueVencen(LocalDate dia) throws Exception {
        for (Compra compra : compras.findComprasCreditoPendientes()) {
            if (compra.getFechaVencimiento() == null || compra.getFechaVencimiento().isAfter(dia.plusDays(2))) continue;
            if (compra.getSaldoPendiente() == null || compra.getSaldoPendiente().signum() <= 0) continue;
            cuentasPagar.registrarPago(compra.getId(), compra.getSaldoPendiente(), FormaPago.TRANSFERENCIA,
                "Transf. " + (200000 + rnd.nextInt(800000)), admin);
            pagosProveedor++;
            fechar(dia.atTime(10, 15));
        }
    }

    // ═══════════════════════════ Catálogo y personas ═══════════════════════════

    private static final int ROL_VENDEDOR = 2;
    private static final int ROL_ENCARGADO = 3;

    // Crea el vendedor si no existe. Ejemplo: asegurarVendedor("lucia", "Lucía", "Gómez").
    private Usuario asegurarVendedor(String username, String nombre, String apellido) throws Exception {
        return asegurarUsuario(username, nombre, apellido, ROL_VENDEDOR);
    }

    // Crea el usuario con ese rol si no existe (pasa por UsuarioService, con sus reglas).
    private Usuario asegurarUsuario(String username, String nombre, String apellido, int rolId) throws Exception {
        Usuario usuario = new UsuarioDAO().findByUsername(username);
        if (usuario != null) return usuario;
        usuario = new Usuario();
        usuario.setUsername(username);
        usuario.setNombre(nombre);
        usuario.setApellido(apellido);
        usuario.setActivo(true);
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            usuario.setRol(em.find(Rol.class, rolId));
        } finally {
            em.close();
        }
        new UsuarioService().save(usuario, PASSWORD_VENDEDORES, admin);
        return new UsuarioDAO().findByUsername(username);
    }

    // Carga categorías, proveedores y productos, cada uno con su código de barras y su costo.
    private void cargarCatalogo() throws Exception {
        CategoriaService categorias = new CategoriaService();
        String[] nombresCat = {"Bebidas", "Golosinas", "Cigarrillos", "Almacén", "Lácteos",
            "Snacks", "Limpieza", "Varios", "Panificados", "Perfumería"};
        List<Categoria> cats = new ArrayList<>();
        for (String nombreCategoria : nombresCat) {
            Categoria categoria = new Categoria();
            categoria.setNombre(nombreCategoria);
            categoria.setActiva(true);
            cats.add(categorias.save(categoria, admin));
        }

        ProveedorService provService = new ProveedorService();
        String[][] provs = {
            {"Distribuidora Del Sur", "11 4302-5566", "Av. Mitre 1840, Avellaneda"},
            {"Golosinas Mayorista Norte", "11 4758-2210", "Ruta 8 km 26, Pilar"},
            {"Tabacalera Distribuciones", "11 4911-7733", "Av. La Plata 2215, CABA"},
            {"Lácteos La Pradera", "2324 42-1180", "Ruta 6 km 4, Luján"},
            {"Almacén Mayorista Sosa", "11 4209-3344", "Belgrano 455, Lanús"},
            {"Panificadora Posadas", "376 442-1890", "Av. Uruguay 2350, Posadas"},
            {"Perfumería Mayorista Misiones", "376 443-7712", "Bolívar 1780, Posadas"},
            {"Distribuidora Itapúa", "376 445-3021", "Av. Quaranta 4410, Posadas"},
            {"Bebidas del Litoral", "376 446-9905", "Ruta 12 km 7, Garupá"},
            {"Mayorista El Yerbal", "376 447-2268", "Av. Lavalle 3150, Posadas"}};
        for (int i = 0; i < provs.length; i++) {
            Proveedor proveedor = new Proveedor();
            proveedor.setNombre(provs[i][0]);
            proveedor.setTelefono(provs[i][1]);
            proveedor.setDireccion(provs[i][2]);
            proveedor.setCuit(cuitValido(30, 71234560 + i * 1371));
            proveedor.setActivo(true);
            proveedores.add(provService.save(proveedor, admin));
        }

        // nombre, categoría, proveedor, precio de venta, popularidad, stock mínimo
        Object[][] items = {
            {"Coca-Cola 500 ml", 0, 0, 1600, 30, 12}, {"Coca-Cola 2,25 L", 0, 0, 4200, 14, 6},
            {"Sprite 500 ml", 0, 0, 1500, 10, 8}, {"Agua mineral Villavicencio 500 ml", 0, 0, 1000, 22, 12},
            {"Agua saborizada Levité 1,5 L", 0, 0, 2300, 9, 6}, {"Cerveza Quilmes lata 473 ml", 0, 0, 2000, 16, 12},
            {"Speed energizante 250 ml", 0, 0, 1800, 8, 6}, {"Jugo Cepita naranja 1 L", 0, 0, 2400, 6, 4},
            {"Alfajor Jorgito chocolate", 1, 1, 900, 25, 15}, {"Alfajor Guaymallén dulce de leche", 1, 1, 500, 20, 20},
            {"Alfajor Havanna chocolate", 1, 1, 2400, 7, 6}, {"Chicles Beldent menta", 1, 1, 800, 14, 10},
            {"Chocolate Milka 100 g", 1, 1, 3200, 7, 5}, {"Caramelos Sugus x 10", 1, 1, 600, 9, 10},
            {"Turrón Arcor", 1, 1, 450, 12, 15}, {"Bon o Bon", 1, 1, 550, 15, 15},
            {"Pastillas Halls", 1, 1, 900, 9, 8},
            {"Marlboro box 20", 2, 2, 4200, 24, 20}, {"Philip Morris box 20", 2, 2, 3900, 20, 20},
            {"Lucky Strike 20", 2, 2, 4000, 12, 10}, {"Encendedor Bic", 2, 2, 1500, 6, 6},
            {"Yerba Playadito 1 kg", 3, 4, 5200, 8, 4}, {"Azúcar Ledesma 1 kg", 3, 4, 1500, 6, 4},
            {"Fideos Matarazzo 500 g", 3, 4, 1700, 5, 4}, {"Arroz Gallo 1 kg", 3, 4, 2100, 4, 4},
            {"Aceite Natura 900 ml", 3, 4, 3100, 4, 3}, {"Galletitas Oreo 118 g", 3, 1, 1800, 11, 8},
            {"Galletitas Express", 3, 1, 1300, 8, 6}, {"Pan lactal Fargo", 3, 4, 2900, 7, 4},
            {"Leche La Serenísima 1 L", 4, 3, 1600, 14, 10}, {"Yogur bebible Ser 1 L", 4, 3, 2700, 5, 4},
            {"Manteca La Serenísima 200 g", 4, 3, 2600, 3, 3}, {"Queso cremoso x 100 g", 4, 3, 1400, 3, 3},
            {"Papas Lays clásicas 85 g", 5, 1, 2200, 12, 8}, {"Palitos salados Pehuamar", 5, 1, 1500, 8, 6},
            {"Maní salado Pehuamar 120 g", 5, 1, 1600, 6, 5}, {"Doritos 77 g", 5, 1, 2300, 7, 6},
            {"Lavandina Ayudín 1 L", 6, 4, 1200, 3, 3}, {"Detergente Magistral 300 ml", 6, 4, 2200, 3, 3},
            {"Papel higiénico Higienol x 4", 6, 4, 3300, 4, 3},
            {"Pilas Duracell AA x 2", 7, 4, 3600, 3, 3}, {"Carga SUBE / recarga", 7, 4, 0, 0, 0},
            {"Preservativos Prime x 3", 7, 4, 2900, 2, 3}, {"Hielo bolsa 2 kg", 7, 0, 1800, 5, 4},
            {"Chipá x 100 g", 8, 5, 1200, 9, 6}, {"Bizcochitos Don Satur 200 g", 8, 5, 1400, 6, 5},
            {"Desodorante Rexona 150 ml", 9, 6, 3800, 3, 3}, {"Jabón Dove 90 g", 9, 6, 2100, 3, 3}};
        int codigo = 1;
        for (Object[] fila : items) {
            int precio = (Integer) fila[3];
            if (precio == 0) continue; // las recargas no son mercadería
            Producto producto = new Producto();
            producto.setCodigoBarras(ean13("779" + String.format("%09d", 40000 + codigo++)));
            producto.setNombre((String) fila[0]);
            producto.setCategoria(cats.get((Integer) fila[1]));
            producto.setProveedor(proveedores.get((Integer) fila[2]));
            producto.setPrecioVenta(new BigDecimal(precio).setScale(2));
            // Margen de kiosco: el cigarrillo deja poco; las golosinas, bastante.
            double margen = (Integer) fila[1] == 2 ? 0.86 : 0.62 + rnd.nextInt(10) / 100.0;
            producto.setPrecioCompra(new BigDecimal(precio * margen).setScale(0, RoundingMode.HALF_UP).setScale(2));
            producto.setStockActual(0);
            producto.setStockMinimo((Integer) fila[5]);
            producto.setControlaStock(true);
            producto.setControlaVencimiento(false);
            producto.setActivo(true);
            Articulo articulo = new Articulo();
            articulo.producto = productos.save(producto, admin);
            articulo.proveedor = (Integer) fila[2];
            articulo.popularidad = (Integer) fila[4];
            articulo.objetivo = Math.max(10, (Integer) fila[5] * 4);
            catalogo.add(articulo);
        }
    }

    // Carga los clientes; a los que fían se les pone un tope en su cuenta.
    private void cargarClientes() throws Exception {
        ClienteService service = new ClienteService();
        // nombre, apellido, documento, teléfono, límite de fiado (0 = sin cuenta corriente)
        Object[][] datos = {
            {"Ana", "Martínez", "28456123", "11 5512-3344", 60000},
            {"Carlos", "Rodríguez", "31222890", "11 6234-9012", 40000},
            {"Graciela", "Fernández", "17890456", "11 4455-6677", 50000},
            {"Jorge", "López", "25678321", "11 3021-7788", 30000},
            {"Romina", "Benítez", "35111222", "11 2299-0011", 25000},
            {"Diego", "Acosta", "33987654", "11 6677-1122", 0},
            {"Sofía", "Herrera", "40123987", "11 5544-8899", 0},
            {"Verónica", "Paz", "29345678", "11 4012-5566", 0},
            {"Ramón", "Benítez", "22456789", "376 451-2233", 35000},
            {"Mirta", "Kowalczuk", "16789012", "376 452-8841", 20000},
            {"Lucas", "Fernández", "42345678", "376 453-6610", 0},
            {"Natalia", "Schmidt", "38765432", "376 454-1177", 0}};
        for (Object[] fila : datos) {
            Cliente cliente = new Cliente((String) fila[0], (String) fila[1]);
            cliente.setDocumento((String) fila[2]);
            cliente.setTelefono((String) fila[3]);
            cliente = service.save(cliente, admin);
            clientes.add(cliente);
            int limite = (Integer) fila[4];
            if (limite > 0) {
                // La cuenta para fiar nace con el cliente; acá solo se le pone un tope.
                CuentaCorriente cuenta = new CuentaCorrienteDAO().findByClienteId(cliente.getId());
                cuentas.actualizarConfiguracion(cuenta.getId(), new BigDecimal(limite).setScale(2), admin);
                clientesConFiado.add(cliente);
            }
        }
    }

    // Elige un producto al azar, más seguido los populares.
    private Articulo elegirArticulo() {
        int total = 0;
        for (Articulo articulo : catalogo) total += articulo.popularidad;
        int fila = rnd.nextInt(total);
        for (Articulo cadaArticulo : catalogo) {
            fila -= cadaArticulo.popularidad;
            if (fila < 0) return cadaArticulo;
        }
        return catalogo.get(0);
    }

    // ═══════════════════════════ Fechas y SQL ═══════════════════════════

    // Le pone la fecha del día simulado a todo lo que se guardó desde el inicio de la carga (ventas,
    // pagos, caja, fiado, stock, compras, Logs...). Ejemplo: fechar(14/11 10:30).
    private void fechar(LocalDateTime cuando) {
        // Se pasan como LocalDateTime/LocalDate, igual que las guardan las entidades: así la
        // conversión de zona horaria es la misma que usa la aplicación al leerlas.
        LocalDateTime momento = cuando;
        LocalDateTime desde = inicio;
        // El vencimiento del fiado se fija "hoy + plazo" cuando arranca la deuda; solo se corren
        // las cuentas que tuvieron movimientos en esta carga.
        sql("UPDATE cuentas_corrientes SET fecha_vencimiento = ? WHERE fecha_vencimiento = ? "
            + "AND id IN (SELECT cc_id FROM cc_movimientos WHERE fecha_movimiento >= ?)",
            cuando.toLocalDate().plusDays(plazoFiado), LocalDate.now().plusDays(plazoFiado), desde);
        sql("UPDATE compras SET fecha_compra = ?, fecha_creacion = ? WHERE fecha_creacion >= ?",
            cuando.toLocalDate(), momento, desde);
        String[][] columnas = {
            {"ventas", "fecha_venta"}, {"venta_pagos", "fecha_pago"}, {"caja_movimientos", "fecha_movimiento"},
            {"caja_turnos", "fecha_apertura"}, {"cc_movimientos", "fecha_movimiento"},
            {"movimientos_stock", "fecha_movimiento"}, {"compra_pagos", "fecha_pago"},
            {"auditoria", "fecha_accion"},
            {"cuentas_corrientes", "fecha_creacion"},
            {"clientes", "fecha_creacion"}, {"productos", "fecha_creacion"}, {"productos", "fecha_actualizacion"},
            {"categorias", "fecha_creacion"}, {"proveedores", "fecha_creacion"}, {"usuarios", "fecha_creacion"}};
        for (String[] columna : columnas) {
            sql("UPDATE " + columna[0] + " SET " + columna[1] + " = ? WHERE " + columna[1] + " >= ?", momento, desde);
        }
    }

    // Corre un UPDATE/INSERT de SQL con sus parámetros.
    private static void sql(String sentencia, Object... parametros) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            javax.persistence.Query consulta = em.createNativeQuery(sentencia);
            for (int i = 0; i < parametros.length; i++) consulta.setParameter(i + 1, parametros[i]);
            consulta.executeUpdate();
            em.getTransaction().commit();
        } finally {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    // Corre una consulta que devuelve un solo valor.
    private static Object valor(String consulta) {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<?> filas = em.createNativeQuery(consulta).setMaxResults(1).getResultList();
            return filas.isEmpty() ? null : filas.get(0);
        } finally {
            em.close();
        }
    }

    // Corre un COUNT y devuelve el número.
    private static long contar(String consulta) {
        return ((Number) valor(consulta)).longValue();
    }

    // El stock actual de un producto.
    private static int stock(Integer productoId) {
        return ((Number) valor("SELECT stock_actual FROM productos WHERE id = " + productoId)).intValue();
    }

    // Agrega el último dígito de un código de barras EAN-13. Ejemplo: "779123456789" → "7791234567893".
    static String ean13(String doce) {
        int suma = 0;
        for (int i = 0; i < 12; i++) suma += (doce.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        return doce + ((10 - suma % 10) % 10);
    }

    // Arma un CUIT con su último dígito correcto (busca el primer número que no dé 10).
    static String cuitValido(int prefijo, int numero) {
        int[] pesos = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
        while (true) {
            String base = prefijo + String.format("%08d", numero);
            int suma = 0;
            for (int i = 0; i < 10; i++) suma += (base.charAt(i) - '0') * pesos[i];
            int digitoVerificador = 11 - suma % 11;
            if (digitoVerificador == 11) digitoVerificador = 0;
            if (digitoVerificador != 10) return prefijo + "-" + String.format("%08d", numero) + "-" + digitoVerificador;
            numero++;
        }
    }

    // Muestra en la consola qué se cargó (cuántas ventas, compras, etc.).
    private void imprimirResumen() throws Exception {
        CajaTurno turno = caja.getTurnoActivo();
        System.out.println();
        System.out.println("==================================================================");
        System.out.println(" Datos de demostración cargados (" + DIAS + (conVentasDeHoy ? " días + hoy):" : " días, hasta ayer):"));
        System.out.println("   " + catalogo.size() + " productos, " + proveedores.size() + " proveedores, "
            + clientes.size() + " clientes (" + clientesConFiado.size() + " con fiado)");
        System.out.println("   " + ventasHechas + " ventas, " + anuladas + " anuladas, " + devueltas
            + " con devolución, " + cobros + " cobros de deuda");
        System.out.println("   " + comprasHechas + " compras, " + pagosProveedor + " pagos a proveedores");
        if (turno != null) {
            System.out.println("   Caja de hoy ABIERTA, efectivo esperado: "
                + Formato.moneda(caja.calcularEfectivoEsperado(turno)));
        } else {
            System.out.println("   Todas las cajas cerradas; hoy no tiene movimientos (lista para la demo).");
        }
        System.out.println("   Usuarios: carla (encargada), lucia, martin y 7 vendedores más,");
        System.out.println("   todos con la contraseña " + PASSWORD_VENDEDORES + " (al entrar, el sistema pide cambiarla)");
        System.out.println("==================================================================");
    }
}
