package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * Lee y escribe el historial de stock: qué producto cambió, cuánto, el stock antes y después,
 * quién y cuándo. Explica por qué un producto tiene el stock que tiene.
 * Ejemplo: "Helado palito frutilla · ENTRADA 24 · 6 → 30 · Compra #7 · admin · 23/11 10:15".
 * Las consultas traen el producto y el usuario en la misma consulta (JOIN FETCH), para poder
 * mostrarlos después de cerrar la conexión.
 */
public class MovimientoStockDAO {

    /**
     * Los movimientos entre dos fechas (las dos incluidas), del más nuevo al más viejo.
     * Se filtra en la base, sin traer todo el historial.
     */
    public List<MovimientoStock> findByFecha(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return BaseDeDatos.leer("Error en findByFecha movimientos", em ->
            em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                // Se traen también la categoría, el proveedor y el rol: si no, se haría una consulta más por
                // cada producto y usuario (con 242 movimientos eran 32 consultas en vez de 1).
                "LEFT JOIN FETCH ms.producto p LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "LEFT JOIN FETCH ms.usuario u LEFT JOIN FETCH u.rol " +
                "WHERE ms.fechaMovimiento BETWEEN :desde AND :hasta " +
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList());
    }

    /**
     * Guarda el movimiento dentro de la transacción de quien llama (así va junto con el cambio de
     * stock). Del producto y el usuario alcanza con el id (getReference no va a la base).
     * No abre, confirma ni cierra nada: eso lo hace quien llama.
     */
    public MovimientoStock save(MovimientoStock mov, EntityManager em) {
        mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));
        mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));
        em.persist(mov);
        return mov;
    }

    /** Guarda el movimiento solo, en su propia transacción. La fecha la pone la base. */
    public MovimientoStock save(MovimientoStock mov) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar movimiento de stock", em -> save(mov, em));
        return mov;
    }
}
