package com.kiosco.dao;

import com.kiosco.model.Producto;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import javax.persistence.NoResultException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los productos del
 * kiosco: datos, precios, stock y vencimientos. Es la pieza que usa {@code ProductoService}
 * (y, para descontar o devolver stock, también las ventas y compras) para leer y escribir
 * en la tabla de productos.
 *
 * <ul>
 *   <li>Usa JPA (Java Persistence API) con un EntityManager, la sesión de trabajo con la
 *       base. Los errores de JPA se envuelven en {@code SQLException}, así quien llama
 *       maneja un solo tipo de error de base de datos.</li>
 *   <li>Las lecturas y las escrituras sueltas abren su propio EntityManager, lo usan y lo
 *       cierran siempre en el {@code finally}.</li>
 *   <li>Los cambios de stock que forman parte de una operación mayor
 *       ({@link #restarStock}, {@link #restarStockSiAlcanza}, {@link #sumarStock}) reciben
 *       el EntityManager de quien llama. Así quedan dentro de la misma transacción (grupo
 *       de operaciones que se confirman todas juntas o ninguna) que la venta o la compra:
 *       si algo falla, se hace rollback y el stock vuelve a como estaba.</li>
 *   <li>Las consultas traen categoría y proveedor con {@code LEFT JOIN FETCH}: son
 *       relaciones que se muestran en pantalla, y de esta forma están cargadas aunque el
 *       EntityManager ya se haya cerrado. Es LEFT JOIN para no perder productos sin
 *       categoría o sin proveedor.</li>
 *   <li>Los permisos y las validaciones de negocio están en el service, no acá.</li>
 * </ul>
 */
public class ProductoDAO {

    /** Todos los productos (activos o no), ordenados por nombre. */
    public List<Producto> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "ORDER BY p.nombre",
                Producto.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll productos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Guarda el producto con el EntityManager (y la transacción ya abierta) de quien llama.
     * Permite que guardar el producto y registrar su MovimientoStock ocurran en una sola
     * transacción: si el movimiento falla, el stock no queda cambiado.
     * No abre ni cierra transacción: eso lo hace quien llama.
     *
     * <p>Sin id es un producto nuevo y se inserta ({@code persist}). Con id es una edición:
     * se lee la fila (bloqueada hasta el commit) y se le copian solo los datos de la ficha
     * ({@link #copiarFicha}). No se usa {@code em.merge}: copiaría sobre la base el objeto de
     * la pantalla tal como estaba al abrirla.</p>
     *
     * @param p  producto a crear o actualizar
     * @param em EntityManager de quien llama, con la transacción abierta
     * @return el producto ya gestionado (con id asignado si era nuevo)
     */
    public Producto save(Producto p, EntityManager em) {
        if (p.getId() == null) return persistirNuevo(em, p);
        Producto enBase = em.find(Producto.class, p.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (enBase == null) throw new IllegalArgumentException("El producto ya no existe.");
        copiarFicha(p, enBase, em);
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
     * Crea o actualiza el producto en su propia transacción (abre, guarda, confirma). Sin
     * id lo inserta; con id actualiza la fila existente.
     *
     * @param p producto a guardar
     * @return el producto guardado; si era nuevo, ya tiene su id
     * @throws SQLException si falla el guardado; antes se hace rollback (se deshace la
     *                      transacción)
     */
    public Producto save(Producto p) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto resultado = save(p, em);
            em.getTransaction().commit();
            return resultado;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Inserta un producto nuevo. El {@code flush} fuerza el INSERT de inmediato, para que
     * la base asigne el id (clave autogenerada) y quien llama ya lo pueda usar, por ejemplo
     * para registrar el movimiento de stock inicial.
     */
    private Producto persistirNuevo(EntityManager em, Producto p) {
        em.persist(p);
        em.flush();
        return p;
    }

    /**
     * Borrado físico del producto y de sus movimientos de stock, en UNA
     * transacción.
     *
     * Los movimientos hay que borrarlos primero: movimientos_stock.producto_id
     * tiene FK (clave foránea: referencia obligatoria a otra tabla) con DELETE_RULE =
     * NO ACTION, así que la base rechaza el borrado del producto mientras queden filas
     * apuntándole. Solo se borran productos sin ventas ni compras (lo verifica
     * {@link #tieneHistorial}, que debe consultarse antes de llamar acá), o sea que
     * los movimientos que se borran son los administrativos: el STOCK INICIAL
     * del alta y los AJUSTE MANUAL de una corrección.
     *
     * Van juntos a propósito: en dos transacciones, si fallara la segunda, el
     * producto quedaría con su historial de stock huérfano.
     *
     * Si no existe un producto con ese id, no hace nada.
     *
     * @param id id del producto a eliminar
     * @throws SQLException si falla el borrado; antes se hace rollback y no se borra nada
     */
    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = em.find(Producto.class, id);
            if (p != null) {
                em.createQuery("DELETE FROM MovimientoStock m WHERE m.producto.id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
                em.remove(p);
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca un producto por id. No trae categoría ni proveedor por JOIN FETCH: usa
     * {@code find}, que devuelve la entidad tal como está mapeada.
     *
     * @return el producto, o null si no existe ese id.
     * @throws SQLException si falla la consulta
     */
    public Producto findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Producto.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Busca un producto por código de barras exacto. Es la búsqueda que dispara el lector
     * de código de barras en el punto de venta (POS).
     *
     * <p>{@code getSingleResult} lanza {@code NoResultException} cuando no hay coincidencia;
     * acá se captura y se devuelve {@code null}, porque "código no cargado" es un caso
     * normal del negocio y no un error.</p>
     *
     * @param codigo código de barras exacto
     * @return el producto con ese código de barras, o null si no hay ninguno. No lanza si no encuentra.
     * @throws SQLException si falla la consulta
     */
    public Producto findByCodigoBarras(String codigo) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE p.codigoBarras = :codigo",
                Producto.class
            ).setParameter("codigo", codigo).getSingleResult();
        } catch (NoResultException e) {
            return null;
        } catch (Exception e) {
            throw new SQLException("Error en findByCodigoBarras: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Productos cuyo nombre contiene el texto, sin distinguir mayúsculas, o cuyo código de
     * barras contiene el texto. Incluye activos e inactivos y no limita la cantidad de filas.
     *
     * @param busqueda texto a buscar en cualquier parte del nombre o del código
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findByNombre(String busqueda) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // Comodines % a ambos lados: "contiene". El nombre se compara en minúsculas;
            // el código de barras se compara tal cual, sin pasar a minúsculas.
            String patron = "%" + busqueda.toLowerCase() + "%";
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE LOWER(p.nombre) LIKE :patron OR p.codigoBarras LIKE :patronCodigo",
                Producto.class
            )
            .setParameter("patron", patron)
            .setParameter("patronCodigo", "%" + busqueda + "%")
            .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByNombre: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Búsqueda del autocompletado del POS: productos ACTIVOS por nombre o código de
     * barras, ordenados por nombre y acotados a {@code max} filas por la base.
     *
     * Se diferencia de findByNombre, que devuelve también los inactivos y sin límite, y
     * en el que se apoyan otras pantallas (VentaPresenter, ControlStockFrame,
     * QuickSearchFrame). Filtrar y limitar en la base evita traer la tabla entera y
     * filtrarla en memoria con cada tecla tipeada.
     *
     * Sin LOWER() sobre las columnas: la collation es utf8mb4_spanish_ci, o sea el LIKE
     * ya ignora mayúsculas, y envolver la columna en una función solo agrega trabajo.
     *
     * Rendimiento: el patrón '%texto%' empieza con comodín, así que MySQL igual recorre
     * la tabla (no puede usar el índice de nombre). Lo que se evita es traer, armar y
     * ordenar TODAS las filas del lado de Java, en el hilo de Swing (el EDT, el hilo
     * que dibuja la pantalla; si se lo ocupa, la ventana se "congela"). La base devuelve
     * como mucho {@code max}.
     *
     * @param texto texto tipeado; se recortan los espacios de los extremos
     * @param max   cantidad máxima de filas a devolver
     * @throws SQLException si falla la consulta
     */
    public List<Producto> buscarActivosParaPOS(String texto, int max) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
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
            .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en buscarActivosParaPOS productos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Productos de una categoría (activos o no). Sin orden explícito.
     *
     * @param categoriaId id de la categoría
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria c " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE c.id = :catId",
                Producto.class
            ).setParameter("catId", categoriaId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCategoria: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Productos activos en o por debajo del mínimo, del más escaso al menos.
     *
     * Atención con los NULL: {@code stock_actual} y {@code stock_minimo} admiten NULL,
     * y en SQL {@code x <= NULL} no es falso sino NULL, o sea que un producto con
     * cualquiera de los dos en NULL <b>desaparece de esta lista sin dejar rastro</b>.
     * Por eso el resumen de {@code ProductoService.resumenStock()} no se calcula
     * con esta consulta sino recorriendo los productos, donde el NULL se puede
     * separar y contar aparte en vez de perderse.
     *
     * @return productos activos con stock actual menor o igual al mínimo, de menor a mayor stock
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findBajoStockMinimo() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria " +
                "LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true AND p.stockActual <= p.stockMinimo " +
                "ORDER BY p.stockActual ASC",
                Producto.class
            ).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findBajoStockMinimo: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Productos activos con control de vencimiento cuya fecha de vencimiento cae entre hoy
     * y dentro de 30 días (ambos extremos incluidos). Los ya vencidos (fecha anterior a
     * hoy) no entran en esta lista.
     *
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findPorVencer() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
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
        } catch (Exception e) {
            throw new SQLException("Error en findPorVencer: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si ya existe un producto con ese nombre, sin distinguir mayúsculas. El nombre
     * se compara sin espacios en los extremos. Lo usa el service para impedir dos
     * productos con el mismo nombre.
     *
     * @param nombre    nombre a verificar
     * @param idExcluir id que NO cuenta como duplicado. Se pasa al EDITAR, para que el producto no choque consigo mismo; null al crear.
     * @return {@code true} si hay al menos otro producto con ese nombre
     * @throws SQLException si falla la consulta
     */
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Producto p WHERE LOWER(p.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(p) FROM Producto p WHERE LOWER(p.nombre) = LOWER(:nombre) AND p.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeNombre: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si ya existe un producto con ese código de barras (comparación exacta, sin
     * espacios en los extremos). Lo usa el service para que cada código identifique a un
     * solo producto, ya que el lector del POS busca por ese código.
     *
     * @param barcode   código de barras a verificar
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
     * @return {@code true} si hay al menos otro producto con ese código
     * @throws SQLException si falla la consulta
     */
    public boolean existeBarcode(String barcode, Integer idExcluir) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Producto p WHERE p.codigoBarras = :bc"
                : "SELECT COUNT(p) FROM Producto p WHERE p.codigoBarras = :bc AND p.id <> :id";
            var q = em.createQuery(jpql, Long.class).setParameter("bc", barcode.trim());
            if (idExcluir != null) q.setParameter("id", idExcluir);
            return q.getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeBarcode: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Si el producto participó de alguna transacción real: una venta o una compra.
     *
     * Mira las tablas TRANSACCIONALES (venta_detalles y compra_detalles), no
     * {@code movimientos_stock}, por dos motivos:
     *
     * 1. El alta de un producto con stock inicial genera un movimiento
     *    ("STOCK INICIAL"), así que un producto recién creado y nunca usado ya
     *    figuraría con historial y no se podría borrar. El movimiento de stock es un
     *    registro DERIVADO: existe porque alguien tocó un número, no porque haya
     *    habido una transacción con un cliente o un proveedor.
     * 2. compra_detalles tiene clave foránea hacia productos. Un producto dentro de
     *    una compra PENDIENTE (el stock recién impacta al recibirla) no tiene
     *    movimientos, y el borrado fallaría por la clave foránea.
     *
     * No se filtra por {@code movimientos_stock.referencia_tipo}: esa columna
     * puede estar en NULL en filas que SÍ son ventas reales, así que confiar en
     * ella permitiría borrar productos vendidos.
     *
     * venta_detalles y compra_detalles se consultan con SQL nativo.
     *
     * @param productoId id del producto
     * @return {@code true} si aparece en alguna línea de venta o de compra
     * @throws SQLException si falla la consulta
     */
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // Se revisa cada tabla de líneas y se corta apenas se encuentra una. Los nombres
            // de tabla son fijos (no vienen del usuario), así que concatenarlos es seguro;
            // el id sí va como parámetro.
            for (String tabla : new String[]{"venta_detalles", "compra_detalles"}) {
                Number count = (Number) em.createNativeQuery(
                    "SELECT COUNT(*) FROM " + tabla + " WHERE producto_id = ?")
                    .setParameter(1, productoId)
                    .getSingleResult();
                if (count != null && count.longValue() > 0) return true;
            }
            return false;
        } catch (Exception e) {
            throw new SQLException("Error en tieneHistorial: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Activa o desactiva el producto (baja lógica: la fila se conserva y solo cambia el
     * indicador {@code activo}). Un producto inactivo deja de aparecer en la búsqueda del
     * POS pero mantiene su historial. Si no existe el id, no hace nada.
     *
     * @param productoId id del producto
     * @param activar    {@code true} para activarlo, {@code false} para darlo de baja
     * @throws SQLException si falla el guardado; antes se hace rollback
     */
    public void cambiarEstado(Integer productoId, boolean activar) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto p = em.find(Producto.class, productoId);
            if (p != null) p.setActivo(activar);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en cambiarEstado: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Resta stock dentro de la transacción del caller (bulk update JPQL).
     *
     * Sin guarda de stock mínimo a propósito: la usa el camino de administrador,
     * que puede vender en negativo adrede (ver VentaService.esAdmin). Para el
     * camino normal, que no puede vender en negativo, existe
     * {@link #restarStockSiAlcanza}.
     *
     * <p>La resta se hace en la base ({@code stock_actual - cantidad}) y no leyendo el
     * valor y guardándolo, para no pisar el cambio de otra venta que ocurra al mismo
     * tiempo. Al ser un UPDATE masivo no actualiza los objetos ya cargados en el
     * EntityManager; para ver el valor nuevo se usa {@link #getStockActual}.</p>
     *
     * @param productoId id del producto
     * @param cantidad   unidades a restar
     * @param em         EntityManager de quien llama, con la transacción abierta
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
     * @param cantidad   unidades a restar
     * @param em         EntityManager de quien llama, con la transacción abierta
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
     * por ejemplo, para devolver unidades al stock cuando {@code VentaService} anula una
     * venta o registra la devolución de un ítem. Es un UPDATE masivo: no actualiza objetos ya cargados en el
     * EntityManager.
     *
     * @param productoId id del producto
     * @param cantidad   unidades a sumar
     * @param em         EntityManager de quien llama, con la transacción abierta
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
     * @param em         EntityManager de quien llama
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
     * @param categoriaId id de la categoría, o {@code null} para no filtrar por categoría
     * @param proveedorId id del proveedor, o {@code null} para no filtrar por proveedor
     * @return productos activos que cumplen los filtros, ordenados por nombre
     * @throws SQLException si falla la consulta
     */
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // La consulta se arma por partes: cada filtro informado agrega una condición
            // con parámetro (nunca se pega el valor dentro del texto de la consulta).
            StringBuilder jpql = new StringBuilder(
                "SELECT p FROM Producto p " +
                "LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true");
            if (categoriaId != null) jpql.append(" AND p.categoria.id = :catId");
            if (proveedorId != null) jpql.append(" AND p.proveedor.id = :provId");
            jpql.append(" ORDER BY p.nombre");

            var q = em.createQuery(jpql.toString(), Producto.class);
            if (categoriaId != null) q.setParameter("catId", categoriaId);
            if (proveedorId != null) q.setParameter("provId", proveedorId);
            return q.getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findActivosPorCategoriaYProveedor: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Escribe los precios ya calculados, en UNA transacción.
     *
     * Los precios se calculan en Java y acá solo se escriben, en lugar de multiplicar
     * en la base con un UPDATE masivo, por dos razones:
     *
     *  1. La vista previa tiene que mostrar EXACTAMENTE lo que va a quedar. Si
     *     multiplicara la base, el redondeo lo haría MySQL al guardar en
     *     decimal(12,2) y la previa podría diferir en centavos de lo aplicado.
     *  2. Para poder deshacer hay que saber qué precio había antes, y eso exige leer
     *     los productos igual; ya que se leen, se calculan en Java.
     *
     * <p>Todo o nada: si falla algún producto, se hace rollback y ningún precio queda
     * cambiado. Se usa {@code BigDecimal} (decimal exacto) para los importes.</p>
     *
     * @param nuevosPrecios id de producto → precio nuevo, ya redondeado
     * @throws SQLException si falla la escritura; antes se hace rollback
     */
    public void aplicarPrecios(java.util.Map<Integer, java.math.BigDecimal> nuevosPrecios) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            for (java.util.Map.Entry<Integer, java.math.BigDecimal> e : nuevosPrecios.entrySet()) {
                em.createQuery("UPDATE Producto p SET p.precioVenta = :precio WHERE p.id = :id")
                    .setParameter("precio", e.getValue())
                    .setParameter("id", e.getKey())
                    .executeUpdate();
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en aplicarPrecios: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
