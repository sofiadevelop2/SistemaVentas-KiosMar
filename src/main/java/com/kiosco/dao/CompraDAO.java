package com.kiosco.dao;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import com.kiosco.model.Compra;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * DAO de las compras a proveedores, es decir, la mercadería que el kiosco le compra a sus
 * proveedores (cabecera de la compra; sus detalles y pagos se guardan en cascada). Usa JPA con un EntityManager (sesión con la base) por operación
 * y declara {@code throws SQLException}.
 */
public class CompraDAO {

    // -----------------------------------------------------------------
    // LECTURAS — traen proveedor y usuario con JOIN FETCH (ambos EAGER)
    // -----------------------------------------------------------------

    /**
     * Si el proveedor ya tiene una compra (no anulada) con ese número de factura.
     * Sirve para no cargar dos veces la misma factura.
     */
    public boolean existeFactura(Integer proveedorId, String numeroFactura) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            Long n = em.createQuery(
                "SELECT COUNT(c) FROM Compra c " +
                "WHERE c.proveedor.id = :prov AND c.numeroFactura = :factura " +
                "AND (c.estadoCompra IS NULL OR c.estadoCompra <> :cancelada)", Long.class)
                .setParameter("prov", proveedorId)
                .setParameter("factura", numeroFactura)
                .setParameter("cancelada", com.kiosco.constants.EstadoCompra.CANCELADA)
                .getSingleResult();
            return n > 0;
        } catch (Exception e) {
            throw new SQLException("Error en existeFactura: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Todas las compras, con proveedor y usuario. */
    public List<Compra> findAll() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class).getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findAll compras: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Compras realizadas dentro del rango de fechas indicado, ambos días incluidos.
     * La compra guarda solo la fecha (sin hora), por eso se compara por día: se descarta la
     * hora de {@code fechaInicio} y {@code fechaFin}.
     */
    public List<Compra> findByFecha(LocalDateTime fechaInicio, LocalDateTime fechaFin) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "WHERE c.fechaCompraDate BETWEEN :desde AND :hasta " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("desde", fechaInicio.toLocalDate())
                .setParameter("hasta", fechaFin.toLocalDate())
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByFecha compras: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Las cuentas con saldo, ordenadas por urgencia de pago y no por fecha de
     * compra: primero las vencidas, después las que vencen dentro de 7 días, y
     * al final el resto; dentro de cada grupo, por vencimiento más cercano.
     *
     * Ordenar por urgencia (y no por fecha de compra) evita que una factura vencida
     * quede tapada por compras nuevas que todavía no urgen. Las compras sin
     * vencimiento (al contado) van al fondo.
     *
     * El historial general (findAll / findByProveedor) se ordena por fecha de compra:
     * ahí la pregunta es "qué compré", no "qué debo pagar".
     */
    public List<Compra> findComprasCreditoPendientes() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        java.time.LocalDate hoy = java.time.LocalDate.now();
        try {
            return em.createQuery(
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
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findComprasCreditoPendientes: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /** Todas las compras de un proveedor (para el historial), más reciente primero. */
    public List<Compra> findByProveedor(int proveedorId) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT c FROM Compra c " +
                "LEFT JOIN FETCH c.proveedor LEFT JOIN FETCH c.usuario " +
                "WHERE c.proveedor.id = :provId " +
                "ORDER BY c.fechaCompraDate DESC", Compra.class)
                .setParameter("provId", proveedorId)
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en findByProveedor compras: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    // -----------------------------------------------------------------
    // findById + delete. findById devuelve la entidad ya desvinculada (detached) del
    // EntityManager; al recibir o cancelar la compra se la vuelve a vincular con em.merge.
    // Las colecciones detalles/pagos quedan como proxy LAZY sin inicializar, y el merge
    // no las toca.
    // -----------------------------------------------------------------

    /**
     * @return la compra, o null si no existe ese id.
     */
    public Compra findById(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.find(Compra.class, id);
        } catch (Exception e) {
            throw new SQLException("Error en findById compra: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }

    /**
     * Elimina la compra (cascade ALL borra sus detalles/pagos). Quien llama
     * (CompraService.delete) ya valida que solo se borren compras PENDIENTE o
     * CANCELADA (nunca RECIBIDA/PAGADA), porque una compra recibida ya movió stock y deuda.
     *
     * @return true si existía y se borró; false si no existía ese id
     */
    public boolean delete(Integer id) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Compra compra = em.find(Compra.class, id);
            boolean existia = compra != null;
            if (existia) em.remove(compra);
            em.getTransaction().commit();
            return existia;
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException("Error al eliminar compra: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
}