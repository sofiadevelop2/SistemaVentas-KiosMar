package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.CuentaCorriente;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.persistence.EntityManager;

// ESCRIBE y LEE las cuentas del fiado (lo que se ve en la pantalla Fiado).
// Cada cliente tiene una cuenta: cuánto debe hoy y hasta cuánto puede fiar (el tope).
// Ej: Ana Pérez → debe $3.000 · tope $10.000 (tope $0 = sin tope)
//
// Quién lo usa: CuentaCorrienteService y VentaService.
// Lo que debe solo lo cambia CuentaCorrienteService (y siempre deja un movimiento en CcMovimientoDAO).
public class CuentaCorrienteDAO {

    // ─── Dentro de la operación (venta o cobro) ───

    // La cuenta de un cliente, mientras se hace una venta o un cobro. Ojo: recibe el número del CLIENTE.
    // Ej: findByClienteId(Ana) → debe $3.000. Si no tiene cuenta → null.
    public CuentaCorriente findByClienteId(Integer clienteId, EntityManager em) {
        List<CuentaCorriente> result = em.createQuery(
                "SELECT cc FROM CuentaCorriente cc " +  // traer la cuenta...
                "JOIN FETCH cc.cliente c WHERE c.id = :clienteId",  // ...con su cliente, de ese cliente
                CuentaCorriente.class)
            .setParameter("clienteId", clienteId)
            .getResultList();
        return result.isEmpty() ? null : result.get(0);  // si no tiene → null
    }

    // ─── Leer ───

    // Lo mismo, cuando no hay otra operación en curso (abre y cierra su conexión).
    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        return BaseDeDatos.leer("Error en findByClienteId CC", em ->
            findByClienteId(clienteId, em));
    }

    // Todas las cuentas, por apellido (la lista de la pantalla Fiado).
    public List<CuentaCorriente> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll CC", em ->
            em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c ORDER BY c.apellido",  // todas, con su cliente, por apellido
                CuentaCorriente.class).getResultList());
    }

    // Las cuentas activas que deben algo. Ej: [Ana Pérez $3.000, Juan Gómez $1.200].
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        return BaseDeDatos.leer("Error en findConDeuda CC", em ->
            em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c " +  // traer cuentas con su cliente...
                "WHERE cc.saldoDeuda > 0 AND cc.activa = true",  // ...que deben algo y están activas
                CuentaCorriente.class).getResultList());
    }

    // ─── Guardar ───

    // Cambia hasta cuánto puede fiar un cliente. Ej: tope de Ana → $10.000. Si la cuenta no existe, nada.
    public void actualizarLimite(Integer ccId, BigDecimal nuevoLimite) throws SQLException {
        BaseDeDatos.enTransaccion("Error en actualizarLimite", em -> {
            CuentaCorriente cuenta = em.find(CuentaCorriente.class, ccId);  // buscar la cuenta
            if (cuenta != null) cuenta.setLimiteCredito(nuevoLimite);  // cambiarle el tope
        });
    }

}
