package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

/**
 * Contador de números de venta: una sola fila (id {@link #UNICA}) con el último número
 * entregado. Entidad JPA mapeada a la tabla {@code venta_secuencia} (ver
 * {@code database/migrations/2026-09-21_secuencia_numero_venta.sql}).
 *
 * <p>Lo usa {@code VentaDAO.generarNumeroVenta}, que la lee bloqueada para que dos ventas
 * simultáneas nunca reciban el mismo número.</p>
 */
@Entity
@Table(name = "venta_secuencia")
public class VentaSecuencia {

    /** Id de la única fila de la tabla. */
    public static final int UNICA = 1;

    // Sin @GeneratedValue: la fila la crea la migración con id 1.
    @Id
    @Column(name = "id")
    private Integer id;

    // Último número de venta entregado.
    @Column(name = "valor", nullable = false)
    private Long valor;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public VentaSecuencia() {}

    /** Avanza el contador y devuelve el número que le toca a la venta nueva. */
    public long siguiente() {
        valor = valor + 1;
        return valor;
    }
}
