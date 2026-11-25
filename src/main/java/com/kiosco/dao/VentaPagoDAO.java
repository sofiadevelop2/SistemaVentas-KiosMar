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

// Guarda y lee los pagos de una venta. Una venta puede tener varios.
// Ej: venta de $3.000 → [EFECTIVO $1.000, FIADO $2.000].
// Camino: VentaService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class VentaPagoDAO {

    // ─── Guardar (dentro de la venta) ───

    // Guarda un pago, dentro de la venta que se está guardando. La fecha la pone la base.
    public void insert(Pago pago, Venta venta, Usuario usuario, EntityManager em) {
        VentaPago ventaPago = VentaPago.desdePago(pago, venta, usuario);
        em.persist(ventaPago);
    }

    // ─── Leer ───

    // Los pagos de muchas ventas juntas, de a 500 por consulta: {venta → sus pagos}.
    // Así el historial no hace una consulta por cada fila.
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
