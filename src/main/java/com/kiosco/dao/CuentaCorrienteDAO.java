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
     * Busca una cuenta por su id propio (no por el del cliente).
     *
     * @return la cuenta, o {@code null} si no existe ese id.
     * @throws SQLException si falla la consulta
     */
    public CuentaCorriente findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(CuentaCorriente.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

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
     * Busca cuentas activas por texto libre. Coincide si el filtro aparece en cualquier
     * parte del nombre, del apellido o del documento del cliente ({@code LIKE %filtro%}).
     * Las cuentas inactivas (bloqueadas) no se devuelven.
     *
     * @param filtro texto a buscar; se pasa como parámetro de la consulta (no se pega al
     *               SQL), así no se puede inyectar código malicioso
     * @throws SQLException si falla la consulta
     */
    public List<CuentaCorriente> findByCliente(String filtro) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            String patron = "%" + filtro + "%";
            return em.createQuery(
                "SELECT cc FROM CuentaCorriente cc JOIN FETCH cc.cliente c " +
                "WHERE (c.nombre LIKE :p OR c.apellido LIKE :p OR c.documento LIKE :p) " +
                "AND cc.activa = true",
                CuentaCorriente.class).setParameter("p", patron).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByCliente CC: " + e.getMessage(), e);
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

    /**
     * Indica si la cuenta tiene algún movimiento registrado (fiados, pagos, etc.).
     * {@code CuentaCorrienteService} lo consulta antes de eliminar una cuenta: con
     * historial no se borra, para no perder el rastro de lo que pasó.
     *
     * @throws SQLException si falla la consulta
     */
    public boolean tieneMovimientos(Integer ccId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(m) FROM CcMovimiento m WHERE m.cuentaCorriente.id = :id", Long.class)
                .setParameter("id", ccId).getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneMovimientos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Indica si la cuenta tiene {@code saldo_deuda} mayor a cero, es decir, si el cliente
     * todavía debe plata. {@code CuentaCorrienteService} lo consulta antes de eliminar una
     * cuenta: con deuda pendiente no se borra.
     *
     * @throws SQLException si falla la consulta
     */
    public boolean tieneSaldoPendiente(Integer ccId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(cc) FROM CuentaCorriente cc WHERE cc.id = :id AND cc.saldoDeuda > 0", Long.class)
                .setParameter("id", ccId).getSingleResult() > 0;
        } catch (Exception e) {
            throw new SQLException("Error en tieneSaldoPendiente: " + e.getMessage(), e);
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

    /**
     * Elimina físicamente la cuenta (borrado real de la fila, no una baja lógica) en su
     * propia transacción. Si no existe una cuenta con ese id no hace nada. Este DAO no
     * verifica que la cuenta esté saldada ni que no tenga historial: esas reglas las aplica
     * {@code CuentaCorrienteService} usando {@link #tieneSaldoPendiente} y
     * {@link #tieneMovimientos} antes de llamar acá.
     *
     * @param id id de la cuenta
     * @throws SQLException si falla el borrado; antes se hace rollback (se deshace la
     *                      transacción)
     */
    public void delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            CuentaCorriente cc = em.find(CuentaCorriente.class, id);
            if (cc != null) em.remove(cc);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
