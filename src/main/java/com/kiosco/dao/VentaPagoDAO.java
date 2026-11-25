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

// ESCRIBE y LEE los pagos de cada venta.
// Una venta puede pagarse de varias formas a la vez: cada forma es una fila.
// Ej: venta de $3.000 → EFECTIVO $1.000 + FIADO $2.000 (dos filas)
//
// Quién lo usa: VentaService (al cobrar y en el Historial de Ventas).
public class VentaPagoDAO {

    // ─── Guardar un pago ───

    // Guarda un pago de la venta, JUNTO con la venta (o todo, o nada).
    // Ej: EFECTIVO $1.000 de la venta V-00000124, cobrado por rocio. La fecha la pone la base.
    public void insert(Pago pago, Venta venta, Usuario usuario, EntityManager em) {
        VentaPago ventaPago = VentaPago.desdePago(pago, venta, usuario);  // se arma la fila con el pago, la venta y el cajero
        em.persist(ventaPago);  // se guarda
    }

    // ─── Buscar pagos ───

    // Trae los pagos de muchas ventas juntas, para la columna "Pago" del Historial de Ventas.
    // Ej: [124, 125] → 124: EFECTIVO $1.000 + FIADO $2.000 · 125: TRANSFERENCIA $800
    // Pregunta de a 500 ventas por vez, en vez de una pregunta por cada fila (sería lento).
    public Map<Integer, List<VentaPago>> findByVentaIds(java.util.Collection<Integer> ventaIds) throws SQLException {
        Map<Integer, List<VentaPago>> porVenta = new LinkedHashMap<>();
        if (ventaIds == null || ventaIds.isEmpty()) return porVenta;  // sin ventas → nada
        return BaseDeDatos.leer("Error en findByVentaIds pagos", em -> {
            List<Integer> ids = new java.util.ArrayList<>(ventaIds);
            for (int desde = 0; desde < ids.size(); desde += 500) {  // de a 500 ventas
                List<Integer> lote = ids.subList(desde, Math.min(desde + 500, ids.size()));
                List<VentaPago> pagos = em.createQuery(
                    "SELECT vp FROM VentaPago vp WHERE vp.venta.id IN :ids ORDER BY vp.id", VentaPago.class)  // los pagos de esas ventas
                    .setParameter("ids", lote).getResultList();
                for (VentaPago pago : pagos) {
                    porVenta.computeIfAbsent(pago.getVenta().getId(), ventaId -> new java.util.ArrayList<>()).add(pago);  // cada pago, en la lista de su venta
                }
            }
            return porVenta;
        });
    }

}
