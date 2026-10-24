package com.kiosco.dao;

import com.kiosco.model.CompraDetalle;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de las líneas de una
 * compra a proveedor. Cada línea indica qué producto se compró, cuántas unidades y a
 * qué costo.
 *
 * <ul>
 *   <li>Es de solo lectura: alimenta la vista de detalle de una compra, que consulta
 *       {@code CompraService}.</li>
 *   <li>El alta de las líneas ocurre al registrar la compra y la maneja
 *       {@code CompraService} con su propio EntityManager (la sesión JPA, es decir,
 *       el canal de trabajo con la base), dentro de una transacción (un grupo de
 *       operaciones que se confirman todas juntas o ninguna). Ahí mismo se actualiza
 *       el stock del producto, por eso no se hace desde este DAO.</li>
 * </ul>
 */
public class CompraDetalleDAO {

    /**
     * Devuelve las líneas de una compra, en el orden en que se cargaron (por id).
     *
     * <p>El producto de cada línea es EAGER (se carga junto con la línea) y se trae con
     * JOIN FETCH en la misma consulta. Así la pantalla puede mostrar el nombre del
     * producto aunque el EntityManager ya esté cerrado y no haga una consulta extra por
     * cada línea.</p>
     *
     * @param compraId id de la compra cuyas líneas se piden
     * @return lista de detalles; vacía si la compra no tiene líneas
     * @throws SQLException si falla la consulta (se envuelve cualquier error de JPA)
     */
    public List<CompraDetalle> findByCompra(Integer compraId) throws SQLException {
        // El EntityManager se abre por consulta y siempre se cierra en el finally.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT d FROM CompraDetalle d " +
                "JOIN FETCH d.producto " +
                "WHERE d.compra.id = :compraId " +
                "ORDER BY d.id",
                CompraDetalle.class
            ).setParameter("compraId", compraId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCompra detalles: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
