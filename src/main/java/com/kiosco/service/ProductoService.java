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
import com.kiosco.constants.SinPermisoException;

import javax.persistence.EntityManager;

/**
 * Reglas de negocio del catálogo de productos del kiosco. Es la capa intermedia entre las
 * pantallas y la base: las pantallas piden acá y este service valida, aplica permisos y
 * recién después le pasa el trabajo al {@code ProductoDAO} (DAO = clase de acceso a
 * datos: la única que habla con la tabla {@code productos}).
 *
 * <p>Qué resuelve:</p>
 * <ul>
 *   <li>Alta y edición con validación (nombre, precios, stock mínimo, vencimiento, nombre
 *       y código de barras sin duplicados).</li>
 *   <li>Baja lógica (desactivar: el producto sale de circulación pero conserva su historial)
 *       y borrado físico, solo si nunca se vendió ni se compró.</li>
 *   <li>Búsquedas, incluida la del POS (punto de venta, la pantalla de cobro), y alertas
 *       de stock bajo y de productos por vencer.</li>
 *   <li>Ajuste masivo de precios por porcentaje, con vista previa.</li>
 * </ul>
 *
 * <p>Reglas transversales: cada cambio de stock deja un {@code MovimientoStock}
 * (historial de inventario) y las acciones de escritura quedan en la auditoría
 * ({@code AuditoriaService}: quién hizo qué y cuándo). Los permisos exigidos son
 * {@code PRODUCTOS_GESTION} (crear, editar, activar, eliminar) y {@code PRODUCTOS_PRECIOS}
 * (ajuste masivo de precios); el control está acá y no en la pantalla para que valga
 * sin importar quién llame. Las lecturas no piden permiso.</p>
 */
