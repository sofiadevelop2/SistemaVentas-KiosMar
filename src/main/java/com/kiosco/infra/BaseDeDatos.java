package com.kiosco.infra;

import java.sql.SQLException;

import javax.persistence.EntityManager;

/**
 * Hace lo que se repite cada vez que se usa la base: abrir la conexión, (abrir la transacción),
 * hacer el trabajo, y cerrar. Los DAO solo escriben "el trabajo".
 *
 * Ejemplo de un DAO que lee:
 *   return BaseDeDatos.leer("Error al buscar categorías", em ->
 *       em.createQuery("SELECT c FROM Categoria c", Categoria.class).getResultList());
 * Ejemplo de un DAO que guarda:
 *   BaseDeDatos.enTransaccion("Error al guardar cliente", em -> em.persist(cliente));
 *
 * Lo que va después de "em ->" es una lambda: el trabajo que se le pasa al método. El método
 * abre la conexión, le pasa "em" a ese trabajo y después cierra. Así nunca queda una conexión
 * abierta por olvido. (A esto se lo llama patrón "execute-around".)
 */
public final class BaseDeDatos {

    /** Nadie crea objetos de esta clase: se usa directo, BaseDeDatos.leer(...). */
    private BaseDeDatos() {}

    /**
     * El "molde" de un trabajo que lee y devuelve algo. Es lo que se escribe como lambda:
     * em -> em.createQuery(...).getResultList().
     * <T> es el tipo de lo que devuelve (por ejemplo, una lista de clientes).
     */
    @FunctionalInterface
    public interface Consulta<T> {
        T con(EntityManager em) throws SQLException;
    }

    /** El "molde" de un trabajo que guarda y no devuelve nada. Ejemplo: em -> em.persist(cliente). */
    @FunctionalInterface
    public interface Trabajo {
        void con(EntityManager em) throws SQLException;
    }

    /**
     * Para leer. No abre transacción porque no cambia nada.
     * 1) Abre la conexión con la base (EntityManager).
     * 2) Hace la consulta y devuelve lo que encontró.
     * Si falla: avisa con un error que empieza con el texto que se le pasó
     *   (ejemplo: "Error al buscar clientes: ...").
     * Siempre: cierra la conexión, haya error o no.
     */
    public static <T> T leer(String errorAlLeer, Consulta<T> consulta) throws SQLException {
        // 1) Abrir la conexión.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) Hacer la consulta y devolver el resultado.
            return consulta.con(em);
        } catch (Exception e) {
            // Si falla: avisar con el texto que se pasó.
            throw new SQLException(errorAlLeer + ": " + e.getMessage(), e);
        } finally {
            // Siempre: cerrar.
            em.close();
        }
    }

    /**
     * Para guardar. Usa una transacción: se guarda todo junto o nada.
     * 1) Abre la conexión y la transacción.
     * 2) Hace el trabajo (guardar, modificar o borrar).
     * 3) Confirma (commit): recién ahí queda guardado.
     * Si falla: deshace todo (rollback) y avisa con el texto que se le pasó.
     * Siempre: cierra la conexión.
     */
    public static void enTransaccion(String errorAlGuardar, Trabajo trabajo) throws SQLException {
        // 1) Abrir la conexión y la transacción.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // 2) Hacer el trabajo.
            trabajo.con(em);
            // 3) Confirmar.
            em.getTransaction().commit();
        } catch (Exception e) {
            // Si falla: deshacer y avisar.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException(errorAlGuardar + ": " + e.getMessage(), e);
        } finally {
            // Siempre: cerrar.
            em.close();
        }
    }
}
