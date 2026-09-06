package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * CuentaCorrienteDAO — JPA puro.
 *
 * Las mutaciones que participan de una transacción externa (venta/cobro) reciben
 * el EntityManager del caller. Las lecturas y operaciones sueltas abren su propio
 * EntityManager. saldoDeuda es la fuente de verdad; actualizarSaldo(em) mantiene
 * clientes.deuda_total espejado (self-healing).
 */
public class CuentaCorrienteDAO {

    // ── Variantes que usan el EntityManager/transacción del caller ────────────

    public CuentaCorriente findByClienteId(Integer clienteId, EntityManager em) {
        List<CuentaCorriente> result = em.createQuery(
                "SELECT cc FROM CuentaCorriente cc " +
                "JOIN FETCH cc.cliente c WHERE c.id = :clienteId",
                CuentaCorriente.class)
            .setParameter("clienteId", clienteId)
            .getResultList();
        return result.isEmpty() ? null : result.get(0);
    }

    /**
     * Actualiza el saldo de la cuenta (saldo_deuda += monto; positivo = fiado,
     * negativo = pago) y espeja clientes.deuda_total al NUEVO saldo real
     * (self-healing), todo dentro de la transacción del caller.
     *
     * Bulk updates JPQL: NO sincronizan el caché de 1er nivel, así que el caller
     * debe hacer em.refresh(cc) si va a leer el saldo después.
     */
    public void actualizarSaldo(Integer ccId, BigDecimal monto, EntityManager em) {
        em.createQuery(
                "UPDATE CuentaCorriente cc " +
                "SET cc.saldoDeuda = cc.saldoDeuda + :monto, " +
                "    cc.fechaUltimaCompra = :ahora " +
                "WHERE cc.id = :id")
            .setParameter("monto", monto)
            .setParameter("ahora", java.time.LocalDateTime.now())
            .setParameter("id", ccId)
            .executeUpdate();

        List<Object[]> filas = em.createQuery(
                "SELECT cc.saldoDeuda, cc.cliente.id FROM CuentaCorriente cc WHERE cc.id = :id",
                Object[].class)
            .setParameter("id", ccId)
            .getResultList();

        if (!filas.isEmpty()) {
            BigDecimal nuevoSaldo = (BigDecimal) filas.get(0)[0];
            Integer clienteId    = (Integer) filas.get(0)[1];
            em.createQuery("UPDATE Cliente c SET c.deudaTotal = :saldo WHERE c.id = :cid")
                .setParameter("saldo", nuevoSaldo)
                .setParameter("cid", clienteId)
                .executeUpdate();
        }
    }

    // ── Lecturas (abren su propio EntityManager) ──────────────────────────────

    /**
     * @return la cuenta, o null si no existe ese id.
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
     * Si la cuenta tiene algun movimiento registrado.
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
     * Si la cuenta tiene saldo_deuda mayor a cero.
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

    /** Alta de cuenta corriente. Nace sin deuda. */
    public void save(CuentaCorriente cc) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            cc.setSaldoDeuda(BigDecimal.ZERO);
            cc.setCliente(em.getReference(Cliente.class, cc.getCliente().getId()));
            cc.setUsuario(em.getReference(Usuario.class, cc.getUsuario().getId()));
            em.persist(cc);
            em.flush();
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al guardar CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Actualiza configuración de la cuenta (límite, estado, vencimiento). NO toca el saldo. */
    public void update(CuentaCorriente cc) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            CuentaCorriente managed = em.find(CuentaCorriente.class, cc.getId());
            if (managed != null) {
                managed.setLimiteCredito(cc.getLimiteCredito());
                managed.setActiva(cc.isActiva());
                managed.setFechaVencimiento(cc.getFechaVencimiento());
            }
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al actualizar CC: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Actualiza solo el límite de crédito. */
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

