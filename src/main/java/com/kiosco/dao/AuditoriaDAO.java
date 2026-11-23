package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

/**
 * Lee y escribe Logs (la tabla auditoria): quién hizo qué, sobre qué y cuándo.
 * Ejemplo: insert(3, "ventas", 124, "ANULAR_VENTA", null, "Motivo: ...", "localhost").
 * Las reglas (qué se anota y si un error corta la operación) están en AuditoriaService.
 */
public class AuditoriaDAO {

    /**
     * Guarda una fila en Logs, en su propia transacción.
     * Qué guarda: quién (usuarioId), sobre qué tabla y fila (registroId; null → 0), qué acción, cómo
     * estaba antes (valoresAnteriores), el detalle (valoresNuevos) y desde dónde (ipAddress).
     * Si falla, se deshace y lanza SQLException; el service decide si eso corta la operación.
     */
    public void insert(Integer usuarioId, String tablaAfectada, Integer registroId, String accion,
                       String valoresAnteriores, String valoresNuevos, String ipAddress) throws SQLException {
        BaseDeDatos.enTransaccion("Error al registrar auditoría", em ->
            insert(em, usuarioId, tablaAfectada, registroId, accion, valoresAnteriores, valoresNuevos, ipAddress));
    }

    /**
     * Lo mismo, pero dentro de la transacción de quien llama (no confirma): la fila de Logs se
     * guarda o se deshace junto con la operación que cuenta.
     */
    public void insert(EntityManager em, Integer usuarioId, String tablaAfectada, Integer registroId,
                       String accion, String valoresAnteriores, String valoresNuevos, String ipAddress) {
        Auditoria registro = new Auditoria();
        // Del usuario alcanza con el id (no se lee entero).
        registro.setUsuario(em.getReference(Usuario.class, usuarioId));
        registro.setTablaAfectada(tablaAfectada);
        registro.setRegistroId(registroId != null ? registroId : 0); // registro_id es NOT NULL
        registro.setAccion(accion);
        registro.setValoresAnteriores(valoresAnteriores);
        registro.setValoresNuevos(valoresNuevos);
        registro.setIpAddress(ipAddress);
        // La fecha la pone la base.

        em.persist(registro);
    }

    /**
     * Las filas de Logs entre dos momentos, y si se pide de una acción o un usuario, hasta "max".
     * Ejemplo: findByFecha(1/11 0:00, 24/11 0:00, "ANULAR_VENTA", null, 500).
     * - "desde" entra; "hasta" NO entra (se pasa el comienzo del día siguiente).
     * - La acción y el usuario se filtran en la base, antes del máximo: si se filtraran después,
     *   "buscar anulaciones" buscaría solo entre las últimas 500 filas, no en todo el rango.
     * - La fecha se compara directo con la columna, así la base usa su índice y es rápido.
     * - Trae el usuario en la misma consulta (LEFT: también las filas sin usuario).
     * Sin fechas → error.
     */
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
