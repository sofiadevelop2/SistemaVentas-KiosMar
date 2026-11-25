package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

// Lee y guarda los clientes.
// Ej: buscarActivosParaPOS("ana", 10) → [Ana Pérez].
// También responde preguntas para las reglas: ¿DNI repetido?, ¿debe plata?, ¿tiene historia?
// (un cliente con deuda o con historia no se puede borrar). Las reglas están en ClienteService.
// Camino: ClienteService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class ClienteDAO {

    // ─── Leer ───

    // Todos los clientes (activos o no), por apellido y nombre.
    public List<Cliente> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll clientes", em ->
            em.createQuery(
                "SELECT c FROM Cliente c ORDER BY c.apellido, c.nombre",
                Cliente.class
            ).getResultList());
    }

    // El cliente con ese id, o null.
    public Cliente findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById cliente", em ->
            em.find(Cliente.class, id));
    }

    // La búsqueda del Punto de Venta: clientes ACTIVOS por nombre, apellido o DNI, hasta "max".
    // Ej: "juan perez" encuentra a Juan Pérez (también compara contra "nombre apellido").
    public List<Cliente> buscarActivosParaPOS(String texto, int max) throws SQLException {
        return BaseDeDatos.leer("Error en buscarActivosParaPOS clientes", em ->
            em.createQuery(
                "SELECT c FROM Cliente c " +
                "WHERE c.activo = true AND (" +
                "     c.nombre LIKE :patron " +
                "  OR c.apellido LIKE :patron " +
                "  OR c.documento LIKE :patron " +
                "  OR CONCAT(c.nombre, ' ', COALESCE(c.apellido, '')) LIKE :patron) " +
                "ORDER BY c.apellido, c.nombre",
                Cliente.class
            )
            .setParameter("patron", "%" + texto.trim() + "%")
            .setMaxResults(max)
            .getResultList());
    }

    // ─── Guardar y borrar ───

    // Guarda los cambios de un cliente que ya existe.
    public void save(Cliente cliente) throws SQLException {
        save(cliente, null);
    }

    // Guarda el cliente.
    // 1) Nuevo (sin id): lo crea junto con su cuenta para fiar (sin deuda y sin tope). Van juntos:
    //    nunca queda un cliente sin cuenta.
    // 2) Existente: le copia los datos de la ficha a la fila de la base.
    // usuarioId = quién lo da de alta.
    public void save(Cliente cliente, Integer usuarioId) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar cliente", em -> {
            if (cliente.getId() == null) {
                // 1) Nuevo, con su cuenta.
                if (usuarioId == null)
                    throw new IllegalArgumentException("Falta el usuario que registra el cliente.");
                em.persist(cliente);
                em.flush(); // así ya tiene su id

                CuentaCorriente cuenta = new CuentaCorriente();
                cuenta.setCliente(cliente);
                cuenta.setUsuario(em.getReference(Usuario.class, usuarioId));
                cuenta.setLimiteCredito(BigDecimal.ZERO); // cero = sin tope
                cuenta.setSaldoDeuda(BigDecimal.ZERO);
                cuenta.setActiva(true);
                em.persist(cuenta);
            } else {
                // 2) Existente: solo los datos de la ficha (no la fecha de alta, por ejemplo).
                Cliente enBase = em.find(Cliente.class, cliente.getId());
                if (enBase == null) throw new IllegalArgumentException("El cliente ya no existe.");
                enBase.setNombre(cliente.getNombre());
                enBase.setApellido(cliente.getApellido());
                enBase.setDocumento(cliente.getDocumento());
                enBase.setTelefono(cliente.getTelefono());
                enBase.setEmail(cliente.getEmail());
                enBase.setDireccion(cliente.getDireccion());
                enBase.setActivo(cliente.isActivo());
            }
        });
    }

    // Borra al cliente y su cuenta vacía. Devuelve false si no existía.
    // Solo se llama si no tiene historia (lo revisa el service).
    public boolean delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 1) Buscarlo.
            em.getTransaction().begin();
            Cliente cliente = em.find(Cliente.class, id);
            if (cliente != null) {
                // 2) Primero su cuenta (está vacía); si quedara, no dejaría borrar al cliente.
                em.createQuery("DELETE FROM CuentaCorriente cc WHERE cc.cliente.id = :id")
                    .setParameter("id", id).executeUpdate();
                // 3) Después el cliente, y confirmar.
                em.remove(cliente);
                em.getTransaction().commit();
                return true;
            }
            em.getTransaction().rollback();
            return false;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar cliente: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // ─── Preguntas para las reglas ───

    // ¿Ya hay otro cliente con ese DNI? idExcluir = el que se edita (null al crear).
    public boolean existeDocumento(String documento, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeDocumento", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Cliente c WHERE c.documento = :doc"
                : "SELECT COUNT(c) FROM Cliente c WHERE c.documento = :doc AND c.id <> :id";
            var consulta = em.createQuery(jpql, Long.class).setParameter("doc", documento);
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Ya hay otro con el mismo nombre y apellido (sin importar mayúsculas)?
    public boolean existeNombreCompleto(String nombre, String apellido, Integer idExcluir) throws SQLException {
        return BaseDeDatos.leer("Error en existeNombreCompleto", em -> {
            String jpql = idExcluir == null
                ? "SELECT COUNT(c) FROM Cliente c " +
                  "WHERE LOWER(c.nombre) = LOWER(:nom) AND LOWER(c.apellido) = LOWER(:ape)"
                : "SELECT COUNT(c) FROM Cliente c " +
                  "WHERE LOWER(c.nombre) = LOWER(:nom) AND LOWER(c.apellido) = LOWER(:ape) " +
                  "AND c.id <> :id";
            var consulta = em.createQuery(jpql, Long.class)
                      .setParameter("nom", nombre)
                      .setParameter("ape", apellido);
            if (idExcluir != null) consulta.setParameter("id", idExcluir);
            return consulta.getSingleResult() > 0;
        });
    }

    // ¿Debe algo en su cuenta?
    public boolean tieneDeudaActiva(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneDeudaActiva", em -> {
            long cuentas = em.createQuery(
                "SELECT COUNT(c) FROM CuentaCorriente c WHERE c.cliente.id = :id AND c.saldoDeuda > 0", Long.class)
                .setParameter("id", clienteId).getSingleResult();
            return cuentas > 0;
        });
    }

    // ¿Tiene ventas o movimientos de fiado?
    public boolean tieneHistorial(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            long ventas = em.createQuery(
                "SELECT COUNT(v) FROM Venta v WHERE v.cliente.id = :id", Long.class)
                .setParameter("id", clienteId).getSingleResult();
            if (ventas > 0) return true;

            long movimientos = em.createQuery(
                "SELECT COUNT(m) FROM CcMovimiento m WHERE m.cuentaCorriente.cliente.id = :id", Long.class)
                .setParameter("id", clienteId).getSingleResult();
            return movimientos > 0;
        });
    }
}
