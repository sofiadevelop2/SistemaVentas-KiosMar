package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Categoria;

import java.sql.SQLException;
import java.util.List;


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de categorías (lo que se ve en la pantalla Categorías).
// Cada fila es una categoría: nombre, descripción y si está activa.
// Ej: Bebidas · "Gaseosas y aguas" · Activa
//
// Quién lo usa: CategoriaService (que revisa permisos y reglas, como no repetir nombres).
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - BaseDeDatos.enTransaccion(..., em -> { ... }): abre la conexión, hace lo de adentro y lo confirma; si algo falla, deshace todo.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.remove(x): borrar x de la base.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - COUNT(...): contar cuántos hay.
// - SUM(...): sumar. Si no hay nada que sumar, la base devuelve null (por eso se cambia por $0).
// - GROUP BY: "agrupar por" (ej. una suma por cada turno).
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - LOWER(...): pasar a minúsculas (para comparar sin importar mayúsculas).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class CategoriaDAO {

    // ─── Leer ───

    // Todas las categorías, por nombre. Ej: [Bebidas, Golosinas, Helados].
    public List<Categoria> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll categorias", em ->
            em.createQuery(
                "SELECT c FROM Categoria c ORDER BY c.nombre", Categoria.class  // todas, por nombre
            ).getResultList());
    }

    // Busca categorías mientras se escribe en el buscador. Ej: "beb" → [Bebidas].
    public List<Categoria> findByFiltro(String texto) throws SQLException {
        return BaseDeDatos.leer("Error en findByFiltro categorias", em -> {
            String patron = "%" + texto + "%";  // "%" = "lo que sea": que contenga el texto en cualquier parte
            return em.createQuery(
                "SELECT c FROM Categoria c " +
                "WHERE c.nombre LIKE :patron OR c.descripcion LIKE :patron " +  // que el nombre o la descripción contengan el texto
                "ORDER BY c.nombre", Categoria.class
            ).setParameter("patron", patron).getResultList();
        });
    }

    // La categoría con ese número, o null si no existe.
    public Categoria findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById categoria", em ->
            em.find(Categoria.class, id));
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otra categoría con ese nombre? (sin importar mayúsculas)
    // Ej: se carga "bebidas" y ya existe "Bebidas" → sí → no deja repetir.
    // idExcluir = la que se está editando, para no compararse consigo misma (null si es nueva).
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeNombre categoria", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre)"  // nueva: contar las que se llaman igual (LOWER = en minúsculas)
                : "SELECT COUNT(c) FROM Categoria c WHERE LOWER(c.nombre) = LOWER(:nombre) AND c.id <> :id";  // editando: lo mismo, sin contarse a sí misma
            var consulta = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Tiene algún producto, activo o no? Si tiene, no se puede borrar (solo desactivar).
    public boolean tieneProductos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, false);
    }

    // ¿Tiene algún producto activo?
    public boolean tieneProductosActivos(Integer categoriaId) throws SQLException {
        return contarProductos(categoriaId, true);
    }

    // Cuántos productos tiene cada categoría, para la columna "Productos" de la pantalla.
    // Ej: Bebidas → 12 activos de 15 en total. Una sola pregunta para todas las categorías.
    public java.util.Map<Integer, int[]> contarProductosPorCategoria() throws SQLException {
        return BaseDeDatos.leer("Error en contarProductosPorCategoria", em -> {
            List<Object[]> filas = em.createQuery(
                "SELECT p.categoria.id, COUNT(p), SUM(CASE WHEN p.activo = true THEN 1 ELSE 0 END) " +  // por categoría: cuántos productos en total y cuántos activos...
                "FROM Producto p WHERE p.categoria IS NOT NULL GROUP BY p.categoria.id",  // ...agrupados por categoría (GROUP BY = "agrupar por")
                Object[].class).getResultList();

            java.util.Map<Integer, int[]> out = new java.util.HashMap<>();
            for (Object[] fila : filas) {
                int total   = ((Number) fila[1]).intValue();
                int activos = fila[2] != null ? ((Number) fila[2]).intValue() : 0;
                out.put((Integer) fila[0], new int[]{activos, total});
            }
            return out;
        });
    }

    // ¿Tiene productos? Con soloActivos, cuenta solo los activos.
    private boolean contarProductos(Integer categoriaId, boolean soloActivos) throws SQLException {
        return BaseDeDatos.leer("Error contando productos de categoria", em -> {
            String jpql = "SELECT COUNT(p) FROM Producto p WHERE p.categoria.id = :catId"  // contar los productos de esa categoría...
                + (soloActivos ? " AND p.activo = true" : "");  // ...y si se pide, solo los activos
            return em.createQuery(jpql, Long.class)
                     .setParameter("catId", categoriaId)
                     .getSingleResult() > 0;
        });
    }

    // ─── Guardar, borrar y dar de baja ───

    // Guarda una categoría desde la pantalla.
    // 1) Nueva (sin número): la crea.
    // 2) Ya existía: le copia los datos que se editaron (nombre, descripción, activa).
    public void save(Categoria categoria) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar categoria", em -> {
            if (categoria.getId() == null) {
                // 1) Nueva.
                em.persist(categoria);
                em.flush();  // ya tiene su número
            } else {
                // 2) Existente.
                Categoria enBase = em.find(Categoria.class, categoria.getId());
                if (enBase == null) throw new IllegalArgumentException("La categoría ya no existe.");
                enBase.setNombre(categoria.getNombre());
                enBase.setDescripcion(categoria.getDescripcion());
                enBase.setCodigoRapido(categoria.getCodigoRapido());
                enBase.setActiva(categoria.isActiva());
            }
        });
    }

    // La borra. (Que no tenga productos ya lo revisó CategoriaService.) Si no existe, nada.
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) em.remove(categoria);
        });
    }

    // La activa o desactiva, sin borrarla. Ej: desactivar "Helados" en invierno.
    public void cambiarEstado(Integer id, boolean activa) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado categoria", em -> {
            Categoria categoria = em.find(Categoria.class, id);
            if (categoria != null) categoria.setActiva(activa);
        });
    }
}
