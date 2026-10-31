package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CuentaCorriente;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de las cuentas
 * corrientes. La CC es el "fiado": el kiosco le permite a un cliente llevarse mercadería
 * sin pagar en el momento, y la cuenta registra cuánto debe ({@code saldoDeuda}) y hasta
 * cuánto se le puede fiar ({@code limiteCredito}).
 *
 * <ul>
 *   <li>Usa JPA (Java Persistence API) con EntityManager, la sesión de trabajo con la
 *       base.</li>
 *   <li>Hay dos formas de uso. Las modificaciones que forman parte de una transacción
 *       mayor (una venta fiada o un cobro de deuda) reciben el EntityManager de quien
 *       llama, para que todo se confirme junto o se deshaga junto (rollback). Las
 *       lecturas y las escrituras sueltas abren su propio EntityManager y lo cierran al
 *       terminar.</li>
 *   <li>{@code saldoDeuda} de la cuenta es el dato de referencia. El saldo se cambia solo
 *       en {@code CuentaCorrienteService.aplicarMovimiento}, que mantiene
 *       {@code clientes.deuda_total} como una copia para que la ficha del cliente muestre lo
 *       mismo.</li>
 *   <li>Lo usan {@code CuentaCorrienteService} (altas, límites, bajas, cobros) y
 *       {@code VentaService} (ventas fiadas). Los permisos se controlan en esos services,
 *       no acá.</li>
 * </ul>
 */
public class CuentaCorrienteDAO {

    // ── Variantes que usan el EntityManager/transacción del caller ────────────

    /**
     * Cuenta corriente de un cliente, usando el EntityManager y la transacción de quien
     * llama (no abre ni cierra nada). El JOIN FETCH trae el cliente junto con la cuenta.
     *
     * @param clienteId id del cliente (no el de la cuenta)
     * @param em        EntityManager de quien llama
     * @return la cuenta, o {@code null} si el cliente no tiene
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

    // ── Lecturas (abren su propio EntityManager) ──────────────────────────────

    /**
     * Cuenta corriente de un cliente. Abre su propio EntityManager y lo cierra al
     * terminar; reutiliza la variante que recibe el EntityManager.
     *
     * @return la cuenta, o {@code null} si el cliente no tiene
     * @throws SQLException si falla la consulta
     */
    public CuentaCorriente findByClienteId(Integer clienteId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return findByClienteId(clienteId, em);
        } catch (Exception e) {
            throw new SQLException("Error en findByClienteId CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Todas las cuentas (activas o no) con su cliente, ordenadas por apellido del cliente.
     * Es el listado general de la pantalla de cuentas corrientes.
     *
     * @throws SQLException si falla la consulta
     */
    public List<CuentaCorriente> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c ORDER BY c.apellido",
                CuentaCorriente.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Cuentas activas que hoy deben plata (saldo de deuda mayor a cero), con su cliente.
     * Sirve para los listados de deudores.
     *
     * @throws SQLException si falla la consulta
     */
    public List<CuentaCorriente> findConDeuda() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c " +
                "WHERE cc.saldoDeuda > 0 AND cc.activa = true",
                CuentaCorriente.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findConDeuda CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // ── Escrituras sueltas (abren su propia transacción) ──────────────────────

    /**
     * Cambia solo el límite de crédito (hasta cuánto se le puede fiar al cliente), en su
     * propia transacción. Si no existe una cuenta con ese id no hace nada. La regla de
     * quién puede cambiarlo está en el service.
     *
     * @param ccId        id de la cuenta
     * @param nuevoLimite nuevo tope de crédito
     * @throws SQLException si falla el guardado; antes se hace rollback (se deshace la
     *                      transacción)
     */
    public void actualizarLimite(Integer ccId, BigDecimal nuevoLimite) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            CuentaCorriente cc = em.find(CuentaCorriente.class, ccId);
            if (cc != null) cc.setLimiteCredito(nuevoLimite);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en actualizarLimite: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

}
