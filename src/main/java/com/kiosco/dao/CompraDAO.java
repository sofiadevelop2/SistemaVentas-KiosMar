package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Compra;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

// LEE las compras a proveedores (Historial de Compras y Cuentas a Pagar).
// Quién lo usa: CompraService y CuentaPagarService.
// Solo lee: guardar y anular compras lo hace CompraService.

public class CompraDAO {

    // ¿Ese proveedor ya tiene una compra con esa factura? (sin contar las anuladas)
    public boolean existeFactura(Integer proveedorId, String numeroFactura) throws SQLException {
        return BaseDeDatos.leer("Error en existeFactura", em -> {
            Long cantidad = em.createQuery(
                "SELECT COUNT(c) FROM Compra c " +  // contar compras...
                "WHERE c.proveedor.id = :prov AND c.numeroFactura = :factura " +  // ...de ese proveedor con esa factura...
                "AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)  // ...que no estén anuladas
                .setParameter("prov", proveedorId)
                .setParameter("factura", numeroFactura)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult();
            return cantidad > 0;  // ¿hay al menos una?
        });
    }

    // Todas las compras.
    public List<Compra> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +  // traer compras...
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +  // ...con el proveedor y quién la cargó
                "ORDER BY c.fechaCompraDate DESC", Compra.class).getResultList());  // la más nueva primero
    }

    // Las compras entre dos días, para el Historial de Compras (la compra guarda solo el día).
    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin) throws SQLException {
        return BaseDeDatos.leer("Error en findByFecha compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +  // traer compras...
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +  // ...con el proveedor y quién la cargó
                "WHERE c.fechaCompraDate BETWEEN :desde AND :hasta " +  // solo entre esos días
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("desde", fechaInicio.toLocalDate())
                .setParameter("hasta", fechaFin.toLocalDate())
                .getResultList());
    }

    // compras que se deben, ordenadas por urgencia (para Cuentas a Pagar):
    // 1) las vencidas, 2) las que vencen en los próximos 7 días, 3) el resto, 4) las sin fecha.
    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        java.time.LocalDate hoy = java.time.LocalDate.now();
        return BaseDeDatos.leer("Error en findComprasCreditoPendientes", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +  // traer compras...
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +  // ...con el proveedor y quién la cargó
                "WHERE c.saldoPendiente > 0 AND c.estadoCompra <> 'CANCELADA' " +  // que se deba algo y no esté anulada
                "ORDER BY CASE WHEN c.fechaVencimiento IS NULL THEN 2 " +  // orden: grupo 0 = vencidas...
                "              WHEN c.fechaVencimiento < :hoy THEN 0 " +
                "              WHEN c.fechaVencimiento <= :limite THEN 1 " +  // ...grupo 1 = vencen en 7 días...
                "              ELSE 2 END ASC, " +  // ...grupo 2 = el resto
                "CASE WHEN c.fechaVencimiento IS NULL THEN 1 ELSE 0 END ASC, " +  // las sin fecha, al final
                "c.fechaVencimiento ASC, c.fechaCompraDate DESC", Compra.class)  // dentro de cada grupo, la que vence antes primero
                .setParameter("hoy", hoy)
                .setParameter("limite", hoy.plusDays(7))
                .getResultList());
    }

    // compras a un proveedor, la más nueva primero (Historial del proveedor).
    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        return BaseDeDatos.leer("Error en findByProveedor compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +  // traer compras...
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +  // ...con el proveedor y quién la cargó
                "WHERE c.proveedor.id = :provId " +  // solo las de ese proveedor
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("provId", proveedorId)
                .getResultList());
    }
    
    // La compra con ese número, o null si no existe.
    public Compra findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById compra", em ->
            em.find(Compra.class, id));
    }

}