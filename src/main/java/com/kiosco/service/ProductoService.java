package com.kiosco.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.kiosco.dao.MovimientoStockDAO;
import com.kiosco.dao.ProductoDAO;
import com.kiosco.model.Categoria;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.ReferenciaTipo;
import com.kiosco.constants.TipoMovimientoStock;
import com.kiosco.constants.SinPermisoException;

import javax.persistence.EntityManager;

public class ProductoService {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(ProductoService.class);

    private final ProductoDAO productoDAO;
    private final MovimientoStockDAO movimientoStockDAO;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;
    private final ConfiguracionService configuracionService;

    public ProductoService() {
        this.productoDAO = new ProductoDAO();
        this.movimientoStockDAO = new MovimientoStockDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
        // Sin ciclo: ConfiguracionService solo construye UsuarioService.
        this.configuracionService = new ConfiguracionService();
    }

    // --- Búsquedas ---
    public List<Producto> findAll() throws SQLException { return productoDAO.findAll(); }
    /**
     * @return el producto, o null si no existe ese id.
     */
    public Producto findById(Integer id) throws SQLException { return productoDAO.findById(id); }
    public Producto findByCodigoBarras(String codigo) throws SQLException { return productoDAO.findByCodigoBarras(codigo); }
    public List<Producto> findByNombre(String nombre) throws SQLException { return productoDAO.findByNombre(nombre); }

    /** Cuántas coincidencias muestra el autocompletado del POS. */
    private static final int MAX_SUGERENCIAS_POS = 8;

    /**
     * Búsqueda para el POS: productos activos por nombre o código de barras.
     * Máximo {@value #MAX_SUGERENCIAS_POS}, ordenados por nombre.
     *
     * Antes hacía findAll() (tabla entera, con JOIN FETCH de categoría y proveedor) y
     * filtraba, ordenaba y cortaba con streams en memoria. Como el POS llama a esto en
     * CADA tecla tipeada y todo corre en el hilo de Swing, el costo crecía con el
     * catálogo entero. Ahora el filtro, el orden y el límite los hace la base.
     */
    public List<Producto> buscarPorNombreOCodigo(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return productoDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }

    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException { return productoDAO.findByCategoria(categoriaId); }
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException { return productoDAO.existeNombre(nombre, idExcluir); }
    public List<Producto> findPorVencer() throws SQLException { return productoDAO.findPorVencer(); }

    /**
     * Productos activos en o por debajo del mínimo, del más escaso al menos.
     *
     * {@code findStockBajo()} era un alias de esto con otro ORDER BY; se unificaron
     * en el DAO. Para CONTAR usá {@link #resumenStock()}, que separa los NULL en
     * vez de perderlos (ver el aviso en el DAO).
     */
    public List<Producto> obtenerBajoStockMinimo() throws SQLException { return productoDAO.findBajoStockMinimo(); }
    
    /**
     * Cuántos productos tienen algún problema de stock, desglosado.
     *
     * {@code sinStock} y {@code bajoMinimo} son EXCLUYENTES: un producto cae en uno
     * o en el otro, nunca en los dos. Es lo que hace que {@code sinStock +
     * bajoMinimo} signifique "productos que hay que reponer" — si "bajo mínimo"
     * incluyera a los de cero, esa suma contaría dos veces al mismo producto y no
     * significaría nada.
     *
     * {@code sinDatos} es un TERCER estado, no un cajón de sastre: son los
     * productos cuyo stock no se puede clasificar porque falta el dato. Quedan
     * fuera de las otras dos cuentas —igual que las cuentas corrientes sin fecha
     * de origen— para que la diferencia sea visible en vez de silenciosa.
     */
    public static class ResumenStock {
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
     */
    public ResumenStock resumenStock() throws SQLException {
        return resumirStock(productoDAO.findAll());
    }

