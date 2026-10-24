package com.kiosco.dao;

import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) del historial de
 * movimientos de stock. Cada movimiento deja asentado qué producto cambió de existencia,
 * cuánto, el stock antes y después, quién lo hizo y cuándo. Es la bitácora que permite
 * explicar por qué un producto tiene el stock que tiene.
 *
 * <ul>
 *   <li>Usa JPA (Java Persistence API) con un EntityManager, la sesión de trabajo con
 *       la base.</li>
 *   <li>{@code producto} y {@code usuario} son EAGER (se cargan junto con el movimiento).
 *       Las consultas los traen con JOIN FETCH en la misma sentencia, para que la pantalla
 *       de movimientos pueda mostrarlos aunque el EntityManager ya esté cerrado.</li>
 *   <li>Las consultas las usa {@code ProductoService} para la pantalla de movimientos.</li>
 *   <li>El ingreso de stock por compra lo registra {@code CompraService} con su propio
 *       EntityManager; este DAO guarda el movimiento de los ajustes manuales de stock y
 *       resuelve las consultas.</li>
 * </ul>
 */
public class MovimientoStockDAO {

    /**
     * Todos los movimientos de stock, del más reciente al más antiguo.
     * Usa LEFT JOIN FETCH para traer producto y usuario en la misma consulta sin descartar
     * movimientos cuyo dato relacionado falte.
     *
     * @throws SQLException si falla la consulta (se envuelve cualquier error de JPA)
     */
    public List<MovimientoStock> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                // También la categoría, el proveedor y el rol: son EAGER y, si no vienen en
                // esta misma consulta, Hibernate hace una consulta extra por cada producto y
                // usuario distinto (con 242 movimientos eran 32 consultas en vez de 1).
                "LEFT JOIN FETCH ms.producto p LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "LEFT JOIN FETCH ms.usuario u LEFT JOIN FETCH u.rol " +
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll movimientos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Movimientos de stock dentro del rango de fechas indicado, del más reciente al más
     * antiguo. Filtra en SQL (con {@code BETWEEN}, que incluye ambos extremos) para no
     * cargar todo el historial en memoria.
     *
     * @param desde fecha y hora inicial, inclusive
     * @param hasta fecha y hora final, inclusive
     * @throws SQLException si falla la consulta (se envuelve cualquier error de JPA)
     */
    public List<MovimientoStock> findByFecha(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                // También la categoría, el proveedor y el rol: son EAGER y, si no vienen en
                // esta misma consulta, Hibernate hace una consulta extra por cada producto y
                // usuario distinto (con 242 movimientos eran 32 consultas en vez de 1).
                "LEFT JOIN FETCH ms.producto p LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "LEFT JOIN FETCH ms.usuario u LEFT JOIN FETCH u.rol " +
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
     * Guarda el movimiento con el EntityManager (y la transacción ya abierta) de quien
     * llama, para que el movimiento y el cambio de stock del producto sean atómicos:
     * se confirman juntos o no se confirma ninguno. Lo usa {@code ProductoService} al
     * ajustar el stock.
     *
     * <p>Producto y usuario llegan como objetos sueltos; se reemplazan con
     * {@code getReference}, que arma una referencia gestionada solo con el id (sin
     * consultar la base) porque para insertar la fila alcanza con la clave foránea.
     * Este método no abre, confirma ni cierra la transacción: eso es responsabilidad de
     * quien llama.</p>
     *
     * @param mov movimiento a guardar, con producto y usuario con id informado
     * @param em  EntityManager de quien llama, con la transacción abierta
     * @return el mismo movimiento, ya persistido
     */
    public MovimientoStock save(MovimientoStock mov, EntityManager em) {
        mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));
        mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));
        em.persist(mov);
        return mov;
    }

    /**
     * Persiste un movimiento de stock (ajuste manual) en su propia transacción: abre,
     * guarda y confirma. Sirve cuando el movimiento se guarda solo, sin otros cambios
     * que deban ir en la misma transacción.
     *
     * <p>Producto y usuario llegan como objetos simples: se re-vinculan a referencias
     * gestionadas por id (solo se necesita la clave foránea). La fecha del movimiento
     * la pone la base: la columna {@code fecha_movimiento} está mapeada como no
     * insertable, así que lo que traiga el objeto en ese campo se ignora.</p>
     *
     * @param mov movimiento a guardar, con producto y usuario con id informado
     * @return el mismo movimiento, ya persistido
     * @throws SQLException si falla el guardado; antes se hace rollback (se deshace la
     *                      transacción)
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
