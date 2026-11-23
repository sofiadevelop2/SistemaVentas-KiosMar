package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Pago;
import com.kiosco.model.Usuario;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaPago;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

/**
 * Guarda y lee los pagos de una venta. Una venta puede pagarse de varias formas a la vez
 * (parte en efectivo y parte fiado): cada una es una fila de venta_pagos.
 * Ejemplo: venta de $3.000 → [EFECTIVO $1.000, FIADO $2.000].
 * Guardar va dentro de la transacción de la venta; leer abre su propia conexión.
 */
public class VentaPagoDAO {

    /**
     * Guarda un pago de la venta, dentro de la transacción de la venta.
     * La pantalla arma un Pago (liviano) y acá se pasa a VentaPago con VentaPago.desdePago(), el único
     * lugar que hace esa copia. La fecha la pone la base.
     */
    public void insert(Pago pago, Venta venta, Usuario usuario, EntityManager em) {
        VentaPago ventaPago = VentaPago.desdePago(pago, venta, usuario);
        em.persist(ventaPago);
    }

    /**
     * Los pagos de muchas ventas en pocas consultas (de a 500), {id de venta → sus pagos}.
     * Así el historial no hace una consulta por fila. Las ventas sin pagos no aparecen.
     */
    public Map<Integer, List<VentaPago>> findByVentaIds(java.util.Collection<Integer> ventaIds) throws SQLException {
        Map<Integer, List<VentaPago>> porVenta = new LinkedHashMap<>();
        if (ventaIds == null || ventaIds.isEmpty()) return porVenta;
        return BaseDeDatos.leer("Error en findByVentaIds pagos", em -> {
            List<Integer> ids = new java.util.ArrayList<>(ventaIds);
            for (int desde = 0; desde < ids.size(); desde += 500) {
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<VentaPago> pagos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id IN :ids ORDER BY vp.id", VentaPago.class)
                    .setParameter("ids", lote).getResultList();
                for (VentaPago pago : pagos) {
                    porVenta.computeIfAbsent(pago.getVenta().getId(), ventaId -> new java.util.ArrayList<>()).add(pago);
                }
            }
            return porVenta;
        });
    }

}
