package com.kiosco.infra;

import java.sql.SQLException;

import javax.persistence.EntityManager;

/**
 * Acceso a la base sin repetir el "abrir, (transacción), cerrar" en cada DAO (patrón
 * execute-around: estos métodos hacen lo de alrededor y el DAO pone solo lo suyo).
 *
 * <pre>
 * return BaseDeDatos.leer("Error en findAll categorias", em -&gt;
 *     em.createQuery("SELECT c FROM Categoria c", Categoria.class).getResultList());
 *
 * BaseDeDatos.enTransaccion("Error al guardar cliente", em -&gt; em.persist(cliente));
 * </pre>
 */
public final class BaseDeDatos {

    private BaseDeDatos() {}

    /** Una consulta que usa el EntityManager que le prestan y devuelve un resultado. */
    @FunctionalInterface
    public interface Consulta<T> {
        T con(EntityManager em) throws SQLException;
    }

    /** Un trabajo que escribe en la base con el EntityManager que le prestan. */
    @FunctionalInterface
    public interface Trabajo {
        void con(EntityManager em) throws SQLException;
    }

    /**
     * Abre un EntityManager, hace la consulta y lo cierra siempre (devuelve la conexión al
     * pool aunque falle). Es solo lectura: no abre transacción.
     *
     * @param errorAlLeer comienzo del mensaje si falla, por ejemplo "Error al buscar clientes"
     * @throws SQLException si la consulta falla; el mensaje es {@code errorAlLeer: causa}
     */
    public static <T> T leer(String errorAlLeer, Consulta<T> consulta) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return consulta.con(em);
        } catch (Exception e) {
            throw new SQLException(errorAlLeer + ": " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Hace el trabajo dentro de una transacción: se guarda todo o nada. Si algo falla, deshace
     * lo hecho (rollback) y avisa; el EntityManager se cierra siempre.
     *
     * @param errorAlGuardar comienzo del mensaje si falla, por ejemplo "Error al guardar cliente"
     * @throws SQLException si el trabajo falla; el mensaje es {@code errorAlGuardar: causa}
     */
    public static void enTransaccion(String errorAlGuardar, Trabajo trabajo) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            trabajo.con(em);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException(errorAlGuardar + ": " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
