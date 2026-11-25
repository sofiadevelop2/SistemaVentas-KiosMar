package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

// Lee y guarda Logs: quién hizo qué, sobre qué y cuándo.
// Ej: rocio · ANULAR_VENTA · ventas 124 · "Motivo: se equivocó de producto".
// Qué se anota y qué pasa si falla lo decide AuditoriaService.
// Camino: AuditoriaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class AuditoriaDAO {

    // ─── Guardar ───

    // Guarda una fila en Logs, en su propia transacción.
    // Guarda: quién, sobre qué tabla y fila, qué acción, cómo estaba antes, el detalle y desde dónde.
    public void insert(Integer usuarioId, String tablaAfectada, Integer registroId, String accion,
                       String valoresAnteriores, String valoresNuevos, String ipAddress) throws SQLException {
        BaseDeDatos.enTransaccion("Error al registrar auditoría", em ->
            insert(em, usuarioId, tablaAfectada, registroId, accion, valoresAnteriores, valoresNuevos, ipAddress));
    }

    // Lo mismo, pero junto con la operación que anota: se guardan las dos o ninguna.
    public void insert(EntityManager em, Integer usuarioId, String tablaAfectada, Integer registroId,
                       String accion, String valoresAnteriores, String valoresNuevos, String ipAddress) {
        Auditoria registro = new Auditoria();
        // Del usuario alcanza con el id.
        registro.setUsuario(em.getReference(Usuario.class, usuarioId));
        registro.setTablaAfectada(tablaAfectada);
        registro.setRegistroId(registroId != null ? registroId : 0); // sin fila → 0 (no puede quedar vacío)
        registro.setAccion(accion);
        registro.setValoresAnteriores(valoresAnteriores);
        registro.setValoresNuevos(valoresNuevos);
        registro.setIpAddress(ipAddress);
        // La fecha la pone la base.

        em.persist(registro);
    }

    // ─── Leer ───

    // Las filas de Logs entre dos momentos, como mucho "max".
    // Ej: findByFecha(1/11 0:00, 24/11 0:00, "ANULAR_VENTA", null, 500) → las anulaciones de noviembre.
    // - "desde" entra; "hasta" no (se pasa el comienzo del día siguiente).
    // - La acción y el usuario se filtran ANTES del máximo: así busca en todo el rango, no solo
    //   entre las últimas 500 filas.
    public List<Auditoria> findByFecha(LocalDateTime desde, LocalDateTime hasta,
                                       String accion, Integer usuarioId, int max) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("El rango de fechas es obligatorio.");
        }
        return BaseDeDatos.leer("Error al listar auditoría", em -> {
            StringBuilder jpql = new StringBuilder(
                "SELECT a FROM Auditoria a LEFT JOIN FETCH a.usuario u " +
                "WHERE a.fechaAccion >= :desde AND a.fechaAccion < :hasta");
            if (accion != null)    jpql.append(" AND a.accion = :accion");
            if (usuarioId != null) jpql.append(" AND u.id = :usuarioId");
            jpql.append(" ORDER BY a.fechaAccion DESC");

            TypedQuery<Auditoria> consulta = em.createQuery(jpql.toString(), Auditoria.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta);
            if (accion != null)    consulta.setParameter("accion", accion);
            if (usuarioId != null) consulta.setParameter("usuarioId", usuarioId);

            return consulta.setMaxResults(max).getResultList();
        });
    }
}
