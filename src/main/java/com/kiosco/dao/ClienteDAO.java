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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de clientes (lo que se ve en la pantalla Clientes).
// Cada fila es un cliente: nombre, apellido, DNI, teléfono, email, dirección y si está activo.
// Ej: Ana Pérez · 30111222 · 11 5555-1234 · Activo
//
// Quién lo usa: ClienteService (que revisa permisos y reglas: DNI repetido, no borrar a quien debe...).
//
// PALABRAS QUE VAS A VER ACÁ
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - BaseDeDatos.enTransaccion(..., em -> { ... }): abre la conexión, hace lo de adentro y lo confirma; si algo falla, deshace todo.
// - em.getTransaction().begin() / commit() / rollback(): empezar / confirmar / deshacer los cambios.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.find(Clase, número): buscar una fila por su número (id). Si no está → null.
// - em.remove(x): borrar x de la base.
// - em.flush(): escribir en la base ahora mismo (así lo nuevo ya tiene su número).
// - em.getReference(Clase, número): usar algo solo por su número, sin leerlo entero.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getSingleResult(): hacer la pregunta y traer UN resultado (una suma, un conteo...).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - setMaxResults(n): traer como mucho n resultados.
// - executeUpdate(): hacer un cambio (UPDATE o DELETE) y devolver cuántas filas cambió.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - WHERE: "solo los que cumplen...".
// - LIKE :patron con "%": "que contenga el texto" (% = lo que sea).
// - COUNT(...): contar cuántos hay.
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - LOWER(...): pasar a minúsculas (para comparar sin importar mayúsculas).
// - DELETE FROM ...: borrar las filas que cumplen el WHERE.
// - List: una lista de cosas, en orden.
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public class ClienteDAO {

    // ─── Leer ───

    // Todos los clientes (activos o no), por apellido y nombre.
    public List<Cliente> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll clientes", em ->
            em.createQuery(
                "SELECT c FROM Cliente c ORDER BY c.apellido, c.nombre",  // todos, por apellido y nombre
                Cliente.class
            ).getResultList());
    }

    // El cliente con ese número, o null si no existe.
    public Cliente findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById cliente", em ->
            em.find(Cliente.class, id));
    }

    // Busca clientes mientras se escribe en el Punto de Venta.
    // Ej: "ana" → [Ana Pérez] · "juan perez" → [Juan Pérez] · "3011" → los de DNI con esos números.
    // Solo clientes ACTIVOS, como mucho "max".
    public List<Cliente> buscarActivosParaPOS(String texto, int max) throws SQLException {
        return BaseDeDatos.leer("Error en buscarActivosParaPOS clientes", em ->
            em.createQuery(
                "SELECT c FROM Cliente c " +  // traer clientes...
                "WHERE c.activo = true AND (" +  // ...activos, cuyo...
                "     c.nombre LIKE :patron " +  // ...nombre,
                "  OR c.apellido LIKE :patron " +  // ...o apellido,
                "  OR c.documento LIKE :patron " +  // ...o DNI,
                "  OR CONCAT(c.nombre, ' ', COALESCE(c.apellido, '')) LIKE :patron) " +  // ...o "nombre apellido" junto contenga el texto
                "ORDER BY c.apellido, c.nombre",
                Cliente.class
            )
            .setParameter("patron", "%" + texto.trim() + "%")  // "%" = "lo que sea": que lo contenga en cualquier parte
            .setMaxResults(max)  // como mucho "max" (los que entran en la lista)
            .getResultList());
    }

    // ─── Guardar y borrar ───

    // Guarda los cambios de un cliente que ya existe.
    public void save(Cliente cliente) throws SQLException {
        save(cliente, null);
    }

    // Guarda un cliente desde la pantalla.
    // 1) Nuevo (sin número): lo crea y le abre su cuenta para fiar (sin deuda y sin tope), las dos
    //    cosas juntas: nunca queda un cliente sin cuenta.
    // 2) Ya existía: le copia los datos que se editaron.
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
                cuenta.setLimiteCredito(BigDecimal.ZERO);  // tope $0 = sin tope
                cuenta.setSaldoDeuda(BigDecimal.ZERO);  // no debe nada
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

    // Borra al cliente (y su cuenta vacía). Devuelve si lo borró.
    // Solo se llama si no tiene ventas ni fiado (lo revisa ClienteService).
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

    // ¿Ya hay otro cliente con ese DNI? Ej: se carga 30111222 y ya lo tiene Ana → sí.
    // idExcluir = el que se está editando (null si es nuevo).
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

    // ¿Ya hay otro con el mismo nombre y apellido? (sin importar mayúsculas) Ej: "ana pérez" = "Ana Pérez".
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

    // ¿Debe algo? Si debe, no se puede dar de baja.
    public boolean tieneDeudaActiva(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneDeudaActiva", em -> {
            long cuentas = em.createQuery(
                "SELECT COUNT(c) FROM CuentaCorriente c WHERE c.cliente.id = :id AND c.saldoDeuda > 0", Long.class)  // ¿su cuenta debe más de $0?
                .setParameter("id", clienteId).getSingleResult();
            return cuentas > 0;
        });
    }

    // ¿Tiene historia (ventas o movimientos de fiado)? Si tiene, no se borra: se desactiva.
    public boolean tieneHistorial(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en tieneHistorial", em -> {
            long ventas = em.createQuery(
                "SELECT COUNT(v) FROM Venta v WHERE v.cliente.id = :id", Long.class)  // 1) ¿tiene ventas?
                .setParameter("id", clienteId).getSingleResult();
            if (ventas > 0) return true;

            long movimientos = em.createQuery(
                "SELECT COUNT(m) FROM CcMovimiento m WHERE m.cuentaCorriente.cliente.id = :id", Long.class)  // 2) ¿tiene movimientos de fiado?
                .setParameter("id", clienteId).getSingleResult();
            return movimientos > 0;
        });
    }
}
