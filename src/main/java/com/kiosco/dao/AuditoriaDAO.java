package com.kiosco.dao;

import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DAO de Auditoría migrado a JPA. Conserva las firmas del DAO JDBC original
 * (insert con parámetros primitivos, findAll) y el contrato throws SQLException
 * para no romper a AuditoriaService ni a sus callers (que cachean SQLException).
 */
public class AuditoriaDAO {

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
     * Reemplaza al findAll() sin argumentos que traía la tabla ENTERA. auditoria solo
     * crece —cada venta, cada movimiento de caja y cada edición escriben una fila— así
     * que sin rango ni límite la pantalla de logs se vuelve imposible de abrir con el
     * tiempo.
     *
     * accion y usuarioId van al WHERE y no se filtran en memoria a propósito: si se
     * filtraran después del tope, "buscar por acción" pasaría a significar en silencio
     * "buscar entre las últimas {@code max} filas" en vez de "en todo el rango". El
     * texto libre sí queda en la UI, porque no es indexable de forma simple.
     *
     * La condición sobre fecha_accion es una comparación directa sobre la columna, sin
     * envolverla en ninguna función, para que pueda usar idx_auditoria_fecha. El límite
     * superior es EXCLUSIVO (mismo patrón que VentaDAO.findByFecha y
     * MovimientoStockDAO.findByFecha): el caller pasa el inicio del día siguiente. Se
     * evita así el 23:59:59.999999999 que MySQL redondea al segundo siguiente.
     *
     * Se conserva el LEFT JOIN FETCH del usuario (evita el N+1 al pintar la tabla);
     * LEFT para no perder filas de acciones de sistema con usuario nulo.
     *
     * @param accion    null = todas
     * @param usuarioId null = todos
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
