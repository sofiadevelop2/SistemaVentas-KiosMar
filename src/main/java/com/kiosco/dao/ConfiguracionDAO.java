package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Configuracion;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de la configuración del
 * sistema. Las opciones (por ejemplo, días de plazo del fiado o minutos de bloqueo por
 * inactividad) son filas de la entidad {@link Configuracion}: una clave, su valor como
 * texto y una descripción legible.
 *
 * <p>Lo usa {@code ConfiguracionService}, que es quien exige el permiso para modificar;
 * este DAO no controla permisos.</p>
 */
public class ConfiguracionDAO {

    /**
     * Valor guardado para una clave.
     *
     * @param clave nombre de la opción (por ejemplo {@code dias_plazo_fiado})
     * @return el valor tal como está en la base (texto), o {@code null} si la clave no existe.
     *         Decidir qué valor por defecto usar en ese caso es tarea del service
     */
    public String findValorByClave(String clave) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<String> valores = em.createQuery(
                "SELECT c.valor FROM Configuracion c WHERE c.clave = :clave", String.class)
                .setParameter("clave", clave)
                .getResultList();
            return valores.isEmpty() ? null : valores.get(0);
        } catch (Exception e) {
            throw new SQLException("Error al leer la configuración " + clave + ": " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Guarda el valor de una clave: si la opción ya existe le cambia el valor y, si no,
     * la crea. Todo dentro de una transacción propia.
     *
     * <p>La descripción solo se cambia si viene informada; con {@code null} se conserva la
     * que ya estaba guardada. Así se puede cambiar un valor sin reenviar su descripción.</p>
     *
     * @param clave       nombre de la opción; obligatorio
     * @param valor       nuevo valor, siempre como texto
     * @param descripcion texto explicativo de la opción; puede ser {@code null}
     * @throws IllegalArgumentException si la clave es nula o está en blanco
     * @throws SQLException             si falla la base; antes se deshace la transacción
     */
    public void upsert(String clave, String valor, String descripcion) throws SQLException {
        if (clave == null || clave.trim().isEmpty()) {
            throw new IllegalArgumentException("clave requerida");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            List<Configuracion> existentes = em.createQuery(
                "SELECT c FROM Configuracion c WHERE c.clave = :clave", Configuracion.class)
                .setParameter("clave", clave)
                .getResultList();
            if (existentes.isEmpty()) {
                em.persist(new Configuracion(clave, valor, descripcion));
            } else {
                Configuracion opcion = existentes.get(0);
                opcion.setValor(valor);
                if (descripcion != null) opcion.setDescripcion(descripcion);
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar la configuración " + clave + ": " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
