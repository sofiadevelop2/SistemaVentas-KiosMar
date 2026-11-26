package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.dao.CompraDAO;
import com.kiosco.dao.CompraDetalleDAO;
import com.kiosco.dao.ProductoDAO;
import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.EstadoCompra;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Las compras a proveedores: registrarlas, cancelarlas y buscarlas.
// Ejemplo: se compran 24 Helados palito frutilla a Distribuidora Norte por $36.000, se pagan
// $10.000 en efectivo → el stock sube 24, salen $10.000 de la caja y se le deben $26.000.
//
// Cómo es una compra:
// - La mercadería entra al stock en el momento (la compra queda RECIBIDA).
// - Se paga de una o varias formas; lo que no se paga se le debe al proveedor (saldo_pendiente)
//   y se paga después desde Cuentas a Pagar.
// - Solo el efectivo saca plata de la caja (si la caja está cerrada, no se puede).
// - Cada entrada de stock deja un movimiento con el stock de antes y el de después.
// - El precio de la compra pasa a ser el costo del producto.
// - Todo se guarda junto (compra, productos, pagos, stock y caja): o todo o nada.
//
// Mapa del archivo:
// - registrarCompra: la compra completa (permiso COMPRAS_NUEVA).
// - cancelarCompra: cancelar y sacar del stock lo que había entrado (permiso COMPRAS_ANULAR).
// - findById / findByFecha / findByProveedor / ...: buscar.
// - Ayudantes: validarPrevioAGuardar, validarPrecios, calcularTotal, sumarAbonos,
//   ingresarStockPorCompra, revertirStockPorCompra, registrarPagosDeCompra.
//
// Quién lo usa:
//   - pantallas: DetalleCompraDialog, HistorialComprasFrame, MovimientosStockFrame, NuevaCompraFrame y otras.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: CuentaPagarService.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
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
public class CompraService {

    // Lee y escribe la tabla compras.
    private final CompraDAO compraDAO;
    // Lee los productos de cada compra.
    private final CompraDetalleDAO compraDetalleDAO;
    // Para revisar que los productos existan y estén activos.
    private final ProductoDAO productoDAO;
    // Para revisar que el proveedor exista y esté activo.
    private final ProveedorDAO proveedorDAO;
    // Deja en Logs cada compra y cada cancelación.
    private final AuditoriaService auditoriaService;
    // Para sacar de la caja abierta lo pagado en efectivo.
    private final CajaService cajaService;
    // Para revisar los permisos.
    private final UsuarioService usuarioService;

    // Crea el service con sus ayudantes.
    public CompraService() {
        this.compraDAO = new CompraDAO();
        this.compraDetalleDAO = new CompraDetalleDAO();
        this.productoDAO = new ProductoDAO();
        this.proveedorDAO = new ProveedorDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
    }

    // ─── Validaciones ───

