package com.kiosco.dao;

import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DAO (Data Access Object: clase que concentra el acceso a la base de una tabla) de la
 * bitácora de auditoría: el registro de quién hizo qué y cuándo sobre los datos sensibles
 * del sistema (ventas, caja, ediciones). Sirve para poder reconstruir y justificar cambios
 * ante el dueño del negocio. Usa JPA (API estándar de Java para mapear tablas a objetos, con
 * Hibernate como implementación) y un EntityManager (la "sesión" con la base) por operación.
 * Declara {@code throws SQLException} para que {@code AuditoriaService} y la UI manejen
 * un único tipo de error de base.
 */
public class AuditoriaDAO {

    /**
     * Registra una fila de auditoría: quién (usuario), sobre qué tabla y registro, qué acción
     * y los valores antes/después. Corre en su propia transacción.
     *
     * Si falla, se deshace (rollback) y se lanza {@code SQLException}; el service decide si
     * ese fallo debe frenar la operación original.
     *
     * @param usuarioId         id del usuario que realizó la acción (obligatorio)
     * @param tablaAfectada     nombre de la tabla modificada
     * @param registroId        id de la fila afectada; si es null se guarda 0
     * @param accion            tipo de acción (por ejemplo ELIMINAR_CLIENTE o UPDATE_MASIVO)
     * @param valoresAnteriores estado previo del registro, en texto
     * @param valoresNuevos     estado posterior del registro, en texto
     * @param ipAddress         dirección IP o equipo desde el que se hizo
     */
    public void insert(Integer usuarioId, String tablaAfectada, Integer registroId, String accion,
                       String valoresAnteriores, String valoresNuevos, String ipAddress) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();

            Auditoria a = new Auditoria();
            // getReference setea el FK usuario_id sin cargar el Usuario completo
            a.setUsuario(em.getReference(Usuario.class, usuarioId));
            a.setTablaAfectada(tablaAfectada);
            a.setRegistroId(registroId != null ? registroId : 0); // registro_id es NOT NULL
            a.setAccion(accion);
            a.setValoresAnteriores(valoresAnteriores);
            a.setValoresNuevos(valoresNuevos);
            a.setIpAddress(ipAddress);
            // fecha_accion la estampa la BD (DEFAULT CURRENT_TIMESTAMP)

            em.persist(a);
            em.getTransaction().commit();
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al registrar auditoría: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Registros de auditoría de un rango de fechas, opcionalmente acotados por acción y
     * por usuario, con tope de filas.
     *
     * La tabla solo crece (cada venta, movimiento de caja o edición escribe una fila), por eso
     * siempre se consulta con rango y límite para que la pantalla de logs siga siendo usable.
     *
     * accion y usuarioId van al WHERE y no se filtran en memoria a propósito: si se
     * filtraran después del tope, "buscar por acción" significaría en silencio
     * "buscar entre las últimas {@code max} filas" en vez de "en todo el rango". El
     * texto libre se filtra en la UI, porque no es indexable de forma simple.
     *
     * La condición sobre fecha_accion es una comparación directa sobre la columna, sin
     * envolverla en ninguna función, para que pueda usar idx_auditoria_fecha. El límite
     * superior es EXCLUSIVO (mismo patrón que VentaDAO.findByFecha y
     * MovimientoStockDAO.findByFecha): quien llama pasa el inicio del día siguiente. Así
     * se evita el 23:59:59.999999999 que MySQL redondea al segundo siguiente.
     *
     * Usa LEFT JOIN FETCH del usuario para evitar el problema N+1 (una consulta extra por
     * fila) al llenar la tabla; es LEFT para no perder las acciones de sistema, sin usuario.
     *
     * @param desde     inicio del rango (inclusive); obligatorio
     * @param hasta     fin del rango (exclusivo); obligatorio
     * @param accion    null = todas
     * @param usuarioId null = todos
     * @param max       cantidad máxima de filas a devolver
     * @throws IllegalArgumentException si falta {@code desde} o {@code hasta}
     */
    public List<Auditoria> findByFecha(LocalDateTime desde, LocalDateTime hasta,
                                       String accion, Integer usuarioId, int max) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("El rango de fechas es obligatorio.");
        }
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            StringBuilder jpql = new StringBuilder(
                "SELECT a FROM Auditoria a LEFT JOIN FETCH a.usuario u " +
                "WHERE a.fechaAccion >= :desde AND a.fechaAccion < :hasta");
            if (accion != null)    jpql.append(" AND a.accion = :accion");
            if (usuarioId != null) jpql.append(" AND u.id = :usuarioId");
            jpql.append(" ORDER BY a.fechaAccion DESC");

            TypedQuery<Auditoria> q = em.createQuery(jpql.toString(), Auditoria.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta);
            if (accion != null)    q.setParameter("accion", accion);
            if (usuarioId != null) q.setParameter("usuarioId", usuarioId);

            return q.setMaxResults(max).getResultList();
        } catch (RuntimeException e) {
            throw new SQLException("Error al listar auditoría: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
