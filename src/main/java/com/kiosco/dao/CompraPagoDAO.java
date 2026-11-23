package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraPago;

import java.sql.SQLException;
import java.util.List;


/**
 * Lee los pagos que se le hicieron a un proveedor por una compra (una compra se puede pagar
 * en varias veces).
 * Ejemplo: findByCompra(7) → [23/11 $10.000 efectivo, 20/11 $5.000 transferencia].
 * Solo lee. Guardar y borrar pagos lo hace CuentaPagarService, porque eso cambia también lo que
 * se debe y la caja, y tiene que ir todo junto.
 */
public class CompraPagoDAO {

    /**
     * Los pagos de una compra, del más nuevo al más viejo.
     * Trae también quién lo registró, en la misma consulta (JOIN FETCH), para poder mostrarlo
     * después de cerrar la conexión.
     */
    public List<CompraPago> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra pagos", em ->
            em.createQuery(
                "SELECT cp FROM CompraPago cp " +
                "LEFT JOIN FETCH cp.usuario " +
                "WHERE cp.compra.id = :compraId " +
                "ORDER BY cp.fechaPago DESC",
                CompraPago.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