public class ProductoService {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ProductoService.class);

    /** Acceso a la tabla de productos. */
    private final ProductoDAO productoDAO;
    /** Acceso al historial de movimientos de stock. */
    private final MovimientoStockDAO movimientoStockDAO;
    /** Registro de quién hizo cada acción de escritura. */
    private final AuditoriaService auditoriaService;
    /** Verifica los permisos del usuario. */
    private final UsuarioService usuarioService;
    /** Lee parámetros del sistema, como el porcentaje del aviso de stock bajo. */
    private final ConfiguracionService configuracionService;

    public ProductoService() {
        this.productoDAO = new ProductoDAO();
        this.movimientoStockDAO = new MovimientoStockDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        // No hay ciclo de construcción: ConfiguracionService solo construye UsuarioService.
        this.configuracionService = new ConfiguracionService();
    }

    // --- Búsquedas ---
    /** Todos los productos, activos e inactivos. */
    public List<Producto> findAll() throws SQLException { return productoDAO.findAll(); }
    /**
     * @return el producto, o null si no existe ese id.
     */
    public Producto findById(Integer id) throws SQLException { return productoDAO.findById(id); }

    /** Cuántas coincidencias muestra el autocompletado del POS. */
    private static final int MAX_SUGERENCIAS_POS = 8;

    /**
     * Búsqueda para el POS: productos activos por nombre o código de barras.
     * Máximo {@value #MAX_SUGERENCIAS_POS}, ordenados por nombre.
     * Con texto vacío o nulo devuelve una lista vacía sin consultar la base.
     *
     * Filtro, orden y límite los resuelve la base. Es importante porque el POS llama a
     * esto en CADA tecla tipeada y todo corre en el hilo de Swing (el EDT, el hilo que
     * dibuja la pantalla; si se lo ocupa, la ventana se "congela"): traer y filtrar el
     * catálogo entero en memoria haría que el costo creciera con el tamaño del catálogo.
     */
    public List<Producto> buscarPorNombreOCodigo(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return productoDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }

    /** Productos de una categoría, activos e inactivos. */
    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException { return productoDAO.findByCategoria(categoriaId); }
    /**
     * Indica si ya hay otro producto con ese nombre. {@code idExcluir} es el id del producto
     * que se está editando (para que no choque consigo mismo); null al crear.
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException { return productoDAO.existeNombre(nombre, idExcluir); }
    /** Productos activos con control de vencimiento que vencen dentro de los próximos 30 días. */
    public List<Producto> findPorVencer() throws SQLException { return productoDAO.findPorVencer(); }

    /**
     * Productos activos en o por debajo del mínimo, del más escaso al menos.
     *
     * Para CONTAR usar {@link #resumenStock()}, que separa los NULL en vez de
     * perderlos (ver el aviso en el DAO).
     */
    public List<Producto> obtenerBajoStockMinimo() throws SQLException { return productoDAO.findBajoStockMinimo(); }

    /**
     * Cuántos productos tienen algún problema de stock, desglosado.
     *
     * {@code sinStock} y {@code bajoMinimo} son EXCLUYENTES: un producto cae en uno
     * o en el otro, nunca en los dos. Por eso {@code sinStock + bajoMinimo} significa
     * "productos que hay que reponer": si "bajo mínimo" incluyera a los de cero, la suma
     * contaría dos veces al mismo producto.
     *
     * {@code sinDatos} es un TERCER estado: productos cuyo stock no se puede clasificar
     * porque falta el dato. Quedan fuera de las otras dos cuentas, igual que las cuentas
     * corrientes sin fecha de origen, para que la diferencia sea visible y no silenciosa.
     */
    public static class ResumenStock {
        // Los campos son de solo lectura (final): el resumen es una foto del momento del cálculo.
        /** Agotados (stock ≤ 0). Incluye el stock negativo, que existe: el
         *  administrador puede vender por debajo de cero. */
        public final int sinStock;
        /** Con stock, pero en o por debajo del umbral de aviso. */
        public final int bajoMinimo;
        /** No clasificables por falta de dato. NO están en las otras dos. */
        public final int sinDatos;
        /** El porcentaje con el que se calculó, para poder mostrarlo. */
        public final int porcentajeAviso;

        ResumenStock(int sinStock, int bajoMinimo, int sinDatos, int porcentajeAviso) {
            this.sinStock = sinStock;
            this.bajoMinimo = bajoMinimo;
            this.sinDatos = sinDatos;
            this.porcentajeAviso = porcentajeAviso;
        }

        /** Los que piden acción: agotados + por reponer. Sin superposición. */
        public int totalAReponer() { return sinStock + bajoMinimo; }
    }

    /**
     * Resume TODOS los productos activos: para el panel de inicio.
     * Carga el catálogo completo y delega la cuenta en {@link #resumirStock(List)}.
     */
    public ResumenStock resumenStock() throws SQLException {
        return resumirStock(productoDAO.findAll());
    }

    /**
     * Resume una lista ya cargada: la usa el contador de la pantalla de Productos,
     * que tiene que reflejar los filtros que el usuario aplicó.
     *
     * Hay dos formas de obtenerlo pero una sola definición de la cuenta: así "productos con
     * problema de stock" no tiene dos significados según la pantalla.
     *
     * EL UMBRAL sale de {@code stock_bajo_porcentaje} (por defecto 100). Con 100 avisa
     * al llegar al mínimo; con 150 avisa a la mitad de camino, antes de llegar al mínimo.
     *
     * LOS NULL no se convierten a cero. Un producto sin dato de stock no puede darse por
     * agotado, y uno sin mínimo no puede compararse contra 0 (nunca estaría bajo mínimo).
     * Ambos van a {@code sinDatos}, aparte.
     */
    public ResumenStock resumirStock(List<Producto> productos) {
        int porcentaje = configuracionService.getInt(
            ConfiguracionService.STOCK_BAJO_PORCENTAJE,
            ConfiguracionService.STOCK_BAJO_PORCENTAJE_DEFAULT);

        // Contadores del resultado; idsSinDatos sirve solo para dejar constancia en el log.
        int sinStock = 0, bajoMinimo = 0, sinDatos = 0;
        List<Integer> idsSinDatos = new java.util.ArrayList<>();

        for (Producto p : productos) {
            if (!p.isActivo()) continue;   // un producto dado de baja no se repone

            Integer stock = p.getStockActual();
            if (stock == null) {
                // Sin stock conocido no se puede afirmar NADA, ni siquiera que esté agotado.
                sinDatos++;
                idsSinDatos.add(p.getId());
                continue;
            }
            if (stock <= 0) {
                // Agotado: esto se decide con el stock solo. Que falte el mínimo no
                // lo vuelve dudoso, así que no cae en sinDatos.
                sinStock++;
                continue;
            }

            Integer minimo = p.getStockMinimo();
            if (minimo == null) {
                // Acá sí hace falta el mínimo y no está: no se puede decir si está bajo.
                sinDatos++;
                idsSinDatos.add(p.getId());
                continue;
            }
            // Con stock y con mínimo: está "bajo" si llegó al umbral de aviso.
            if (stock <= umbralAviso(minimo, porcentaje)) bajoMinimo++;
        }

        if (sinDatos > 0) {
            // Solo los ids: ni nombres ni cifras del negocio en el log.
            log.warn("Productos sin dato de stock o de mínimo, excluidos del resumen: {} (ids {})",
                sinDatos, idsSinDatos);
        }

        return new ResumenStock(sinStock, bajoMinimo, sinDatos, porcentaje);
    }

    /**
     * A partir de qué stock se avisa. {@code minimo * porcentaje / 100}, redondeado
     * hacia abajo para no avisar de más: con mínimo 5 y 150%, el umbral es 7 y avisa
     * desde 7 unidades, no desde 7,5.
     */
    private int umbralAviso(int minimo, int porcentaje) {
        return (int) Math.floor(minimo * (porcentaje / 100.0));
    }

    // --- Validaciones ---
    /**
     * Reglas de formato de un producto, sin consultar la base. Lanza
     * {@code IllegalArgumentException} con un mensaje para el usuario si:
     * <ul>
     *   <li>falta el nombre;</li>
     *   <li>el precio de venta es nulo o no es mayor a cero (un producto no se regala);</li>
     *   <li>un precio tiene más de 2 decimales o supera el máximo de su columna
     *       (ver {@code Montos});</li>
     *   <li>falta la categoría, o el precio de costo es nulo o no es mayor a cero (decisión de
     *       Sofia: sin categoría los reportes por categoría quedan incompletos, y sin costo el
     *       reporte de rentabilidad no sirve). El proveedor sigue siendo opcional;</li>
     *   <li>el stock mínimo es negativo;</li>
     *   <li>controla vencimiento y no tiene fecha (la fecha pasada se controla al guardar,
     *       solo si se carga o se cambia).</li>
     * </ul>
     */
    private void validarFormato(Producto producto) {
        if (producto.getNombre() == null || producto.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del producto es obligatorio.");
        // Largos máximos de las columnas de productos (el mensaje nombra el campo).
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getNombre(), "Nombre", 150);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getCodigoBarras(), "Código de barras", 50);
        com.kiosco.util.ValidationUtils.validarLongitudMaxima(producto.getUnidadMedida(), "Unidad de medida", 20);
        
        if (producto.getPrecioVenta() == null || producto.getPrecioVenta().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El precio de venta debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(producto.getPrecioVenta(), "El precio de venta", com.kiosco.util.Montos.MAXIMO_PRECIO);
        if (producto.getCategoria() == null)
            throw new IllegalArgumentException("La categoría es obligatoria.");
        if (producto.getPrecioCompra() == null || producto.getPrecioCompra().signum() <= 0)
            throw new IllegalArgumentException("El precio de costo es obligatorio y debe ser mayor a cero.");
        com.kiosco.util.Montos.validarEscalaYMaximo(producto.getPrecioCompra(), "El precio de costo", com.kiosco.util.Montos.MAXIMO_PRECIO);
        
        if (producto.getStockMinimo() != null && producto.getStockMinimo() < 0)
            throw new IllegalArgumentException("El stock mínimo no puede ser negativo.");
        // El mínimo es el aviso de "hay que reponer" y el máximo, hasta cuánto conviene tener:
        // un mínimo por encima del máximo es un error de carga.
        if (producto.getStockMinimo() != null && producto.getStockMaximo() != null
                && producto.getStockMinimo() > producto.getStockMaximo())
            throw new IllegalArgumentException("El stock mínimo no puede ser mayor que el stock máximo.");
        
        // Vencimiento: si controla, la fecha es obligatoria
        if (Boolean.TRUE.equals(producto.getControlaVencimiento()) &&
                producto.getFechaVencimiento() == null)
            throw new IllegalArgumentException("Debe ingresar la fecha de vencimiento.");
        // La fecha pasada se controla en guardar(): solo si se carga o se cambia (R2-11).
    }
    
    /**
     * Impide dos productos con el mismo nombre o el mismo código de barras (el lector del
     * POS busca por código, así que debe identificar a un solo producto). Se excluye el
     * propio producto por su id, para poder editarlo sin que choque consigo mismo.
     * El código de barras es opcional: si está vacío no se controla.
     */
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
    
    // --- Guardado con validaciones ---
    /**
     * Crea o edita un producto (es nuevo si no tiene id). Valida, guarda y deja el
     * historial de stock en una sola transacción.
     *
     * <p>Movimientos de stock que genera:</p>
     * <ul>
     *   <li>Producto nuevo con stock mayor a cero: una ENTRADA con motivo "STOCK INICIAL".</li>
     *   <li>Edición que cambia el stock: una ENTRADA (si sube) o SALIDA (si baja) por la
     *       diferencia, con motivo "AJUSTE MANUAL / EDICIÓN".</li>
     * </ul>
     * Así el stock nunca cambia sin dejar rastro de quién y cuánto. Al terminar registra la
     * acción en la auditoría.
     *
     * @param producto producto a guardar; se le recortan los espacios del nombre y del código
     * @param usuario  quien guarda; queda en el movimiento de stock y en la auditoría
     * @return el producto guardado (con id si era nuevo)
     * @throws SinPermisoException      si el usuario no tiene el permiso PRODUCTOS_GESTION
     * @throws IllegalArgumentException si falla alguna validación de formato o hay duplicados
     * @throws SQLException             si falla el guardado (se hace rollback de todo)
     */
    /**
     * Guarda un producto editado en una pantalla que lo cargó antes, cuando entre la carga y
     * el guardado se pudo haber vendido o comprado (el stock de la base ya no es el que
     * muestra la pantalla).
     * <ul>
     *   <li>Si el stock en pantalla sigue igual a {@code stockAlAbrir} (no se tocó), se
     *       guarda el resto de los datos y el stock queda el de la base: no se pisan las
     *       ventas ni compras hechas mientras tanto, ni se registra un ajuste que nadie hizo.</li>
     *   <li>Si se tocó el stock pero en la base también cambió, se rechaza: no se sabe cuál
     *       de los dos números es el correcto.</li>
     *   <li>Si se tocó el stock y en la base no cambió, es un ajuste normal (ver
     *       {@link #save(Producto, Usuario)}).</li>
     * </ul>
     *
     * @param stockAlAbrir stock que mostraba la pantalla al abrirse; {@code null} para un alta
     * @throws IllegalArgumentException si el stock cambió en la base y también en la pantalla
     */
    public Producto save(Producto producto, Integer stockAlAbrir, Usuario usuario) throws SQLException {
        return guardar(producto, stockAlAbrir, usuario);
    }

    public Producto save(Producto producto, Usuario usuario) throws SQLException {
        return guardar(producto, null, usuario);
    }

    /**
     * Decide el stock que se guarda en una edición, comparando con la fila actual. La fila se
     * lee y se bloquea dentro de la transacción: si se leyera antes de abrirla, una venta hecha
     * en ese instante quedaría pisada por el stock de la pantalla.
     */
    private static int stockAGuardar(Producto producto, Integer stockAlAbrir, int stockBase) {
        int stockPantalla = producto.getStockActual() != null ? producto.getStockActual() : 0;
        if (stockAlAbrir == null) return stockPantalla;
        if (stockPantalla == stockAlAbrir) return stockBase;   // no se tocó: queda el de la base
        if (stockBase != stockAlAbrir)
            throw new IllegalArgumentException("El stock de '" + producto.getNombre()
                + "' cambió mientras lo editabas (se vendió o se compró): ahora hay " + stockBase
                + ". Cerrá y volvé a abrir el producto para ajustarlo sobre el número actual.");
        return stockPantalla;
    }

    /**
     * Una categoría o un proveedor desactivados no se asignan a un producto: en el alta, o al
     * cambiar la categoría o el proveedor en la edición. Si el producto ya tenía uno que después
     * se desactivó, se lo puede seguir guardando sin cambiarlo (la ficha lo conserva).
     */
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

    private Producto guardar(Producto producto, Integer stockAlAbrir, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para crear o editar productos.");
        // 1. Normalización: se quitan espacios sobrantes para que "Coca " y "Coca" no sean distintos.
        producto.setNombre(producto.getNombre().trim());
        if (producto.getCodigoBarras() != null)
            producto.setCodigoBarras(producto.getCodigoBarras().trim());
        
        // 2. Formato y reglas básicas
        validarFormato(producto);
        
        // 3. Duplicados
        validarDuplicados(producto);
        
        boolean esNuevo = producto.getId() == null;

        // 5. Producto + MovimientoStock en UNA SOLA transacción (todo o nada): si fallara el
        //    insert del movimiento, el stock no puede quedar cambiado sin rastro. Mismo
        //    patrón que CajaService.abrirCaja y VentaService.procesarVentaCompleta.
        //    EntityManager: objeto de JPA (API estándar de acceso a base de datos) que
        //    representa la conversación con la base; se cierra siempre en el finally.
        Producto resultado;
        java.util.Map<String, String> datosAhora;
        java.util.Map<String, String> datosAntesDeGuardar = null;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            // 4. Stock anterior: se lee dentro de la transacción, con la fila bloqueada hasta
            //    el commit, y ANTES de guardar (después se releería el recién escrito y no se
            //    generaría el MovimientoStock).
            int stockAnterior = 0;
            boolean estabaActivo = true; // un alta cuenta como "pasar a inactivo" si nace inactivo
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
                datosAntesDeGuardar = datosParaAuditoria(anterior, em);   // antes de guardar: después ya cambió
                producto.setStockActual(stockAGuardar(producto, stockAlAbrir, stockAnterior));
            }
            int stockNuevo = producto.getStockActual() != null ? producto.getStockActual() : 0;
            // El stock no se carga en negativo a mano. Un negativo que ya estaba (una venta forzada
            // por el administrador) se conserva si en la ficha no se tocó el stock.
            if (stockNuevo < 0 && stockNuevo != stockAnterior)
                throw new IllegalArgumentException("El stock actual no puede ser negativo.");
            exigirCategoriaYProveedorActivos(producto, categoriaAnterior, proveedorAnterior, em);
            // Nadie carga un vencimiento ya pasado. Pero un producto que venció con el paso de los
            // días se tiene que poder editar y dar de baja: la fecha pasada se rechaza solo si se
            // carga o se cambia, igual que el stock negativo (diagnóstico R2-11).
            if (producto.getFechaVencimiento() != null
                    && producto.getFechaVencimiento().isBefore(LocalDate.now())
                    && (esNuevo || !producto.getFechaVencimiento().equals(vencimientoAnterior)))
                throw new IllegalArgumentException("La fecha de vencimiento no puede ser anterior a hoy.");
            // Destildar "Activo" en la ficha es desactivar: misma regla que cambiarEstado().
            if (estabaActivo && !producto.isActivo() && stockNuevo > 0)
                throw new IllegalArgumentException(NO_DESACTIVAR_CON_STOCK);

            datosAhora = datosParaAuditoria(producto, em);
            resultado = productoDAO.save(producto, em);

            registrarMovimientoDelCambio(resultado, esNuevo, stockAnterior, stockNuevo, usuario, em);

            em.getTransaction().commit();
        } catch (IllegalArgumentException e) {
            // Regla de negocio (stock cambiado mientras se editaba, producto borrado): se
            // muestra tal cual, no como falla del sistema.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar el producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        // 6. Auditoría: se registra después del commit, para no dejar constancia de algo que no se
        //    guardó. En una edición dice qué cambió, de cuánto a cuánto (diagnóstico R2-15).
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

    /**
     * Los datos del producto que se muestran en Logs al editarlo, ya como texto. La categoría y
     * el proveedor se leen por su id con el EntityManager de la transacción, así se obtiene su
     * nombre aunque el producto venga de otra pantalla (sin cargarlos de antemano).
     */
    private static java.util.Map<String, String> datosParaAuditoria(Producto p, EntityManager em) {
        java.util.Map<String, String> d = new java.util.LinkedHashMap<>();
        d.put("Nombre", p.getNombre());
        d.put("Código", p.getCodigoBarras() == null ? "(sin código)" : p.getCodigoBarras());
        d.put("Precio venta", p.getPrecioVenta() == null ? "-" : com.kiosco.util.Formato.moneda(p.getPrecioVenta()));
        d.put("Costo", p.getPrecioCompra() == null ? "-" : com.kiosco.util.Formato.moneda(p.getPrecioCompra()));
        d.put("Categoría", p.getCategoria() == null ? "(ninguna)"
            : em.find(com.kiosco.model.Categoria.class, p.getCategoria().getId()).getNombre());
        d.put("Proveedor", p.getProveedor() == null ? "(ninguno)"
            : em.find(com.kiosco.model.Proveedor.class, p.getProveedor().getId()).getNombre());
        d.put("Stock", String.valueOf(p.getStockActual()));
        d.put("Stock mínimo", String.valueOf(p.getStockMinimo()));
        d.put("Vencimiento", p.getFechaVencimiento() == null ? "(sin fecha)"
            : p.getFechaVencimiento().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        d.put("Activo", p.isActivo() ? "Sí" : "No");
        return d;
    }

    /**
     * Deja el movimiento de stock del alta (STOCK INICIAL) o de la edición (ENTRADA o SALIDA
     * por la diferencia), dentro de la misma transacción que guarda el producto.
     */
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
    
    
    /**
     * Movimientos de stock (entradas y salidas) acotados por rango de fecha. La consulta se
     * hace en SQL, sin traer todo el historial a memoria.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_STOCK
     */
    public List<MovimientoStock> getMovimientosStock(Usuario usuario, LocalDateTime desde, LocalDateTime hasta)
            throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_STOCK,
            "No tiene permiso para ver los movimientos de stock.");
        return movimientoStockDAO.findByFecha(desde, hasta);
    }

    /**
     * Arma y guarda un movimiento de stock de tipo AJUSTE (no viene de una venta ni de una
     * compra, por eso no lleva id de referencia). Guarda la cantidad movida y el stock
     * antes y después, para poder auditar el cambio.
     * Registra el movimiento dentro de la transacción del llamador (el EntityManager que
     * ya tiene abierta la escritura del producto), para que stock e historial sean atómicos.
     */
    private void registrarMovimiento(Producto p, String tipo, int cantidad, int anterior,
                                     int nuevo, String motivo, Usuario u, EntityManager em) {
        MovimientoStock mov = new MovimientoStock(p, tipo, cantidad, anterior, nuevo, motivo, u, null, ReferenciaTipo.AJUSTE);
        mov.setFechaMovimiento(LocalDateTime.now());
        movimientoStockDAO.save(mov, em);
    }
    
    // --- Baja lógica con validación ---
    /**
     * Activa o desactiva un producto (baja lógica: la fila se conserva, así no se pierde el
     * historial de ventas y compras). Un producto inactivo deja de aparecer en el POS.
     *
     * <p>Regla: no se puede desactivar un producto que todavía tiene stock, para que no
     * queden unidades "invisibles" en el inventario. Hay que dejar el stock en cero antes.
     * Activar no tiene esa restricción. Se audita la acción.</p>
     *
     * @param activar {@code true} para activar, {@code false} para desactivar
     * @throws SinPermisoException      si el usuario no tiene el permiso PRODUCTOS_GESTION
     * @throws IllegalArgumentException si al desactivar el producto no existe
     * @throws IllegalStateException    si al desactivar el stock actual es mayor a cero
     */
    public void cambiarEstado(Integer productoId, boolean activar, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para activar o desactivar productos.");
        if (!activar) {
            Producto producto = productoDAO.findById(productoId);
            if (producto == null)
                throw new IllegalArgumentException("Producto no encontrado.");
            
            // Un producto con stock en existencia no se puede dar de baja.
            if (producto.getStockActual() != null && producto.getStockActual() > 0) {
                throw new IllegalStateException(NO_DESACTIVAR_CON_STOCK);
            }
        }
        
        productoDAO.cambiarEstado(productoId, activar);
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_PRODUCTO : AccionAuditoria.DESACTIVAR_PRODUCTO,
            "productos", "ProductoId: " + productoId);
    }
    
    /**
     * Misma regla al desactivar desde la lista ({@link #cambiarEstado}) y desde la ficha
     * (destildando "Activo" en {@link #save}): un producto desactivado ya no se vende, así que
     * sus unidades quedarían "invisibles" en el inventario.
     */
    static final String NO_DESACTIVAR_CON_STOCK =
        "No se puede desactivar: el producto tiene stock en existencia. " +
        "Ajuste el stock a cero antes de desactivar.";

    // --- Borrado físico con validación ---
    /**
     * Elimina definitivamente un producto, con sus movimientos de stock administrativos (alta y
     * ajustes manuales). Solo se permite si no tiene ventas ni compras
     * ({@code ProductoDAO.tieneHistorial}): sirve para borrar un producto cargado por error. Para
     * sacar de circulación un producto con historial se usa {@link #cambiarEstado}.
     * La auditoría guarda el nombre, el stock que tenía y cuántos movimientos se borraron, así
     * queda constancia aunque el historial de stock del producto desaparezca.
     *
     * @throws SinPermisoException   si el usuario no tiene el permiso PRODUCTOS_GESTION
     * @throws IllegalStateException si el producto tiene ventas o compras registradas
     */
    public void delete(Integer productoId, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PRODUCTOS_GESTION,
            "No tiene permiso para eliminar productos.");
        if (productoDAO.tieneHistorial(productoId)) {
            throw new IllegalStateException(
                "No se puede eliminar: el producto tiene ventas o compras " +
                "registradas. Usá \"Desactivar\" para sacarlo de circulación " +
                "sin perder el historial.");
        }
        
        Producto producto = productoDAO.findById(productoId);
        int movimientosBorrados = productoDAO.delete(productoId);
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_PRODUCTO, "productos",
            "ProductoId: " + productoId
            + (producto != null ? " | " + producto.getNombre() + " | stock al eliminar: " + producto.getStockActual() : "")
            + " | movimientos de stock borrados: " + movimientosBorrados);
    }

    /** Todas las categorías, para los filtros y combos de las pantallas de productos. */
    public List<Categoria> findAllCategorias() throws SQLException { return new CategoriaService().findAll(); }
    
    /**
     * Un renglón de la vista previa del ajuste de precios: un producto con lo que vale hoy
     * y lo que valdría después del ajuste. Es de solo lectura; no modifica nada por sí sola.
     */
    public static class AjustePrecio {
        public final Producto producto;
        public final BigDecimal precioViejo;
        public final BigDecimal precioNuevo;

        AjustePrecio(Producto producto, BigDecimal precioViejo, BigDecimal precioNuevo) {
            this.producto = producto;
            this.precioViejo = precioViejo;
            this.precioNuevo = precioNuevo;
        }

        /** Cuánto sube (positivo) o baja (negativo) el precio. */
        public BigDecimal getDiferencia() { return precioNuevo.subtract(precioViejo); }
    }

    /** El ajuste porcentual mínimo admitido (-99%). Ver {@link #validarPorcentaje}. */
    public static final double PORCENTAJE_MINIMO = -99d;

    /**
     * Qué pasaría si se aplicara el ajuste, SIN aplicarlo.
     *
     * Es la vista previa: usa exactamente el mismo conjunto de productos y la misma
     * cuenta que {@link #actualizarPreciosPorPorcentaje}. Si cada una hiciera lo suyo, la
     * pantalla mostraría una cosa y la base guardaría otra.
     *
     * No valida permisos: es una lectura, como el resto de las consultas del
     * sistema. Lo que se valida es escribir.
     */
    public List<AjustePrecio> previsualizarAjustePrecios(Integer catId, Integer provId, Double pct)
            throws SQLException {
        validarPorcentaje(pct);
        List<AjustePrecio> out = new java.util.ArrayList<>();
        // Solo productos activos; catId/provId en null significan "sin filtrar por eso".
        for (Producto p : productoDAO.findActivosPorCategoriaYProveedor(catId, provId)) {
            // Un producto sin precio se toma como 0, así la cuenta no falla.
            BigDecimal viejo = p.getPrecioVenta() != null ? p.getPrecioVenta() : BigDecimal.ZERO;
            out.add(new AjustePrecio(p, viejo, aplicarPorcentaje(viejo, pct)));
        }
        return out;
    }

    /**
     * El precio resultante, redondeado a los dos decimales con los que se guarda.
     *
     * El redondeo va acá y no en la base para que la vista previa muestre el importe
     * exacto que va a quedar, hasta el centavo. Se usa {@code BigDecimal} (decimal exacto)
     * y no {@code double} para no arrastrar errores de redondeo con el dinero; HALF_UP es
     * el redondeo "de escuela" (0,5 sube). Ejemplo: +10% sobre $100,50 da $110,55.
     */
    private BigDecimal aplicarPorcentaje(BigDecimal precio, Double pct) {
        BigDecimal factor = BigDecimal.ONE.add(
            BigDecimal.valueOf(pct).divide(BigDecimal.valueOf(100)));
        return precio.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Un ajuste porcentual no puede dejar los precios en cero ni negativos.
     *
     * −100% pondría TODO en $0 y −200% en negativo. Un precio en cero no es un
     * descuento sino un producto regalado, y uno negativo no tiene sentido. Si hay que
     * liquidar algo a $0, se hace producto por producto y a conciencia, no con un ajuste
     * masivo. El tope es -99% ({@link #PORCENTAJE_MINIMO}); los aumentos no tienen tope.
     */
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

    /**
     * Aplica un porcentaje sobre el precio de venta de los productos activos que pasen el
     * filtro de categoría y proveedor (un filtro en null no restringe).
     *
     * Deja en la auditoría los precios ANTERIORES de cada producto afectado
     * (columna {@code valores_anteriores}), que es lo único que permite deshacer
     * un ajuste mal tipeado sin recalcular a mano.
     *
     * @param pct porcentaje a aplicar: 10 sube un 10%, -5 baja un 5%
     * @return cuántos productos se modificaron (0 si ninguno cumple el filtro)
     * @throws SinPermisoException      si el usuario no tiene el permiso PRODUCTOS_PRECIOS
     * @throws IllegalArgumentException si el porcentaje es nulo, no es un número o es menor a -99
     * @throws SQLException             si falla la escritura (todo o nada: no queda un ajuste a medias)
     */
    public int actualizarPreciosPorPorcentaje(Integer catId, Integer provId, Double pct, Usuario usr)
            throws SQLException {
        usuarioService.exigirPermiso(usr, Permisos.PRODUCTOS_PRECIOS,
            "No tiene permiso para actualizar precios.");
        validarPorcentaje(pct);

        // 1) Calcular con la misma cuenta que la vista previa.
        List<AjustePrecio> ajustes = previsualizarAjustePrecios(catId, provId, pct);
        if (ajustes.isEmpty()) return 0;

        // 2) Armar los precios nuevos y, aparte, el texto "id:precio;id:precio" con los
        //    precios viejos, que se guarda en la auditoría para poder deshacer el ajuste.
        java.util.Map<Integer, BigDecimal> nuevos = new java.util.LinkedHashMap<>();
        StringBuilder previos = new StringBuilder();
        for (AjustePrecio a : ajustes) {
            nuevos.put(a.producto.getId(), a.precioNuevo);
            if (previos.length() > 0) previos.append(';');
            previos.append(a.producto.getId()).append(':').append(a.precioViejo.toPlainString());
        }

        // 3) Guardar todos los precios y la auditoría (filtros usados y precios anteriores) en
        //    UNA transacción: si la auditoría no se puede escribir, ningún precio cambia, porque
        //    sin los precios anteriores el ajuste no se podría deshacer.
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
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al actualizar los precios: " + e.getMessage(), e);
        } finally {
            em.close();
        }
        return ajustes.size();
    }
}