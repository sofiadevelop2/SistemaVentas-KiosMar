package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.EstadoCaja;
import com.kiosco.constants.EstadoVenta;
import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.constants.TipoMovimientoCaja;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.dao.*;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.*;
import com.kiosco.util.Montos;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Las ventas: cobrar, anular, devolver y ver el historial. Es el corazón del sistema.
// Ejemplo: se venden 2 Helados palito frutilla ($3.000), Ana Pérez paga $1.000 en efectivo y fía
// $2.000 → el stock baja 2, entran $1.000 a la caja, Ana debe $2.000 más y sale el ticket.
//
// Una venta toca muchas tablas a la vez (venta, renglones, pagos, stock, caja y fiado). Por eso
// todo se guarda junto en una transacción: o queda todo o nada (nunca stock descontado sin venta).
//
// Reglas:
// - Permisos: VENTAS_NUEVA (vender), VENTAS_HISTORIAL (ver), VENTAS_ANULAR (anular) y
//   DEVOLVER_VENTAS (devolver).
// - Todo se revisa acá, no solo en la pantalla.
// - El descuento tiene un tope para quien no es administrador (lo fija Configuración).
// - Fiar: el cliente no puede pasar su tope de fiado.
// - Todo queda en Logs.
//
// Mapa del archivo (en el orden en que aparecen):
// - Tope de descuento: porcentajeDescuentoMaximo, descuentoMaximoPermitido.
// - Revisar antes de cobrar: validarPrevioATransaccion y sus partes (validarRenglones,
//   validarDeudaPrevia, validarDescuento, validarPagos, validarStockSuficiente,
//   validarCuentaCorriente).
// - COBRAR: procesarVentaCompleta → guardarEnTransaccion (prepararCabecera,
//   guardarRenglonYDescontarStock, leerCuentaCorrienteBloqueada, registrarPagos).
// - Ticket e historial: generarTextoTicket, findByFecha, getDetallesDeVenta.
// - ANULAR: anularVenta (validarQueSePuedaAnular, revertirPagosDeLaVenta, devolverStockDeLaVenta).
// - DEVOLVER: devolverItem (validarRenglonADevolver, registrarDevueltoYReponerStock,
//   recalcularTotal, repartirReembolso, reembolsar).
//
// Quién lo usa:
//   - pantallas: DetalleVentaDialog, ExportacionFrame, HistorialVentasFrame, PointOfSaleFrame y otras.
//   - herramientas de consola: CargarDatosDemo.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.getReference(Clase, número): usar algo solo por su número, sin leerlo entero.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - StringBuilder: armar un texto de a pedacitos (append = agregar al final).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - lista.stream().filter(...).map(...): recorrer una lista: filter = quedarse con algunos; map = transformar cada uno.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class VentaService {

    // Cabecera de la venta (tabla ventas).
    private final VentaDAO ventaDAO;
    // Renglones de la venta: producto, cantidad y precio.
    private final VentaDetalleDAO ventaDetalleDAO;
    // Pagos de la venta (una venta puede tener varios, uno por forma de pago).
    private final VentaPagoDAO ventaPagoDAO;
    // Productos y su stock.
    private final ProductoDAO productoDAO;
    // Movimientos de la cuenta corriente del cliente (deudas y pagos).
    private final CcMovimientoDAO ccMovimientoDAO;
    // Cuenta corriente del cliente: saldo de deuda y límite de crédito.
    private final CuentaCorrienteDAO cuentaCorrienteDAO;
    // Registro de quién hizo cada acción.
    private final AuditoriaService auditoriaService;
    // Informa cuál es el turno de caja abierto.
    private final CajaService cajaService;
    // Para saber cuánto efectivo ya se devolvió de una venta.
    private final CajaMovimientoDAO cajaMovimientoDAO = new CajaMovimientoDAO();
    // Dueño del saldo de las cuentas corrientes: todo fiado, cobro o reversa pasa por él.
    private final CuentaCorrienteService cuentaCorrienteService;
    // Verifica los permisos del usuario.
    private final UsuarioService usuarioService;

    public VentaService() {
        this.ventaDAO = new VentaDAO();
        this.ventaDetalleDAO = new VentaDetalleDAO();
        this.ventaPagoDAO = new VentaPagoDAO();
        this.productoDAO = new ProductoDAO();
        this.ccMovimientoDAO = new CcMovimientoDAO();
        this.cuentaCorrienteDAO = new CuentaCorrienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
        this.cuentaCorrienteService = new CuentaCorrienteService();
        this.usuarioService = new UsuarioService();
    }

    // === VALIDACIONES PREVIAS A LA TRANSACCIÓN ===
    // El tope de descuento de Configuración (entre 0 y 100). Ejemplo: 10 → hasta el 10% del subtotal.
    // Es protected para que los tests lo puedan fijar sin base.
    protected int porcentajeDescuentoMaximo() {
        int porcentaje = new ConfiguracionService().getInt(
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE,
            ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT);
        return Math.max(0, Math.min(100, porcentaje));
    }

    // Cuánto puede descontar este usuario en esta venta, en pesos; null si no tiene tope.
    // Ejemplo: tope 10%, subtotal $1.000 → rocio: $100; el administrador: null (sin tope).
    // Misma cuenta que la pantalla (redondeo a centavos), así "10%" nunca da un centavo de más.
    public BigDecimal descuentoMaximoPermitido(Usuario usuario, BigDecimal subtotal) {
        boolean esAdmin = usuario != null && usuario.isAdmin();
        int pct = porcentajeDescuentoMaximo();
        if (esAdmin || pct >= 100) return null;
        return Montos.porcentaje(subtotal, BigDecimal.valueOf(pct));
    }

    // El tope de este usuario en %, para los mensajes (100 = sin tope). Ejemplo: rocio → 10.
    public int porcentajeTopeParaMostrar(Usuario usuario) {
        return descuentoMaximoPermitido(usuario, BigDecimal.ONE) == null ? 100 : porcentajeDescuentoMaximo();
    }

    // Revisa todo lo que se puede revisar ANTES de tocar la base: si algo está mal, se avisa sin
    // haber guardado nada.
    // Ejemplo: carrito vacío → "La venta no tiene productos."; caja cerrada → "Debe abrir la caja...".
    // 1) Hay productos y cada renglón está bien.
    // 2) La deuda vieja que se cobra, el descuento (dentro del tope) y los pagos (que sumen el total).
    // 3) Hay caja abierta (toda venta va a un turno).
    // 4) Alcanza el stock de cada producto (el administrador puede vender sin stock).
    // 5) Cada pago usa una forma que se ofrece al vender.
    // 6) Si algo es fiado, el cliente y su cuenta lo permiten.
    // El stock y el fiado se vuelven a revisar adentro de la transacción (por si otra venta pasa a
    // la vez).
    private void validarPrevioATransaccion(Venta venta, Usuario usuario) throws SQLException {
        // 1) Que haya productos y que cada renglón sea válido.
        if (venta.getDetalles() == null || venta.getDetalles().isEmpty())
            throw new IllegalArgumentException("La venta no tiene productos.");
        validarRenglones(venta);

        // 2) Deuda vieja, descuento y pagos.
        validarDeudaPrevia(venta);
        validarDescuento(venta, usuario);
        validarPagos(venta);

        // 3) Caja abierta: toda venta va a un turno (para el arqueo).
        CajaTurno turno = cajaService.getTurnoActivo();
        if (turno == null)
            throw new IllegalStateException(
                "Debe abrir la caja antes de registrar ventas.");
        
        // 4) Stock suficiente para cada producto (el administrador puede vender en negativo).
        for (VentaDetalle detalle : venta.getDetalles()) {
            validarStockSuficiente(detalle, usuario);
        }
        
        // 5) Solo medios que se ofrecen al vender.
        normalizarMediosDePago(venta);

        // 6) Cuenta corriente válida si algún pago es fiado.
        boolean tienePagoCC = venta.getPagos().stream()
            .anyMatch(pago -> MedioPago.generaDeuda(pago.getFormaPago()));
        
        if (tienePagoCC) {
            validarCuentaCorriente(venta);
        }
    }

    // Cada renglón: con producto, cantidad mayor a cero, precio no negativo y descuento entre 0 y 100%.
    // Ejemplo: cantidad -2 → "La cantidad de 'Coca 500' debe ser mayor a cero."
    // Se revisa acá aunque la pantalla ya lo cuide: una cantidad negativa sumaría stock de la nada.
    private static void validarRenglones(Venta venta) {
        for (VentaDetalle detalle : venta.getDetalles()) {
            if (detalle.getProducto() == null || detalle.getProducto().getId() == null)
                throw new IllegalArgumentException("Hay un renglón de la venta sin producto.");
            if (detalle.getCantidad() <= 0)
                throw new IllegalArgumentException(
                    "La cantidad de '" + detalle.getProducto().getNombre() + "' debe ser mayor a cero.");
            if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().signum() < 0)
                throw new IllegalArgumentException(
                    "El precio de '" + detalle.getProducto().getNombre() + "' no puede ser negativo.");
            BigDecimal pctLinea = detalle.getDescuentoPorcentaje();
            if (pctLinea != null && (pctLinea.signum() < 0 || pctLinea.compareTo(new BigDecimal("100")) > 0))
                throw new IllegalArgumentException(
                    "El descuento de '" + detalle.getProducto().getNombre() + "' debe estar entre 0 % y 100 %.");
        }
    }

    // La deuda vieja que el cliente paga junto con la venta.
    // Ejemplo: Ana debía $3.500 y la suma a esta venta → tiene que estar elegida Ana, con su cuenta.
    // 1) No negativa (sería un descuento escondido que se saltea el tope).
    // 2) Si hay, tiene que haber cliente y ese cliente tiene que tener cuenta.
    // Que no pase lo que realmente debe se revisa adentro de la transacción, con la cuenta bloqueada.
    private void validarDeudaPrevia(Venta venta) throws SQLException {
        BigDecimal deudaPrevia = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
        // 1) No negativa.
        if (deudaPrevia.signum() < 0)
            throw new IllegalArgumentException("La deuda anterior a cobrar no puede ser negativa.");
        // 2) Con cliente y cuenta.
        if (deudaPrevia.signum() > 0) {
            if (venta.getCliente() == null || venta.getCliente().getId() == null)
                throw new IllegalArgumentException("Para cobrar deuda anterior hay que elegir el cliente.");
            if (cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId()) == null)
                throw new IllegalArgumentException("El cliente no tiene cuenta corriente: no hay deuda anterior que cobrar.");
        }
    }

    // El descuento de la venta.
    // Ejemplo: tope 10%, subtotal $1.000, se pone $150 → "El descuento ($150,00) supera el máximo
    // permitido (10 % = $100,00)...".
    // 1) No negativo (sería un recargo escondido).
    // 2) No más que el subtotal.
    // 3) No más del tope de Configuración (el administrador no tiene tope).
    private void validarDescuento(Venta venta, Usuario usuario) {
        BigDecimal descuento = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
        // 1) No negativo.
        if (descuento.signum() < 0)
            throw new IllegalArgumentException("El descuento no puede ser negativo.");
        // 2) No más que el subtotal.
        if (descuento.compareTo(venta.getSubtotal()) > 0)
            throw new IllegalArgumentException("El descuento no puede superar el subtotal de la venta.");
        // 3) Dentro del tope.
        BigDecimal maximo = descuentoMaximoPermitido(usuario, venta.getSubtotal());
        if (maximo != null && descuento.compareTo(maximo) > 0)
            throw new IllegalArgumentException(
                "El descuento ($" + com.kiosco.util.Formato.numero(descuento) + ") supera el máximo permitido ("
                + porcentajeDescuentoMaximo() + " % = $" + com.kiosco.util.Formato.numero(maximo)
                + "). Pedile a un administrador que lo autorice o que cambie el tope en Configuración.");
    }

    // Los pagos de la venta.
    // Ejemplo: total $3.000, pagos $1.000 + $1.500 → "Los pagos ($2.500,00) no coinciden con el total ($3.000,00)."
    // 1) El total es mayor a $0 (una venta no se cobra en $0).
    // 2) Hay al menos un pago, cada uno mayor a cero y con hasta 2 decimales.
    // 3) Los pagos suman exactamente el total (la misma regla que prende COBRAR en la pantalla).
    private static void validarPagos(Venta venta) {
        // 1) Total mayor a $0.
        if (venta.getTotalFinal() == null || venta.getTotalFinal().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El total de la venta debe ser mayor a $0.");

        // 2) Hay pagos, y cada uno está bien.
        if (venta.getPagos() == null || venta.getPagos().isEmpty())
            throw new IllegalArgumentException("La venta no tiene pagos registrados.");
        for (Pago pago : venta.getPagos()) {
            if (pago.getMonto() == null || pago.getMonto().signum() <= 0)
                throw new IllegalArgumentException("Cada pago debe tener un monto mayor a cero.");
            Montos.validarEscalaYMaximo(pago.getMonto(), "El monto del pago", Montos.MAXIMO);
        }
        // 3) Suman exactamente el total.
        if (!venta.esPagada())
            throw new IllegalArgumentException(
                "Los pagos ($" + com.kiosco.util.Formato.numero(venta.getTotalPagado()) +
                ") no coinciden con el total ($" + com.kiosco.util.Formato.numero(venta.getTotalFinal()) + ").");
    }

    // Cada pago usa una forma que se ofrece al vender (Efectivo, Transferencia / QR, Fiado), y se
    // guarda con su código exacto.
    // Ejemplo: "efectivo" → "EFECTIVO" (si no, en reportes y arqueo saldría como otra forma);
    // "CHEQUE" → error (no es una de las formas que se ofrecen).
    private static void normalizarMediosDePago(Venta venta) {
        for (Pago pago : venta.getPagos()) {
            MedioPago medio = MedioPago.desdeCodigo(pago.getFormaPago());
            if (medio == null || !MedioPago.paraVentas().contains(medio))
                throw new IllegalArgumentException(
                    "Forma de pago no disponible para vender: " + FormaPago.etiqueta(pago.getFormaPago()));
            pago.setFormaPago(medio.getCodigo());
        }
    }
    
    // ¿Alcanza el stock? Ejemplo: hay 2 Coca 500 y se venden 3 → "Stock insuficiente para 'Coca 500'.
    // Stock actual: 2 unidades."
    // 1) Lee el producto de la base.
    // 2) Calcula cuánto quedaría.
    // 3) Si queda negativo: el administrador puede seguir (por ejemplo, vendió algo que todavía no se
    //    cargó); cualquier otro, error.
    // Es una revisión previa: el control final, por si otra venta pasa a la vez, es al descontar.
    private void validarStockSuficiente(VentaDetalle detalle, Usuario usuario) throws SQLException {
        // 1) Leer el producto.
        Producto producto = productoDAO.findById(detalle.getProducto().getId());
        if (producto == null)
            throw new IllegalArgumentException(
                "Producto no encontrado: " + detalle.getProducto().getId());
        
        // 2) Cuánto quedaría.
        int stockResultante = producto.getStockActual() - detalle.getCantidad();

        // 3) Si queda negativo, solo el administrador puede seguir.
        if (stockResultante < 0) {
            boolean esAdmin = usuario != null && usuario.isAdmin();
            
            if (!esAdmin)
                throw new IllegalStateException(
                    "Stock insuficiente para '" + producto.getNombre() + "'. " +
                    "Stock actual: " + producto.getStockActual() + " unidades.");
            
            // Administrador: sigue, y el stock queda negativo (se le avisa al terminar).
        }
    }
    
    // Reglas del fiado.
    // Ejemplo: Ana tiene tope $10.000 y debe $9.000 → puede fiar hasta $1.000; si fía $1.500 →
    // "El monto supera el límite de crédito disponible ($1.000,00)."
    // 1) Tiene que haber cliente.
    // 2) Con cuenta corriente, y activa.
    // 3) Lo que se fía (la suma de los pagos fiados) no pasa lo que le queda (tope − lo que debe).
    //    Tope en 0 = sin tope.
    private void validarCuentaCorriente(Venta venta) throws SQLException {
        // 1) Que haya cliente.
        if (venta.getCliente() == null || venta.getCliente().getId() == null)
            throw new IllegalArgumentException(
                "Debe seleccionar un cliente para ventas en cuenta corriente.");
        
        // 2) Que tenga cuenta corriente, y activa.
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId());
        if (cuenta == null)
            throw new IllegalStateException(
                "El cliente no tiene cuenta corriente habilitada.");

        if (!cuenta.isActiva())
            throw new IllegalStateException(
                "La cuenta corriente del cliente está inactiva.");

        // 3) Que lo fiado no supere el crédito disponible: se suman todos los pagos a fiado.
        BigDecimal pagoCC = venta.getPagos().stream()
            .filter(pago -> MedioPago.generaDeuda(pago.getFormaPago()))
            .map(Pago::getMonto)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (cuenta.tieneTope()) {
            BigDecimal saldoDisponible = cuenta.getCreditoDisponible();
            if (pagoCC.compareTo(saldoDisponible) > 0)
                throw new IllegalStateException(
                    "El monto supera el límite de crédito disponible " +
                    "($" + com.kiosco.util.Formato.numero(saldoDisponible) + ").");
        }
    }
    
    // ¿La base responde ahora? Ventas lo pregunta antes de cobrar: sin base, avisa enseguida en vez
    // de esperar consulta por consulta (y de mostrar un falso "no tiene permiso").
    public boolean hayConexion() {
        return HibernateUtil.baseResponde();
    }

    // COBRAR: guarda la venta completa y devuelve el texto del ticket (null si la venta se guardó
    // pero el ticket no se pudo armar). No abre ventanas: mostrar el ticket lo hace la pantalla.
    // Ejemplo: 2 helados ($3.000), pago en efectivo $3.000 → venta V-00000124 y su ticket.
    // 1) Permiso VENTAS_NUEVA (si además cobra deuda vieja, también CAJA_MOVIMIENTOS).
    // 2) Revisar todo antes de tocar la base (validarPrevioATransaccion).
    // 3) La venta va al turno de caja abierto.
    // 4) Guardar todo junto (guardarEnTransaccion): venta, renglones, stock, pagos (efectivo a la
    //    caja, fiado a la deuda) y cobro de deuda vieja. Si algo falla, no queda nada.
    // 5) Armar el ticket (si falla, la venta igual quedó guardada).
    // 6) Logs.
    public String procesarVentaCompleta(Venta venta, Usuario usuario) throws SQLException {
        // 1) Permiso para vender.
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_NUEVA,
            "No tiene permiso para registrar ventas.");
        // ...y para cobrar. Cobrar deuda vieja junto con la venta es un cobro de fiado: pide el mismo permiso que
        // "Registrar Pago de Deuda" en la pantalla de Fiado, así hay una sola regla.
        if (venta.getDeudaPreviaAgregada() != null && venta.getDeudaPreviaAgregada().signum() > 0) {
            usuarioService.exigirPermiso(usuario, Permisos.CAJA_MOVIMIENTOS,
                "No tiene permiso para cobrar deuda de cuenta corriente.");
        }
        // 2) Validar todo, FUERA de la transacción.
        validarPrevioATransaccion(venta, usuario);

        // Mismo criterio que validarStockSuficiente(): un administrador puede vender en
        // negativo adrede (usa restarStock, sin guarda). Cualquier otro rol usa
        // restarStockSiAlcanza (con guarda) al descontar: la validación previa ya chequeó
        // el stock, pero entre esa lectura y el commit puede haberse vendido el mismo
        // producto en otra operación, y la guarda es la que realmente protege.
        boolean esAdmin = usuario != null && usuario.isAdmin();

        // 3) Asociar la venta al turno de caja abierto (para el arqueo). JPA necesita el
        //    objeto CajaTurno, no solo su id.
        CajaTurno turnoActual = cajaService.getTurnoActivo();
        venta.setCajaTurno(turnoActual);
        venta.setCajaTurnoId(turnoActual.getId()); // se mantiene por compatibilidad con campos @Transient (no persistidos)

        // 4) Guardar todo junto (transacción).
        guardarEnTransaccion(venta, usuario, turnoActual, esAdmin);
        Integer ventaId = venta.getId();

        // 5) Ticket DESPUÉS del commit (si falla, la venta no se deshace).
        String textoTicket = null;
        if (ventaId != null) {
            textoTicket = construirTextoTicket(ventaId, venta, usuario);
        }

        // 6) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.PROCESAR_VENTA,
            "ventas", "VentaId: " + ventaId);

        return textoTicket;
    }

    // Guarda la venta de una sola vez: o se guarda todo, o nada.
    // Ejemplo: se venden 2 helados y se cae la base al guardar el pago → no queda la venta a medias
    // (ni el stock descontado sin venta).
    // 1) Abrir la transacción y leer el usuario y el turno de la base (el turno, bloqueado).
    // 2) Guardar la cabecera de la venta, con sus productos bloqueados.
    // 3) Guardar cada renglón y bajar el stock.
    // 4) Leer la cuenta del cliente, bloqueada (para el fiado).
    // 5) Guardar los pagos: el efectivo entra a la caja; el fiado suma deuda.
    // 6) Si el cliente pagó deuda vieja, restarla de su cuenta.
    // 7) Confirmar. Los avisos de stock negativo se agregan recién después.
    // Si algo falla: se deshace todo y se avisa el error. Siempre: cerrar la conexión.
    private void guardarEnTransaccion(Venta venta, Usuario usuario, CajaTurno turnoActual,
                                      boolean esAdmin) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 1) Abrir la transacción.
            em.getTransaction().begin();

            // ...y leer usuario y turno de la base, por id. No se copia el que trae la pantalla:
            // puede estar viejo (por ejemplo, volvería a activar a un usuario dado de baja).
            Usuario usuarioGestionado = em.find(Usuario.class, usuario.getId());
            CajaTurno turnoGestionado = bloquearTurnoAbierto(turnoActual, em);

            // 2) Cabecera de la venta, con sus productos bloqueados antes de guardarla.
            prepararCabecera(venta, usuarioGestionado, turnoGestionado, em);
            bloquearProductos(venta, em);
            ventaDAO.insert(venta, em);   // persist + flush → venta.id queda seteado

            // 3) Renglones + stock. Los avisos de stock negativo se acumulan en "advertencias".
            StringBuilder advertencias = new StringBuilder();
            for (VentaDetalle detalle : venta.getDetalles()) {
                guardarRenglonYDescontarStock(venta, detalle, esAdmin, advertencias, usuario, em);
            }

            // 4) Cuenta corriente del cliente, bloqueada (fiado y cobro de deuda previa).
            CuentaCorriente cuenta = leerCuentaCorrienteBloqueada(venta, em);

            // 5) Pagos: cada medio decide su efecto (caja, deuda o solo registro).
            registrarPagos(venta, cuenta, usuarioGestionado, em);

            // 6) Cobro de deuda anterior: si el cliente aprovechó la venta para pagar deuda
            //    vieja, ese importe se descuenta de su cuenta corriente.
            if (venta.getDeudaPreviaAgregada() != null &&
                venta.getDeudaPreviaAgregada().compareTo(java.math.BigDecimal.ZERO) > 0) {
                registrarCobroDeudaVieja(venta, cuenta, usuarioGestionado, em);
            }

            // 7) Confirmar: recién acá se guarda todo junto.
            em.getTransaction().commit();
            // La advertencia se pone después del commit: solo informa, no impide la venta.
            if (advertencias.length() > 0) {
                venta.setAdvertenciaStockNegativo(advertencias.toString());
            }

        } catch (Exception e) {
            // Si algo falla: deshacer todo y re-lanzar para que la pantalla lo muestre.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    // Bloquea el turno hasta terminar y revisa que siga abierto.
    // Ejemplo: Lucía está cobrando y Martín cierra la caja en ese momento → "La caja se cerró mientras
    // se cobraba..." (la venta no queda en un turno ya cerrado).
    private CajaTurno bloquearTurnoAbierto(CajaTurno turnoActual, EntityManager em) {
        CajaTurno turnoGestionado = em.find(CajaTurno.class, turnoActual.getId(),
            javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!EstadoCaja.ABIERTO.equals(turnoGestionado.getEstado()))
            throw new IllegalStateException("La caja se cerró mientras se cobraba. Abrí la caja y volvé a cobrar.");
        return turnoGestionado;
    }

    // Cabecera de la venta.
    // Ejemplo: vende Lucía, a Ana Pérez, hoy 23/11 a las 18:40, en el turno abierto.
    // 1) Vendedor, turno y fecha y hora de ahora.
    // 2) Con cliente: se guarda su nombre tal como está hoy (así el ticket no cambia si después se
    //    edita la ficha); se lee de la base y, si está desactivado, error.
    // 3) Sin cliente: es "Consumidor Final" (nombre vacío).
    private void prepararCabecera(Venta venta, Usuario usuarioGestionado, CajaTurno turnoGestionado,
                                  EntityManager em) {
        // 1) Vendedor, turno y fecha.
        venta.setUsuario(usuarioGestionado);
        venta.setCajaTurno(turnoGestionado);
        venta.setFechaVenta(java.time.LocalDateTime.now());
        if (venta.getCliente() != null) {
            // 2) Con cliente: nombre de hoy, cliente leído de la base y activo.
            venta.setClienteNombre(
                venta.getCliente().getNombre() + " " +
                venta.getCliente().getApellido());
            // Se lee por id (no merge): la ficha del cliente en pantalla puede estar vieja.
            venta.setCliente(em.find(Cliente.class, venta.getCliente().getId()));
            // Un cliente dado de baja no compra (ni fiado ni a su nombre); misma regla
            // que la búsqueda del POS, que solo ofrece clientes activos.
            if (!venta.getCliente().isActivo())
                throw new IllegalStateException("El cliente " + venta.getClienteNombre()
                    + " está desactivado: no se le puede vender. Quitalo de la venta.");
        } else {
            // 3) Sin cliente: Consumidor Final.
            venta.setClienteNombre(null);
        }
    }

    // Bloquea los productos de la venta antes de guardarla, siempre en el mismo orden (de menor a
    // mayor id).
    // Ejemplo: dos ventas con Coca y Alfajor a la vez → las dos piden primero la Coca, y una espera a
    // la otra. Sin orden fijo, cada una podía quedar esperando lo que tenía la otra y MySQL cortaba una.
    private void bloquearProductos(Venta venta, EntityManager em) {
        venta.getDetalles().stream().map(detalle -> detalle.getProducto().getId()).distinct().sorted()
            .forEach(id -> em.find(Producto.class, id, javax.persistence.LockModeType.PESSIMISTIC_WRITE));
    }

    // Un renglón de la venta, adentro de la transacción.
    // Ejemplo: 2 Coca 500, había 10 → se guarda el renglón, el stock queda en 8 y queda el movimiento
    // SALIDA de 2 (de 10 a 8) con "Venta V-00000124".
    // 1) Leer el producto de la base; si está desactivado, error.
    // 2) Si el precio cambió desde que se agregó al carrito, error (hay que volver a agregarlo).
    // 3) Guardar el renglón y anotar el stock de antes.
    // 4) Bajar el stock. El administrador puede dejarlo negativo (se le avisa); cualquier otro no:
    //    si otra venta se llevó el stock mientras tanto, se cancela toda la venta.
    // 5) Dejar el movimiento SALIDA con el stock de antes y el de después.
    private void guardarRenglonYDescontarStock(Venta venta, VentaDetalle detalle, boolean esAdmin,
                                               StringBuilder advertencias, Usuario usuario,
                                               EntityManager em) throws SQLException {
        // 1) Producto leído de la base, y activo.
        detalle.setVenta(venta);
        // Se lee por id (no merge): el producto del carrito es como estaba al escanearlo,
        // y copiarlo pisaría el stock y el precio que cambiaron mientras tanto.
        detalle.setProducto(em.find(Producto.class, detalle.getProducto().getId()));
        // Un producto dado de baja no se vende, aunque haya llegado al carrito
        // (escaneando su código o porque lo desactivaron mientras se cobraba).
        // Misma regla que CompraService para las compras.
        if (!detalle.getProducto().isActivo())
            throw new IllegalStateException("El producto '" + detalle.getProducto().getNombre()
                + "' está desactivado: no se puede vender. Quitalo de la venta.");
        // 2) Precio: el del renglón es el que vio el cliente al escanear. Si en el medio
        // cambió en la base, cobrarlo así no coincide con el precio vigente: se rechaza
        // y se pide volver a agregarlo (el POS no tiene edición manual de precio).
        BigDecimal precioVigente = detalle.getProducto().getPrecioVenta();
        if (precioVigente != null && detalle.getPrecioUnitario().compareTo(precioVigente) != 0)
            throw new IllegalStateException(
                "El precio de '" + detalle.getProducto().getNombre() + "' cambió de $"
                + com.kiosco.util.Formato.numero(detalle.getPrecioUnitario()) + " a $"
                + com.kiosco.util.Formato.numero(precioVigente)
                + ". Quitalo de la venta y volvé a agregarlo.");
        // 3) Guardar el renglón y anotar el stock antes de descontar (para el movimiento).
        ventaDetalleDAO.insert(detalle, em);
        int stockAntesDeVender = productoDAO.getStockActual(detalle.getProducto().getId(), em);

        // 4) Bajar el stock: sin control para el administrador, con control para el resto.
        if (esAdmin) {
            productoDAO.restarStock(detalle.getProducto().getId(), detalle.getCantidad(), em);
            // Para el administrador no se rechaza: si el stock quedó negativo, se anota para
            // avisarle al terminar (por ejemplo, "• Coca 500: quedó en -1").
            int stockResultante = productoDAO.getStockActual(detalle.getProducto().getId(), em);
            if (stockResultante < 0) {
                advertencias.append(advertencias.length() > 0 ? "\n" : "")
                    .append("• ").append(detalle.getProducto().getNombre())
                    .append(": quedó en ").append(stockResultante);
            }
        } else {
            int filas = productoDAO.restarStockSiAlcanza(
                detalle.getProducto().getId(), detalle.getCantidad(), em);
            if (filas == 0) {
                // Otra venta se llevó el stock mientras se cobraba esta: ya no alcanza y se
                // cancela toda la venta (se deshace todo).
                throw new IllegalStateException(
                    "Stock insuficiente para '" + detalle.getProducto().getNombre() +
                    "': se vendió en otra operación mientras se procesaba esta venta.");
            }
        }
        // 5) Movimiento SALIDA.
        registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.SALIDA, detalle.getCantidad(),
            stockAntesDeVender, "Venta " + venta.getNumeroVenta(), venta.getId(),
            ReferenciaTipo.VENTA, usuario, em);
    }

    // La cuenta del cliente, leída adentro de la transacción (para el fiado y la deuda vieja).
    // Ejemplo: Ana suma $3.500 de deuda vieja, pero mientras tanto pagó $1.000 en Fiado → ahora debe
    // $2.500 → "La deuda de Ana Pérez cambió: ahora es $2.500,00...".
    // 1) Si hay cliente, leer su cuenta y bloquearla hasta terminar.
    // 2) La deuda vieja que se cobra no puede ser mayor que lo que debe ahora.
    private CuentaCorriente leerCuentaCorrienteBloqueada(Venta venta, EntityManager em) {
        // 1) Leer la cuenta y bloquearla.
        CuentaCorriente cuenta = null;
        if (venta.getCliente() != null) {
            cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
            // Bloqueada hasta el commit: su saldo se usa para el fiado y el cobro de deuda,
            // y un cobro hecho en otra ventana no puede colarse en el medio.
            if (cuenta != null) em.refresh(cuenta, javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        // 2) La deuda vieja que se cobra no puede ser mayor que la deuda de ahora.
        BigDecimal deudaPrevia = venta.getDeudaPreviaAgregada() != null ? venta.getDeudaPreviaAgregada() : BigDecimal.ZERO;
        if (deudaPrevia.signum() > 0 && cuenta != null && deudaPrevia.compareTo(cuenta.getSaldoDeuda()) > 0)
            throw new IllegalStateException(
                "La deuda de " + venta.getClienteNombre() + " cambió: ahora es $"
                + com.kiosco.util.Formato.numero(cuenta.getSaldoDeuda())
                + ". Volvé a elegir el cliente para cobrar la deuda actual.");
        return cuenta;
    }

    // Guarda cada pago de la venta; su forma decide qué hace (ver MedioPago).
    // Ejemplo: $1.000 en efectivo + $2.000 fiado → entran $1.000 a la caja y Ana debe $2.000 más.
    // 1) Guardar el pago.
    // 2) Efectivo: entra a la caja (movimiento VENTA_EFECTIVO).
    // 3) Fiado: suma a la deuda del cliente. La transferencia solo queda guardada.
    private void registrarPagos(Venta venta, CuentaCorriente cuenta, Usuario usuarioGestionado,
                                EntityManager em) throws SQLException {
        for (Pago pago : venta.getPagos()) {
            // 1) Guardar el pago.
            ventaPagoDAO.insert(pago, venta, usuarioGestionado, em);

            // 2) Efectivo: entra a la caja.
            if (MedioPago.afectaCaja(pago.getFormaPago()))
                cajaService.asentar(TipoMovimientoCaja.VENTA_EFECTIVO, pago.getMonto(),
                    "Venta #" + venta.getNumeroVenta(), venta.getId(), ReferenciaTipo.VENTA,
                    "cobrar", usuarioGestionado, em);
            // 3) Fiado: suma a la deuda del cliente. (La transferencia solo queda guardada.)
            if (MedioPago.generaDeuda(pago.getFormaPago()))
                registrarMovimientoFiado(venta, pago.getMonto(), cuenta, usuarioGestionado, em);
        }
    }

    // Arma el texto del ticket, con la venta ya guardada.
    // Si falla, devuelve null y lo anota en Logs: la venta ya está hecha y no se deshace por el ticket.
    private String construirTextoTicket(Integer ventaId, Venta venta, Usuario usuario) {
        try {
            return TicketTexto.armar(venta, usuario);
        } catch (Exception e) {
            auditoriaService.registrarAccion(usuario, AccionAuditoria.ERROR_TICKET,
                "ventas", "No se pudo generar ticket para venta #" + ventaId + ": " + e.getMessage());
            return null;
        }
    }

    // El ticket de una venta ya guardada (para verlo o reimprimirlo desde el historial).
    // Ejemplo: generarTextoTicket(124, admin) → el mismo ticket de la venta V-00000124.
    // 1) Permiso VENTAS_HISTORIAL y que se haya elegido una venta.
    // 2) Leer la venta con su vendedor, cliente y renglones, de una vez.
    // 3) Leer los pagos guardados.
    // 4) Armar el texto con TicketTexto.
    // Solo devuelve el texto: qué hacer con él lo decide la pantalla.
    public String generarTextoTicket(Integer ventaId, Usuario usuario) throws SQLException {
        // 1) Permiso y venta elegida.
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver tickets de ventas.");
        if (ventaId == null) {
            throw new IllegalArgumentException("Seleccione una venta para ver el ticket.");
        }

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) La venta con sus relaciones. JOIN FETCH: trae todo en una sola consulta, porque al
            // cerrar el EntityManager ya no se podrían cargar después (carga diferida / LAZY).
            Venta venta = em.createQuery(
                    "SELECT DISTINCT v FROM Venta v " +
                    "LEFT JOIN FETCH v.usuario " +
                    "LEFT JOIN FETCH v.cliente " +
                    "LEFT JOIN FETCH v.detalles d " +
                    "LEFT JOIN FETCH d.producto " +
                    "WHERE v.id = :id", Venta.class)
                .setParameter("id", ventaId)
                .getSingleResult();

            // 3) Los pagos guardados, convertidos al formato del ticket.
            List<VentaPago> pagosPersistidos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id = :id ORDER BY vp.id",
                    VentaPago.class)
                .setParameter("id", ventaId)
                .getResultList();

            List<Pago> pagosTicket = new ArrayList<>();
            for (VentaPago pagoGuardado : pagosPersistidos) {
                Pago pago = new Pago(pagoGuardado.getFormaPago(), pagoGuardado.getMonto());
                pago.setReferencia(pagoGuardado.getReferencia());
                pago.setTipoTarjeta(pagoGuardado.getTipoTarjeta());
                pago.setCuotas(pagoGuardado.getCuotas());
                pago.setBanco(pagoGuardado.getBanco());
                pago.setCuit(pagoGuardado.getCuit());
                pago.setCbu(pagoGuardado.getCbu());
                pagosTicket.add(pago);
            }
            venta.setPagos(pagosTicket);

            // 4) Armar el texto (vendedor: el de la venta, o quien lo pide si no hay).
            Usuario usuarioTicket = venta.getUsuario() != null ? venta.getUsuario() : usuario;
            return TicketTexto.armar(venta, usuarioTicket);
        } catch (javax.persistence.NoResultException e) {
            throw new SQLException("Venta no encontrada: " + ventaId, e);
        } catch (RuntimeException e) {
            throw new SQLException("Error al generar el ticket: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // Deja el cambio de stock en Movimientos de Stock, adentro de la misma transacción (si la
    // operación se deshace, el movimiento también).
    // Ejemplo: SALIDA de 2 Coca 500, de 10 a 8, "Venta V-00000124".
    private void registrarMovimientoStock(Integer productoId, String tipo, int cantidad, int stockAnterior,
                                          String motivo, Integer ventaId, String referenciaTipo,
                                          Usuario usuario, EntityManager em) {
        int stockNuevo = TipoMovimientoStock.SALIDA.equals(tipo) ? stockAnterior - cantidad : stockAnterior + cantidad;
        em.persist(new MovimientoStock(em.getReference(Producto.class, productoId), tipo, cantidad,
            stockAnterior, stockNuevo, motivo, em.getReference(Usuario.class, usuario.getId()),
            ventaId, referenciaTipo));
    }

    // La parte fiada de una venta: suma a la deuda del cliente y deja el movimiento DEUDA (con el
    // saldo de antes y el de después).
    // Ejemplo: Ana debía $5.000 y fía $2.000 → ahora debe $7.000; movimiento "Fiado en Venta #V-00000124".
    private void registrarMovimientoFiado(Venta venta, BigDecimal monto,
                                          CuentaCorriente cuenta, Usuario usuario,
                                          EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.DEUDA, monto, venta,
            "Fiado en Venta #" + venta.getNumeroVenta(), usuario, em);
    }

    // El texto del movimiento de fiado cuando se paga deuda vieja junto con una venta, seguido del
    // número de venta. El texto está en TipoMovimientoCC (un solo lugar).
    private static final String DESCRIPCION_COBRO_DEUDA_PREVIA = TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA;

    // La deuda vieja que se pagó junto con la venta: la resta de la cuenta del cliente y deja el
    // movimiento PAGO (con el saldo de antes y el de después).
    // Ejemplo: Ana debía $3.500 y la pagó con esta venta → ahora debe $0.
    private void registrarCobroDeudaVieja(Venta venta, CuentaCorriente cuenta,
                                          Usuario usuario, EntityManager em) {
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.PAGO, venta.getDeudaPreviaAgregada(), venta,
            DESCRIPCION_COBRO_DEUDA_PREVIA + venta.getNumeroVenta(), usuario, em);
    }

    // Las ventas entre dos fechas (las dos incluidas), para el historial. Pide VENTAS_HISTORIAL.
    // Ejemplo: findByFecha(1/11, 23/11, admin) → las ventas de noviembre.
    public List<Venta> findByFecha(java.time.LocalDate desde, java.time.LocalDate hasta, Usuario usuario)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver el historial de ventas.");
        return ventaDAO.findByFecha(desde, hasta);
    }

    // Los pagos de muchas ventas a la vez (una sola consulta), {id de venta → sus pagos}.
    // Lo usa el historial para mostrar la forma de pago de cada fila. Pide el mismo permiso que el historial.
    public java.util.Map<Integer, List<VentaPago>> pagosPorVentas(List<Integer> ventaIds, Usuario usuario)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_HISTORIAL,
            "No tiene permiso para ver el historial de ventas.");
        return ventaPagoDAO.findByVentaIds(ventaIds);
    }

    // Los renglones de una venta, en orden, con su producto y cuántas unidades ya se devolvieron.
    // Ejemplo: [2 × Helado palito frutilla, 1 × Coca 500 (1 devuelta)].
    // No pide permiso: el historial ya lo pidió para llegar hasta acá.
    public List<VentaDetalle> getDetallesDeVenta(Integer ventaId) throws SQLException {
        return BaseDeDatos.leer("Error al cargar detalles de la venta", em ->
            em.createQuery(
                    "SELECT d FROM VentaDetalle d WHERE d.venta.id = :id ORDER BY d.id", VentaDetalle.class)
                .setParameter("id", ventaId)
                .getResultList());
    }

    // ANULAR la venta entera: vuelve el stock y la plata. La venta no se borra: queda ANULADA, con
    // el motivo y quién la anuló, y no cuenta en los reportes.
    // Devuelve un resumen de qué pasó con la plata.
    // Ejemplo: venta de $3.000 (pagó $1.000 en efectivo y fió $2.000) → salen $1.000 de la caja,
    // Ana debe $2.000 menos y vuelven los 2 helados al stock.
    // 1) Datos y permiso VENTAS_ANULAR.
    // 2) Abrir la transacción y leer la venta.
    // 3) ¿Se puede? No anulada, de un turno abierto y sin ítems devueltos.
    // 4) Devolver la plata de cada pago: el efectivo sale de la caja, el fiado baja la deuda. Si se
    //    cobró deuda vieja con la venta, esa deuda vuelve.
    // 5) Marcarla ANULADA, con el motivo y quién.
    // 6) Devolver lo vendido al stock.
    // 7) Logs, junto con todo (si no se puede anotar, no se anula).
    // 8) Confirmar y devolver el resumen.
    // Si algo falla, se deshace todo.
    public String anularVenta(Integer ventaId, Usuario usuario, String motivo) throws SQLException {
        // 1) Datos y permiso.
        if (ventaId == null || usuario == null) {
            throw new IllegalArgumentException("Datos insuficientes para anular la venta.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.VENTAS_ANULAR,
            "No tiene permiso para anular ventas.");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) Transacción y venta.
            em.getTransaction().begin();
            Venta venta = em.find(Venta.class, ventaId);

            // 3) ¿Se puede anular?
            validarQueSePuedaAnular(venta, ventaId);

            // 4) Devolver la plata.
            String resumen = revertirPagosDeLaVenta(venta, usuario, em);

            // 5) Marcarla ANULADA.
            venta.setEstadoVenta(EstadoVenta.ANULADA);
            venta.setMotivoAnulacion(motivo);
            venta.setUsuarioAnulacion(em.getReference(Usuario.class, usuario.getId()));

            // 6) Devolver el stock.
            devolverStockDeLaVenta(venta, usuario, em);

            // 7) Logs. Queda en la auditoría siempre que se anula, desde cualquier pantalla, y en la
            // misma transacción: si no se puede registrar, la anulación no se hace.
            auditoriaService.registrarAnulacionVenta(em, usuario, ventaId, motivo);

            // 8) Confirmar y devolver el resumen.
            em.getTransaction().commit();
            return resumen;
        } catch (IllegalArgumentException | IllegalStateException e) {
            // Si falla una regla de negocio (ya anulada, turno cerrado, ítems devueltos...): se deshace y
            // llega tal cual, para que la pantalla la muestre como aviso con su motivo.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            // Si falla la base: deshacer y avisar como error técnico.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al anular la venta: " + e.getMessage(), e);
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    // ¿Puede devolver una venta de otro turno?
    // Devolver una venta de un turno ya cerrado saca plata de la caja de hoy por una venta de otro día
    // (igual que anularla). Por eso solo puede quien tiene permiso para anular (Encargado y
    // Administrador); el Vendedor devuelve solo ventas del turno abierto.
    // Ejemplo: Lucía (vendedora) quiere devolver una venta de ayer → "Solo podés devolver ventas del
    // turno de caja abierto...".
    private void exigirPuedeDevolverEsteTurno(Venta venta, Usuario usuario) {
        CajaTurno turnoVenta = venta.getCajaTurno();
        boolean delTurnoAbierto = turnoVenta != null && EstadoCaja.ABIERTO.equals(turnoVenta.getEstado());
        if (!delTurnoAbierto && !usuarioService.tienePermiso(usuario, Permisos.VENTAS_ANULAR)) {
            throw new SinPermisoException(Permisos.VENTAS_ANULAR,
                "Solo podés devolver ventas del turno de caja abierto. "
              + "Para una venta de un turno anterior, pedíselo al encargado.");
        }
    }

    // ¿Se puede anular?
    // 1) La venta existe y no está anulada.
    // 2) Su turno sigue abierto: anular devuelve plata y eso solo se anota en la caja abierta.
    //    Ejemplo: una venta de ayer → "No se puede anular... usá 'Devolver'".
    // 3) No tiene nada devuelto: sus pagos no muestran lo ya devuelto y se devolvería de más.
    //    Ejemplo: de 2 helados ya se devolvió 1 → el otro se devuelve con "Devolver".
    private static void validarQueSePuedaAnular(Venta venta, Integer ventaId) {
        // 1) Existe y no está anulada.
        if (venta == null) throw new IllegalArgumentException("Venta no encontrada: " + ventaId);
        if (EstadoVenta.ANULADA.equals(venta.getEstadoVenta())) {
            throw new IllegalStateException("La venta ya está anulada.");
        }

        // 2) Turno abierto.
        CajaTurno turnoVenta = venta.getCajaTurno();
        if (turnoVenta == null || !EstadoCaja.ABIERTO.equals(turnoVenta.getEstado())) {
            throw new IllegalStateException(
                "No se puede anular una venta de un turno de caja cerrado. " +
                "Para ventas de turnos cerrados, usá 'Devolver'.");
        }

        // 3) Sin nada devuelto (si no, se devolvería dos veces).
        boolean tieneDevoluciones = venta.getDetalles().stream()
            .anyMatch(detalle -> detalle.getCantidadDevuelta() != null && detalle.getCantidadDevuelta() > 0);
        if (tieneDevoluciones) {
            throw new IllegalStateException(
                "No se puede anular una venta que ya tiene ítems devueltos. " +
                "Completá la devolución de los ítems restantes con 'Devolver'.");
        }
    }

    // Devuelve la plata de cada pago de la venta (también si se pagó con varias formas).
    // Ejemplo: $1.000 efectivo + $2.000 fiado → salen $1.000 de la caja y Ana debe $2.000 menos.
    // 1) Efectivo: sale de la caja.
    // 2) Fiado: baja la deuda, hasta lo que el cliente debe hoy. Si ya había pagado parte de ese
    //    fiado, esa parte se le devuelve en efectivo.
    // 3) Transferencia: no pasa por la caja; el resumen avisa que hay que devolverla así.
    // 4) Si con la venta se pagó deuda vieja, esa deuda vuelve.
    // 5) Armar el resumen, para que el cajero sepa qué devolver.
    private String revertirPagosDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        String desc = TipoMovimientoCC.DESC_ANULACION + venta.getNumeroVenta();
        BigDecimal aCuenta = BigDecimal.ZERO, aEfectivo = BigDecimal.ZERO, aTransferencia = BigDecimal.ZERO;
        for (VentaPago pago : venta.getVentaPagos()) {
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                // 1) Efectivo: sale de la caja.
                reembolsarEfectivo(venta, pago.getMonto(), usuario, desc, ReferenciaTipo.ANULACION, em);
                aEfectivo = aEfectivo.add(pago.getMonto());
            } else if (MedioPago.generaDeuda(pago.getFormaPago())) {
                // 2) Fiado: la deuda baja hasta lo que debe hoy (no puede quedar negativa).
                // Ejemplo: fió $2.000 y ya pagó $500 → debe $1.500 menos y se le dan $500 en efectivo.
                CuentaCorriente cuenta = venta.getCliente() != null
                    ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
                BigDecimal saldo = cuenta != null && cuenta.getSaldoDeuda() != null ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
                BigDecimal bajaDeuda = pago.getMonto().min(saldo).max(BigDecimal.ZERO);
                BigDecimal yaPagado = pago.getMonto().subtract(bajaDeuda);
                if (bajaDeuda.signum() > 0) reembolsarFiado(venta, bajaDeuda, usuario, desc, em);
                if (yaPagado.signum() > 0)
                    reembolsarEfectivo(venta, yaPagado, usuario, desc + " (fiado que ya había pagado)",
                        ReferenciaTipo.ANULACION, em);
                aCuenta = aCuenta.add(bajaDeuda);
                aEfectivo = aEfectivo.add(yaPagado);
            } else {
                // 3) Transferencia: no pasa por la caja.
                aTransferencia = aTransferencia.add(pago.getMonto());
            }
        }

        // 4) Deuda vieja: se pagó dentro de esta venta; al devolver la plata, vuelve a deberla.
        BigDecimal deudaPrevia = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
        if (deudaPrevia.signum() > 0) {
            restaurarDeudaPrevia(venta, deudaPrevia, usuario, em);
        }
        // 5) Resumen.
        return resumenDeReembolso("Venta anulada.", aCuenta, aEfectivo, aTransferencia);
    }

    // Vuelve al stock lo vendido que todavía no se había devuelto.
    // Ejemplo: 2 helados vendidos → el stock sube 2 y queda el movimiento ENTRADA "Anulación venta V-00000124".
    // 1) Cuánto falta devolver (vendido menos ya devuelto).
    // 2) Si hay algo: sumarlo al stock y dejar el movimiento ENTRADA.
    private void devolverStockDeLaVenta(Venta venta, Usuario usuario, EntityManager em) {
        for (VentaDetalle detalle : venta.getDetalles()) {
            // 1) Cuánto falta devolver.
            int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
            int aRevertir = detalle.getCantidad() - yaDevuelto;
            // 2) Sumarlo al stock y dejar el movimiento.
            if (aRevertir > 0) {
                int stockAntes = productoDAO.getStockActual(detalle.getProducto().getId(), em);
                productoDAO.sumarStock(detalle.getProducto().getId(), aRevertir, em);
                registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.ENTRADA, aRevertir,
                    stockAntes, "Anulación venta " + venta.getNumeroVenta(), venta.getId(),
                    ReferenciaTipo.ANULACION, usuario, em);
            }
        }
    }

    // Devuelve plata en efectivo: sale de la caja del turno abierto (si no hay caja abierta o no
    // alcanza el efectivo, error).
    // Ejemplo: se devuelve 1 helado de $1.500 → EGRESO de $1.500, con referencia DEVOLUCION y la venta.
    private void reembolsarEfectivo(Venta venta, BigDecimal monto, Usuario usuario, String descripcion,
                                    String refTipo, EntityManager em) {
        try {
            cajaService.asentar(TipoMovimientoCaja.EGRESO, monto, descripcion, venta.getId(), refTipo,
                "devolver", usuario, em);
        } catch (SQLException e) {
            // Se pasa como error común: anularVenta y devolverItem lo atajan y deshacen todo.
            throw new RuntimeException("Error al registrar el reembolso en caja: " + e.getMessage(), e);
        }
    }

    // Devuelve a la cuenta del cliente: baja su deuda y deja el movimiento PAGO (con el saldo de
    // antes y el de después). No necesita caja abierta, porque no mueve plata.
    // Ejemplo: Ana debía $7.000 y se le devuelven $2.000 de fiado → debe $5.000.
    // Si la venta no tiene cliente o el cliente no tiene cuenta, no hace nada.
    private void reembolsarFiado(Venta venta, BigDecimal monto, Usuario usuario, String descripcion,
                                 EntityManager em) {
        if (venta.getCliente() == null) return;
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
        if (cuenta == null) return;
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.PAGO, monto, venta, descripcion, usuario, em);
    }

    // Al anular, vuelve a cargar la deuda vieja que se había pagado con la venta (lo contrario de
    // registrarCobroDeudaVieja).
    // Ejemplo: Ana pagó $3.500 de deuda vieja con la venta; se anula → vuelve a deber $3.500.
    private void restaurarDeudaPrevia(Venta venta, BigDecimal monto, Usuario usuario, EntityManager em) {
        if (venta.getCliente() == null) return;
        CuentaCorriente cuenta = cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em);
        if (cuenta == null) return;
        cuentaCorrienteService.aplicarMovimiento(cuenta, TipoMovimientoCC.DEUDA, monto, venta,
            "Anulación - restituye deuda previa - Venta #" + venta.getNumeroVenta(), usuario, em);
    }

    // El texto del reembolso por devolución, seguido del número de venta (sirve para sumar lo que
    // ya se devolvió). El texto está en TipoMovimientoCC (un solo lugar).
    private static final String DESCRIPCION_DEVOLUCION_ITEM = TipoMovimientoCC.DESC_DEVOLUCION;

    // DEVOLVER una parte de una venta (algunas unidades de un renglón).
    // Devuelve un resumen de qué pasó con la plata.
    // Ejemplo: de 2 helados ($1.500 c/u) se devuelve 1 → vuelve 1 al stock, la venta pasa a $1.500
    // y se devuelven $1.500 (primero baja lo fiado; el resto sale en efectivo de la caja).
    // 1) Cantidad mayor a cero y permiso DEVOLVER_VENTAS.
    // 2) Leer el renglón y revisar: es de esa venta, no está anulada y no se devuelve más de lo que
    //    queda. Si la venta es de un turno ya cerrado, solo puede quien tiene VENTAS_ANULAR.
    // 3) Sumar lo devuelto al renglón y reponer el stock.
    // 4) Recalcular el total y cuánto se devuelve: lo que de verdad se pagó por esas unidades
    //    (con sus descuentos).
    // 5) Devolver la plata: primero baja lo fiado (sin quedar negativo); el resto en efectivo; lo
    //    pagado por transferencia se devuelve por transferencia.
    // 6) Logs, junto con todo.
    // 7) Confirmar y devolver el resumen.
    // Si algo falla, se deshace todo.
    public String devolverItem(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                             Usuario usuario) throws SQLException {
        // 1) Cantidad y permiso.
        if (cantidadADevolver == null || cantidadADevolver <= 0) {
            throw new IllegalArgumentException("La cantidad a devolver debe ser mayor a cero.");
        }
        usuarioService.exigirPermiso(usuario, Permisos.DEVOLVER_VENTAS,
            "No tiene permiso para registrar devoluciones.");

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 2) Renglón y controles (incluido el del turno cerrado).
            VentaDetalle detalle = validarRenglonADevolver(ventaId, detalleId, cantidadADevolver, em);
            exigirPuedeDevolverEsteTurno(detalle.getVenta(), usuario);

            // 3) Acumular lo devuelto y reponer el stock.
            registrarDevueltoYReponerStock(detalle, cantidadADevolver, ventaId, usuario, em);

            // 4) Recalcular el total de la venta y lo que se devuelve por estas unidades.
            Venta venta = em.find(Venta.class, ventaId);
            BigDecimal factor = factorDescuentoGeneral(venta);
            recalcularTotal(venta, factor, em);
            // Monto a reembolsar por las unidades devueltas: lo que realmente se pagó por ellas
            // (importe neto de la línea, con el descuento general repartido en proporción).
            BigDecimal montoDevuelto = importeNetoUnitario(detalle)
                .multiply(new BigDecimal(cantidadADevolver)).multiply(factor)
                .setScale(2, java.math.RoundingMode.HALF_UP);

            // 5) Devolver la plata: fiado primero, después efectivo y el resto por transferencia.
            RepartoDevolucion reparto = repartirReembolso(venta, montoDevuelto, em);
            reembolsar(venta, reparto, usuario, em);
            BigDecimal aCuentaCorriente = reparto.aCuentaCorriente;
            BigDecimal aEfectivo = reparto.aEfectivo;
            BigDecimal aTransferencia = reparto.aTransferencia;

            // 6) Logs, en la misma transacción: devolución y registro quedan juntos o ninguno.
            auditoriaService.registrarEnLaTransaccion(em, usuario, AccionAuditoria.DEVOLUCION_ITEM, "venta_detalles",
                "Venta #" + venta.getNumeroVenta() + " | detalle " + detalleId +
                " | x" + cantidadADevolver + " | " + com.kiosco.util.Formato.moneda(montoDevuelto) +
                " (CC " + com.kiosco.util.Formato.moneda(aCuentaCorriente) + " | Efectivo " + com.kiosco.util.Formato.moneda(aEfectivo)
                + " | Transferencia " + com.kiosco.util.Formato.moneda(aTransferencia) + ")");

            // 7) Confirmar y devolver el resumen.
            em.getTransaction().commit();
            return resumenDeReembolso("Devolución registrada.", aCuentaCorriente, aEfectivo, aTransferencia);

        } catch (RuntimeException e) {
            // Si algo falla: deshacer y re-lanzar.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            // Siempre: cerrar la conexión.
            em.close();
        }
    }

    // El aviso de cómo se devolvió la plata (y qué hay que devolver por fuera de la caja).
    // Ejemplo: "Devolución registrada.\n- Salen $1.500,00 en efectivo de la caja."
    private static String resumenDeReembolso(String encabezado, BigDecimal aCuenta, BigDecimal aEfectivo,
                                             BigDecimal aTransferencia) {
        StringBuilder sb = new StringBuilder(encabezado);
        if (aCuenta.signum() > 0) sb.append("\n- Se descontaron ").append(com.kiosco.util.Formato.moneda(aCuenta)).append(" de la deuda del cliente.");
        if (aEfectivo.signum() > 0) sb.append("\n- Salen ").append(com.kiosco.util.Formato.moneda(aEfectivo)).append(" en efectivo de la caja.");
        if (aTransferencia.signum() > 0) sb.append("\n- Devolvele ").append(com.kiosco.util.Formato.moneda(aTransferencia))
            .append(" por transferencia (se había pagado así; no sale de la caja).");
        return sb.toString();
    }

    // ¿Se puede devolver esto?
    // 1) El renglón existe.
    // 2) Es de esa venta.
    // 3) La venta no está anulada (al anular ya volvió todo el stock: se sumaría dos veces).
    // 4) No se devuelve más de lo que queda. Ejemplo: se vendieron 2 y ya se devolvió 1 → devolver 2
    //    da "No se puede devolver 2: disponible 1."
    private VentaDetalle validarRenglonADevolver(Integer ventaId, Integer detalleId, Integer cantidadADevolver,
                                                 EntityManager em) {
        // 1) Existe.
        VentaDetalle detalle = em.find(VentaDetalle.class, detalleId);
        if (detalle == null) throw new IllegalArgumentException("Detalle no encontrado: " + detalleId);

        // 2) Es de esa venta.
        Venta ventaDelDetalle = detalle.getVenta();
        if (ventaDelDetalle == null || !ventaDelDetalle.getId().equals(ventaId))
            throw new IllegalArgumentException("El renglón " + detalleId + " no pertenece a la venta " + ventaId + ".");
        // 3) No está anulada.
        if (ventaDelDetalle != null && EstadoVenta.ANULADA.equals(ventaDelDetalle.getEstadoVenta())) {
            throw new IllegalStateException(
                "Esta venta ya está anulada — no se pueden devolver ítems de una venta anulada.");
        }

        // 4) No más de lo que queda.
        if (cantidadADevolver > detalle.getCantidadDisponible()) {
            throw new IllegalStateException(
                "No se puede devolver " + cantidadADevolver +
                ": disponible " + detalle.getCantidadDisponible() + ".");
        }
        return detalle;
    }

    // Ejemplo: se devuelve 1 de 2 helados → el renglón queda con 1 devuelto y el stock sube 1.
    // 1) Suma lo devuelto al renglón.
    // 2) Repone el stock y deja el movimiento ENTRADA.
    private void registrarDevueltoYReponerStock(VentaDetalle detalle, int cantidadADevolver, Integer ventaId,
                                                Usuario usuario, EntityManager em) {
        Venta ventaDelDetalle = detalle.getVenta();
        // 1) Sumar lo devuelto al renglón.
        int yaDevuelto = detalle.getCantidadDevuelta() != null ? detalle.getCantidadDevuelta() : 0;
        detalle.setCantidadDevuelta(yaDevuelto + cantidadADevolver);

        // 2) Reponer el stock y dejar el movimiento ENTRADA.
        int stockAntes = productoDAO.getStockActual(detalle.getProducto().getId(), em);
        productoDAO.sumarStock(detalle.getProducto().getId(), cantidadADevolver, em);
        registrarMovimientoStock(detalle.getProducto().getId(), TipoMovimientoStock.ENTRADA, cantidadADevolver,
            stockAntes, "Devolución venta " + ventaDelDetalle.getNumeroVenta(), ventaId,
            ReferenciaTipo.DEVOLUCION, usuario, em);
    }

    // El total de la venta después de una devolución.
    // Ejemplo: 2 helados de $1.500 sin descuento, se devuelve 1 → el total pasa de $3.000 a $1.500.
    // 1) Sumar lo que queda de cada renglón (con su descuento).
    // 2) Sumar la deuda vieja que se pagó con la venta (no está en la venta: sale de la cuenta del cliente).
    // 3) Total = lo que queda × factor del descuento general + deuda vieja; nunca menos de cero.
    private void recalcularTotal(Venta venta, BigDecimal factor, EntityManager em) {
        // 1) Lo que queda de cada renglón.
        BigDecimal nuevoSubtotal = BigDecimal.ZERO;
        for (VentaDetalle detalle : venta.getDetalles()) {
            nuevoSubtotal = nuevoSubtotal.add(
                importeNetoUnitario(detalle).multiply(new BigDecimal(detalle.getCantidadDisponible())));
        }
        // 2) Deuda vieja, leída del movimiento PAGO de la cuenta del cliente.
        BigDecimal deudaPrev = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_COBRO_DEUDA_PREVIA, em);
        // 3) Total, nunca negativo.
        BigDecimal nuevoTotal = nuevoSubtotal.multiply(factor).add(deudaPrev)
            .setScale(2, java.math.RoundingMode.HALF_UP);
        if (nuevoTotal.compareTo(BigDecimal.ZERO) < 0) nuevoTotal = BigDecimal.ZERO;
        venta.setTotalVenta(nuevoTotal);
    }

    // Cómo se reparte lo que se reembolsa por una devolución.
    private static final class RepartoDevolucion {
        final BigDecimal aCuentaCorriente;
        final BigDecimal aEfectivo;
        final BigDecimal aTransferencia;

        RepartoDevolucion(BigDecimal aCuentaCorriente, BigDecimal aEfectivo, BigDecimal aTransferencia) {
            this.aCuentaCorriente = aCuentaCorriente;
            this.aEfectivo = aEfectivo;
            this.aTransferencia = aTransferencia;
        }
    }

    // Reparte lo que se devuelve entre deuda, efectivo y transferencia. Solo calcula; la plata la
    // mueve reembolsar.
    // Ejemplo: se pagó $1.000 fiado + $2.000 en efectivo y se devuelven $1.500 → $1.000 bajan la deuda
    // y $500 salen en efectivo.
    // 1) Cuánto se pagó fiado y cuánto en efectivo.
    // 2) A la deuda: hasta lo fiado que no se devolvió todavía, y sin pasar lo que debe hoy.
    // 3) En efectivo: lo que falta, hasta lo que el cliente puso en efectivo o fiado (menos lo ya devuelto).
    // 4) Por transferencia: el resto (se pagó así; no sale de la caja).
    private RepartoDevolucion repartirReembolso(Venta venta, BigDecimal montoDevuelto, EntityManager em) {
        // 1) Cuánto se pagó fiado y cuánto en efectivo.
        BigDecimal fiadoVenta = BigDecimal.ZERO;
        BigDecimal efectivoVenta = BigDecimal.ZERO;
        for (VentaPago pago : venta.getVentaPagos()) {
            if (MedioPago.generaDeuda(pago.getFormaPago())) fiadoVenta = fiadoVenta.add(pago.getMonto());
            if (MedioPago.afectaCaja(pago.getFormaPago())) efectivoVenta = efectivoVenta.add(pago.getMonto());
        }
        // 2) A la deuda.
        BigDecimal fiadoYaReembolsado = ccMovimientoDAO.sumarPagosPorDescripcion(
            venta.getId(), DESCRIPCION_DEVOLUCION_ITEM, em);
        BigDecimal aCuentaCorriente = BigDecimal.ZERO;
        CuentaCorriente cuenta = venta.getCliente() != null
            ? cuentaCorrienteDAO.findByClienteId(venta.getCliente().getId(), em) : null;
        if (fiadoVenta.signum() > 0 && cuenta != null) {
            BigDecimal saldo = cuenta.getSaldoDeuda() != null ? cuenta.getSaldoDeuda() : BigDecimal.ZERO;
            aCuentaCorriente = montoDevuelto.min(fiadoVenta.subtract(fiadoYaReembolsado)).min(saldo)
                .max(BigDecimal.ZERO);
        }
        // 3) En efectivo: lo que falta, hasta lo que puso en efectivo o fiado (un fiado ya pagado
        // es plata que puso), menos lo ya devuelto de esta venta.
        BigDecimal efectivoYaDevuelto = cajaMovimientoDAO.sumarPorReferencia(
            venta.getId(), ReferenciaTipo.DEVOLUCION, TipoMovimientoCaja.EGRESO, em);
        BigDecimal topeEfectivo = efectivoVenta.add(fiadoVenta)
            .subtract(efectivoYaDevuelto).subtract(fiadoYaReembolsado).subtract(aCuentaCorriente)
            .max(BigDecimal.ZERO);
        BigDecimal aEfectivo = montoDevuelto.subtract(aCuentaCorriente).min(topeEfectivo);
        // 4) Por transferencia, el resto.
        BigDecimal aTransferencia = montoDevuelto.subtract(aCuentaCorriente).subtract(aEfectivo);
        return new RepartoDevolucion(aCuentaCorriente, aEfectivo, aTransferencia);
    }

    // Mueve la plata que calculó repartirReembolso.
    // 1) Parte a la deuda: la baja (no hace falta caja abierta).
    // 2) Parte en efectivo: sale de la caja, que tiene que estar abierta; si no, se cancela toda la
    //    devolución. Ejemplo: "No se puede registrar la devolución en efectivo ($500,00) sin una caja abierta..."
    private void reembolsar(Venta venta, RepartoDevolucion reparto, Usuario usuario, EntityManager em)
            throws SQLException {
        String descDev = DESCRIPCION_DEVOLUCION_ITEM + venta.getNumeroVenta();
        if (reparto.aCuentaCorriente.signum() > 0) {
            // 1) A la deuda. No necesita turno abierto: funciona también para ventas de turnos ya cerrados.
            reembolsarFiado(venta, reparto.aCuentaCorriente, usuario, descDev, em);
        }
        if (reparto.aEfectivo.signum() > 0) {
            // 2) En efectivo: sin caja abierta, error y se deshace todo (stock, total y deuda).
            if (cajaService.getTurnoActivo() == null) {
                throw new IllegalStateException(
                    "No se puede registrar la devolución en efectivo (" + com.kiosco.util.Formato.moneda(reparto.aEfectivo) +
                    ") sin una caja abierta. Abrí un turno de caja para poder reembolsar.");
            }
            reembolsarEfectivo(venta, reparto.aEfectivo, usuario, descDev, ReferenciaTipo.DEVOLUCION, em);
        }
    }

    // Lo que de verdad se cobró por UNA unidad del renglón (con su descuento).
    // Ejemplo: 2 helados de $1.500 con 10% de descuento → renglón $2.700 → $1.350 cada uno.
    private static BigDecimal importeNetoUnitario(VentaDetalle detalle) {
        BigDecimal subtotal = detalle.getSubtotal() != null
            ? detalle.getSubtotal()
            : detalle.getPrecioUnitario().multiply(new BigDecimal(detalle.getCantidad()));
        return subtotal.divide(new BigDecimal(detalle.getCantidad()), 10, java.math.RoundingMode.HALF_UP);
    }

    // Fracción que se cobró de lo que sumaban las líneas: 1 si la venta no tuvo descuento
    // general; 0,9 si se descontó el 10 % del subtotal. Sirve para devolver solo lo que se
    // pagó realmente cuando la venta tuvo descuento.
    private static BigDecimal factorDescuentoGeneral(Venta venta) {
        BigDecimal descuento = venta.getDescuento() != null ? venta.getDescuento() : BigDecimal.ZERO;
        BigDecimal sumaLineas = BigDecimal.ZERO;
        for (VentaDetalle detalle : venta.getDetalles()) {
            BigDecimal neto = importeNetoUnitario(detalle).multiply(new BigDecimal(detalle.getCantidad()));
            sumaLineas = sumaLineas.add(neto);
        }
        if (descuento.signum() <= 0 || sumaLineas.signum() <= 0) return BigDecimal.ONE;
        if (descuento.compareTo(sumaLineas) > 0) descuento = sumaLineas;
        return BigDecimal.ONE.subtract(descuento.divide(sumaLineas, 10, java.math.RoundingMode.HALF_UP));
    }

}
