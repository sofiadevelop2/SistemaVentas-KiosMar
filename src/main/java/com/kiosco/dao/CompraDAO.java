package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Compra;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;


/**
 * Lee y borra compras a proveedores (la cabecera; sus productos y pagos van con ella).
 * Ejemplo: findByProveedor(norte) → las compras a Distribuidora Norte, la más nueva primero.
 * Cada consulta trae también el proveedor y el usuario (JOIN FETCH), para poder mostrarlos
 * después de cerrar la conexión.
 */
public class CompraDAO {

    // ─── Leer ───

    /**
     * ¿El proveedor ya tiene una compra (no cancelada) con ese número de factura?
     * Así no se carga dos veces la misma factura.
     */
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

    /** Todas las compras, con proveedor y usuario. */
    public List<Compra> findAll() throws SQLException {
        return BaseDeDatos.leer("Error en findAll compras", em ->
            em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class).getResultList());
    }

    /**
     * Las compras entre dos días (los dos incluidos). La compra guarda solo el día, sin hora, así
     * que se compara por día.
     */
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

    /**
     * Las compras que todavía se deben, por urgencia: primero las vencidas, después las que vencen en
     * 7 días y al final el resto (en cada grupo, la que vence antes primero). Sin vencimiento, al fondo.
     * Así una factura vencida no queda tapada por compras nuevas. (El historial, en cambio, se
     * ordena por fecha de compra: ahí la pregunta es "qué compré", no "qué debo".)
     */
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

    /** Las compras a un proveedor, la más nueva primero. */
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

    // ─── Buscar por id ───

    /** La compra con ese id, o null si no existe. */
    public Compra findById(Integer id) throws SQLException {
        return BaseDeDatos.leer("Error en findById compra", em ->
            em.find(Compra.class, id));
    }

}