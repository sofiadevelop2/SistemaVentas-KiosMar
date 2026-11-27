package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;

// ESCRIBE y LEE la tabla de Logs (lo que se ve en la pantalla "Logs").
// Cada fila de Logs dice: QUIÉN hizo QUÉ, SOBRE QUÉ y CUÁNDO.
// Ej: rocio - anuló una venta - venta 124 - "Motivo: se equivocó de producto" - 23/11 18:40

// Quién lo usa: AuditoriaService (que decide QUÉ se anota).
// Este archivo solo sabe guardar y buscar filas; no decide nada.

public class AuditoriaDAO {

    // ANOTA una acción en Logs, sola (no depende de otra operación).
    // Ej: "rocio - inició sesión".
    // Si no se puede guardar, avisa con un error.

    public void insert(Integer usuarioId, String tablaAfectada, Integer registroId, String accion,
            String valoresAnteriores, String valoresNuevos, String ipAddress) throws SQLException {

        // Abre una conexión, guarda la fila (con el método de abajo) y cierra.
        BaseDeDatos.enTransaccion("Error al registrar auditoría", em -> insert(em, usuarioId, tablaAfectada, registroId,
                accion, valoresAnteriores, valoresNuevos, ipAddress));
    }

    // ANOTA una acción en Logs JUNTO con la operación que se está haciendo.
    // Ej: al anular la venta 124, se guarda la anulación y la fila de Logs a la vez.
    // Si la anulación falla, la fila de Logs tampoco queda (o las dos, o ninguna).

    public void insert(EntityManager em, Integer usuarioId, String tablaAfectada, Integer registroId,
            String accion, String valoresAnteriores, String valoresNuevos, String ipAddress) {

        // Se arma la fila con sus datos:
        Auditoria registro = new Auditoria();
        registro.setUsuario(em.getReference(Usuario.class, usuarioId)); // quién lo hizo
        registro.setTablaAfectada(tablaAfectada); // sobre qué tabla: "ventas"
        registro.setRegistroId(registroId != null ? registroId : 0); // ...cuál: la 124 (si no hay, 0)
        registro.setAccion(accion); // qué hizo: "ANULAR_VENTA"
        registro.setValoresAnteriores(valoresAnteriores); // cómo estaba antes
        registro.setValoresNuevos(valoresNuevos); // el detalle: "Motivo: ..."
        registro.setIpAddress(ipAddress); // desde qué computadora

        em.persist(registro); // guardar
    }

    // BUSCA las acciones entre dos fechas, para la pantalla Logs.
    public List<Auditoria> findByFecha(LocalDateTime desde, LocalDateTime hasta,
            String accion, Integer usuarioId, int max) throws SQLException {

        // Sin fechas no se busca: traería todo Logs de una vez.
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("El rango de fechas es obligatorio.");
        }
        return BaseDeDatos.leer("Error al listar auditoría", em -> {

            // Se arma la pregunta a la base, de a pedacitos:
            StringBuilder jpql = new StringBuilder(
                    "SELECT a FROM Auditoria a LEFT JOIN FETCH a.usuario u " + // trae con el nombre de quién lo hizo
                            "WHERE a.fechaAccion >= :desde AND a.fechaAccion < :hasta"); // solo entre esas fechas
            if (accion != null)
                jpql.append(" AND a.accion = :accion"); // si se eligió una acción, solo esa
            if (usuarioId != null)
                jpql.append(" AND u.id = :usuarioId"); // si se eligió un usuario, solo ese
            jpql.append(" ORDER BY a.fechaAccion DESC"); // la más nueva primero

            // Se completan los valores (:desde, :hasta...). Van aparte, nunca pegados al texto:
            // así nadie puede meter instrucciones raras escribiendo en el buscador.

            TypedQuery<Auditoria> consulta = em.createQuery(jpql.toString(), Auditoria.class)
                    .setParameter("desde", desde)
                    .setParameter("hasta", hasta);
            if (accion != null)
                consulta.setParameter("accion", accion);
            if (usuarioId != null)
                consulta.setParameter("usuarioId", usuarioId);

            // Se pregunta y se cortan las primeras "max" (por ejemplo, 500).
            return consulta.setMaxResults(max).getResultList();
        });
    }
}
