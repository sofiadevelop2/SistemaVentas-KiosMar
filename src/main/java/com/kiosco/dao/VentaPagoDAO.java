package com.kiosco.dao;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.model.Pago;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaPago;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DAO (Data Access Object, objeto de acceso a datos) de los pagos de una venta. Una venta
 * puede pagarse con varias formas de pago a la vez (por ejemplo, parte en efectivo y parte
 * con tarjeta), y cada una queda como una fila de {@code venta_pagos}. Usa JPA (Java
 * Persistence API).
 *
 * <ul>
 *   <li>Escritura ({@code insert}): ocurre dentro de la transacción de la venta, con el
 *   {@code EntityManager} (la sesión con la base) de quien llama, para que los pagos se
 *   confirmen o se deshagan junto con la cabecera y las líneas.</li>
 *   <li>Lecturas: cada método abre y cierra su propio {@code EntityManager} y envuelve los
 *   errores en {@code SQLException}.</li>
 * </ul>
 * Las consultas por turno alimentan el arqueo (conteo de caja al cierre), que necesita
 * saber cuánto se cobró por cada forma de pago.
 */
public class VentaPagoDAO {

    /**
     * Guarda un pago de la venta con el {@code EntityManager} de quien llama (dentro de la
     * transacción de la venta).
     *
     * {@code Pago} es un objeto liviano que arma la pantalla de cobro; la entidad que se
     * guarda es {@code VentaPago}. {@code VentaPago.desdePago()} es el único lugar que hace
     * esa conversión, así los campos opcionales (tarjeta, banco, CUIT, CBU, referencia) se
     * copian siempre igual. {@code fecha_pago} la completa la base con su valor por defecto
     * (DEFAULT NOW(), columna no insertable desde JPA), por eso no se asigna acá.
     *
     * @param pago    forma de pago y monto ingresados en la pantalla de cobro
     * @param venta   venta a la que pertenece el pago (ya con {@code id})
     * @param usuario usuario que registra el cobro
     */
    public void insert(Pago pago, Venta venta, Usuario usuario, EntityManager em) {
        VentaPago vp = VentaPago.desdePago(pago, venta, usuario);
        em.persist(vp);
    }

    /**
     * Pagos registrados de una venta, en el orden en que se cargaron (por {@code id}).
     * Lo usa el historial de ventas para mostrar con qué se pagó cada venta.
     *
     * @param ventaId id de la venta
     * @throws SQLException si falla la consulta
     */
    public List<VentaPago> findByVentaId(Integer ventaId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT vp FROM VentaPago vp WHERE vp.venta.id = :id ORDER BY vp.id",
                VentaPago.class
            ).setParameter("id", ventaId).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByVentaId pagos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Pagos de varias ventas en pocas consultas (de a 500 ids), agrupados por venta. Evita hacer
     * una consulta por fila al armar el historial. Las ventas sin pagos no aparecen en el mapa.
     *
     * @param ventaIds ids de las ventas; puede estar vacío
     * @throws SQLException si falla la consulta
     */
    public Map<Integer, List<VentaPago>> findByVentaIds(java.util.Collection<Integer> ventaIds) throws SQLException {
        Map<Integer, List<VentaPago>> porVenta = new LinkedHashMap<>();
        if (ventaIds == null || ventaIds.isEmpty()) return porVenta;
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<Integer> ids = new java.util.ArrayList<>(ventaIds);
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<VentaPago> pagos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id IN :ids ORDER BY vp.id", VentaPago.class)
                    .setParameter("ids", lote).getResultList();
                for (VentaPago vp : pagos) {
                    porVenta.computeIfAbsent(vp.getVenta().getId(), k -> new java.util.ArrayList<>()).add(vp);
                }
            }
            return porVenta;
        } catch (Exception e) {
            throw new SQLException("Error en findByVentaIds pagos: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Suma de lo cobrado por cada forma de pago en un turno de caja, para el arqueo.
     * Devuelve un mapa {@code forma de pago -> total}, en el orden en que la base entrega
     * los grupos ({@code LinkedHashMap}).
     *
     * Solo cuenta ventas que NO están anuladas: una venta anulada no dejó dinero en caja,
     * y es la misma regla que usa {@code VentaDAO.contarPorTurno}. Si una forma de pago no
     * tuvo cobros en el turno, simplemente no aparece en el mapa. Como la consulta agrupa
     * sobre filas existentes, cada grupo tiene al menos un pago y {@code SUM} nunca es
     * null.
     *
     * @param turnoId id del turno de caja
     * @throws SQLException si falla la consulta
     */
    public Map<String, BigDecimal> sumarPorFormaPagoPorTurno(Integer turnoId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            List<Object[]> filas = em.createQuery(
                "SELECT vp.formaPago, SUM(vp.monto) " +
                "FROM VentaPago vp " +
                "WHERE vp.venta.cajaTurno.id = :turnoId AND vp.venta.estadoVenta <> :anulada " +
                "GROUP BY vp.formaPago",
                Object[].class
            ).setParameter("turnoId", turnoId)
             .setParameter("anulada", EstadoVenta.ANULADA)
             .getResultList();

            // Se pasa de filas [formaPago, suma] a un mapa que se consulta por nombre de forma de pago.
            Map<String, BigDecimal> totales = new LinkedHashMap<>();
            for (Object[] f : filas) {
                totales.put((String) f[0], (BigDecimal) f[1]);
            }
            return totales;
        } catch (Exception e) {
            throw new SQLException("Error en sumarPorFormaPagoPorTurno: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}
