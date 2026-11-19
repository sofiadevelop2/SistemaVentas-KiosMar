package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Producto;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los productos del
 * kiosco: datos, precios, stock y vencimientos. Es la pieza que usa ProductoService
 * (y, para descontar o devolver stock, también las ventas y compras) para leer y escribir
 * en la tabla de productos.
 *
 * - Usa JPA (Java Persistence API) con un EntityManager, la sesión de trabajo con la
 *   base. Los errores de JPA se envuelven en SQLException, así quien llama
 *   maneja un solo tipo de error de base de datos.
 * - Las lecturas y las escrituras sueltas abren su propio EntityManager, lo usan y lo
 *   cierran siempre en el finally.
 * - Los cambios de stock que forman parte de una operación mayor
 *   (restarStock, restarStockSiAlcanza, sumarStock) reciben
 *   el EntityManager de quien llama. Así quedan dentro de la misma transacción (grupo
 *   de operaciones que se confirman todas juntas o ninguna) que la venta o la compra:
 *   si algo falla, se hace rollback y el stock vuelve a como estaba.
 * - Las consultas traen categoría y proveedor con LEFT JOIN FETCH: son
 *   relaciones que se muestran en pantalla, y de esta forma están cargadas aunque el
 *   EntityManager ya se haya cerrado. Es LEFT JOIN para no perder productos sin
 *   categoría o sin proveedor.
 * - Los permisos y las validaciones de negocio están en el service, no acá.
 */
public class ProductoDAO {

