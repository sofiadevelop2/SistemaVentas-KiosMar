package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Producto;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de productos (lo que se ve en la pantalla Productos).
// Cada fila es un producto: código de barras, nombre, categoría, proveedor, precios, stock,
// mínimo, vencimiento y si está activo.
// Ej: 7790895000997 · Coca 500 · Bebidas · Distribuidora Sur · $1.200 · stock 10 · mín 5
//
// Quién lo usa: ProductoService, y VentaService y CompraService para subir o bajar el stock.
// Cuando el stock cambia por una venta o compra, se hace JUNTO con ella: si algo falla, el
// stock vuelve a como estaba.
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - BaseDeDatos.enTransaccion(..., em -> { ... }): abre la conexión, hace lo de adentro y lo confirma; si algo falla, deshace todo.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.remove(x): borrar x de la base.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.getReference(Clase, número): usar algo solo por su número, sin leerlo entero.
// - PESSIMISTIC_WRITE: "trabar" la fila mientras se usa, para que nadie la cambie a la vez.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - setMaxResults(n): traer como mucho n resultados.
// - executeUpdate(): hacer un cambio (UPDATE o DELETE) y devolver cuántas filas cambió.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - JOIN FETCH: traer también lo relacionado (ej. el cliente de cada venta). LEFT = aunque no tenga.
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - COUNT(...): contar cuántos hay.
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - LOWER(...): pasar a minúsculas (para comparar sin importar mayúsculas).
// - BETWEEN :a AND :b: "entre a y b" (los dos incluidos).
// - UPDATE ... SET ...: cambiar un dato de las filas que cumplen el WHERE.
// - DELETE FROM ...: borrar las filas que cumplen el WHERE.
// - StringBuilder: armar un texto de a pedacitos (append = agregar al final).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ProductoDAO {

    // ─── Leer ───

    // Todos los productos (activos o no), por nombre.
    public List<Producto> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll productos", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria " +  // ...con su categoría...
                "LEFT JOIN FETCH p.proveedor " +  // ...y su proveedor
                "ORDER BY p.nombre",  // por nombre
                Producto.class
            ).getResultList());
    }

    // ─── Guardar y borrar ───

    // Guarda un producto desde la ficha, JUNTO con su movimiento de stock (o los dos, o ninguno).
    // 1) Nuevo (sin número): lo crea.
    // 2) Ya existía: lo "traba" (para que nadie lo cambie a la vez) y le copia los datos editados.
    public Producto save(Producto producto, EntityManager em) {
        if (producto.getId() == null) return persistirNuevo(em, producto);  // 1) nuevo
        Producto enBase = em.find(Producto.class, producto.getId(), javax.persistence.LockModeType.PESSIMISTIC_WRITE);  // 2) leer el de la base, trabado
        if (enBase == null) throw new IllegalArgumentException("El producto ya no existe.");
        copiarFicha(producto, enBase, em);  // copiarle los datos editados
        return enBase;
    }

    // Copia uno por uno los datos de la ficha al producto de la base (código, nombre, precios, stock...).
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

    // Crea el producto ya mismo, así tiene su número para anotar el stock inicial.
    private Producto persistirNuevo(EntityManager em, Producto producto) {
        em.persist(producto);
        em.flush();
        return producto;
    }

    // Borra un producto cargado por error, con sus movimientos de alta y ajustes. Devuelve cuántos
    // movimientos borró. Solo se llama si nunca se vendió ni se compró (ver tieneHistorial).
    public int delete(Integer id) throws SQLException {
        int[] movimientosBorrados = {0};
        BaseDeDatos.enTransaccion("Error al eliminar producto", em -> {
            // 1) Buscarlo.
            Producto producto = em.find(Producto.class, id);
            if (producto != null) {
                // 2) Primero sus movimientos (apuntan al producto), después el producto.
                movimientosBorrados[0] = em.createQuery("DELETE FROM MovimientoStock m WHERE m.producto.id = :id")  // borrar sus movimientos
                    .setParameter("id", id)
                    .executeUpdate();
                em.remove(producto);
            }
        });
        return movimientosBorrados[0];
    }

    // ─── Buscar ───

    // El producto con ese número, o null si no existe.
    public Producto findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById producto", em ->
            em.find(Producto.class, id));
    }

    // Busca productos mientras se escribe en el Punto de Venta (o se escanea el código).
    // Ej: "coca" → [Coca 1.5L, Coca 500] · "77908950" → por código de barras.
    // Solo ACTIVOS, como mucho "max".
    public List<Producto> buscarActivosParaPOS(String texto, int max) throws SQLException {
        return BaseDeDatos.leer("Error en buscarActivosParaPOS productos", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria " +  // ...con su categoría...
                "LEFT JOIN FETCH p.proveedor " +  // ...y su proveedor
                "WHERE p.activo = true " +  // solo activos...
                "AND (p.nombre LIKE :patron OR p.codigoBarras LIKE :patron) " +  // ...cuyo nombre o código contenga el texto
                "ORDER BY p.nombre",  // por nombre
                Producto.class
            )
            .setParameter("patron", "%" + texto.trim() + "%")  // "%" = "lo que sea": que lo contenga en cualquier parte
            .setMaxResults(max)  // como mucho "max"
            .getResultList());
    }

    // Los productos de una categoría (activos o no). Ej: Bebidas → [Coca 500, Agua 1L, ...].
    public List<Producto> findByCategoria(Integer categoriaId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCategoria", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria c " +  // ...con su categoría...
                "LEFT JOIN FETCH p.proveedor " +  // ...y su proveedor
                "WHERE c.id = :catId",  // solo los de esa categoría
                Producto.class
            ).setParameter("catId", categoriaId).getResultList());
    }

    // Los productos activos con poco stock (en el mínimo o menos), el que menos tiene primero.
    // Ej: Coca 500 · stock 2 · mín 5. (Botón "Stock bajo" de Productos.)
    public List<Producto> findBajoStockMinimo() throws SQLException {
        return BaseDeDatos.leer("Error en findBajoStockMinimo", em ->
            em.createQuery(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria " +  // ...con su categoría...
                "LEFT JOIN FETCH p.proveedor " +  // ...y su proveedor
                "WHERE p.activo = true AND p.stockActual <= p.stockMinimo " +  // activos con stock ≤ mínimo
                "ORDER BY p.stockActual ASC",  // el que menos tiene primero
                Producto.class
            ).getResultList());
    }

    // Los productos activos que vencen en los próximos 30 días (los ya vencidos no). Botón "Por vencer".
    public List<Producto> findPorVencer() throws SQLException {
        return BaseDeDatos.leer("Error en findPorVencer", em -> {
            LocalDate hoy = LocalDate.now();
            LocalDate limite = hoy.plusDays(30);
            return em.createQuery(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria " +  // ...con su categoría...
                "LEFT JOIN FETCH p.proveedor " +  // ...y su proveedor
                "WHERE p.controlaVencimiento = true AND p.activo = true " +  // activos que tienen vencimiento...
                "AND p.fechaVencimiento BETWEEN :hoy AND :limite",  // ...que vence entre hoy y dentro de 30 días
                Producto.class
            )
            .setParameter("hoy", hoy)
            .setParameter("limite", limite)
            .getResultList();
        });
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro producto con ese nombre? (sin importar mayúsculas) idExcluir = el que se edita.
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

    // ¿Ya hay otro con ese código de barras? Al escanear tiene que aparecer uno solo.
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

    // ¿Se vendió o se compró alguna vez? Si sí, no se borra: se da de baja (si no, los tickets
    // viejos quedarían sin su producto). El alta y los ajustes no cuentan.
    public boolean tieneHistorial(Integer productoId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            // Mira ventas y después compras; corta en cuanto encuentra uno.
            for (String entidad : new String[]{"VentaDetalle", "CompraDetalle"}) {
                long lineas = em.createQuery(
                    "SELECT COUNT(d) FROM " + entidad + " d WHERE d.producto.id = :id", Long.class)  // ¿aparece en algún renglón de venta / de compra?
                    .setParameter("id", productoId)
                    .getSingleResult();
                if (lineas > 0) return true;
            }
            return false;
        });
    }

    // ─── Activar / dar de baja ───

    // Lo activa o lo da de baja, sin borrarlo. Dado de baja no aparece al vender.
    public void cambiarEstado(Integer productoId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado", em -> {
            Producto producto = em.find(Producto.class, productoId);
            if (producto != null) producto.setActivo(activar);
        });
    }

    // ─── Stock (dentro de una venta, compra o anulación) ───

    // Baja el stock SIN revisar si alcanza. Solo para el administrador, que puede vender sin stock.
    // Ej: hay 1 y se venden 2 → queda -1.
    public void restarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad WHERE p.id = :id")  // stock = stock − cantidad (la resta la hace la base, así no se pisan dos ventas a la vez)
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // Baja el stock SOLO si alcanza. Devuelve 1 si lo bajó, 0 si no alcanzaba (y la venta se cancela).
    // Ej: hay 2 y se piden 3 → 0, el stock queda en 2.
    // Revisar y bajar es un solo paso: dos ventas a la vez no pueden llevarse el mismo stock.
    public int restarStockSiAlcanza(Integer productoId, int cantidad, EntityManager em) {
        return em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual - :cantidad " +  // stock = stock − cantidad...
                "WHERE p.id = :id AND p.stockActual >= :cantidad")  // ...solo si hay al menos esa cantidad
            .setParameter("cantidad", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // Sube el stock. Ej: se anula una venta de 2 helados → vuelven 2.
    public void sumarStock(Integer productoId, int cantidad, EntityManager em) {
        em.createQuery(
                "UPDATE Producto p SET p.stockActual = p.stockActual + :cant WHERE p.id = :id")  // stock = stock + cantidad
            .setParameter("cant", cantidad)
            .setParameter("id", productoId)
            .executeUpdate();
    }

    // El stock de ahora (por ejemplo, para avisar si quedó negativo). Si está vacío → 0.
    public int getStockActual(Integer productoId, EntityManager em) {
        Integer stock = em.createQuery(
                "SELECT p.stockActual FROM Producto p WHERE p.id = :id", Integer.class)
            .setParameter("id", productoId)
            .getSingleResult();
        return stock != null ? stock : 0;
    }

    // ─── Aumento masivo de precios ───

    // Los productos activos de una categoría y/o un proveedor, para el aumento masivo de precios.
    // Ej: Bebidas de Distribuidora Sur. null = no filtrar por eso.
    // La vista previa y el aumento usan esta misma lista: se cambia exactamente lo que se mostró.
    public List<Producto> findActivosPorCategoriaYProveedor(Integer categoriaId,
                                                            Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findActivosPorCategoriaYProveedor", em -> {
            // Se arma por partes: cada filtro agrega su condición (el valor va aparte, nunca pegado).
            StringBuilder jpql = new StringBuilder(
                "SELECT p FROM Producto p " +  // traer productos...
                "LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "WHERE p.activo = true");
            if (categoriaId != null) jpql.append(" AND p.categoria.id = :catId");  // si se eligió categoría, solo esa
            if (proveedorId != null) jpql.append(" AND p.proveedor.id = :provId");  // si se eligió proveedor, solo ese
            jpql.append(" ORDER BY p.nombre");

            var consulta = em.createQuery(jpql.toString(), Producto.class);
            if (categoriaId != null) consulta.setParameter("catId", categoriaId);
            if (proveedorId != null) consulta.setParameter("provId", proveedorId);
            return consulta.getResultList();
        });
    }

    // Escribe los precios nuevos, ya calculados. Ej: Coca 500 → $1.650 · Alfajor → $990.
    // Se calculan antes (no acá) para que la vista previa muestre exactamente lo que va a quedar.
    // Se guardan junto con Logs, que anota los precios viejos (para poder deshacerlo).
    public void aplicarPrecios(java.util.Map<Integer, java.math.BigDecimal> nuevosPrecios, EntityManager em) {
        for (java.util.Map.Entry<Integer, java.math.BigDecimal> e : nuevosPrecios.entrySet()) {
            em.createQuery("UPDATE Producto p SET p.precioVenta = :precio WHERE p.id = :id")  // cambiar el precio de ese producto
                .setParameter("precio", e.getValue())
                .setParameter("id", e.getKey())
                .executeUpdate();
        }
    }
}
