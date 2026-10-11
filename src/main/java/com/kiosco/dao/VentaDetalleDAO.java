package com.kiosco.dao;

import com.kiosco.model.VentaDetalle;

import javax.persistence.EntityManager;

/**
 * DAO (Data Access Object, objeto de acceso a datos) de las líneas de una venta: cada
 * línea es un producto con su cantidad y su precio. Usa JPA (Java Persistence API).
 *
 * Los detalles se guardan dentro de la transacción de la venta
 * ({@code VentaService.procesarVentaCompleta}), justo después de la cabecera. Por eso el
 * método recibe el {@code EntityManager} (la sesión con la base) de quien llama en lugar
 * de abrir el suyo: si algo falla más adelante (stock insuficiente, error de caja), la
 * transacción entera se deshace (rollback) y no quedan líneas sueltas sin cabecera.
 */
public class VentaDetalleDAO {

    /**
     * Marca la línea para guardarla con el {@code EntityManager} de quien llama. El INSERT
     * real lo ejecuta Hibernate al confirmar la transacción de la venta (o antes, si hace
     * un {@code flush}). El detalle ya debe tener asignada su venta, que a esa altura tiene
     * {@code id} porque {@code VentaDAO.insert} hizo el {@code flush}.
     */
    public void insert(VentaDetalle detalle, EntityManager em) {
        em.persist(detalle);
    }
}
