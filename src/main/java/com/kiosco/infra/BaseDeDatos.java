package com.kiosco.infra;

import java.sql.SQLException;

import javax.persistence.EntityManager;

/**
 * Lecturas a la base sin repetir el "abrir, consultar, cerrar" en cada DAO (patrón
 * execute-around: este método hace lo de alrededor y el DAO pone solo la consulta).
 *
 * <pre>
 * return BaseDeDatos.leer("Error en findAll categorias", em -&gt;
 *     em.createQuery("SELECT c FROM Categoria c", Categoria.class).getResultList());
 * </pre>
 */
public final class BaseDeDatos {

    private BaseDeDatos() {}

    /** Una consulta que usa el EntityManager que le prestan y devuelve un resultado. */
    @FunctionalInterface
    public interface Consulta<T> {
        T con(EntityManager em) throws SQLException;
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
}