    /** Ajuste incremental de saldo suelto (abre su propia transacción). Espeja deuda_total. */
    public void actualizarSaldo(Integer id, BigDecimal monto) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            actualizarSaldo(id, monto, em);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error en actualizarSaldo: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Una deuda viva, con la fecha en que empezó a acumularse.
     *
     * {@code inicio} puede ser null: ver {@link #findDeudasVigentes()}.
     */
    public static class DeudaVigente {
        public final Integer ccId;
        public final BigDecimal saldo;
        public final java.time.LocalDateTime inicio;

        DeudaVigente(Integer ccId, BigDecimal saldo, java.time.LocalDateTime inicio) {
            this.ccId = ccId;
            this.saldo = saldo;
            this.inicio = inicio;
        }

        /** Sin fecha de origen no se puede decir si está vencida NI si está al día. */
        public boolean tieneOrigen() { return inicio != null; }
    }

    /**
     * Las cuentas que hoy deben plata, con la fecha en que arrancó ESA deuda.
     *
     * EL ANCLA. La antigüedad no se mide desde el último movimiento ni desde el
     * último fiado: se mide desde <b>la primera deuda posterior a la última vez
     * que la cuenta quedó en cero</b>. Esa es la única fecha que el sistema puede
     * afirmar sin inventar una regla de imputación — acá los pagos NO se imputan
     * a ventas puntuales, así que "qué parte del saldo es vieja" no tiene
     * respuesta, pero "desde cuándo esta cuenta no está saldada" sí.
     *
     * Por qué no las alternativas obvias, todas verificadas contra la base real:
     *
     *  - {@code cuentas_corrientes.fecha_vencimiento}: NULL en las 5 cuentas. La
     *    escribe un {@code update()} que ninguna pantalla llama.
     *  - {@code cuentas_corrientes.fecha_ultima_compra}: el nombre engaña.
     *    {@link #actualizarSaldo(Integer, BigDecimal, EntityManager)} la pisa con
     *    now() en TODO cambio de saldo, con el monto en cualquier signo. O sea que
     *    un pago —o una devolución— rejuvenece la deuda. Medido: la cuenta 2 la
     *    tenía en el timestamp exacto de una devolución, seis días después de su
     *    último fiado real.
     *  - último movimiento de deuda: un fiado nuevo borraría la antigüedad del
     *    saldo viejo que sigue impago.
     *
     * Dos detalles del SQL que no son cosméticos:
     *
     *  1. El ORDER BY de la ventana desempata por {@code id}. Dos movimientos
     *     pueden compartir el segundo exacto —el fiado y el cobro de deuda previa
     *     de una misma venta lo hacen, y ya existe el caso en los datos reales
     *     (ids 10 y 11)—; sin el desempate, cuál quedó "último" es azar, y el
     *     cero se ubicaría mal.
     *  2. Cuenta como deuda {@code DEUDA} <b>y</b> {@code COMPRA}, que es la misma
     *     definición que usa {@code CuentaCorrienteService.registrarMovimiento}
     *     ({@code esDeuda}). Hoy nadie escribe COMPRA, pero el método público lo
     *     acepta: si esta query mirara solo DEUDA, la primera cuenta que arrancara
     *     con un movimiento COMPRA aparecería sin origen.
     *
     * @return una fila por cuenta activa con saldo &gt; 0. {@code inicio} queda en
     *         null cuando no hay ningún movimiento de deuda después del último
     *         cero — pasa si el saldo se reancló solo o vino del seed. Esa cuenta
     *         no es "vencida" ni "al día": el llamador tiene que decidir qué hace
     *         con ella, y no puede hacerlo en silencio.
     */
    @SuppressWarnings("unchecked")
    public List<DeudaVigente> findDeudasVigentes() throws SQLException {
        String sql =
            "SELECT cc.id, cc.saldo_deuda, x.inicio "
          + "FROM cuentas_corrientes cc "
          + "LEFT JOIN ( "
          + "    SELECT cc_id, MIN(fecha_movimiento) AS inicio "
          + "    FROM ( "
          + "        SELECT cc_id, fecha_movimiento, tipo_movimiento, racha, "
          + "               MAX(racha) OVER (PARTITION BY cc_id) AS ultima_racha "
          + "        FROM ( "
          + "            SELECT m.cc_id, m.fecha_movimiento, m.tipo_movimiento, "
          + "                   SUM(CASE WHEN m.saldo_nuevo = 0 THEN 1 ELSE 0 END) "
          + "                       OVER (PARTITION BY m.cc_id "
          + "                             ORDER BY m.fecha_movimiento, m.id "
          + "                             ROWS UNBOUNDED PRECEDING) AS racha "
          + "            FROM cc_movimientos m "
          + "        ) a "
          + "    ) b "
          + "    WHERE tipo_movimiento IN ('DEUDA', 'COMPRA') AND racha = ultima_racha "
          + "    GROUP BY cc_id "
          + ") x ON x.cc_id = cc.id "
          + "WHERE cc.activa = true AND cc.saldo_deuda > 0";

        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<Object[]> filas = em.createNativeQuery(sql).getResultList();
            List<DeudaVigente> out = new java.util.ArrayList<>();
            for (Object[] f : filas) {
                java.sql.Timestamp ts = (java.sql.Timestamp) f[2];
                out.add(new DeudaVigente(
                    ((Number) f[0]).intValue(),
                    (BigDecimal) f[1],
                    ts != null ? ts.toLocalDateTime() : null));
            }
            return out;
        } catch (Exception e) {
            throw new SQLException("Error en findDeudasVigentes: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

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
