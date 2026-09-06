package com.kiosco.dao;

import com.kiosco.model.Producto;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import javax.persistence.NoResultException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * ProductoDAO — JPA puro.
 *
 * Las mutaciones de stock que participan de una transacción externa reciben el
 * EntityManager del caller (restarStock/sumarStock con EntityManager), de modo
 * que forman parte de la misma transacción JPA que la venta o la compra.
 */
public class ProductoDAO {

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
     * Variante que usa el EntityManager (y la transacción ya abierta) del caller.
     * Necesaria para que guardar el producto y registrar su MovimientoStock ocurran
     * en una sola transacción: si el movimiento falla, el stock no queda cambiado.
     * No abre ni cierra transacción — eso es responsabilidad del caller.
     */
    public Producto save(Producto p, EntityManager em) {
        return (p.getId() == null) ? persistirNuevo(em, p) : em.merge(p);
    }

    public Producto save(Producto p) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Producto resultado = (p.getId() == null) ? persistirNuevo(em, p) : em.merge(p);
            em.getTransaction().commit();
            return resultado;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar producto: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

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
     * tiene FK con DELETE_RULE = NO ACTION, así que la base rechaza el borrado
     * del producto mientras queden filas apuntándole. Acá solo llegan productos
     * sin ventas ni compras (lo garantiza {@link #tieneHistorial}), o sea que
     * los movimientos que se borran son los administrativos: el STOCK INICIAL
     * del alta y los AJUSTE MANUAL de una corrección.
     *
     * Van juntos a propósito: si se borraran en dos transacciones y fallara la
     * segunda, el producto quedaría con su historial de stock huérfano.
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
     * @return el producto, o null si no existe ese id.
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
     * @return el producto con ese codigo de barras, o null si no hay ninguno. No lanza si no encuentra.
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

    public List<Producto> findByNombre(String busqueda) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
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
     * Es un método aparte y no una variante de findByNombre porque no son lo mismo:
     * findByNombre devuelve también los inactivos y sin límite, y lo usan otros callers
     * (VentaPresenter, ControlStockFrame, QuickSearchFrame) que dependen de esa
     * semántica. Este reemplaza al findAll()+stream que hacía el Service, que traía la
     * tabla entera y la filtraba en memoria en cada tecla tipeada.
     *
     * Sin LOWER() sobre las columnas: la collation es utf8mb4_spanish_ci, o sea el LIKE
     * ya es case-insensitive, y envolver la columna en una función solo agrega trabajo.
     *
     * Nota honesta de rendimiento: el patrón '%texto%' empieza con comodín, así que
     * MySQL igual recorre la tabla — el índice de nombre no se puede usar. Lo que se
     * evita es traer, hidratar (con dos JOIN cada una) y ordenar TODAS las filas del
     * lado de Java, en el hilo de Swing. La base devuelve como mucho {@code max}.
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
     * Antes esto eran DOS métodos —findStockBajo y findBajoStockMinimo— con el
     * mismo WHERE y distinto ORDER BY. Dos consultas que responden la misma
     * pregunta son dos definiciones esperando a divergir la primera vez que
     * alguien ajuste una y no la otra.
     *
     * OJO con los NULL: {@code stock_actual} y {@code stock_minimo} admiten NULL,
     * y en SQL {@code x <= NULL} no es falso, es NULL — o sea que un producto con
     * cualquiera de los dos en NULL <b>desaparece de esta lista sin dejar rastro</b>.
     * Por eso el resumen de {@code ProductoService.resumenStock()} no se calcula
     * con esta query sino recorriendo los productos, donde el NULL se puede
     * separar y contar aparte en vez de perderse.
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
     * Duplicado de nombre, sin distinguir mayusculas.
     *
     * @param idExcluir id que NO cuenta como duplicado. Se pasa al EDITAR, para que el producto no choque consigo mismo; null al crear.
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
     * Duplicado de codigo de barras.
     *
     * @param idExcluir id que NO cuenta como duplicado, al editar; null al crear.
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
     * Mira las tablas TRANSACCIONALES, no {@code movimientos_stock}. Antes miraba
     * venta_detalles + movimientos_stock, y eso traía dos problemas:
     *
     * 1. El alta de un producto con stock inicial genera un movimiento
     *    ("STOCK INICIAL"), así que un producto recién creado y nunca usado ya
     *    daba true y no se podía borrar. El movimiento de stock es un registro
     *    DERIVADO: existe porque alguien tocó un número, no porque haya habido
     *    una transacción con un cliente o un proveedor.
     * 2. No miraba compra_detalles, que sí tiene FK hacia productos. Un producto
     *    dentro de una compra PENDIENTE (el stock recién impacta al recibirla) no
     *    tenía movimientos, pasaba el chequeo, y el borrado moría con un error de
     *    clave foránea en la cara del usuario.
     *
     * No se filtra por {@code movimientos_stock.referencia_tipo}: esa columna
     * está en NULL en filas viejas que SÍ son ventas reales, así que confiar en
     * ella dejaría borrar productos vendidos.
     *
     * venta_detalles y compra_detalles todavía no son entidades JPA, así que se
     * consultan con SQL nativo (evita depender de @Entity inexistentes).
     */
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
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
     */
    public void restarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad WHERE p.id = :id")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /** Variante JPA: suma stock dentro de la transacción del caller (espejo de restarStock). */
    public void sumarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual + :cant WHERE p.id = :id")
            .setParameter("cant", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * Productos activos que caen bajo un filtro de categoría y/o proveedor.
     * Un id en null significa "no filtrar por eso".
     *
     * Es el MISMO conjunto que toca el ajuste masivo de precios: la vista previa
     * y la actualización tienen que usar este método —y no cada una su propia
     * consulta— o la previa mostraría un universo y el UPDATE tocaría otro.
     */
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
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
     * Antes esto era un UPDATE masivo en JPQL que multiplicaba en la base
     * ({@code precioVenta * (1 + :pct/100)}). Se cambió por precios calculados en
     * Java por dos razones, y ninguna es de estilo:
     *
     *  1. La vista previa tiene que mostrar EXACTAMENTE lo que va a quedar. Con la
     *     multiplicación en la base, el redondeo lo hacía MySQL al guardar en
     *     decimal(12,2) y la previa podía diferir en centavos de lo aplicado.
     *  2. Para poder deshacer hay que saber qué había antes, y eso exige leer los
     *     productos igual. Ya que se leen, se calculan acá.
     *
     * @param nuevosPrecios id de producto → precio nuevo, ya redondeado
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
