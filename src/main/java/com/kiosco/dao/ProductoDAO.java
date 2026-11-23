package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Producto;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * Lee y escribe la tabla productos: datos, precios, stock y vencimientos.
 * Ejemplo: buscarActivosParaPOS("coca", 8) → [Coca 1.5L, Coca 500].
 *
 * - Leer y los cambios sueltos abren su propia conexión.
 * - Los cambios de stock de una venta o compra (restarStock, restarStockSiAlcanza, sumarStock)
 *   usan la conexión de quien llama: si algo falla, el stock vuelve a como estaba.
 * - Las consultas traen la categoría y el proveedor en la misma consulta (LEFT JOIN FETCH),
 *   para mostrarlos después de cerrar la conexión (LEFT: también los que no tienen).
 * - Los permisos y las reglas están en ProductoService.
 */
public class ProductoDAO {

    /** Todos los productos (activos o no), por nombre. */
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
     * Guarda el producto dentro de la transacción de quien llama (así va junto con su movimiento de
     * stock). No abre ni cierra nada.
     * 1) Nuevo: lo guarda y le pone su id.
     * 2) Existente: lee la fila (bloqueada) y le copia solo los datos de la ficha. No se usa
     *    em.merge: copiaría el producto tal como estaba cuando se abrió la pantalla.
     */
    public Producto save(Producto producto, EntityManager em) {
        if (producto.getId() == null) return persistirNuevo(em, producto);
        Producto enBase = em.find(Producto.class, producto.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (enBase == null) throw new IllegalArgumentException("El producto ya no existe.");
        copiarFicha(producto, enBase, em);
        return enBase;
    }

    /**
     * Copia los datos de la ficha sobre la fila de la base. La categoría y el proveedor se toman
     * por id, no como los objetos de la pantalla.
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
     * Guarda un producto nuevo ya mismo (flush), así tiene su id para el movimiento de stock inicial.
     */
    private Producto persistirNuevo(EntityManager em, Producto producto) {
        em.persist(producto);
        em.flush();
        return producto;
    }

    /**
     * Borra el producto y sus movimientos de alta y ajustes ("STOCK INICIAL", "AJUSTE MANUAL"), juntos.
     * Solo se llama si nunca se vendió ni se compró (tieneHistorial), así que no tiene otros.
     * Los movimientos van primero porque apuntan al producto. Devuelve cuántos movimientos borró.
     * Si no existe, no hace nada.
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

    /** El producto con ese id, o null si no existe. */
    public Producto findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById producto", em ->
            em.find(Producto.class, id));
    }

    /**
     * La búsqueda de la pantalla de ventas: productos ACTIVOS por nombre o código de barras, por
     * nombre, hasta "max". Se filtra y se corta en la base, no en memoria con cada tecla (la pantalla
     * se trabaría). No hace falta LOWER(): la base ya compara sin importar mayúsculas.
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

    /** Los productos de una categoría (activos o no). */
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
     * Los activos en el mínimo o por debajo, del que menos tiene al que más.
     * Ojo: si el stock o el mínimo están vacíos (NULL), el producto no aparece (en SQL, comparar con
     * NULL no da ni sí ni no). Por eso para CONTAR se usa ProductoService.resumenStock().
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

    /** Los activos que vencen entre hoy y dentro de 30 días. Los ya vencidos no entran. */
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
     * ¿Ya hay otro con ese nombre (sin importar mayúsculas)? idExcluir = el que se edita; null al crear.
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
     * ¿Ya hay otro con ese código de barras? (el lector de ventas tiene que encontrar uno solo).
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
     * ¿Se vendió o se compró alguna vez? (aparece en un renglón de venta o de compra).
     * Si sí, no se borra: se da de baja, para no dejar tickets ni compras sin su producto.
     * Los movimientos de alta y ajuste no cuentan: así un producto cargado por error se puede borrar.
     */
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            // Se mira cada tabla y se corta en cuanto aparece. Los nombres son fijos (no los escribe el
            // usuario); el id va como parámetro.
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
     * Activa o da de baja el producto, sin borrarlo. Dado de baja no aparece en ventas. Si no existe, no hace nada.
     */
    public void cambiarEstado(Integer productoId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado", em -> {
            Producto producto = em.find(Producto.class, productoId);
            if (producto != null) producto.setActivo(activar);
        });
    }

    /**
     * Resta stock, dentro de la transacción de quien llama, SIN revisar si alcanza.
     * Lo usa el administrador, que puede vender sin stock (queda negativo). Para los demás está
     * restarStockSiAlcanza.
     * La resta la hace la base (stock - cantidad), así no se pisa otra venta que pasa a la vez.
     */
    public void restarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad WHERE p.id = :id")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * Resta stock SOLO si alcanza. Devuelve 1 si restó, 0 si no alcanzaba (entonces la venta se corta).
     * Ejemplo: hay 2 y se piden 3 → 0, no cambia nada.
     * Revisar y restar es una sola operación en la base: dos ventas a la vez no pueden pasar las dos.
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
     * Suma stock, dentro de la transacción de quien llama. Lo contrario de restarStock.
     * Ejemplo: al anular una venta de 2 helados, vuelven 2.
     */
    public void sumarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual + :cant WHERE p.id = :id")
            .setParameter("cant", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    /**
     * El stock de ahora, leído dentro de la transacción (para ver si quedó negativo después de
     * restarStock). Vacío → 0.
     */
    public int getStockActual(Integer productoId, EntityManager em) {
        Integer stock = em.createQuery(
                "SELECT p.stockActual FROM Producto p WHERE p.id = :id", Integer.class)
            .setParameter("id", productoId)
            .getSingleResult();
        return stock != null ? stock : 0;
    }

    /**
     * Los activos de una categoría y/o un proveedor, por nombre (null = no filtrar por eso).
     * Son los productos del ajuste de precios: la vista previa y el ajuste usan esta misma consulta,
     * así la vista previa muestra exactamente los que se van a cambiar.
     */
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findActivosPorCategoriaYProveedor", em -> {
            // La consulta se arma por partes: cada filtro agrega su condición con parámetro (nunca se pega
            // el valor en el texto).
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
     * Escribe los precios nuevos, ya calculados, dentro de la transacción del ajuste.
     * Ejemplo: {12 → 1650, 13 → 990}.
     * ¿Por qué se calculan en Java y no con una multiplicación en la base?
     * 1) Para que la vista previa muestre exactamente lo que va a quedar (sin diferencias de centavos).
     * 2) Para poder deshacerlo hay que leer los precios viejos igual.
     * No confirma: los precios y Logs (con los precios viejos) se guardan juntos.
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
