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
 * VentaPagoDAO — JPA puro.
 *
 * La escritura ocurre dentro de la transacción de la venta (recibe el
 * EntityManager del caller). Las lecturas abren su propio EntityManager.
 */
public class VentaPagoDAO {

    /**
     * Persiste el pago con el EntityManager del caller. Pago es un helper de UI;
     * VentaPago.desdePago() es la única fuente de verdad del mapeo Pago→VentaPago.
     * fecha_pago tiene DEFAULT NOW() en la BD (insertable=false), no se setea acá.
     */
    public void insert(Pago pago, Venta venta, Usuario usuario, EntityManager em) {
        VentaPago vp = VentaPago.desdePago(pago, venta, usuario);
        em.persist(vp);
    }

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
     * Totales por forma de pago de las ventas NO anuladas de un turno de caja
     * (para el arqueo). Cada grupo tiene al menos una fila, así que SUM nunca es null.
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
