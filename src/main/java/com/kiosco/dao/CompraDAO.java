package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Compra;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;


// Lee las compras a proveedores (la cabecera: proveedor, factura, fecha, total y saldo).
// Ej: findByProveedor(3) → las compras a Distribuidora Sur, la más nueva primero.
// Guardar y anular las compras lo hace CompraService.
// Camino: CompraService o CuentaPagarService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class CompraDAO {

    // ─── Leer ───

    // ¿Ese proveedor ya tiene una compra con esa factura (sin contar las anuladas)?
    // Así no se carga dos veces la misma factura.
    public boolean existeFactura(Integer proveedorId, String numeroFactura) throws SQLException {
        return BaseDeDatos.leer("Error en existeFactura", em -> {
            Long cantidad = em.createQuery(
                "SELECT COUNT(c) FROM Compra c " +
                "WHERE c.proveedor.id = :prov AND c.numeroFactura = :factura " +
                "AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)
                .setParameter("prov", proveedorId)
                .setParameter("factura", numeroFactura)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult();
            return cantidad > 0;
        });
    }

    // Todas las compras, la más nueva primero.
    public List<Compra> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class).getResultList());
    }

    // Las compras entre dos días (los dos incluidos). La compra guarda solo el día, sin hora.
    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin) throws SQLException {
        return BaseDeDatos.leer("Error en findByFecha compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "WHERE c.fechaCompraDate BETWEEN :desde AND :hasta " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("desde", fechaInicio.toLocalDate())
                .setParameter("hasta", fechaFin.toLocalDate())
                .getResultList());
    }

    // Las compras que todavía se deben, por urgencia:
    // 1) las vencidas, 2) las que vencen en 7 días, 3) el resto. Las sin vencimiento, al final.
    // Así una factura vencida no queda tapada por compras nuevas.
    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        java.time.LocalDate hoy = java.time.LocalDate.now();
        return BaseDeDatos.leer("Error en findComprasCreditoPendientes", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "WHERE c.saldoPendiente > 0 AND c.estadoCompra <> 'CANCELADA' " +
                "ORDER BY CASE WHEN c.fechaVencimiento IS NULL THEN 2 " +
                "              WHEN c.fechaVencimiento < :hoy THEN 0 " +
                "              WHEN c.fechaVencimiento <= :limite THEN 1 " +
                "              ELSE 2 END ASC, " +
                "CASE WHEN c.fechaVencimiento IS NULL THEN 1 ELSE 0 END ASC, " +
                "c.fechaVencimiento ASC, c.fechaCompraDate DESC", Compra.class)
                .setParameter("hoy", hoy)
                .setParameter("limite", hoy.plusDays(7))
                .getResultList());
    }

    // Las compras a un proveedor, la más nueva primero.
    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findByProveedor compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "WHERE c.proveedor.id = :provId " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("provId", proveedorId)
                .getResultList());
    }

    // ─── Buscar ───

    // La compra con ese id, o null.
    public Compra findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById compra", em ->
            em.find(Compra.class, id));
    }

}