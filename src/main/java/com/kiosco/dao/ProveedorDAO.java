package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Proveedor;

import java.sql.SQLException;
import java.util.List;


// Lee y guarda los proveedores.
// Ej: findByFiltro("sur") → [Distribuidora Sur].
// También responde preguntas para las reglas: ¿nombre o CUIT repetido?, ¿tiene compras o
// productos?, ¿se le debe plata? Las reglas están en ProveedorService.
// Camino: ProveedorService o CompraService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class ProveedorDAO {

    // ─── Leer ───

    // Todos los proveedores (activos o no), por nombre.
    public List<Proveedor> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll proveedores", em ->
            em.createQuery(
                "SELECT p FROM Proveedor p ORDER BY p.nombre", Proveedor.class
            ).getResultList());
    }

    // Los que tienen el texto en el nombre, CUIT, teléfono, email o dirección.
    // Ej: "376" → los que tienen ese número en el teléfono.
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
        return BaseDeDatos.leer("Error en findByFiltro proveedores", em -> {
            String patron = "%" + filtro + "%";
            return em.createQuery(
                "SELECT p FROM Proveedor p WHERE " +
                "p.nombre LIKE :patron OR p.cuit LIKE :patron OR p.telefono LIKE :patron " +
                "OR p.email LIKE :patron OR p.direccion LIKE :patron " +
                "ORDER BY p.nombre", Proveedor.class
            ).setParameter("patron", patron).getResultList();
        });
    }

    // El proveedor con ese id, o null.
    public Proveedor findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById proveedor", em ->
            em.find(Proveedor.class, id));
    }

    // ─── Guardar y borrar ───

    // Guarda el proveedor.
    // 1) Nuevo (sin id): lo crea.
    // 2) Existente: le copia los datos de la ficha a la fila de la base.
    // Los repetidos los revisa antes el service.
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

    // Lo borra. Que no tenga compras ni productos ya lo revisó el service. Si no existe, nada.
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, id);
            if (proveedor != null) em.remove(proveedor);
        });
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro con ese nombre (sin importar mayúsculas)? idExcluir = el que se edita.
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

    // ¿Ya hay otro con ese CUIT? Compara sin guiones: "20-12345678-6" = "20123456786".
    public boolean existeCUIT(String cuit, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeCUIT proveedor", em -> {
            String jpql = "SELECT COUNT(p) FROM Proveedor p WHERE FUNCTION('REPLACE', p.cuit, '-', '') = :cuit"
                + (idExcluir != null ? " AND p.id <> :id" : "");
            var consulta = em.createQuery(jpql, Long.class).setParameter("cuit", cuit.replace("-", ""));
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Tiene algo que no deja borrarlo? 1) Compras. 2) Productos que lo tienen como proveedor.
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

    // ¿Se le debe plata? (alguna compra no anulada con saldo, lo que muestra Cuentas a Pagar)
    public boolean tieneComprasPendientes(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneComprasPendientes proveedor", em ->
            em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id "
                + "AND c.saldoPendiente > 0 AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)
                .setParameter("id", proveedorId)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult() > 0);
    }

    // ─── Activar / dar de baja ───

    // Lo activa o desactiva, sin borrarlo (queda con sus compras). Si no existe, nada.
    public void cambiarEstado(Integer proveedorId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, proveedorId);
            if (proveedor != null) proveedor.setActivo(activar);
        });
    }
}
