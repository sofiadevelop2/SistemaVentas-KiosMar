package com.kiosco.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.dao.MovimientoStockDAO;
import com.kiosco.dao.ProductoDAO;
import com.kiosco.model.Categoria;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MANEJA el catálogo de productos: crear, editar, dar de baja, buscar, avisos de stock y precios.
//
// El catálogo de productos: crear, editar, dar de baja, borrar, buscar, avisos de stock y
// subir o bajar precios de muchos a la vez.
// Ejemplo: save(Helado palito frutilla, precio $1.500, stock 24, admin) → lo guarda y deja el
// movimiento de stock "STOCK INICIAL 24".
//
// Mapa del archivo:
// - Buscar (no piden permiso): findAll, findById, buscarPorNombreOCodigo (la de ventas),
//   findByCategoria, findPorVencer, obtenerBajoStockMinimo.
// - Avisos de stock: ResumenStock, resumenStock, resumirStock.
// - Guardar: save / guardar (permiso PRODUCTOS_GESTION), con sus validaciones.
// - Dar de baja o borrar: cambiarEstado, delete (permiso PRODUCTOS_GESTION).
// - Precios: previsualizarAjustePrecios (vista previa) y actualizarPreciosPorPorcentaje
//   (permiso PRODUCTOS_PRECIOS).
//
// Reglas:
// - Cada cambio de stock deja un movimiento con el stock de antes y el de después.
// - Todo lo que cambia algo queda en Logs.
//
// Quién lo usa:
//   - pantallas: ExportacionFrame, MovimientosStockFrame, NuevaCompraFrame, PointOfSaleFrame y otras.
//   - herramientas de consola: CargarDatosDemo.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - StringBuilder: armar un texto de a pedacitos (append = agregar al final).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ProductoService {

    // Para anotar avisos en el registro del sistema (kiosco.log).
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ProductoService.class);

    // Lee y escribe la tabla productos.
    private final ProductoDAO productoDAO;
    // Lee y escribe los movimientos de stock.
    private final MovimientoStockDAO movimientoStockDAO;
    // Deja en Logs cada cambio.
    private final AuditoriaService auditoriaService;
    // Para revisar los permisos.
    private final UsuarioService usuarioService;
    // Para leer cuándo avisar "stock bajo".
    private final ConfiguracionService configuracionService;

    // Crea el service con sus ayudantes.
    public ProductoService() {
        this.productoDAO = new ProductoDAO();
        this.movimientoStockDAO = new MovimientoStockDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        this.configuracionService = new ConfiguracionService();
    }

    // ─── Buscar ───
    // Todos los productos, activos e inactivos.
    public List<Producto> findAll() throws SQLException { return productoDAO.findAll(); }
    // El producto con ese id, o null si no existe.
    public Producto findById(Integer id) throws SQLException { return productoDAO.findById(id); }

    // Cuántos productos muestra como máximo la lista de la pantalla de ventas: 8.
    private static final int MAX_SUGERENCIAS_POS = 8;

    // La búsqueda de la pantalla de ventas, mientras se tipea: productos activos por nombre o
    // código de barras, hasta 8, por nombre. Ejemplo: "coca" → [Coca 1.5L, Coca 500].
    // Busca en la base (no en memoria) porque corre con cada tecla: tiene que ser rápido o la
    // pantalla se traba. Texto vacío → lista vacía, sin ir a la base.
    public List<Producto> buscarPorNombreOCodigo(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return productoDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }

    // Los productos de una categoría, activos e inactivos.
    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException { return productoDAO.findByCategoria(categoriaId); }
    // ¿Ya hay otro producto con ese nombre? idExcluir = el que se está editando (para no contarse a
    // sí mismo); null al crear.
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException { return productoDAO.existeNombre(nombre, idExcluir); }
    // Los productos activos que vencen en los próximos 30 días.
    public List<Producto> findPorVencer() throws SQLException { return productoDAO.findPorVencer(); }

    // Los productos activos en el mínimo o por debajo, del que menos tiene al que más.
    // Para contarlos, mejor resumenStock() (no pierde los que no tienen el dato cargado).
    public List<Producto> obtenerBajoStockMinimo() throws SQLException { return productoDAO.findBajoStockMinimo(); }

    // Cuántos productos tienen problemas de stock.
    // Ejemplo: sinStock 3, bajoMinimo 5, sinDatos 1 → hay que reponer 8.
    // Un producto cae en sinStock O en bajoMinimo, nunca en los dos (así la suma no cuenta dos veces).
    // sinDatos: los que no tienen el stock o el mínimo cargado; van aparte, para que se vean.
    public static class ResumenStock {
        // Agotados (stock 0 o menos; puede ser negativo si el administrador vendió sin stock).
        public final int sinStock;
        // Con stock, pero en el aviso o por debajo.
        public final int bajoMinimo;
        // Sin el dato cargado (no están en los otros dos).
        public final int sinDatos;
        // El % con el que se calculó (para mostrarlo).
        public final int porcentajeAviso;

        ResumenStock(int sinStock, int bajoMinimo, int sinDatos, int porcentajeAviso) {
            this.sinStock = sinStock;
            this.bajoMinimo = bajoMinimo;
            this.sinDatos = sinDatos;
            this.porcentajeAviso = porcentajeAviso;
        }

        // Los que hay que reponer: agotados + bajo el mínimo.
        public int totalAReponer() { return sinStock + bajoMinimo; }
    }

    // El resumen de TODOS los productos activos (para el inicio).
    public ResumenStock resumenStock() throws SQLException {
        return resumirStock(productoDAO.findAll());
    }

    // El resumen de una lista ya cargada (la de la pantalla Productos, con sus filtros).
    // Es la única cuenta, así "problema de stock" significa lo mismo en todas las pantallas.
    // Ejemplo: mínimo 10, aviso 150% → avisa desde 15 unidades.
    // 1) Lee el % de aviso de Configuración (100 si no hay).
    // 2) Por cada producto activo:
    //    - sin stock cargado → sinDatos;
    //    - 0 o menos → sinStock;
    //    - sin mínimo cargado → sinDatos;
    //    - en el aviso o por debajo → bajoMinimo.
    // 3) Si hubo sin datos, lo anota en el registro (solo los ids).
    public ResumenStock resumirStock(List<Producto> productos) {
        // 1) El % de aviso.
        int porcentaje = configuracionService.getInt(
            ConfiguracionService.STOCK_BAJO_PORCENTAJE,
            ConfiguracionService.STOCK_BAJO_PORCENTAJE_DEFAULT);

        // 2) Contar.
        int sinStock = 0, bajoMinimo = 0, sinDatos = 0;
        List<Integer> idsSinDatos = new java.util.ArrayList<>();

        for (Producto producto : productos) {
            if (!producto.isActivo()) continue;   // dado de baja: no se repone

            Integer stock = producto.getStockActual();
            // Sin stock cargado: no se puede decir nada.
            if (stock == null) {
                // Sin stock conocido no se puede afirmar NADA, ni siquiera que esté agotado.
                sinDatos++;
                idsSinDatos.add(producto.getId());
                continue;
            }
            // Agotado (para esto alcanza el stock, aunque falte el mínimo).
            if (stock <= 0) {
                // Agotado: esto se decide con el stock solo. Que falte el mínimo no
                // lo vuelve dudoso, así que no cae en sinDatos.
                sinStock++;
                continue;
            }

            Integer minimo = producto.getStockMinimo();
            // Sin mínimo: no se puede saber si está bajo.
            if (minimo == null) {
                // Acá sí hace falta el mínimo y no está: no se puede decir si está bajo.
                sinDatos++;
                idsSinDatos.add(producto.getId());
                continue;
            }
            // ¿Llegó al aviso?
            if (stock <= umbralAviso(minimo, porcentaje)) bajoMinimo++;
        }

        // 3) Anotar los sin datos (solo los ids, sin nombres ni cifras).
        if (sinDatos > 0) {
            // Solo los ids: ni nombres ni cifras del negocio en el log.
            log.warn("Productos sin dato de stock o de mínimo, excluidos del resumen: {} (ids {})",
                sinDatos, idsSinDatos);
        }

        return new ResumenStock(sinStock, bajoMinimo, sinDatos, porcentaje);
    }

    // Desde qué stock se avisa: mínimo × % ÷ 100, redondeado para abajo.
    // Ejemplo: mínimo 5 y 150% → 7 (no 7,5).
    private int umbralAviso(int minimo, int porcentaje) {
        return (int) Math.floor(minimo * (porcentaje / 100.0));
    }

    // ─── Validaciones ───
    // Revisa los campos (sin ir a la base). Si algo está mal, lanza un error con el motivo.
    // Ejemplo: precio de venta $0 → "El precio de venta debe ser mayor a cero."
    // 1) Nombre obligatorio, y largos de la base (nombre 150, código 50, unidad 20).
    // 2) Precio de venta mayor a cero (un producto no se regala), 2 decimales, no más del máximo.
    // 3) Categoría y costo obligatorios (sin ellos, los reportes quedan incompletos). El
    //    proveedor es opcional.
    // 4) Stock mínimo no negativo y no mayor que el máximo.
    // 5) Si controla vencimiento, la fecha es obligatoria. (Si ya pasó se revisa al guardar.)
    private void validarFormato(Producto producto) {
        // 1) Nombre y largos.
        if (producto.getNombre() == null || producto.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del producto es obligatorio.");
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getNombre(), "Nombre", 150);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getCodigoBarras(), "Código de barras", 50);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getUnidadMedida(), "Unidad de medida", 20);
        
        // 2) Precio de venta.
        if (producto.getPrecioVenta() == null || producto.getPrecioVenta().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El precio de venta debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(producto.getPrecioVenta(), "El precio de venta", com.kiosco.util.Montos.MAXIMO_PRECIO);
        // 3) Categoría y costo.
        if (producto.getCategoria() == null)
            throw new IllegalArgumentException("La categoría es obligatoria.");
        if (producto.getPrecioCompra() == null || producto.getPrecioCompra().signum() <= 0)
            throw new IllegalArgumentException("El precio de costo es obligatorio y debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(producto.getPrecioCompra(), "El precio de costo", com.kiosco.util.Montos.MAXIMO_PRECIO);
        
        // 4) Stock mínimo y máximo.
        if (producto.getStockMinimo() != null && producto.getStockMinimo() < 0)
            throw new IllegalArgumentException("El stock mínimo no puede ser negativo.");
        // El mínimo es "hay que reponer" y el máximo "hasta cuánto tener": mínimo > máximo es un error.
        if (producto.getStockMinimo() != null && producto.getStockMaximo() != null
                && producto.getStockMinimo() > producto.getStockMaximo())
            throw new IllegalArgumentException("El stock mínimo no puede ser mayor que el stock máximo.");
        
        // 5) Vencimiento (si ya pasó, se revisa en guardar).
        if (Boolean.TRUE.equals(producto.getControlaVencimiento()) &&
                producto.getFechaVencimiento() == null)
            throw new IllegalArgumentException("Debe ingresar la fecha de vencimiento.");
    }
    
    // Que no haya otro producto con el mismo nombre ni el mismo código de barras (el lector de
    // ventas busca por código: tiene que encontrar uno solo). Al editar no se cuenta a sí mismo.
    // El código es opcional: vacío no se revisa.
    private void validarDuplicados(Producto producto) throws SQLException {
        if (productoDAO.existeNombre(producto.getNombre().trim(), producto.getId())) {
            throw new IllegalArgumentException("Ya existe un producto con ese nombre.");
        }
        
        String barcode = producto.getCodigoBarras();
        if (barcode != null && !barcode.trim().isEmpty()) {
            if (productoDAO.existeBarcode(barcode.trim(), producto.getId())) {
                throw new IllegalArgumentException("Ya existe un producto con ese código de barras.");
            }
        }
    }
    
    // ─── Guardar ───
    // Guarda un producto que se editó en una pantalla abierta hace un rato: mientras tanto se pudo
    // vender o comprar, y el stock de la base ya no es el de la pantalla.
    // stockAlAbrir = el stock que mostraba la pantalla al abrirse (null para un producto nuevo).
    // Ejemplo: se abrió con 10, mientras tanto se vendieron 2 (la base tiene 8):
    // - en pantalla sigue 10 (no se tocó) → se guarda lo demás y el stock queda en 8;
    // - en pantalla se puso 15 → error: no se sabe cuál de los dos números es el bueno.
    // Si la base no cambió, es un ajuste normal.
    public Producto save(Producto producto, Integer stockAlAbrir, Usuario usuario) throws SQLException {
        return guardar(producto, stockAlAbrir, usuario);
    }

    // Crea (si no tiene id) o edita un producto. Todo junto: el producto y su movimiento de stock.
    // Movimientos que deja:
    // - Nuevo con stock: ENTRADA "STOCK INICIAL".
    // - Edición que cambia el stock: ENTRADA (si sube) o SALIDA (si baja) por la diferencia,
    //   "AJUSTE MANUAL / EDICIÓN".
    // Así el stock nunca cambia sin que quede quién y cuánto.
    public Producto save(Producto producto, Usuario usuario) throws SQLException {
        return guardar(producto, null, usuario);
    }

    // Qué stock se guarda al editar, comparando pantalla, apertura y base (ver save con stockAlAbrir).
    // 1) Producto nuevo: el de la pantalla.
    // 2) No se tocó en pantalla: el de la base (no se pisan las ventas de mientras tanto).
    // 3) Se tocó y la base también cambió: error.
    // 4) Se tocó y la base no cambió: el de la pantalla.
    // La base se lee bloqueada dentro de la transacción: si se leyera antes, una venta en ese
    // instante quedaría pisada.
    private static int stockAGuardar(Producto producto, Integer stockAlAbrir, int stockBase) {
        int stockPantalla = producto.getStockActual() != null ? producto.getStockActual() : 0;
        // 1) Nuevo.
        if (stockAlAbrir == null) return stockPantalla;
        // 2) No se tocó.
        if (stockPantalla == stockAlAbrir) return stockBase;
        // 3) Cambiaron los dos.
        if (stockBase != stockAlAbrir)
            throw new IllegalArgumentException("El stock de '" + producto.getNombre()
                + "' cambió mientras lo editabas (se vendió o se compró): ahora hay " + stockBase
                + ". Cerrá y volvé a abrir el producto para ajustarlo sobre el número actual.");
        // 4) Ajuste normal.
        return stockPantalla;
    }

    // No se puede elegir una categoría o un proveedor desactivados (al crear, o al cambiarlos).
    // Ejemplo: se elige la categoría "Revistas" desactivada → "elegí otra o reactivala".
    // Si el producto ya tenía uno que después se desactivó, se puede guardar sin cambiarlo.
    private static void exigirCategoriaYProveedorActivos(Producto producto, Integer categoriaAnterior,
                                                         Integer proveedorAnterior, EntityManager em) {
        if (producto.getCategoria() != null && producto.getCategoria().getId() != null
                && !producto.getCategoria().getId().equals(categoriaAnterior)) {
            Categoria categoria = em.find(Categoria.class, producto.getCategoria().getId());
            if (categoria != null && !categoria.isActiva())
                throw new IllegalArgumentException(
                    "La categoría '" + categoria.getNombre() + "' está desactivada: elegí otra o reactivala.");
        }
        if (producto.getProveedor() != null && producto.getProveedor().getId() != null
                && !producto.getProveedor().getId().equals(proveedorAnterior)) {
            Proveedor proveedor = em.find(Proveedor.class, producto.getProveedor().getId());
            if (proveedor != null && !proveedor.isActivo())
                throw new IllegalArgumentException(
                    "El proveedor '" + proveedor.getNombre() + "' está desactivado: elegí otro o reactivalo.");
        }
    }

    // Guarda el producto (lo usan los dos save).
    // 1) Permiso PRODUCTOS_GESTION. Saca espacios ("Coca " = "Coca").
    // 2) Revisa los campos.
    // 3) Que no se repita.
    // 4) Dentro de la transacción, lee cómo estaba (bloqueado) y decide el stock a guardar.
    // 5) Reglas: stock no negativo a mano, categoría y proveedor activos, vencimiento no pasado
    //    (solo si se carga o se cambia), y no desactivar con stock.
    // 6) Guarda el producto y su movimiento de stock, juntos.
    // 7) Logs (después de confirmar), con lo que cambió.
    private Producto guardar(Producto producto, Integer stockAlAbrir, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para crear o editar productos.");
        // Sin espacios de más.
        producto.setNombre(producto.getNombre().trim());
        if (producto.getCodigoBarras() != null)
            producto.setCodigoBarras(producto.getCodigoBarras().trim());
        
        // 2) Campos.
        validarFormato(producto);
        
        // 3) Sin repetir.
        validarDuplicados(producto);
        
        boolean esNuevo = producto.getId() == null;

        // Todo junto (producto y movimiento): o los dos o ninguno.
        Producto resultado;
        java.util.Map<String, String> datosAhora;
        java.util.Map<String, String> datosAntesDeGuardar = null;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 4) Cómo estaba: se lee bloqueado y ANTES de guardar (después ya estaría cambiado).
            int stockAnterior = 0;
            boolean estabaActivo = true;
            Integer categoriaAnterior = null, proveedorAnterior = null;
            LocalDate vencimientoAnterior = null;
            if (!esNuevo) {
                Producto anterior = em.find(Producto.class, producto.getId(),
                    javax.persistence.LockModeType.PESSIMISTIC_WRITE);
                if (anterior == null) throw new IllegalArgumentException("El producto ya no existe.");
                stockAnterior = anterior.getStockActual() != null ? anterior.getStockActual() : 0;
                estabaActivo = anterior.isActivo();
                categoriaAnterior = anterior.getCategoria() != null ? anterior.getCategoria().getId() : null;
                proveedorAnterior = anterior.getProveedor() != null ? anterior.getProveedor().getId() : null;
                vencimientoAnterior = anterior.getFechaVencimiento();
                datosAntesDeGuardar = datosParaAuditoria(anterior, em);
                producto.setStockActual(stockAGuardar(producto, stockAlAbrir, stockAnterior));
            }
            int stockNuevo = producto.getStockActual() != null ? producto.getStockActual() : 0;
            // 5) Reglas. Stock negativo a mano no (si ya estaba negativo y no se tocó, queda).
            if (stockNuevo < 0 && stockNuevo != stockAnterior)
                throw new IllegalArgumentException("El stock actual no puede ser negativo.");
            // Categoría y proveedor activos.
            exigirCategoriaYProveedorActivos(producto, categoriaAnterior, proveedorAnterior, em);
            // Vencimiento pasado: solo se rechaza si se carga o se cambia (uno que venció solo se
            // tiene que poder editar y dar de baja).
            if (producto.getFechaVencimiento() != null
                    && producto.getFechaVencimiento().isBefore(LocalDate.now())
                    && (esNuevo || !producto.getFechaVencimiento().equals(vencimientoAnterior)))
                throw new IllegalArgumentException("La fecha de vencimiento no puede ser anterior a hoy.");
            // Destildar "Activo" con stock: no.
            if (estabaActivo && !producto.isActivo() && stockNuevo > 0)
                throw new IllegalArgumentException(NO_DESACTIVAR_CON_STOCK);

            // 6) Guardar producto y movimiento.
            datosAhora = datosParaAuditoria(producto, em);
            resultado = productoDAO.save(producto, em);

            registrarMovimientoDelCambio(resultado, esNuevo, stockAnterior, stockNuevo, usuario, em);

            em.getTransaction().commit();
        } catch (IllegalArgumentException e) {
            // Una regla no se cumple: se muestra el motivo tal cual.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            // Falla de la base.
            throw new SQLException("Error al guardar el producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        // 7) Logs, después de confirmar (no se anota algo que no se guardó).
        String detalle = "Producto: " + producto.getNombre();
        if (!esNuevo) {
            String cambios = AuditoriaService.describirCambios(datosAntesDeGuardar, datosAhora);
            detalle += cambios.isEmpty() ? " | sin cambios" : " | " + cambios;
        }
        auditoriaService.registrarAccion(usuario,
            esNuevo ? AccionAuditoria.CREAR_PRODUCTO : AccionAuditoria.EDITAR_PRODUCTO,
            "productos", detalle);

        return resultado;
    }

    // Los datos del producto que se comparan en Logs, ya como texto.
    // Ejemplo: {Nombre: Coca 500, Precio venta: $1.600,00, Stock: 10, ...}.
    // La categoría y el proveedor se buscan por id para mostrar su nombre.
    private static java.util.Map<String, String> datosParaAuditoria(Producto producto, EntityManager em) {
        java.util.Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("Nombre", producto.getNombre());
        datos.put("Código", producto.getCodigoBarras() == null ? "(sin código)" : producto.getCodigoBarras());
        datos.put("Precio venta", producto.getPrecioVenta() == null ? "-" : com.kiosco.util.Formato.moneda(producto.getPrecioVenta()));
        datos.put("Costo", producto.getPrecioCompra() == null ? "-" : com.kiosco.util.Formato.moneda(producto.getPrecioCompra()));
        datos.put("Categoría", producto.getCategoria() == null ? "(ninguna)"
            : em.find(com.kiosco.model.Categoria.class, producto.getCategoria().getId()).getNombre());
        datos.put("Proveedor", producto.getProveedor() == null ? "(ninguno)"
            : em.find(com.kiosco.model.Proveedor.class, producto.getProveedor().getId()).getNombre());
        datos.put("Stock", String.valueOf(producto.getStockActual()));
        datos.put("Stock mínimo", String.valueOf(producto.getStockMinimo()));
        datos.put("Vencimiento", producto.getFechaVencimiento() == null ? "(sin fecha)"
            : producto.getFechaVencimiento().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        datos.put("Activo", producto.isActivo() ? "Sí" : "No");
        return datos;
    }

    // Deja el movimiento de stock del cambio.
    // Ejemplo: nuevo con 24 → ENTRADA 24 "STOCK INICIAL"; editado de 10 a 7 → SALIDA 3 "AJUSTE MANUAL / EDICIÓN".
    private void registrarMovimientoDelCambio(Producto producto, boolean esNuevo, int stockAnterior,
                                              int stockNuevo, Usuario usuario, EntityManager em) {
        if (esNuevo) {
            if (stockNuevo > 0) {
                registrarMovimiento(producto, TipoMovimientoStock.ENTRADA, stockNuevo,
                    0, stockNuevo, "STOCK INICIAL", usuario, em);
            }
        } else if (stockAnterior != stockNuevo) {
            String tipo = (stockNuevo > stockAnterior) ? TipoMovimientoStock.ENTRADA : TipoMovimientoStock.SALIDA;
            registrarMovimiento(producto, tipo, Math.abs(stockNuevo - stockAnterior),
                stockAnterior, stockNuevo, "AJUSTE MANUAL / EDICIÓN", usuario, em);
        }
    }
    
    
    // Los movimientos de stock entre dos fechas. Pide el permiso PRODUCTOS_STOCK.
    // Se filtra en la base, sin traer todo el historial.
    public List<MovimientoStock> getMovimientosStock(Usuario usuario, LocalDateTime desde, LocalDateTime hasta)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_STOCK,
            "No tiene permiso para ver los movimientos de stock.");
        return movimientoStockDAO.findByFecha(desde, hasta);
    }

    // Guarda un movimiento de stock de tipo AJUSTE (no viene de una venta ni de una compra), con la
    // cantidad y el stock de antes y después. Usa la transacción de quien llama.
    private void registrarMovimiento(Producto producto, String tipo, int cantidad, int anterior,
                                     int nuevo, String motivo, Usuario usuario, EntityManager em) {
        MovimientoStock mov = new MovimientoStock(producto, tipo, cantidad, anterior, nuevo, motivo, usuario, null, ReferenciaTipo.AJUSTE);
        mov.setFechaMovimiento(LocalDateTime.now());
        movimientoStockDAO.save(mov, em);
    }
    
    // ─── Dar de baja y borrar ───
    // Activa (activar = true) o da de baja (false) un producto. No se borra: guarda sus ventas y
    // compras. Dado de baja no aparece en ventas.
    // 1) Permiso PRODUCTOS_GESTION.
    // 2) Para dar de baja: que exista y que no tenga stock (quedarían unidades "invisibles"; primero
    //    el stock a cero).
    // 3) Cambia y lo deja en Logs.
    public void cambiarEstado(Integer productoId, boolean activar, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para activar o desactivar productos.");
        // 2) ¿Tiene stock?
        if (!activar) {
            Producto producto = productoDAO.findById(productoId);
            if (producto == null)
                throw new IllegalArgumentException("Producto no encontrado.");
            
            if (producto.getStockActual() != null && producto.getStockActual() > 0) {
                throw new IllegalStateException(NO_DESACTIVAR_CON_STOCK);
            }
        }
        
        // 3) Cambiar y Logs.
        productoDAO.cambiarEstado(productoId, activar);
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_PRODUCTO : AccionAuditoria.DESACTIVAR_PRODUCTO,
            "productos", "ProductoId: " + productoId);
    }
    
    // El mensaje de "no se puede dar de baja con stock". Es el mismo desde la lista y desde la ficha.
    static final String NO_DESACTIVAR_CON_STOCK =
        "No se puede desactivar: el producto tiene stock en existencia. " +
        "Ajuste el stock a cero antes de desactivar.";

    // Borra el producto de la base, sin vuelta atrás (con sus movimientos de alta y ajustes).
    // Es para un producto cargado por error. Si ya se vendió o se compró, no se puede: darlo de baja.
    // 1) Permiso PRODUCTOS_GESTION.
    // 2) ¿Tiene ventas o compras?
    // 3) Borra y lo deja en Logs con el nombre, el stock que tenía y cuántos movimientos se borraron
    //    (así queda constancia aunque su historial desaparezca).
    public void delete(Integer productoId, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para eliminar productos.");
        // 2) ¿Ventas o compras?
        if (productoDAO.tieneHistorial(productoId)) {
            throw new IllegalStateException(
                "No se puede eliminar: el producto tiene ventas o compras " +
                "registradas. Usá \"Desactivar\" para sacarlo de circulación " +
                "sin perder el historial.");
        }
        
        // 3) Borrar y Logs.
        Producto producto = productoDAO.findById(productoId);
        int movimientosBorrados = productoDAO.delete(productoId);
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_PRODUCTO, "productos",
            "ProductoId: " + productoId
            + (producto != null ? " | " + producto.getNombre() + " | stock al eliminar: " + producto.getStockActual() : "")
            + " | movimientos de stock borrados: " + movimientosBorrados);
    }

    // Todas las categorías, para los filtros y listas de las pantallas de productos.
    public List<Categoria> findAllCategorias() throws SQLException { return new CategoriaService().findAll(); }
    
    // Una fila de la vista previa del ajuste de precios: el producto, su precio hoy y el que tendría.
    // Ejemplo: Coca 500, $1.500 → $1.650 (+10%).
    public static class AjustePrecio {
        public final Producto producto;
        public final BigDecimal precioViejo;
        public final BigDecimal precioNuevo;

        AjustePrecio(Producto producto, BigDecimal precioViejo, BigDecimal precioNuevo) {
            this.producto = producto;
            this.precioViejo = precioViejo;
            this.precioNuevo = precioNuevo;
        }

        // Cuánto sube (positivo) o baja (negativo). Ejemplo: +150.
        public BigDecimal getDiferencia() { return precioNuevo.subtract(precioViejo); }
    }

    // La baja más grande permitida: -99% (ver validarPorcentaje).
    public static final double PORCENTAJE_MINIMO = -99d;

    // Muestra cómo quedarían los precios, SIN cambiarlos (la vista previa).
    // Ejemplo: Bebidas +10% → [Coca 500: $1.500 → $1.650, Agua: $900 → $990].
    // Usa los mismos productos y la misma cuenta que actualizarPreciosPorPorcentaje: si no, la
    // pantalla mostraría una cosa y se guardaría otra. No pide permiso (solo mira).
    // catId o provId en null = sin filtrar por eso. Un producto sin precio cuenta como $0.
    public List<AjustePrecio> previsualizarAjustePrecios(Integer catId, Integer provId, Double pct)
            throws SQLException {
        validarPorcentaje(pct);
        List<AjustePrecio> out = new java.util.ArrayList<>();
        for (Producto producto : productoDAO.findActivosPorCategoriaYProveedor(catId, provId)) {
            BigDecimal viejo = producto.getPrecioVenta() != null ? producto.getPrecioVenta() : BigDecimal.ZERO;
            out.add(new AjustePrecio(producto, viejo, aplicarPorcentaje(viejo, pct)));
        }
        return out;
    }

    // El precio nuevo, redondeado a centavos (0,5 sube).
    // Ejemplo: +10% sobre $100,50 → $110,55.
    // Se redondea acá (no en la base) para que la vista previa muestre exactamente lo que va a quedar.
    private BigDecimal aplicarPorcentaje(BigDecimal precio, Double pct) {
        BigDecimal factor = BigDecimal.ONE.add(
            BigDecimal.valueOf(pct).divide(BigDecimal.valueOf(100)));
        return precio.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    // El porcentaje tiene que ser un número y no menor a -99%.
    // Ejemplo: -100% → error (dejaría todo en $0, y -200% en negativo).
    // Si hay que regalar algo, se hace producto por producto, no con un ajuste de todos.
    // Los aumentos no tienen tope.
    private void validarPorcentaje(Double pct) {
        if (pct == null) {
            throw new IllegalArgumentException("Indique un porcentaje.");
        }
        if (pct.isNaN() || pct.isInfinite()) {
            throw new IllegalArgumentException("El porcentaje no es un número válido.");
        }
        if (pct < PORCENTAJE_MINIMO) {
            throw new IllegalArgumentException(
                "Una baja masiva no puede superar el " + Math.abs(PORCENTAJE_MINIMO)
              + "%: dejaría los precios en cero o en negativo.");
        }
    }

    // Sube o baja el precio de venta de muchos productos a la vez.
    // Ejemplo: actualizarPreciosPorPorcentaje(Bebidas, null, 10.0, admin) → todas las bebidas +10%.
    // Devuelve cuántos productos cambió.
    // 1) Permiso PRODUCTOS_PRECIOS y porcentaje válido.
    // 2) Calcula con la misma cuenta que la vista previa.
    // 3) Arma los precios nuevos y, aparte, los viejos ("12:1500;13:800") para poder deshacerlo.
    // 4) Guarda todos los precios y Logs, juntos: si Logs falla, no cambia ninguno (sin los precios
    //    viejos no se podría deshacer un error, como poner 500% en vez de 5%).
    public int actualizarPreciosPorPorcentaje(Integer catId, Integer provId, Double pct, Usuario usr)
            throws SQLException {
        // 1) Permiso y porcentaje.
        usuarioService.exigirPermiso(usr, Permisos.PRODUCTOS_PRECIOS,
            "No tiene permiso para actualizar precios.");
        validarPorcentaje(pct);

        // 2) Misma cuenta que la vista previa.
        List<AjustePrecio> ajustes = previsualizarAjustePrecios(catId, provId, pct);
        if (ajustes.isEmpty()) return 0;

        // 3) Precios nuevos, y los viejos para poder deshacer.
        java.util.Map<Integer, BigDecimal> nuevos = new java.util.LinkedHashMap<>();
        StringBuilder previos = new StringBuilder();
        for (AjustePrecio ajuste : ajustes) {
            nuevos.put(ajuste.producto.getId(), ajuste.precioNuevo);
            if (previos.length() > 0) previos.append(';');
            previos.append(ajuste.producto.getId()).append(':').append(ajuste.precioViejo.toPlainString());
        }

        // 4) Precios y Logs, juntos.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            productoDAO.aplicarPrecios(nuevos, em);
            auditoriaService.registrarEnLaTransaccion(em, usr, AccionAuditoria.UPDATE_MASIVO, "productos",
                "Ajuste " + pct + "% sobre " + ajustes.size() + " producto(s)"
              + " | Categoria: " + (catId != null ? catId : "todas")
              + " | Proveedor: " + (provId != null ? provId : "todos"),
                previos.toString());
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            // Falla de la base: no cambia ningún precio.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al actualizar los precios: " + e.getMessage(), e);
        } finally {
            em.close();
        }
        return ajustes.size();
    }
}