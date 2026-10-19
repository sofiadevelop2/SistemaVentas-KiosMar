package com.kiosco.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.model.CuentaCorriente;
import com.kiosco.util.HibernateUtil;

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
 *   <li>{@code saldoDeuda} de la cuenta es el dato de referencia. {@link #actualizarSaldo}
 *       mantiene {@code clientes.deuda_total} como una copia de ese saldo, que se
 *       recalcula en cada cambio para que la ficha del cliente muestre lo mismo.</li>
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

    /**
     * Suma un monto al saldo de la cuenta ({@code saldo_deuda += monto}) y copia en
     * {@code clientes.deuda_total} el nuevo saldo real, todo dentro de la transacción de
     * quien llama.
     *
     * <ul>
     *   <li>Monto positivo: el cliente se llevó algo fiado y la deuda sube.</li>
     *   <li>Monto negativo: el cliente pagó y la deuda baja.</li>
     *   <li>También pone {@code fecha_ultima_compra} en el momento actual, sea cual sea el
     *       signo del monto.</li>
     * </ul>
     *
     * <p>La suma se hace en la base ({@code saldoDeuda + :monto}) y no leyendo el valor,
     * sumando en Java y guardando, para que el cálculo parta del saldo vigente y no de una
     * copia vieja. Después se vuelve a leer el saldo resultante, y ese valor (no el monto)
     * es el que se copia al cliente.</p>
     *
     * <p>Usa UPDATE masivo de JPQL, que NO sincroniza el caché de primer nivel del
     * EntityManager (los objetos que ya tiene cargados en memoria): quien llama debe hacer
     * {@code em.refresh(cc)} si va a leer el saldo después.</p>
     *
     * @param ccId  id de la cuenta corriente
     * @param monto importe a sumar al saldo; negativo para restar. BigDecimal (decimal
     *              exacto) porque con double se acumularían errores de centavos
     * @param plazoDias días de plazo de fiado: con ellos se fija o se borra la fecha de vencimiento
     *              (ver {@code CuentaCorriente.vencimientoTrasMovimiento})
     * @param em    EntityManager de quien llama, con la transacción abierta
     */
    public void actualizarSaldo(Integer ccId, BigDecimal monto, int plazoDias, EntityManager em) {
        // 1) Sumar el monto al saldo de la cuenta directamente en la base.
        em.createQuery(
                "UPDATE CuentaCorriente cc " +
                "SET cc.saldoDeuda = cc.saldoDeuda + :monto, " +
                "    cc.fechaUltimaCompra = :ahora " +
                "WHERE cc.id = :id")
            .setParameter("monto", monto)
            .setParameter("ahora", java.time.LocalDateTime.now())
            .setParameter("id", ccId)
            .executeUpdate();

        // 2) Leer el saldo que quedó y el cliente dueño de la cuenta.
        List<Object[]> filas = em.createQuery(
                "SELECT cc.saldoDeuda, cc.cliente.id, cc.fechaVencimiento FROM CuentaCorriente cc WHERE cc.id = :id",
                Object[].class)
            .setParameter("id", ccId)
            .getResultList();

        // 3) Copiar ese saldo a clientes.deuda_total, para que ambos datos coincidan.
        if (!filas.isEmpty()) {
            BigDecimal nuevoSaldo = (BigDecimal) filas.get(0)[0];
            Integer clienteId    = (Integer) filas.get(0)[1];
            java.time.LocalDate vencActual = (java.time.LocalDate) filas.get(0)[2];

            // Fecha de vencimiento: se fija cuando la deuda arranca y se borra al saldarla.
            java.time.LocalDate nuevoVenc = CuentaCorriente.vencimientoTrasMovimiento(
                nuevoSaldo.subtract(monto), nuevoSaldo, vencActual, plazoDias);
            em.createQuery("UPDATE CuentaCorriente cc SET cc.fechaVencimiento = :f WHERE cc.id = :id")
                .setParameter("f", nuevoVenc)
                .setParameter("id", ccId)
                .executeUpdate();
            em.createQuery("UPDATE Cliente c SET c.deudaTotal = :saldo WHERE c.id = :cid")
                .setParameter("saldo", nuevoSaldo)
                .setParameter("cid", clienteId)
                .executeUpdate();
        }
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
     * Una deuda vigente: id de la cuenta, saldo adeudado y fecha en que empezó a acumularse.
     * Es un objeto de solo lectura (campos {@code final}) que devuelve
     * {@link #findDeudasVigentes()}.
     *
     * <p>{@code inicio} puede ser {@code null}: ver {@link #findDeudasVigentes()}.</p>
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

    }

    /**
     * Las cuentas que hoy deben plata, con la fecha en que arrancó ESA deuda.
     *
     * La antigüedad no se mide desde el último movimiento ni desde el último fiado, sino
     * desde <b>la primera deuda posterior a la última vez que la cuenta quedó en cero</b>.
     * Es la única fecha que el sistema puede afirmar sin inventar una regla de imputación:
     * los pagos NO se imputan a ventas puntuales, así que "qué parte del saldo es vieja" no
     * tiene respuesta, pero "desde cuándo esta cuenta no está saldada" sí.
     *
     * Se descartan otras fechas por estas razones:
     *
     *  - {@code cuentas_corrientes.fecha_vencimiento}: es el vencimiento (inicio de la deuda
     *    + plazo de fiado) y se mantiene en cada movimiento; acá se prefiere reconstruir el
     *    inicio desde los movimientos porque es exacto aun si el plazo cambió.
     *  - {@code cuentas_corrientes.fecha_ultima_compra}: el nombre engaña.
     *    {@link #actualizarSaldo(Integer, BigDecimal, int, EntityManager)} la pisa con now() en
     *    TODO cambio de saldo, sea cual sea el signo del monto. Un pago o una devolución
     *    "rejuvenecería" la deuda.
     *  - Último movimiento de deuda: un fiado nuevo borraría la antigüedad del saldo viejo
     *    que sigue impago.
     *
     * Cómo lo resuelve el SQL: recorre los movimientos de cada cuenta en orden y numera
     * "rachas": cada vez que un movimiento deja el saldo en cero ({@code saldo_nuevo = 0})
     * empieza una racha nueva. Se queda con la última racha de cada cuenta y, dentro de
     * ella, toma la fecha más antigua de un movimiento de deuda. Eso es la fecha en que
     * empezó la deuda actual.
     *
     * Dos detalles del SQL que importan:
     *
     *  1. El ORDER BY de la ventana desempata por {@code id}. Dos movimientos pueden
     *     compartir el segundo exacto (el fiado y el cobro de deuda previa de una misma
     *     venta); sin el desempate, cuál queda "último" sería azar y el cero se ubicaría mal.
     *  2. Cuenta como deuda {@code DEUDA} <b>y</b> {@code COMPRA}, la misma definición que usa
     *     {@code CuentaCorrienteService.registrarMovimiento} ({@code esDeuda}). Ninguna
     *     pantalla escribe COMPRA, pero el método público la acepta; si esta consulta
     *     mirara solo DEUDA, una cuenta que arrancara con un movimiento COMPRA quedaría
     *     sin origen.
     *
     * @return una fila por cuenta activa con saldo &gt; 0. {@code inicio} es null cuando no
     *         hay ningún movimiento de deuda después del último cero (por ejemplo si el saldo
     *         se reajustó solo o vino de datos iniciales). Esa cuenta no es "vencida" ni
     *         "al día": quien llama debe decidir qué hacer con ella, y no en silencio.
     * @throws SQLException si falla la consulta
     */
    @SuppressWarnings("unchecked")
    public List<DeudaVigente> findDeudasVigentes() throws SQLException {
        // Consulta nativa (SQL de MySQL, no JPQL) porque usa funciones de ventana
        // (SUM/MAX ... OVER), que JPQL no sabe expresar. De adentro hacia afuera:
        //  a) numera las rachas: suma 1 cada vez que un movimiento deja el saldo en cero;
        //  b) calcula cuál es la última racha de cada cuenta;
        //  c) se queda con los movimientos de deuda de esa última racha y toma el más viejo;
        //  d) se une (LEFT JOIN) a las cuentas activas con saldo > 0; sin fila en (c),
        //     inicio queda NULL.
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
            // Cada fila llega como arreglo de columnas: se convierte al objeto DeudaVigente.
            // La fecha puede venir nula (ver la documentación del método).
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
