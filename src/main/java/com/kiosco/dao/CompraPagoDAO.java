package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CompraPago;

import java.sql.SQLException;
import java.util.List;


// LEE los pagos que se le hicieron al proveedor por cada compra (se puede pagar en varias veces).
// Ej: compra 7 → 23/11 $10.000 en efectivo · 20/11 $5.000 por transferencia
//
// Quién lo usa: CuentaPagarService (Cuentas a Pagar).
// Solo lee: pagar lo hace CuentaPagarService, porque además baja la deuda y mueve la caja.
public class CompraPagoDAO {

    // Los pagos de una compra, del más nuevo al más viejo.
    public List<CompraPago> findByCompra(Integer compraId) throws SQLException {
        return BaseDeDatos.leer("Error en findByCompra pagos", em ->
            em.createQuery(
                "SELECT cp FROM CompraPago cp " +  // traer los pagos...
                "LEFT JOIN FETCH cp.usuario " +  // ...con quién los registró
                "WHERE cp.compra.id = :compraId " +  // solo los de esa compra
                "ORDER BY cp.fechaPago DESC",  // el más nuevo primero
                CompraPago.class
            ).setParameter("compraId", compraId).getResultList());
    }
}
