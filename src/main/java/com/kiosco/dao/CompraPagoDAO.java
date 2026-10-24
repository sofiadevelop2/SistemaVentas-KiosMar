package com.kiosco.dao;

import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CompraPago;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de los pagos que el
 * kiosco hizo a un proveedor por una compra. Sirve para la parte de cuentas a pagar:
 * una compra puede saldarse en varios pagos parciales y acá se consulta ese historial.
 *
 * <ul>
 *   <li>Es de solo lectura; la consume {@code CuentaPagarService}.</li>
 *   <li>El alta y el borrado de pagos los hace {@code CuentaPagarService} con su propio
 *       EntityManager (la sesión JPA, el canal de trabajo con la base) y su
 *       transacción, porque cada alta o baja de un pago también modifica el saldo
 *       pendiente de la compra (y, si el pago fue en efectivo, genera un movimiento de
 *       caja). Todo eso debe confirmarse junto.</li>
 * </ul>
 */
public class CompraPagoDAO {

    /**
     * Devuelve los pagos de una compra, del más reciente al más antiguo.
     *
     * <p>El usuario que registró el pago se trae con LEFT JOIN FETCH en la misma
     * consulta, para poder mostrarlo con el EntityManager ya cerrado. Al ser LEFT JOIN,
     * ningún pago queda fuera de la lista por el hecho de traer al usuario.</p>
     *
     * @param compraId id de la compra cuyos pagos se piden
     * @return lista de pagos ordenada por fecha de pago descendente; vacía si no hay
     * @throws SQLException si falla la consulta (se envuelve cualquier error de JPA)
     */
    public List<CompraPago> findByCompra(Integer compraId) throws SQLException {
        // El EntityManager se abre por consulta y siempre se cierra en el finally.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT cp FROM CompraPago cp " +
                "LEFT JOIN FETCH cp.usuario " +
                "WHERE cp.compra.id = :compraId " +
                "ORDER BY cp.fechaPago DESC",
                CompraPago.class
            ).setParameter("compraId", compraId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCompra pagos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