    // Revisa la compra antes de guardarla. Si algo está mal, lanza un error con el motivo.
    // Ejemplo: misma factura dos veces → "Ya hay una compra con la factura A-123 de Distribuidora Norte."
    // 1) Al menos un producto.
    // 2) El proveedor existe y está activo.
    // 3) Número de factura obligatorio y sin repetir para ese proveedor (así no se carga dos veces
    //    la misma compra: stock y deuda dobles). Las canceladas no cuentan.
    // 4) Fecha de compra obligatoria.
    // 5) Cada producto: cantidad y precio mayores a cero, que exista y esté activo.
    // 6) A crédito: fecha de vencimiento obligatoria.
    private void validarPrevioAGuardar(Compra compra) throws SQLException {
        // 1) Al menos un producto.
        if (compra.getDetalles() == null || compra.getDetalles().isEmpty())
            throw new IllegalArgumentException(
                "La compra debe tener al menos un producto.");

        // 2) Proveedor activo.
        Proveedor proveedor = proveedorDAO.findById(compra.getProveedorId());
        if (proveedor == null)
            throw new IllegalArgumentException("Proveedor no encontrado.");
        if (!proveedor.isActivo())
            throw new IllegalStateException(
                "No se puede registrar una compra a un proveedor inactivo.");

        // 3) Factura obligatoria y sin repetir.
        String factura = compra.getNumeroFactura() == null ? "" : compra.getNumeroFactura().trim();
        if (factura.isEmpty())
            throw new IllegalArgumentException("Ingresá el número de factura.");
        compra.setNumeroFactura(factura);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(factura, "N° de factura", 50);
        if (compraDAO.existeFactura(proveedor.getId(), factura))
            throw new IllegalArgumentException(
                "Ya hay una compra con la factura " + factura + " de " + proveedor.getNombre() + ".");

        // 4) Fecha.
        if (compra.getFechaCompra() == null)
            throw new IllegalArgumentException("La fecha de compra es obligatoria.");

        // 5) Cada producto.
        for (CompraDetalle detalle : compra.getDetalles()) {
            if (detalle.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad debe ser mayor a cero para todos los productos.");
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException(
                    "El precio unitario debe ser mayor a cero.");

            Producto producto = productoDAO.findById(detalle.getProductoId());
            if (producto == null)
                throw new IllegalArgumentException(
                    "Producto no encontrado: ID " + detalle.getProductoId());
            if (!producto.isActivo())
                throw new IllegalStateException(
                    "El producto '" + producto.getNombre() + "' está inactivo.");
        }

        // 6) Crédito: vencimiento.
        if (FormaPago.CREDITO.equals(compra.getFormaPago()) &&
                compra.getFechaVencimiento() == null)
            throw new IllegalArgumentException(
                "Las compras a crédito requieren fecha de vencimiento.");
    }

    // Revisa que la forma de pago sirva para pagarle a un proveedor (efectivo o transferencia).
    // Ejemplo: "FIADO" → error "Forma de pago no disponible para pagar a un proveedor".
    // Lo que no se paga queda "a crédito": eso no es un pago, es lo que se debe.
    static MedioPago exigirMedioDeCompras(String formaPago) {
        MedioPago medio = MedioPago.desdeCodigo(formaPago);
        if (medio == null || !MedioPago.paraCompras().contains(medio))
            throw new IllegalArgumentException(
                "Forma de pago no disponible para pagar a un proveedor: " + FormaPago.etiqueta(formaPago));
        return medio;
    }

    // Pagar lo que se debe se hace en CuentaPagarService.registrarPago. "Pagada" o
    // "Pago parcial" sale de saldo_pendiente; el estado (PENDIENTE/RECIBIDA/CANCELADA) solo
    // dice si llegó la mercadería.

    // Cancela una compra y saca del stock lo que había entrado. Devuelve cuánto se le había pagado.
    // Ejemplo: compra de 24 helados, pagada $10.000 → el stock baja 24, ya no se debe nada y devuelve
    // 10.000, para que la pantalla avise "el proveedor tiene que devolver $10.000".
    // 1) Permiso COMPRAS_ANULAR. La compra tiene que existir y no estar ya cancelada.
    // 2) Si había llegado (RECIBIDA), se leen sus productos para sacarlos del stock.
    // 3) Dentro de la transacción: se vuelve a leer la compra (bloqueada) y se mira otra vez.
    // 4) Pasa a CANCELADA y ya no se debe nada (lo pagado = total - lo que se debía).
    // 5) Saca del stock lo que había entrado.
    // 6) Confirma y lo deja en Logs.
    // Los pagos no se tocan y la caja no se mueve: lo que el proveedor devuelva se carga a mano
    // como ingreso en la caja.
    public BigDecimal cancelarCompra(Integer compraId, Usuario usuario) throws SQLException {
        // 1) Permiso, que exista y que no esté cancelada.
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_ANULAR,
            "No tiene permiso para cancelar compras.");
        Compra compra = compraDAO.findById(compraId);

        if (compra == null)
            throw new IllegalArgumentException("Compra no encontrada.");

        if (EstadoCompra.CANCELADA.equals(compra.getEstadoCompra()))
            throw new IllegalStateException("La compra ya está cancelada.");

        // 2) Solo una RECIBIDA metió mercadería al stock.
        boolean fueRecibida = EstadoCompra.RECIBIDA.equals(compra.getEstadoCompra());
        List<CompraDetalle> detalles = fueRecibida
            ? compraDetalleDAO.findByCompra(compraId)
            : new ArrayList<>();

        BigDecimal pagado = BigDecimal.ZERO;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 3) Leer de nuevo por id, bloqueada (no se copian los objetos viejos: podrían pisar
            //    un pago hecho mientras tanto), y volver a mirar si está cancelada.
            Compra compraGestionada   = em.find(Compra.class, compraId, LockModeType.PESSIMISTIC_WRITE);
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());
            if (EstadoCompra.CANCELADA.equals(compraGestionada.getEstadoCompra()))
                throw new IllegalStateException("La compra ya está cancelada.");

