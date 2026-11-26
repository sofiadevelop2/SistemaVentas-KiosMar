package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Proveedor;

import java.sql.SQLException;
import java.util.List;


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de proveedores (lo que se ve en la pantalla Proveedores).
// Cada fila es un proveedor: nombre, CUIT, teléfono, email, dirección y si está activo.
// Ej: Distribuidora Sur · 20-12345678-6 · 11 4444-5555 · Activo
//
// Quién lo usa: ProveedorService y CompraService.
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
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - LOWER(...): pasar a minúsculas (para comparar sin importar mayúsculas).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ProveedorDAO {

    // ─── Leer ───

    // Todos los proveedores (activos o no), por nombre.
    public List<Proveedor> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll proveedores", em ->
            em.createQuery(
                "SELECT p FROM Proveedor p ORDER BY p.nombre", Proveedor.class
            ).getResultList());
    }

    // Busca proveedores mientras se escribe. Ej: "sur" → [Distribuidora Sur] · "376" → por teléfono.
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
        return BaseDeDatos.leer("Error en findByFiltro proveedores", em -> {
            String patron = "%" + filtro + "%";  // "%" = "lo que sea": que contenga el texto en cualquier parte
            return em.createQuery(
                "SELECT p FROM Proveedor p WHERE " +
                "p.nombre LIKE :patron OR p.cuit LIKE :patron OR p.telefono LIKE :patron " +  // en el nombre, CUIT, teléfono...
                "OR p.email LIKE :patron OR p.direccion LIKE :patron " +  // ...email o dirección
                "ORDER BY p.nombre", Proveedor.class
            ).setParameter("patron", patron).getResultList();
        });
    }

    // El proveedor con ese número, o null si no existe.
    public Proveedor findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById proveedor", em ->
            em.find(Proveedor.class, id));
    }

    // ─── Guardar y borrar ───

    // Guarda un proveedor desde la pantalla.
    // 1) Nuevo (sin número): lo crea.
    // 2) Ya existía: le copia los datos que se editaron.
    public void save(Proveedor proveedor) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar proveedor", em -> {
            if (proveedor.getId() == null) {
                // 1) Nuevo.
                em.persist(proveedor);
                em.flush();          // así ya tiene su id
            } else {
                // 2) Existente: solo los datos de la ficha.
                Proveedor enBase = em.find(Proveedor.class, proveedor.getId());
                if (enBase == null) throw new IllegalArgumentException("El proveedor ya no existe.");
                enBase.setNombre(proveedor.getNombre());
                enBase.setCuit(proveedor.getCuit());
                enBase.setTelefono(proveedor.getTelefono());
                enBase.setEmail(proveedor.getEmail());
                enBase.setDireccion(proveedor.getDireccion());
                enBase.setActivo(proveedor.isActivo());
            }
        });
    }

    // Lo borra. (Que no tenga compras ni productos ya lo revisó ProveedorService.)
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, id);
            if (proveedor != null) em.remove(proveedor);
        });
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro con ese nombre? (sin importar mayúsculas) idExcluir = el que se edita.
    public boolean existeNombre(String nombre, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeNombre proveedor", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre)"
                : "SELECT COUNT(p) FROM Proveedor p WHERE LOWER(p.nombre) = LOWER(:nombre) AND p.id <> :id";
            var consulta = em.createQuery(jpql, Long.class).setParameter("nombre", nombre.trim());
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Ya hay otro con ese CUIT? Compara sin guiones: "20-12345678-6" es lo mismo que "20123456786".
    public boolean existeCUIT(String cuit, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeCUIT proveedor", em -> {
            String jpql = "SELECT COUNT(p) FROM Proveedor p WHERE FUNCTION('REPLACE', p.cuit, '-', '') = :cuit"  // contar los que tienen ese CUIT, sacándole los guiones
                + (idExcluir != null ? " AND p.id <> :id" : "");
            var consulta = em.createQuery(jpql, Long.class).setParameter("cuit", cuit.replace("-", ""));
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Tiene algo que no deja borrarlo? 1) Compras. 2) Productos que lo tienen como proveedor.
    // Si tiene, no se borra: se desactiva.
    public boolean tieneHistorial(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial proveedor", em -> {
            // 1) Compras.
            long compras = em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult();
            if (compras > 0) return true;

            // 2) Productos.
            return em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        });
    }

    // ¿Algún producto activo lo tiene como proveedor?
    public boolean tieneProductosActivos(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneProductosActivos proveedor", em ->
            em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id AND p.activo = true", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0);
    }

    // ¿Se le debe plata? (alguna compra no anulada con saldo; lo que muestra Cuentas a Pagar)
    public boolean tieneComprasPendientes(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneComprasPendientes proveedor", em ->
            em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id "
                + "AND c.saldoPendiente > 0 AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)  // que se deba algo y no esté anulada
                .setParameter("id", proveedorId)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult() > 0);
    }

    // ─── Activar / dar de baja ───

    // Lo activa o desactiva, sin borrarlo (quedan sus compras). Si no existe, nada.
    public void cambiarEstado(Integer proveedorId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, proveedorId);
            if (proveedor != null) proveedor.setActivo(activar);
        });
    }
}
