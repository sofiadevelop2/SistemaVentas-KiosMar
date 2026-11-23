package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CuentaCorriente;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

/**
 * Lee y escribe las cuentas corrientes (el fiado): cuánto debe cada cliente y su tope.
 * Ejemplo: findByClienteId(ana) → cuenta de Ana Pérez, debe $3.000, tope $10.000.
 * Lo que debe solo lo cambia CuentaCorrienteService.aplicarMovimiento. Los permisos los
 * revisan los services, no acá.
 */
public class CuentaCorrienteDAO {

    // ─── Con la conexión de quien llama ───

    /**
     * La cuenta de un cliente (con el cliente), usando la conexión de quien llama.
     * Recibe el id del cliente, no el de la cuenta. null si el cliente no tiene cuenta.
     */
    public CuentaCorriente findByClienteId(Integer clienteId, EntityManager em) {
        List<CuentaCorriente> result = em.createQuery(
                "SELECT cc FROM CuentaCorriente cc " +
                "JOIN FETCH cc.cliente c WHERE c.id = :clienteId",
                CuentaCorriente.class)
            .setParameter("clienteId", clienteId)
            .getResultList();
        return result.isEmpty() ? null : result.get(0);
    }

    // ─── Lecturas (con su propia conexión) ───

    /** Lo mismo, abriendo su propia conexión. null si el cliente no tiene cuenta. */
    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en findByClienteId CC", em ->
            findByClienteId(clienteId, em));
    }

    /**
     * Todas las cuentas con su cliente, por apellido (la lista de la pantalla Cuentas Corrientes).
     */
    public List<CuentaCorriente> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll CC", em ->
            em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c ORDER BY c.apellido",
                CuentaCorriente.class).getResultList());
    }

    /** Las cuentas activas que deben algo, con su cliente. Ejemplo: [Ana Pérez $3.000, ...]. */
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        return BaseDeDatos.leer("Error en findConDeuda CC", em ->
            em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c " +
                "WHERE cc.saldoDeuda > 0 AND cc.activa = true",
                CuentaCorriente.class).getResultList());
    }

    // ─── Guardar (con su propia transacción) ───

    /**
     * Cambia solo el tope de fiado de una cuenta. Ejemplo: actualizarLimite(3, 10000).
     * Si la cuenta no existe, no hace nada. Quién puede cambiarlo lo revisa el service.
     */
    public void actualizarLimite(Integer ccId, BigDecimal nuevoLimite) throws SQLException {
        BaseDeDatos.enTransaccion("Error en actualizarLimite", em -> {
            CuentaCorriente cuenta = em.find(CuentaCorriente.class, ccId);
            if (cuenta != null) cuenta.setLimiteCredito(nuevoLimite);
        });
    }

}