            compraGestionada.setEstadoCompra(EstadoCompra.CANCELADA);
            // 4) Lo pagado = total - lo que se debía. Ya no se debe nada.
            BigDecimal total = compraGestionada.getTotalCompra() != null ? compraGestionada.getTotalCompra() : BigDecimal.ZERO;
            BigDecimal saldo = compraGestionada.getSaldoPendiente() != null ? compraGestionada.getSaldoPendiente() : BigDecimal.ZERO;
            pagado = total.subtract(saldo).max(BigDecimal.ZERO);
            compraGestionada.setSaldoPendiente(BigDecimal.ZERO);
            // 5) Sacar del stock.
            if (fueRecibida) {
                revertirStockPorCompra(compraGestionada, detalles, usuarioGestionado, em);
            }

            // 6) Confirmar.
            em.getTransaction().commit();

        } catch (Exception e) {
            // Algo falló: se deshace todo y el error sigue hasta la pantalla.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        // 6) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.CANCELAR_COMPRA,
            "compras", "Compra #" + compraId +
            (fueRecibida ? " (stock revertido)" : "") +
            (pagado.signum() > 0 ? " | pagado " + com.kiosco.util.Formato.moneda(pagado) + ": pendiente de reintegro por el proveedor" : ""));
        return pagado;
    }

    // ─── Buscar ───

    // La compra con ese id, o null si no existe.
    public Compra findById(Integer id) throws SQLException {
        return compraDAO.findById(id);
    }

    // Las compras entre dos fechas (el historial). Pide el permiso COMPRAS_HISTORIAL.
    // Ejemplo: findByFecha(1/11 0:00, 23/11 23:59, admin) → las compras de noviembre.
    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_HISTORIAL,
            "No tiene permiso para ver el historial de compras.");
        return compraDAO.findByFecha(fechaInicio, fechaFin);
    }

    // Las compras hechas a un proveedor.
    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        return compraDAO.findByProveedor(proveedorId);
    }

    // Las compras a crédito que todavía se deben.
    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        return compraDAO.findComprasCreditoPendientes();
    }

    // Los productos de una compra (producto, cantidad y precio).
    public List<CompraDetalle> getDetallesDeCompra(Integer compraId) throws SQLException {
        return compraDetalleDAO.findByCompra(compraId);
    }

    // ─── Ayudantes ───

    // Suma al stock lo que se compró. Ejemplo: había 6 helados, se compran 24 → quedan 30.
    // Por cada producto:
    // 1) Lo lee bloqueado (una venta a la vez no se mezcla).
    // 2) Suma la cantidad al stock.
    // 3) Si el precio de esta compra es otro, pasa a ser el costo del producto.
    // 4) Guarda el movimiento ENTRADA (6 → 30), unido a la compra.
    // No hace falta llamar a "guardar" en el producto: JPA ve que cambió y lo guarda solo al
    // confirmar. Usa la transacción de quien llama.
    private void ingresarStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle detalle : detalles) {
            // 1) Leerlo bloqueado.
            Producto producto = em.find(Producto.class,
                detalle.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            // 2) Sumar.
            int stockAnterior = producto.getStockActual();
            int stockNuevo    = stockAnterior + detalle.getCantidad();
            producto.setStockActual(stockNuevo); // dirty → UPDATE al flush

            // 3) Nuevo costo, si cambió.
            BigDecimal nuevoCosto = detalle.getPrecioUnitario();
            if (nuevoCosto != null &&
                (producto.getPrecioCompra() == null || producto.getPrecioCompra().compareTo(nuevoCosto) != 0)) {
                producto.setPrecioCompra(nuevoCosto); // dirty → UPDATE al flush
            }

            // 4) Movimiento ENTRADA.
            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.ENTRADA, detalle.getCantidad(),
                stockAnterior, stockNuevo,
                "Compra #" + compra.getId(),
                usuario, compra.getId(), ReferenciaTipo.COMPRA);
            em.persist(mov);
        }
    }

    // Saca del stock lo que había entrado con la compra (al cancelarla).
    // Ejemplo: entraron 24 y quedan 30 → quedan 6.
    // Por cada producto:
    // 1) Lo lee bloqueado.
    // 2) Si ya se vendió parte (quedan menos de los que entraron), no se puede cancelar: el
    //    mensaje dice cuántos se vendieron y que se corrija con un ajuste de stock.
    // 3) Resta y guarda el movimiento SALIDA "Cancelación Compra #...".
    private void revertirStockPorCompra(Compra compra, List<CompraDetalle> detalles,
                                        Usuario usuario, EntityManager em) {
        for (CompraDetalle detalle : detalles) {
            // 1) Leerlo bloqueado.
            Producto producto = em.find(Producto.class,
                detalle.getProductoId(),
                LockModeType.PESSIMISTIC_WRITE);
            if (producto == null) continue;

            // 2) ¿Ya se vendió parte?
            int stockAnterior = producto.getStockActual();
            if (stockAnterior < detalle.getCantidad())
                throw new IllegalStateException("No se puede cancelar la compra: de '" + producto.getNombre()
                    + "' entraron " + detalle.getCantidad() + " y quedan " + stockAnterior
                    + " (ya se vendieron " + (detalle.getCantidad() - stockAnterior) + "). "
                    + "Si hace falta, corregí el stock con un ajuste.");
            // 3) Restar y movimiento SALIDA.
            int stockNuevo    = stockAnterior - detalle.getCantidad();
            producto.setStockActual(stockNuevo);

            MovimientoStock mov = new MovimientoStock(
                producto, TipoMovimientoStock.SALIDA, detalle.getCantidad(),
                stockAnterior, stockNuevo,
                "Cancelación Compra #" + compra.getId(),
                usuario, compra.getId(), ReferenciaTipo.COMPRA_CANCELADA);
            em.persist(mov);
        }
    }

    // Saca de la caja abierta lo pagado en efectivo (EGRESO), unido a la compra.
    // Ejemplo: EGRESO $10.000 "Compra #7 - Prov: Distribuidora Norte".
    // Si la caja está cerrada, lanza un error y se deshace toda la compra.
    private void registrarMovimientoCajaCompra(Compra compra, BigDecimal monto,
                                               String tipo, String descripcion,
                                               Usuario usuario, EntityManager em) throws SQLException {
        cajaService.asentar(tipo, monto, descripcion, compra.getId(), ReferenciaTipo.COMPRA,
            "pagar", usuario, em);
    }

    // Registra una compra, con uno o varios pagos y lo que quede debiendo.
    // Ejemplo: total $36.000, pagos [efectivo $10.000] → se deben $26.000 (con fecha de vencimiento).
    // 1) Permiso COMPRAS_NUEVA. Sin pagos = todo a deber.
    // 2) Precios válidos.
    // 3) Subtotales y total.
    // 4) Suma de lo pagado (no puede pasar el total). Lo que falta es lo que se debe.
    // 5) La forma de pago que se muestra: la única, MIXTO o CREDITO.
    // 6) Reglas de la compra; si se debe algo, fecha de vencimiento obligatoria.
    // 7) Todo junto: compra con sus productos, stock, pagos y la salida de efectivo de la caja.
    // 8) Logs.
    // Si algo falla, se deshace todo.
    public void registrarCompra(Compra compra, List<CompraPago> pagos, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.COMPRAS_NUEVA,
            "No tiene permiso para registrar compras.");
        if (pagos == null) pagos = new ArrayList<>();

        // 2) y 3) Precios y total.
        validarPrecios(compra);
        BigDecimal total = calcularTotal(compra);

        // 4) Lo pagado, y lo que se debe.
        BigDecimal abono = sumarAbonos(pagos, total);

        BigDecimal saldo = total.subtract(abono);

        // 5) Forma de pago que se muestra.
        compra.setFormaPago(formaDePagoDeLaCompra(pagos));

        // 6) Reglas; si se debe algo, vencimiento obligatorio.
        validarPrevioAGuardar(compra);
        if (saldo.signum() > 0 && compra.getFechaVencimiento() == null)
            throw new IllegalArgumentException(
                "Queda un saldo de $" + com.kiosco.util.Formato.numero(saldo)
                + " a deber al proveedor: indicá la fecha de vencimiento.");

        compra.setSaldoPendiente(saldo);
        compra.setEstadoCompra(EstadoCompra.RECIBIDA); // la mercadería ingresa al stock al registrar
        compra.setUsuario(usuario);

        // 7) Todo junto: compra, productos, stock, pagos y caja.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Usuario usuarioGestionado = prepararCompraEnTransaccion(compra, usuario, em);

            em.persist(compra); // guarda también sus productos
            em.flush();         // ahora la compra ya tiene su id

            ingresarStockPorCompra(compra, compra.getDetalles(), usuarioGestionado, em);

            registrarPagosDeCompra(compra, pagos, saldo, usuarioGestionado, em);

            em.getTransaction().commit();

        } catch (Exception e) {
            // Algo falló: se deshace todo y el error sigue hasta la pantalla.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }

        // 8) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.REGISTRAR_COMPRA,
            "compras", "Compra #" + compra.getId() +
            " | Total: " + com.kiosco.util.Formato.moneda(total) + " | Abonado: " + com.kiosco.util.Formato.moneda(abono) + " | Saldo: " + com.kiosco.util.Formato.moneda(saldo) +
            " | Pagos: " + pagos.size());
    }

    // Cada precio: mayor a cero, hasta 2 decimales y no más del máximo.
    // Se revisa antes de calcular: un precio vacío rompería la cuenta, y uno con 3 decimales se
    // redondearía en la base.
    private void validarPrecios(Compra compra) {
        for (CompraDetalle detalle : compra.getDetalles()) {
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().signum() <= 0)
                throw new IllegalArgumentException("El precio unitario debe ser mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(detalle.getPrecioUnitario(), "El precio unitario", com.kiosco.util.Montos.MAXIMO_PRECIO);
        }
    }

    // Calcula el subtotal de cada producto (precio × cantidad) y el total.
    // Ejemplo: 24 × $1.500 = $36.000.
    private BigDecimal calcularTotal(Compra compra) {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle detalle : compra.getDetalles()) {
            detalle.setSubtotal(detalle.getPrecioUnitario().multiply(new BigDecimal(detalle.getCantidad())));
            total = total.add(detalle.getSubtotal());
        }
        com.kiosco.util.Montos.validarEscalaYMaximo(total, "El total de la compra", com.kiosco.util.Montos.MAXIMO);
        compra.setTotalCompra(total);
        return total;
    }

    // Suma lo pagado. Ejemplo: [efectivo 10.000, transferencia 5.000] → 15.000.
    // 1) Cada pago con una forma válida, y una sola vez cada forma (dos pagos en efectivo se
    //    revisarían por separado contra la caja y podría salir más plata de la que hay).
    // 2) Cada monto mayor a cero, con hasta 2 decimales.
    // 3) La suma no puede pasar el total.
    private BigDecimal sumarAbonos(List<CompraPago> pagos, BigDecimal total) {
        BigDecimal abono = BigDecimal.ZERO;
        java.util.Set<MedioPago> usados = java.util.EnumSet.noneOf(MedioPago.class);
        for (CompraPago pago : pagos) {
            MedioPago medio = exigirMedioDeCompras(pago.getFormaPago());
            // 1) Forma válida y sin repetir.
            if (!usados.add(medio))
                throw new IllegalArgumentException("Hay dos pagos en " + medio.getEtiqueta()
                    + " en la misma compra: sumalos en uno solo.");
            pago.setFormaPago(medio.getCodigo()); // siempre el código exacto ("efectivo" → EFECTIVO)
            // 2) Monto.
            if (pago.getMonto() == null || pago.getMonto().compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            com.kiosco.util.Montos.validarEscalaYMaximo(pago.getMonto(), "El monto del pago", com.kiosco.util.Montos.MAXIMO);
            abono = abono.add(pago.getMonto());
        }
        // 3) No más que el total.
        if (abono.compareTo(total) > 0)
            throw new IllegalArgumentException(
                "La suma de los pagos ($" + com.kiosco.util.Formato.numero(abono) +
                ") no puede superar el total ($" + com.kiosco.util.Formato.numero(total) + ").");
        return abono;
    }

    // La forma de pago que se muestra: la única que se usó, MIXTO si hubo varias, o CREDITO si no
    // se pagó nada. Ejemplo: [efectivo] → "EFECTIVO"; [] → "CREDITO".
    private String formaDePagoDeLaCompra(List<CompraPago> pagos) {
        if (pagos.isEmpty())   return FormaPago.CREDITO;
        if (pagos.size() == 1) return pagos.get(0).getFormaPago();
        return FormaPago.MIXTO;
    }

    // Vuelve a leer de la base, por id, el usuario, el proveedor y cada producto.
    // ¿Por qué? Los de la pantalla pueden estar viejos: copiarlos pisaría, por ejemplo, el stock
    // que se vendió mientras se armaba la compra. Cada producto queda unido a la compra.
    private Usuario prepararCompraEnTransaccion(Compra compra, Usuario usuario, EntityManager em) {
        compra.setUsuario(em.find(Usuario.class, usuario.getId()));
        compra.setProveedor(em.find(Proveedor.class, compra.getProveedor().getId()));
        Usuario usuarioGestionado = compra.getUsuario();

        for (CompraDetalle detalle : compra.getDetalles()) {
            detalle.setCompra(compra);
            Producto prod = (detalle.getProducto() != null && detalle.getProducto().getId() != null)
                ? em.find(Producto.class, detalle.getProducto().getId())
                : em.find(Producto.class, detalle.getProductoId());
            detalle.setProducto(prod);
        }
        return usuarioGestionado;
    }

    // Guarda cada pago con su forma, y si es efectivo lo saca de la caja.
    // La referencia dice: "Pago mixto" si hay varios, "Abono inicial" si queda deuda, "Pago total" si no.
    private void registrarPagosDeCompra(Compra compra, List<CompraPago> pagos, BigDecimal saldo,
                                        Usuario usuarioGestionado, EntityManager em) throws SQLException {
        for (CompraPago pago : pagos) {
            pago.setCompra(compra);
            pago.setUsuario(usuarioGestionado);
            pago.setReferencia(pagos.size() > 1 ? "Pago mixto"
                : (saldo.compareTo(BigDecimal.ZERO) > 0 ? "Abono inicial" : "Pago total"));
            em.persist(pago);

            // Efectivo: sale de la caja.
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                registrarMovimientoCajaCompra(
                    compra, pago.getMonto(), TipoMovimientoCaja.EGRESO,
                    "Compra #" + compra.getId() + " - Prov: " + compra.getNombreProveedor(),
                    usuarioGestionado, em);
            }
        }
    }
}