package com.kiosco.dao;

import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * MovimientoStockDAO — JPA puro.
 *
 * producto y usuario son EAGER; se traen con JOIN FETCH para que la pantalla de
 * movimientos pueda navegarlos tras cerrar el EntityManager. El alta de stock por
 * compra la hace CompraService con su propio em (persist directo); acá solo queda
 * el ajuste manual de stock y las consultas.
 */
public class MovimientoStockDAO {

    public List<MovimientoStock> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                "LEFT JOIN FETCH ms.producto LEFT JOIN FETCH ms.usuario " +
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll movimientos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    public List<MovimientoStock> findByFecha(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                "LEFT JOIN FETCH ms.producto LEFT JOIN FETCH ms.usuario " +
                "WHERE ms.fechaMovimiento BETWEEN :desde AND :hasta " +
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFecha movimientos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Variante que usa el EntityManager (y la transacción ya abierta) del caller, para
     * que el movimiento y el cambio de stock del producto sean atómicos. Mismo mapeo
     * que la versión de abajo: producto y usuario se re-vinculan por id (solo se
     * necesita el FK). No abre ni cierra transacción.
     */
    public MovimientoStock save(MovimientoStock mov, EntityManager em) {
        mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));
        mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));
        em.persist(mov);
        return mov;
    }

    /**
     * Persiste un movimiento de stock (ajuste manual) en su propia transacción JPA.
     * producto/usuario llegan como POJOs del caller: se re-vinculan a referencias
     * gestionadas por id (solo se necesita el FK). fecha_movimiento la pone la BD
     * (columna insertable=false).
     */
    public MovimientoStock save(MovimientoStock mov) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));
            mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));
            em.persist(mov);
            em.getTransaction().commit();
            return mov;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar movimiento de stock: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