    /**
     * Resume una lista ya cargada: la usa el contador de la pantalla de Productos,
     * que tiene que reflejar los filtros que el usuario aplicó.
     *
     * Dos entradas y UNA sola cuenta, igual que en
     * {@code CompraService.resumirSaldos}: si el panel de inicio hiciera su propia
     * suma, "productos con problema de stock" pasaría a tener dos definiciones.
     *
     * EL UMBRAL sale de {@code stock_bajo_porcentaje} (default 100). Con 100 avisa
     * al llegar al mínimo, que es el comportamiento histórico; con 150 avisa a la
     * mitad de camino ("avisame antes de llegar al mínimo"). La clave existía en la
     * tabla desde el principio y NADIE la leía: la fórmula tenía el 100 cableado.
     *
     * LOS NULL no se coercen a cero. La pantalla de Productos venía haciendo
     * {@code stock != null ? stock : 0}, con lo cual un producto sin dato de stock
     * se contaba como agotado —una afirmación que nadie verificó— y uno sin mínimo
     * se comparaba contra 0, o sea que nunca podía estar bajo mínimo. Acá van a
     * {@code sinDatos}, aparte.
     */
    public ResumenStock resumirStock(List<Producto> productos) {
        int porcentaje = configuracionService.getInt(
            ConfiguracionService.STOCK_BAJO_PORCENTAJE,
            ConfiguracionService.STOCK_BAJO_PORCENTAJE_DEFAULT);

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

    // === VALIDACIONES ===
    private void validarFormato(Producto producto) {
        if (producto.getNombre() == null || producto.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del producto es obligatorio.");
        
        if (producto.getPrecioVenta() == null || producto.getPrecioVenta().compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("El precio de venta debe ser mayor a cero.");
        
        if (producto.getStockMinimo() != null && producto.getStockMinimo() < 0)
            throw new IllegalArgumentException("El stock mínimo no puede ser negativo.");
        
        // Vencimiento: si controla, la fecha es obligatoria
        if (Boolean.TRUE.equals(producto.getControlaVencimiento()) &&
                producto.getFechaVencimiento() == null)
            throw new IllegalArgumentException("Debe ingresar la fecha de vencimiento.");
        
        // Fecha de vencimiento no puede ser pasada
        if (producto.getFechaVencimiento() != null &&
                producto.getFechaVencimiento().isBefore(LocalDate.now()))
            throw new IllegalArgumentException("La fecha de vencimiento no puede ser anterior a hoy.");
    }
    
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
    
    // === SAVE CON VALIDACIONES ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_GESTION
     */
    public Producto save(Producto producto, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PRODUCTOS_GESTION)) {
            throw new SinPermisoException(Permisos.PRODUCTOS_GESTION,
                "No tiene permiso para crear o editar productos.");
        }
        // 1. Normalización
        producto.setNombre(producto.getNombre().trim());
        if (producto.getCodigoBarras() != null)
            producto.setCodigoBarras(producto.getCodigoBarras().trim());
        
        // 2. Formato y reglas básicas
        validarFormato(producto);
        
        // 3. Duplicados
        validarDuplicados(producto);
        
        boolean esNuevo = producto.getId() == null;

        // 4. Stock anterior — SE LEE ANTES DE PERSISTIR.
        //    El código anterior lo leía DESPUÉS de productoDAO.save(), o sea releía el
        //    stock que se acababa de escribir: stockAnterior salía siempre igual a
        //    stockNuevo, la comparación nunca daba true y editar el stock de un producto
        //    NO generaba MovimientoStock. El inventario y su historial divergían sin aviso.
        int stockAnterior = 0;
        if (!esNuevo) {
            Producto anterior = productoDAO.findById(producto.getId());
            stockAnterior = (anterior != null && anterior.getStockActual() != null)
                ? anterior.getStockActual() : 0;
        }
        int stockNuevo = producto.getStockActual() != null ? producto.getStockActual() : 0;

        // 5. Producto + MovimientoStock en UNA SOLA transacción.
        //    Antes eran dos (cada DAO abría la suya): si fallaba el insert del movimiento,
        //    el stock ya había quedado cambiado y sin rastro. Mismo patrón que
        //    CajaService.abrirCaja y VentaService.procesarVentaCompleta.
        Producto resultado;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            resultado = productoDAO.save(producto, em);

            if (esNuevo) {
                if (stockNuevo > 0) {
                    registrarMovimiento(resultado, TipoMovimientoStock.ENTRADA, stockNuevo,
                        0, stockNuevo, "STOCK INICIAL", usuario, em);
                }
            } else if (stockAnterior != stockNuevo) {
                String tipo = (stockNuevo > stockAnterior) ? TipoMovimientoStock.ENTRADA : TipoMovimientoStock.SALIDA;
                registrarMovimiento(resultado, tipo, Math.abs(stockNuevo - stockAnterior),
                    stockAnterior, stockNuevo, "AJUSTE MANUAL / EDICIÓN", usuario, em);
            }

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar el producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        // 6. Auditoría
        auditoriaService.registrarAccion(usuario, 
            esNuevo ? "CREAR_PRODUCTO" : "EDITAR_PRODUCTO",
            "productos", "Producto: " + producto.getNombre());
        
        // 7. Notificar
        
        return resultado;
    }
    
    /**
     * Ajuste manual de stock. Deja el movimiento registrado con la diferencia.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_STOCK
     */
    public void updateStock(Integer productoId, Integer nuevoStock, Usuario usuario) throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.PRODUCTOS_STOCK)) {
            throw new SinPermisoException(Permisos.PRODUCTOS_STOCK,
                "No tiene permiso para ajustar stock.");
        }
        Producto p = productoDAO.findById(productoId);
        if (p == null) return;

