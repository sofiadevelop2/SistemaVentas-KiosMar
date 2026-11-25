package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.MovimientoStock;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import javax.persistence.EntityManager;

// ESCRIBE y LEE el historial de stock (lo que se ve en Movimientos de Stock).
// Cada fila dice: qué producto, si entró o salió, cuánto, el stock antes y después, quién y cuándo.
// Ej: Helado palito frutilla · ENTRADA 24 · 6 → 30 · Compra #7 · admin · 23/11 10:15
// Sirve para explicar por qué un producto tiene el stock que tiene.
//
// Quién lo usa: ProductoService, y las ventas y compras (junto con el cambio de stock).
public class MovimientoStockDAO {

    // ─── Buscar ───

    // Los movimientos entre dos fechas, el más nuevo arriba. Ej: del 1/11 al 23/11.
    public List<MovimientoStock> findByFecha(LocalDateTime desde, LocalDateTime hasta) throws SQLException {
        return BaseDeDatos.leer("Error en findByFecha movimientos", em ->
            em.createQuery(
                "SELECT ms FROM MovimientoStock ms " +  // traer los movimientos...
                // Todo en una sola pregunta (si no, eran 32 preguntas para 242 movimientos).
                "LEFT JOIN FETCH ms.producto p LEFT JOIN FETCH p.categoria LEFT JOIN FETCH p.proveedor " +  // ...con el producto, su categoría y su proveedor
                "LEFT JOIN FETCH ms.usuario u LEFT JOIN FETCH u.rol " +  // ...y quién lo hizo
                "WHERE ms.fechaMovimiento BETWEEN :desde AND :hasta " +  // solo entre esas fechas
                "ORDER BY ms.fechaMovimiento DESC", MovimientoStock.class)  // el más nuevo primero
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList());
    }

    // ─── Guardar ───

    // Guarda un movimiento JUNTO con el cambio de stock (o los dos, o ninguno).
    // Ej: se venden 2 Coca → stock 10 → 8 y queda "SALIDA 2 · 10 → 8".
    public MovimientoStock save(MovimientoStock mov, EntityManager em) {
        mov.setProducto(em.getReference(Producto.class, mov.getProducto().getId()));  // del producto alcanza con su número
        mov.setUsuario(em.getReference(Usuario.class, mov.getUsuario().getId()));  // del usuario también
        em.persist(mov);
        return mov;
    }

    // Guarda un movimiento solo (sin otra operación). Ej: al dar de alta un producto con stock inicial.
    public MovimientoStock save(MovimientoStock mov) throws SQLException {
        BaseDeDatos.enTransaccion("Error al guardar movimiento de stock", em -> save(mov, em));
        return mov;
    }
}
