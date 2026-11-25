package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;

// Lee y guarda el historial de stock: qué producto cambió, cuánto, el stock antes y después,
// quién y cuándo. Explica por qué un producto tiene el stock que tiene.
// Ej: "Helado palito frutilla · ENTRADA 24 · 6 → 30 · Compra #7 · admin · 23/11 10:15".
// Camino: ProductoService (y las ventas y compras, junto con el stock) → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class MovimientoStockDAO {

    // ─── Leer ───

    // Los movimientos entre dos fechas (las dos incluidas), del más nuevo al más viejo.
    public List<MovimientoStock> findByFecha(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return BaseDeDatos.leer("Error en findByFecha movimientos", em ->
            em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +
                // Todo en una sola consulta (si no, eran 32 consultas para 242 movimientos).
                "LEFT JOIN FETCH ms.producto p LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +
                "LEFT JOIN FETCH ms.usuario u LEFT JOIN FETCH u.rol " +
                "WHERE ms.fechaMovimiento BETWEEN :desde AND :hasta " +
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList());
    }

    // ─── Guardar ───

    // Guarda el movimiento junto con el cambio de stock (todo junto o nada).
    // Del producto y el usuario alcanza con el id: no hace falta leerlos enteros.
    public MovimientoStock save(MovimientoStock mov, EntityManager em) {
        mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));
        mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));
        em.persist(mov);
        return mov;
    }

    // Guarda el movimiento solo, en su propia transacción. La fecha la pone la base.
    public MovimientoStock save(MovimientoStock mov) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar movimiento de stock", em -> save(mov, em));
        return mov;
    }
}