        // Acá el orden ya era correcto (se lee el stock antes de sobreescribirlo), a
        // diferencia de save(). Lo que faltaba era la atomicidad.
        int stockAnterior = p.getStockActual() != null ? p.getStockActual() : 0;
        int diferencia = nuevoStock - stockAnterior;
        if (diferencia == 0) return;

        p.setStockActual(nuevoStock);

        // Producto + MovimientoStock en UNA SOLA transacción: antes eran dos, y si
        // fallaba el insert del movimiento el stock quedaba ajustado sin historial.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Producto gestionado = productoDAO.save(p, em);
            registrarMovimiento(gestionado, (diferencia > 0 ? TipoMovimientoStock.ENTRADA : TipoMovimientoStock.SALIDA),
                Math.abs(diferencia), stockAnterior, nuevoStock,
                "AJUSTE MANUAL / INVENTARIO", usuario, em);

            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al ajustar el stock: " + e.getMessage(), e);
        } finally {
            em.close();
        }

        auditoriaService.registrarAccion(usuario, "AJUSTE_STOCK", "productos",
            p.getNombre() + ": " + stockAnterior + " -> " + nuevoStock);

    }
    
    /** Historial completo de movimientos de stock (para la pantalla de consulta). */
    public List<MovimientoStock> getMovimientosStock() throws SQLException {
        return movimientoStockDAO.findAll();
    }

    /** Movimientos acotados por rango de fecha (consulta en SQL, no findAll a memoria). */
    public List<MovimientoStock> getMovimientosStock(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return movimientoStockDAO.findByFecha(desde, hasta);
    }

    /**
     * Registra el movimiento dentro de la transacción del caller (el em que ya tiene
     * abierta la escritura del producto), para que stock e historial sean atómicos.
     */
    private void registrarMovimiento(Producto p, String tipo, int cantidad, int anterior,
                                     int nuevo, String motivo, Usuario u, EntityManager em) {
        MovimientoStock mov = new MovimientoStock(p, tipo, cantidad, anterior, nuevo, motivo, u, null, ReferenciaTipo.AJUSTE);
        mov.setFechaMovimiento(LocalDateTime.now());
        movimientoStockDAO.save(mov, em);
    }
    
    // === SOFT DELETE CON VALIDACIÓN ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_GESTION
     */
    public void cambiarEstado(Integer productoId, boolean activar, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PRODUCTOS_GESTION)) {
            throw new SinPermisoException(Permisos.PRODUCTOS_GESTION,
                "No tiene permiso para activar o desactivar productos.");
        }
        if (!activar) {
            Producto producto = productoDAO.findById(productoId);
            if (producto == null)
                throw new IllegalArgumentException("Producto no encontrado.");
            
            // Bloquear si tiene stock actual > 0 al desactivar
            if (producto.getStockActual() != null && producto.getStockActual() > 0) {
                throw new IllegalStateException(
                    "No se puede desactivar: el producto tiene stock en existencia. " +
                    "Ajuste el stock a cero antes de desactivar.");
            }
        }
        
        productoDAO.cambiarEstado(productoId, activar);
        auditoriaService.registrarAccion(usuario,
            activar ? "ACTIVAR_PRODUCTO" : "DESACTIVAR_PRODUCTO",
            "productos", "ProductoId: " + productoId);
        
    }
    
    // === HARD DELETE CON VALIDACIÓN ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_GESTION
     */
    public void delete(Integer productoId, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PRODUCTOS_GESTION)) {
            throw new SinPermisoException(Permisos.PRODUCTOS_GESTION,
                "No tiene permiso para eliminar productos.");
        }
        if (productoDAO.tieneHistorial(productoId)) {
            throw new IllegalStateException(
                "No se puede eliminar: el producto tiene ventas o compras " +
                "registradas. Usá \"Desactivar\" para sacarlo de circulación " +
                "sin perder el historial.");
        }
        
        productoDAO.delete(productoId);
        auditoriaService.registrarAccion(usuario, "ELIMINAR_PRODUCTO",
            "productos", "ProductoId: " + productoId);
        
    }
    
    public List<Categoria> findAllCategorias() throws SQLException { return new CategoriaService().findAll(); }
    public List<Proveedor> findAllProveedores() throws SQLException { return new ProveedorService().findAll(); }
    
    /** Un producto con lo que vale hoy y lo que valdría después del ajuste. */
    public static class AjustePrecio {
        public final Producto producto;
        public final BigDecimal precioViejo;
        public final BigDecimal precioNuevo;

        AjustePrecio(Producto producto, BigDecimal precioViejo, BigDecimal precioNuevo) {
            this.producto = producto;
            this.precioViejo = precioViejo;
            this.precioNuevo = precioNuevo;
        }

        public BigDecimal getDiferencia() { return precioNuevo.subtract(precioViejo); }
    }

    /** El ajuste porcentual mínimo admitido. Ver {@link #validarPorcentaje}. */
    public static final double PORCENTAJE_MINIMO = -99d;

    /**
     * Qué pasaría si se aplicara el ajuste, SIN aplicarlo.
     *
     * Es la vista previa, y usa exactamente el mismo conjunto de productos y la
     * misma cuenta que {@link #updatePrecioMasivoPorcentaje}. Si cada una hiciera
     * lo suyo, la pantalla mostraría una cosa y la base guardaría otra — que en
     * una escritura sobre decenas de productos a la vez es el peor lugar posible
     * para tener dos definiciones.
     *
     * No valida permisos: es una lectura, como el resto de las consultas del
     * sistema. Lo que se valida es escribir.
     */
    public List<AjustePrecio> previsualizarAjustePrecios(Integer catId, Integer provId, Double pct)
            throws SQLException {
        validarPorcentaje(pct);
        List<AjustePrecio> out = new java.util.ArrayList<>();
        for (Producto p : productoDAO.findActivosPorCategoriaYProveedor(catId, provId)) {
            BigDecimal viejo = p.getPrecioVenta() != null ? p.getPrecioVenta() : BigDecimal.ZERO;
            out.add(new AjustePrecio(p, viejo, aplicarPorcentaje(viejo, pct)));
        }
        return out;
    }

    /**
     * El precio resultante, redondeado a los dos decimales con los que se guarda.
     *
     * El redondeo va acá y no en la base a propósito: es lo que hace que la vista
     * previa muestre el importe exacto que va a quedar, hasta el centavo.
     */
    private BigDecimal aplicarPorcentaje(BigDecimal precio, Double pct) {
        BigDecimal factor = BigDecimal.ONE.add(
            BigDecimal.valueOf(pct).divide(BigDecimal.valueOf(100)));
        return precio.multiply(factor).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Un ajuste porcentual no puede dejar los precios en cero ni negativos.
     *
     * −100% pone TODO en $0 y −200% en negativo, y hasta ahora nada lo impedía: la
     * pantalla solo verificaba que el texto se pudiera parsear como número. Un
     * precio en cero no es un descuento, es un producto regalado; uno negativo no
     * es nada. Si de verdad hay que liquidar algo a $0, se hace producto por
     * producto y a conciencia, no con un ajuste masivo.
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
     * Aplica un porcentaje sobre el precio de los productos que pasen el filtro.
     *
     * Deja en la auditoría los precios ANTERIORES de cada producto afectado
     * (columna {@code valores_anteriores}), que es lo único que permite deshacer
     * un ajuste mal tipeado sin recalcular a mano. Antes solo quedaba
     * "Ajuste 5.0%": ni qué productos, ni cuántos, ni desde qué valores.
     *
     * @return cuántos productos se modificaron
     * @throws SinPermisoException si el usuario no tiene el permiso PRODUCTOS_PRECIOS
     */
    public int updatePrecioMasivoPorcentaje(Integer catId, Integer provId, Double pct, Usuario usr)
            throws SQLException {
        if (!usuarioService.hasPermission(usr, Permisos.PRODUCTOS_PRECIOS)) {
            throw new SinPermisoException(Permisos.PRODUCTOS_PRECIOS,
                "No tiene permiso para actualizar precios.");
        }
        validarPorcentaje(pct);

        List<AjustePrecio> ajustes = previsualizarAjustePrecios(catId, provId, pct);
        if (ajustes.isEmpty()) return 0;

        java.util.Map<Integer, BigDecimal> nuevos = new java.util.LinkedHashMap<>();
        StringBuilder previos = new StringBuilder();
        for (AjustePrecio a : ajustes) {
            nuevos.put(a.producto.getId(), a.precioNuevo);
            if (previos.length() > 0) previos.append(';');
            previos.append(a.producto.getId()).append(':').append(a.precioViejo.toPlainString());
        }

        productoDAO.aplicarPrecios(nuevos);

        if (usr != null) {
            auditoriaService.registrarAccion(usr, "UPDATE_MASIVO", "productos",
                "Ajuste " + pct + "% sobre " + ajustes.size() + " producto(s)"
              + " | Categoria: " + (catId != null ? catId : "todas")
              + " | Proveedor: " + (provId != null ? provId : "todos"),
                previos.toString());
        }
        return ajustes.size();
    }
}