    /** Todos los productos (activos o no), ordenados por nombre. */
    public List<Producto> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll productos", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "ORDER BY p.nombre",
                Producto.class
            ).getResultList());
    }

    /**
     * Guarda el producto con el EntityManager (y la transacción ya abierta) de quien llama.
     * Permite que guardar el producto y registrar su MovimientoStock ocurran en una sola
     * transacción: si el movimiento falla, el stock no queda cambiado.
     * No abre ni cierra transacción: eso lo hace quien llama.
     *
     * Sin id es un producto nuevo y se inserta (persist). Con id es una edición:
     * se lee la fila (bloqueada hasta el commit) y se le copian solo los datos de la ficha
     * (copiarFicha). No se usa em.merge: copiaría sobre la base el objeto de
     * la pantalla tal como estaba al abrirla.
     *
     * @param p producto a crear o actualizar
     * @param em EntityManager de quien llama, con la transacción abierta
     * @return el producto ya gestionado (con id asignado si era nuevo)
     */
    public Producto save(Producto producto, EntityManager em) {
        if (producto.getId() == null) return persistirNuevo(em, producto);
        Producto enBase = em.find(Producto.class, producto.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (enBase == null) throw new IllegalArgumentException("El producto ya no existe.");
        copiarFicha(producto, enBase, em);
        return enBase;
    }

    /**
     * Copia los datos que se editan en la ficha del producto sobre la fila gestionada.
     * Categoría y proveedor se toman por id (referencia), no como objetos de la pantalla.
     */
    private static void copiarFicha(Producto desde, Producto hacia, EntityManager em) {
        hacia.setCodigoBarras(desde.getCodigoBarras());
        hacia.setNombre(desde.getNombre());
        hacia.setDescripcion(desde.getDescripcion());
        hacia.setCategoria(desde.getCategoria() != null && desde.getCategoria().getId() != null
            ? em.getReference(com.kiosco.model.Categoria.class, desde.getCategoria().getId()) : null);
        hacia.setProveedor(desde.getProveedor() != null && desde.getProveedor().getId() != null
            ? em.getReference(com.kiosco.model.Proveedor.class, desde.getProveedor().getId()) : null);
        hacia.setPrecioCompra(desde.getPrecioCompra());
        hacia.setPrecioVenta(desde.getPrecioVenta());
        hacia.setStockActual(desde.getStockActual());
        hacia.setStockMinimo(desde.getStockMinimo());
        hacia.setStockMaximo(desde.getStockMaximo());
        hacia.setUnidadMedida(desde.getUnidadMedida());
        hacia.setFechaVencimiento(desde.getFechaVencimiento());
        hacia.setControlaStock(desde.getControlaStock());
        hacia.setControlaVencimiento(desde.getControlaVencimiento());
        hacia.setActivo(desde.isActivo());
    }

    /**
     * Inserta un producto nuevo. El flush fuerza el INSERT de inmediato, para que
     * la base asigne el id (clave autogenerada) y quien llama ya lo pueda usar, por ejemplo
     * para registrar el movimiento de stock inicial.
     */
    private Producto persistirNuevo(EntityManager em, Producto producto) {
        em.persist(producto);
        em.flush();
        return producto;
    }

    /**
     * Borrado físico del producto junto con sus movimientos de stock administrativos (el
     * "STOCK INICIAL" del alta y los "AJUSTE MANUAL" de una corrección), en una sola
     * transacción. Solo se llama para un producto sin ventas ni compras (lo verifica
     * tieneHistorial antes), así que esos son los únicos movimientos que puede tener.
     * Se borran primero porque movimientos_stock.producto_id tiene clave foránea hacia
     * productos. Si no existe un producto con ese id, no hace nada.
     *
     * @param id id del producto a eliminar
     * @return cuántos movimientos de stock se borraron con el producto
     * @throws SQLException si falla el borrado; antes se hace rollback y no se borra nada
     */
    public int delete(Integer id) throws SQLException {
        int[] movimientosBorrados = {0};
        BaseDeDatos.enTransaccion("Error al eliminar producto", em -> {
            Producto producto = em.find(Producto.class, id);
            if (producto != null) {
                movimientosBorrados[0] = em.createQuery("DELETE FROM MovimientoStock m WHERE m.producto.id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
                em.remove(producto);
            }
        });
        return movimientosBorrados[0];
    }

    /**
     * Busca un producto por id. No trae categoría ni proveedor por JOIN FETCH: usa
     * find, que devuelve la entidad tal como está mapeada.
     *
     * @return el producto, o null si no existe ese id.
     * @throws SQLException si falla la consulta
     */
    public Producto findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById producto", em ->
            em.find(Producto.class, id));
    }

    /**
     * Búsqueda del autocompletado del POS: productos ACTIVOS por nombre o código de
     * barras, ordenados por nombre y acotados a max filas por la base.
     *
     * Filtrar y limitar en la base evita traer la tabla entera y filtrarla en memoria con
     * cada tecla tipeada.
     *
     * Sin LOWER() sobre las columnas: la collation es utf8mb4_spanish_ci, o sea el LIKE
     * ya ignora mayúsculas, y envolver la columna en una función solo agrega trabajo.
     *
     * Rendimiento: el patrón '%texto%' empieza con comodín, así que MySQL igual recorre
     * la tabla (no puede usar el índice de nombre). Lo que se evita es traer, armar y
     * ordenar TODAS las filas del lado de Java, en el hilo de Swing (el EDT, el hilo
     * que dibuja la pantalla; si se lo ocupa, la ventana se "congela"). La base devuelve
     * como mucho max.
     *
     * @param texto texto tipeado; se recortan los espacios de los extremos
     * @param max cantidad máxima de filas a devolver
     * @throws SQLException si falla la consulta
     */
    public List<Producto> buscarActivosParaPOS(String texto, int max) throws SQLException {
        return BaseDeDatos.leer("Error en buscarActivosParaPOS productos", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true " +
                "AND (p.nombre LIKE :patron OR p.codigoBarras LIKE :patron) " +
                "ORDER BY p.nombre",
                Producto.class
            )
            .setParameter("patron", "%" + texto.trim() + "%")
            .setMaxResults(max)
            .getResultList());
    }

    /**
     * Productos de una categoría (activos o no). Sin orden explícito.
     *
     * @param categoriaId id de la categoría
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCategoria", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria c " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE c.id = :catId",
                Producto.class
            ).setParameter("catId", categoriaId).getResultList());
    }

    /**
     * Productos activos en o por debajo del mínimo, del más escaso al menos.
     *
     * Atención con los NULL: stock_actual y stock_minimo admiten NULL,
     * y en SQL x <= NULL no es falso sino NULL, o sea que un producto con
     * cualquiera de los dos en NULL desaparece de esta lista sin dejar rastro.
     * Por eso el resumen de ProductoService.resumenStock() no se calcula
     * con esta consulta sino recorriendo los productos, donde el NULL se puede
     * separar y contar aparte en vez de perderse.
     *
     * @return productos activos con stock actual menor o igual al mínimo, de menor a mayor stock
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findBajoStockMinimo() throws SQLException {
        return BaseDeDatos.leer("Error en findBajoStockMinimo", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true AND p.stockActual <= p.stockMinimo " +
                "ORDER BY p.stockActual ASC",
                Producto.class
            ).getResultList());
    }

    /**
     * Productos activos con control de vencimiento cuya fecha de vencimiento cae entre hoy
     * y dentro de 30 días (ambos extremos incluidos). Los ya vencidos (fecha anterior a
     * hoy) no entran en esta lista.
     *
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findPorVencer() throws SQLException {
        return BaseDeDatos.leer("Error en findPorVencer", em -> {
            LocalDate hoy = LocalDate.now();
            LocalDate limite = hoy.plusDays(30);
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE p.controlaVencimiento = true AND p.activo = true " +
                "AND p.fechaVencimiento BETWEEN :hoy AND :limite",
                Producto.class
            )
            .setParameter("hoy", hoy)
            .setParameter("limite", limite)
            .getResultList();
        });
    }

    /**
     * Indica si ya existe un producto con ese nombre, sin distinguir mayúsculas. El nombre
     * se compara sin espacios en los extremos. Lo usa el service para impedir dos
     * productos con el mismo nombre.
     *
     * @param nombre nombre a verificar
     * @param idExcluir id que NO cuenta como duplicado. Se pasa al EDITAR, para que el producto no choque consigo mismo; null al crear.
     * @return true si hay al menos otro producto con ese nombre
     * @throws SQLException si falla la consulta
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeNombre", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Producto p WHERE LOWER(p.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(p) FROM Producto p WHERE LOWER(p.nombre) = LOWER(:nombre) AND p.id <> :id";
            var consulta = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    /**
     * Indica si ya existe un producto con ese código de barras (comparación exacta, sin
     * espacios en los extremos). Lo usa el service para que cada código identifique a un
     * solo producto, ya que el lector del POS busca por ese código.
     *
     * @param barcode código de barras a verificar
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return true si hay al menos otro producto con ese código
     * @throws SQLException si falla la consulta
     */
    public boolean existeBarcode(String barcode, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeBarcode", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Producto p WHERE p.codigoBarras = :bc"
                : "SELECT COUNT(p) FROM Producto p WHERE p.codigoBarras = :bc AND p.id <> :id";
            var consulta = em.createQuery(jpql, Long.class).setParameter("bc", barcode.trim());
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    /**
     * Si el producto está vinculado a una transacción real: una línea de venta o de compra (las
     * devoluciones salen de una venta, así que también cuentan). Un producto vinculado no se
     * elimina, solo se desactiva, para no dejar tickets ni compras sin su producto.
     *
     * Los movimientos de stock administrativos ("STOCK INICIAL", "AJUSTE MANUAL") no vinculan:
     * así un producto cargado por error se puede eliminar aunque se haya creado con stock.
     * delete los borra con el producto y el service deja en la auditoría cuántos eran.
     * No se distingue por movimientos_stock.referencia_tipo porque esa columna puede
     * estar en NULL en filas que sí son ventas; las líneas de venta y compra no fallan.
     *
     * @param productoId id del producto
     * @return true si aparece en alguna venta o compra
     * @throws SQLException si falla la consulta
     */
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            // Se revisa cada entidad de líneas y se corta apenas se encuentra una. Los nombres
            // de entidad son fijos (no vienen del usuario), así que concatenarlos es seguro;
            // el id sí va como parámetro.
            for (String entidad : new String[]{"VentaDetalle", "CompraDetalle"}) {
                long lineas = em.createQuery(
                    "SELECT COUNT(d) FROM " + entidad + " d WHERE d.producto.id = :id", Long.class)
                    .setParameter("id", productoId)
                    .getSingleResult();
                if (lineas > 0) return true;
            }
            return false;
        });
    }

    /**
     * Activa o desactiva el producto (baja lógica: la fila se conserva y solo cambia el
     * indicador activo). Un producto inactivo deja de aparecer en la búsqueda del
     * POS pero mantiene su historial. Si no existe el id, no hace nada.
     *
     * @param productoId id del producto
     * @param activar true para activarlo, false para darlo de baja
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
    public void cambiarEstado(Integer productoId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado", em -> {
            Producto producto = em.find(Producto.class, productoId);
            if (producto != null) producto.setActivo(activar);
        });
    }

    /**
     * Resta stock dentro de la transacción del caller (bulk update JPQL).
     *
     * Sin guarda de stock mínimo a propósito: la usa el camino de administrador,
     * que puede vender en negativo adrede (ver VentaService.esAdmin). Para el
     * camino normal, que no puede vender en negativo, existe
     * restarStockSiAlcanza.
     *
     * La resta se hace en la base (stock_actual - cantidad) y no leyendo el
     * valor y guardándolo, para no pisar el cambio de otra venta que ocurra al mismo
     * tiempo. Al ser un UPDATE masivo no actualiza los objetos ya cargados en el
     * EntityManager; para ver el valor nuevo se usa getStockActual.
     *
     * @param productoId id del producto
     * @param cantidad unidades a restar
     * @param em EntityManager de quien llama, con la transacción abierta
     */
    public void restarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad WHERE p.id = :id")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * Resta stock SOLO si alcanza. La resta y el chequeo son una única operación
     * atómica en la base: dos ventas simultáneas del mismo producto no pueden
     * pasar ambas el chequeo, porque la base serializa el UPDATE fila por fila y
     * la segunda ve el stock que dejó la primera.
     *
     * Devuelve las filas afectadas: 0 si no alcanzaba (quien llama debe
     * abortar la venta), 1 si se aplicó.
     *
     * @param productoId id del producto
     * @param cantidad unidades a restar
     * @param em EntityManager de quien llama, con la transacción abierta
     * @return 1 si se descontó; 0 si el stock era menor a la cantidad (no se modificó nada)
     */
    public int restarStockSiAlcanza(Integer productoId, int cantidad, EntityManager em) {
        return em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad " +
                "WHERE p.id = :id AND p.stockActual >= :cantidad")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * Suma stock dentro de la transacción de quien llama (espejo de restarStock). Sirve,
     * por ejemplo, para devolver unidades al stock cuando VentaService anula una
     * venta o registra la devolución de un ítem. Es un UPDATE masivo: no actualiza objetos ya cargados en el
     * EntityManager.
     *
     * @param productoId id del producto
     * @param cantidad unidades a sumar
     * @param em EntityManager de quien llama, con la transacción abierta
     */
    public void sumarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual + :cant WHERE p.id = :id")
            .setParameter("cant", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * Lee el stock actual DENTRO de la transacción de quien llama, para
     * confirmar, después de un restarStock() sin guarda, si quedó negativo.
     * Como lo lee con una consulta (no desde objetos ya cargados), ve el valor que dejó
     * el UPDATE masivo.
     *
     * @param productoId id del producto
     * @param em EntityManager de quien llama
     * @return el stock actual; 0 si la columna está en NULL
     */
    public int getStockActual(Integer productoId, EntityManager em) {
        Integer stock = em.createQuery(
                "SELECT p.stockActual FROM Producto p WHERE p.id = :id", Integer.class)
            .setParameter("id", productoId)
            .getSingleResult();
        return stock != null ? stock : 0;
    }

    /**
     * Productos activos que caen bajo un filtro de categoría y/o proveedor.
     * Un id en null significa "no filtrar por eso".
     *
     * Es el MISMO conjunto que toca el ajuste masivo de precios: la vista previa
     * y la actualización usan este método (y no cada una su propia consulta)
     * para que la previa muestre exactamente los productos que se van a modificar.
     *
     * @param categoriaId id de la categoría, o null para no filtrar por categoría
     * @param proveedorId id del proveedor, o null para no filtrar por proveedor
     * @return productos activos que cumplen los filtros, ordenados por nombre
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findActivosPorCategoriaYProveedor", em -> {
            // La consulta se arma por partes: cada filtro informado agrega una condición
            // con parámetro (nunca se pega el valor dentro del texto de la consulta).
            StringBuilder jpql = new StringBuilder(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true");
            if (categoriaId != null) jpql.append(" AND p.categoria.id = :catId");
            if (proveedorId != null) jpql.append(" AND p.proveedor.id = :provId");
            jpql.append(" ORDER BY p.nombre");

            var consulta = em.createQuery(jpql.toString(), Producto.class);
            if (categoriaId != null) consulta.setParameter("catId", categoriaId);
            if (proveedorId != null) consulta.setParameter("provId", proveedorId);
            return consulta.getResultList();
        });
    }

    /**
     * Escribe los precios ya calculados, en UNA transacción.
     *
     * Los precios se calculan en Java y acá solo se escriben, en lugar de multiplicar
     * en la base con un UPDATE masivo, por dos razones:
     *
     * 1. La vista previa tiene que mostrar EXACTAMENTE lo que va a quedar. Si
     * multiplicara la base, el redondeo lo haría MySQL al guardar en
     * decimal(12,2) y la previa podría diferir en centavos de lo aplicado.
     * 2. Para poder deshacer hay que saber qué precio había antes, y eso exige leer
     * los productos igual; ya que se leen, se calculan en Java.
     *
     * Corre en la transacción de quien llama (no hace commit), para que los precios y la
     * auditoría con los precios anteriores se guarden juntos: todo o nada. Se usa
     * BigDecimal (decimal exacto) para los importes.
     *
     * @param nuevosPrecios id de producto → precio nuevo, ya redondeado
     * @param em la transacción abierta del ajuste
     */
    public void aplicarPrecios(java.util.Map<Integer, java.math.BigDecimal> nuevosPrecios, EntityManager em) {
        for (java.util.Map.Entry<Integer, java.math.BigDecimal> e : nuevosPrecios.entrySet()) {
            em.createQuery("UPDATE Producto p SET p.precioVenta = :precio WHERE p.id = :id")
                .setParameter("precio", e.getValue())
                .setParameter("id", e.getKey())
                .executeUpdate();
        }
    }
}
