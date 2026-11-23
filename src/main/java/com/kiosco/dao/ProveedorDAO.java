package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Proveedor;

import java.sql.SQLException;
import java.util.List;


/**
 * Lee y escribe la tabla proveedores.
 * Ejemplo: findByFiltro("norte") → [Distribuidora Norte].
 * También pregunta cosas para las reglas del service: ¿nombre o CUIT repetido?, ¿tiene compras o
 * productos?, ¿se le debe plata? Los permisos y las reglas están en ProveedorService, no acá.
 */
public class ProveedorDAO {

    /** Todos los proveedores (activos o no), por nombre. */
    public List<Proveedor> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll proveedores", em ->
            em.createQuery(
                "SELECT p FROM Proveedor p ORDER BY p.nombre", Proveedor.class
            ).getResultList());
    }

    /**
     * Los que tienen el texto en el nombre, CUIT, teléfono, email o dirección, por nombre.
     * Ejemplo: "376" → los que tienen ese número en el teléfono. El texto va como parámetro.
     */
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

    /** El proveedor con ese id, o null si no existe. */
    public Proveedor findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById proveedor", em ->
            em.find(Proveedor.class, id));
    }

    /**
     * Crea (sin id) o actualiza (con id) el proveedor, en su propia transacción.
     * 1) Nuevo: lo guarda y le pone su id.
     * 2) Existente: le copia solo los datos de la ficha a la fila de la base.
     * No revisa repetidos: eso lo hace el service con existeNombre y existeCUIT.
     */
    public void save(Proveedor proveedor) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar proveedor", em -> {
            if (proveedor.getId() == null) {
                em.persist(proveedor);
                em.flush();          // asigna el id generado al objeto recibido
            } else {
                // 2) Solo los datos de la ficha. No se usa em.merge(): copiaría el objeto de la pantalla tal
                //    como estaba al abrirla.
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

    /**
     * Borra al proveedor. Que no tenga compras ni productos lo revisa antes el service
     * (si los tuviera, la base no dejaría). Si no existe, no hace nada.
     */
    public void delete(Integer id) throws SQLException {
        BaseDeDatos.enTransaccion("Error al eliminar proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, id);
            if (proveedor != null) em.remove(proveedor);
        });
    }

    // ─── Preguntas para las reglas ───

    /**
     * ¿Ya hay otro con ese nombre (sin importar mayúsculas ni espacios)? idExcluir = el que se edita.
     */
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

    /**
     * ¿Ya hay otro con ese CUIT? Compara sin guiones: "20-12345678-6" = "20123456786".
     * idExcluir = el que se edita; null al crear.
     */
    public boolean existeCUIT(String cuit, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeCUIT proveedor", em -> {
            String jpql = "SELECT COUNT(p) FROM Proveedor p WHERE FUNCTION('REPLACE', p.cuit, '-', '') = :cuit"
                + (idExcluir != null ? " AND p.id <> :id" : "");
            var consulta = em.createQuery(jpql, Long.class).setParameter("cuit", cuit.replace("-", ""));
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    /**
     * ¿Tiene algo que no deja borrarlo? 1) Compras. 2) Productos asignados.
     * Hay que mirar las dos: lo normal es dar de alta al proveedor, cargar sus productos y comprarle
     * después; con productos y sin compras, la base tampoco dejaría borrarlo.
     */
    public boolean tieneHistorial(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial proveedor", em -> {
            // 1) Compras registradas a este proveedor.
            long compras = em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult();
            if (compras > 0) return true;

            // 2) Si no hay compras, productos que lo tienen asignado.
            return em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0;
        });
    }

    /** ¿Lo tiene asignado algún producto activo? */
    public boolean tieneProductosActivos(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneProductosActivos proveedor", em ->
            em.createQuery(
                "SELECT COUNT(p) FROM Producto p WHERE p.proveedor.id = :id AND p.activo = true", Long.class)
                .setParameter("id", proveedorId)
                .getSingleResult() > 0);
    }

    /**
     * ¿Se le debe plata? (alguna compra no cancelada con saldo mayor a 0, lo que muestra Cuentas a Pagar).
     */
    public boolean tieneComprasPendientes(Integer proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneComprasPendientes proveedor", em ->
            em.createQuery(
                "SELECT COUNT(c) FROM Compra c WHERE c.proveedor.id = :id "
                + "AND c.saldoPendiente > 0 AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)
                .setParameter("id", proveedorId)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult() > 0);
    }

    /**
     * Activa o desactiva al proveedor, sin borrarlo (queda con sus compras). Si no existe, no hace nada.
     */
    public void cambiarEstado(Integer proveedorId, boolean activar) throws SQLException {
        BaseDeDatos.enTransaccion("Error en cambiarEstado proveedor", em -> {
            Proveedor proveedor = em.find(Proveedor.class, proveedorId);
            if (proveedor != null) proveedor.setActivo(activar);
        });
    }
}
