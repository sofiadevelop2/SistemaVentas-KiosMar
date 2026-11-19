package com.kiosco.dao;

import com.kiosco.constants.EstadoVenta;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaSecuencia;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;

/**
 * DAO (Data Access Object, objeto de acceso a datos) de la cabecera de las ventas: la
 * fila de la tabla ventas que guarda número, fecha, cliente, usuario, turno de
 * caja, estado y total. Las líneas y los pagos tienen sus propios DAO
 * (VentaDetalleDAO y VentaPagoDAO).
 *
 * Usa JPA (Java Persistence API) con un EntityManager, que es la "sesión" de
 * trabajo con la base de datos. Hay dos modos de uso:
 * - Escritura (insert): no abre sesión propia. Recibe el EntityManager
 *   de quien llama, que ya tiene una transacción abierta (la de
 *   VentaService.procesarVentaCompleta). Así la cabecera, los detalles, los
 *   pagos, el stock y la caja se confirman juntos o, si algo falla, se deshacen juntos
 *   (rollback).
 * - Lectura: cada método abre su propio EntityManager, lo cierra al terminar
 *   y envuelve cualquier error en SQLException.
 * La anulación y la devolución no se hacen acá: las resuelve VentaService, cada
 * una en su propia transacción.
 */
public class VentaDAO {

    /**
     * Guarda la cabecera de la venta con el EntityManager de quien llama (que ya
     * tiene una transacción activa; este método no la abre ni la confirma).
     *
     * Pasos:
     * - Exige turno de caja: toda venta debe quedar atada a un turno abierto, porque el
     *   arqueo (conteo de caja al cierre) se calcula por turno. Sin turno lanza
     *   IllegalStateException.
     * - Si la venta no trae número, le asigna el siguiente correlativo.
     * - Si no trae estado, la deja como ACTIVA.
     * - Copia a total_venta el total final calculado por la propia venta.
     * El flush final obliga a ejecutar el INSERT ya mismo: la base genera el
     * id de la venta y los detalles y pagos que se guardan después lo necesitan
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
     * Sale de la entidad VentaSecuencia (una sola fila con el último número
     * entregado). Calcularlo con MAX(numero_venta)+1 antes del INSERT permitiría que dos
     * ventas casi simultáneas obtuvieran el mismo número, y la segunda chocaría con la
     * restricción UNIQUE y se perdería entera (rollback).
     *
     * Por eso la fila se lee con PESSIMISTIC_WRITE (en SQL, SELECT ... FO
     * UPDATE}): queda bloqueada hasta que la transacción de la venta termina, así que dos
     * ventas concurrentes se ponen en fila y la segunda ve el valor que dejó la primera.
     *
     * Si la venta se deshace (rollback), el incremento también se deshace: no quedan
     * números salteados por ventas fallidas.
     */
    private String generarNumeroVenta(EntityManager em) {
        VentaSecuencia secuencia = em.find(VentaSecuencia.class, VentaSecuencia.UNICA,
            LockModeType.PESSIMISTIC_WRITE);
        return "V-" + String.format("%08d", secuencia.siguiente());
    }

    // --- LECTURAS ---

    /**
     * Ventas realizadas entre dos fechas, ambas inclusive, de la más reciente a la más
     * antigua. Trae también usuario y cliente en la misma consulta.
     *
     * El rango se arma como fechaVenta >= desde 00:00 y
     * fechaVenta < (hasta + 1 día) 00:00. Así entra todo el último día completo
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
        return BaseDeDatos.leer("Error en findByFecha ventas", em ->
            em.createQuery(
                "SELECT v FROM Venta v " +
                "LEFT JOIN FETCH v.usuario " +
                "LEFT JOIN FETCH v.cliente " +
                "LEFT JOIN FETCH v.cajaTurno " +   // el detalle mira si es del turno abierto
                "WHERE v.fechaVenta >= :desde AND v.fechaVenta < :hasta " +
                "ORDER BY v.fechaVenta DESC",
                Venta.class)
                .setParameter("desde", desde.atStartOfDay())
                .setParameter("hasta", hasta.plusDays(1).atStartOfDay())
                .getResultList());
    }
}
