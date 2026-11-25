package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Producto;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;

// Lee y guarda los productos: datos, precios, stock y vencimientos.
// Ej: buscarActivosParaPOS("coca", 8) → [Coca 1.5L, Coca 500].
// Los cambios de stock de una venta o compra (restar, sumar) van junto con la venta o la compra:
// si algo falla, el stock vuelve a como estaba. Las reglas están en ProductoService.
// Camino: ProductoService, VentaService o CompraService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class ProductoDAO {

    // ─── Leer ───

    // Todos los productos (activos o no), por nombre.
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

    // ─── Guardar y borrar ───

    // Guarda el producto, junto con su movimiento de stock (todo junto o nada).
    // 1) Nuevo (sin id): lo crea.
    // 2) Existente: traba la fila y le copia los datos de la ficha (no la reemplaza entera).
    public Producto save(Producto producto, EntityManager em) {
        if (producto.getId() == null) return persistirNuevo(em, producto);
        Producto enBase = em.find(Producto.class, producto.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (enBase == null) throw new IllegalArgumentException("El producto ya no existe.");
        copiarFicha(producto, enBase, em);
        return enBase;
    }

    // Copia los datos de la ficha a la fila de la base. Categoría y proveedor, por su id.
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

    // Crea el producto ya mismo, así tiene su id para el movimiento de stock inicial.
    private Producto persistirNuevo(EntityManager em, Producto producto) {
        em.persist(producto);
        em.flush();
        return producto;
    }

    // Borra el producto y sus movimientos de alta y ajustes. Devuelve cuántos movimientos borró.
    // Solo se llama si nunca se vendió ni se compró (ver tieneHistorial). Si no existe, nada.
    public int delete(Integer id) throws SQLException {
        int[] movimientosBorrados = {0};
        BaseDeDatos.enTransaccion("Error al eliminar producto", em -> {
            // 1) Buscarlo.
            Producto producto = em.find(Producto.class, id);
            if (producto != null) {
                // 2) Primero sus movimientos (apuntan al producto), después el producto.
                movimientosBorrados[0] = em.createQuery("DELETE FROM MovimientoStock m WHERE m.producto.id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
                em.remove(producto);
            }
        });
        return movimientosBorrados[0];
    }

    // ─── Buscar ───

    // El producto con ese id, o null.
    public Producto findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById producto", em ->
            em.find(Producto.class, id));
    }

    // La búsqueda del Punto de Venta: productos ACTIVOS por nombre o código de barras, hasta "max".
    // Filtra la base, no la pantalla: así no se traba al escribir.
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

    // Los productos de una categoría (activos o no).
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

    // Los activos con stock en el mínimo o menos, del que menos tiene al que más.
    // Ojo: si el stock o el mínimo están vacíos, no aparece. Para contarlos se usa ProductoService.resumenStock().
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

    // Los activos que vencen entre hoy y 30 días. Los ya vencidos no entran.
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

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro con ese nombre (sin importar mayúsculas)? idExcluir = el que se edita.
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

    // ¿Ya hay otro con ese código de barras? (al escanear tiene que aparecer uno solo)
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

    // ¿Se vendió o se compró alguna vez? Si sí, no se borra: se da de baja.
    // El alta y los ajustes no cuentan: así un producto cargado por error se puede borrar.
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            // Mira ventas y después compras; corta en cuanto encuentra uno.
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

    // ─── Activar / dar de baja ───

    // Lo activa o lo da de baja, sin borrarlo (dado de baja no aparece en Ventas). Si no existe, nada.
    public void cambiarEstado(Integer productoId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado", em -> {
            Producto producto = em.find(Producto.class, productoId);
            if (producto != null) producto.setActivo(activar);
        });
    }

    // ─── Stock (dentro de una venta, compra o anulación) ───

    // Resta stock SIN revisar si alcanza (el administrador puede vender sin stock: queda negativo).
    // Ej: hay 1 y se venden 2 → queda -1.
    // La resta la hace la base, así no se pisa con otra venta que pasa a la vez.
    public void restarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad WHERE p.id = :id")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // Resta stock SOLO si alcanza. Devuelve 1 si restó, 0 si no alcanzaba (y la venta se cancela).
    // Ej: hay 2 y se piden 3 → 0, no cambia nada.
    // Revisar y restar es un solo paso: dos ventas a la vez no pueden llevarse el mismo stock.
    public int restarStockSiAlcanza(Integer productoId, int cantidad, EntityManager em) {
        return em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad " +
                "WHERE p.id = :id AND p.stockActual >= :cantidad")
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // Suma stock. Ej: se anula una venta de 2 helados → vuelven 2.
    public void sumarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual + :cant WHERE p.id = :id")
            .setParameter("cant", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // El stock de ahora (por ejemplo, para ver si quedó negativo). Vacío → 0.
    public int getStockActual(Integer productoId, EntityManager em) {
        Integer stock = em.createQuery(
                "SELECT p.stockActual FROM Producto p WHERE p.id = :id", Integer.class)
            .setParameter("id", productoId)
            .getSingleResult();
        return stock != null ? stock : 0;
    }

    // ─── Aumento masivo de precios ───

    // Los activos de una categoría y/o un proveedor (null = no filtrar por eso).
    // Son los productos del aumento masivo: la vista previa y el aumento usan esta misma lista, así
    // se cambia exactamente lo que se mostró.
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findActivosPorCategoriaYProveedor", em -> {
            // Se arma por partes: cada filtro agrega su condición (el valor va aparte, nunca pegado).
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

    // Escribe los precios nuevos, ya calculados. Ej: {Coca 500 → $1.650, Alfajor → $990}.
    // Se calculan antes (no en la base) para que la vista previa muestre exactamente lo que va a
    // quedar. Se guardan junto con Logs, que anota los precios viejos.
    public void aplicarPrecios(java.util.Map<Integer, java.math.BigDecimal> nuevosPrecios, EntityManager em) {
        for (java.util.Map.Entry<Integer, java.math.BigDecimal> e : nuevosPrecios.entrySet()) {
            em.createQuery("UPDATE Producto p SET p.precioVenta = :precio WHERE p.id = :id")
                .setParameter("precio", e.getValue())
                .setParameter("id", e.getKey())
                .executeUpdate();
        }
    }
}
