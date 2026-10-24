package com.kiosco.dao;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.model.Venta;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * DAO (Data Access Object, objeto de acceso a datos) de la cabecera de las ventas: la
 * fila de la tabla {@code ventas} que guarda número, fecha, cliente, usuario, turno de
 * caja, estado y total. Las líneas y los pagos tienen sus propios DAO
 * ({@code VentaDetalleDAO} y {@code VentaPagoDAO}).
 *
 * Usa JPA (Java Persistence API) con un {@code EntityManager}, que es la "sesión" de
 * trabajo con la base de datos. Hay dos modos de uso:
 * <ul>
 *   <li>Escritura ({@code insert}): no abre sesión propia. Recibe el {@code EntityManager}
 *   de quien llama, que ya tiene una transacción abierta (la de
 *   {@code VentaService.procesarVentaCompleta}). Así la cabecera, los detalles, los
 *   pagos, el stock y la caja se confirman juntos o, si algo falla, se deshacen juntos
 *   (rollback).</li>
 *   <li>Lectura: cada método abre su propio {@code EntityManager}, lo cierra al terminar
 *   y envuelve cualquier error en {@code SQLException}.</li>
 * </ul>
 * La anulación y la devolución no se hacen acá: las resuelve {@code VentaService}, cada
 * una en su propia transacción.
 */
public class VentaDAO {

    /**
     * Guarda la cabecera de la venta con el {@code EntityManager} de quien llama (que ya
     * tiene una transacción activa; este método no la abre ni la confirma).
     *
     * Pasos:
     * <ul>
     *   <li>Exige turno de caja: toda venta debe quedar atada a un turno abierto, porque el
     *   arqueo (conteo de caja al cierre) se calcula por turno. Sin turno lanza
     *   {@code IllegalStateException}.</li>
     *   <li>Si la venta no trae número, le asigna el siguiente correlativo.</li>
     *   <li>Si no trae estado, la deja como ACTIVA.</li>
     *   <li>Copia a {@code total_venta} el total final calculado por la propia venta.</li>
     * </ul>
     * El {@code flush} final obliga a ejecutar el INSERT ya mismo: la base genera el
     * {@code id} de la venta y los detalles y pagos que se guardan después lo necesitan
     * como clave foránea.
     */
    public void insert(Venta venta, EntityManager em) {
        if (venta.getCajaTurnoId() == null && venta.getCajaTurno() == null) {
            throw new IllegalStateException(
                "No se puede guardar una venta sin un turno de caja activo.");
        }
        if (venta.getNumeroVenta() == null) {
            venta.setNumeroVenta(generarNumeroVenta(em));
        }
        if (venta.getEstadoVenta() == null) {
            venta.setEstadoVenta(EstadoVenta.ACTIVA);
        }
        // total_venta guarda lo que se cobra: subtotal - descuento + deuda previa agregada
        // (ver Venta.getTotalFinal()). Se fija acá para que la columna y el cálculo coincidan.
        venta.setTotalVenta(venta.getTotalFinal());

        em.persist(venta);
        em.flush(); // fuerza el INSERT y completa venta.id antes de guardar los detalles
    }

    /**
     * Número correlativo de venta con formato V-00000001 (V- y 8 dígitos).
     *
     * Sale de la tabla {@code venta_secuencia} (una sola fila, id 1, con el último número
     * entregado; no es una entidad JPA, por eso se accede con consultas nativas SQL).
     * Calcularlo con MAX(numero_venta)+1 antes del INSERT permitiría que dos ventas casi
     * simultáneas obtuvieran el mismo número, y la segunda chocaría con la restricción
     * UNIQUE y se perdería entera (rollback).
     *
     * Se aplica el mismo principio que {@code ProductoDAO.restarStockSiAlcanza}: el UPDATE
     * {@code valor = valor + 1} bloquea la fila hasta que la transacción termina, así que
     * dos transacciones concurrentes se ponen en fila y la segunda ve el valor que dejó la
     * primera. El SELECT siguiente, dentro de la MISMA transacción, siempre ve la propia
     * escritura (en cualquier nivel de aislamiento), por lo que no hace falta
     * {@code LAST_INSERT_ID()} (función propia de MySQL) y el código funciona igual en H2
     * (base en memoria de los tests) y en MySQL (producción).
     *
     * Si la venta se deshace (rollback), el incremento también se deshace: no quedan
     * números salteados por ventas fallidas.
     */
    private String generarNumeroVenta(EntityManager em) {
        em.createNativeQuery("UPDATE venta_secuencia SET valor = valor + 1 WHERE id = 1")
            .executeUpdate();
        Number valor = (Number) em.createNativeQuery(
                "SELECT valor FROM venta_secuencia WHERE id = 1")
            .getSingleResult();
        return "V-" + String.format("%08d", valor.longValue());
    }

    // --- LECTURAS ---

    /**
     * Cuántas ventas se hicieron en un turno de caja, sin contar las anuladas.
     *
     * Excluir ANULADA no es un detalle: es la misma regla que usa
     * {@code VentaPagoDAO.sumarPorFormaPagoPorTurno} para el importe que se
     * muestra al lado. Si el conteo las incluyera, el recuadro diría "12 ventas"
     * arriba de un importe que solo cubre 11.
     *
     * @param turnoId id del turno de caja a consultar
     * @throws SQLException si falla la consulta
     */
    public long contarPorTurno(Integer turnoId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT COUNT(v) FROM Venta v " +
                "WHERE v.cajaTurno.id = :turnoId AND v.estadoVenta <> :anulada",
                Long.class)
                .setParameter("turnoId", turnoId)
                .setParameter("anulada", EstadoVenta.ANULADA)
                .getSingleResult();
        } catch (Exception e) {
            throw new SQLException("Error en contarPorTurno: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Todas las ventas, de la más reciente a la más antigua.
     *
     * El {@code LEFT JOIN FETCH} trae en la misma consulta al usuario y al cliente. El
     * cliente es LAZY (se carga recién cuando se pide) y la sesión se cierra al salir del
     * método: sin el FETCH, mostrar su nombre en una tabla fallaría con
     * {@code LazyInitializationException}. Es LEFT porque una venta puede no tener
     * cliente (venta de mostrador).
     *
     * @throws SQLException si falla la consulta
     */
    public List<Venta> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll ventas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Ventas realizadas entre dos fechas, ambas inclusive, de la más reciente a la más
     * antigua. Trae también usuario y cliente (ver {@link #findAll()}).
     *
     * El rango se arma como {@code fechaVenta >= desde 00:00} y
     * {@code fechaVenta < (hasta + 1 día) 00:00}. Así entra todo el último día completo
     * sin importar la hora de la venta; comparar con "hasta 00:00" dejaría afuera las
     * ventas de ese día.
     *
     * @param desde primer día incluido
     * @param hasta último día incluido
     * @throws IllegalArgumentException si alguna de las dos fechas es nula
     * @throws SQLException si falla la consulta
     */
    public List<Venta> findByFecha(LocalDate desde, LocalDate hasta) throws SQLException {
        if (desde == null || hasta == null) throw new IllegalArgumentException("Fechas requeridas");
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFecha ventas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
