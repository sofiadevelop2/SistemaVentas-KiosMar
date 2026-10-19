package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Turno de caja: período en que un usuario opera la caja, desde que la abre con
 * un monto inicial hasta que la cierra con el arqueo (conteo de lo que hay). Toda venta
 * y todo movimiento de dinero quedan atados a un turno, de modo que al cerrar se puede
 * comparar lo que debería haber con lo que se contó.
 *
 * Entidad JPA (Java Persistence API, mapeo objeto-tabla) mapeada a 'caja_turnos'.
 * <ul>
 *   <li>El estado es 'ABIERTO' o 'CERRADO' (ver {@code EstadoCaja}). Hay como máximo un
 *   turno abierto a la vez; lo abre y lo cierra {@code CajaService}.</li>
 *   <li>El usuario se carga EAGER (junto con el turno) porque las pantallas muestran
 *   quién tiene la caja. {@code usuarioId} es transitorio (no se persiste) y sirve a
 *   quien sólo conoce el id.</li>
 *   <li>Los montos son {@code BigDecimal} con 2 decimales: con dinero se evita
 *   {@code double} porque acumula errores de redondeo.</li>
 * </ul>
 * Colabora con Usuario y CajaMovimiento (los movimientos del turno).
 */
@Entity
@Table(name = "caja_turnos")
public class CajaTurno {

    // Clave primaria; la genera la base con AUTO_INCREMENT (IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Usuario que abrió el turno y opera la caja.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Transient
    private Integer usuarioId; // Sólo conveniencia: no se persiste

    // Momento en que se abrió el turno.
    @Column(name = "fecha_apertura")
    private LocalDateTime fechaApertura;

    // Momento del cierre; null mientras el turno sigue abierto.
    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;

    // Efectivo con el que arranca la caja (el "cambio" inicial).
    @Column(name = "monto_apertura", precision = 12, scale = 2)
    private BigDecimal montoApertura;

    // Efectivo contado físicamente al cerrar (lo que hay realmente en la caja).
    @Column(name = "monto_cierre", precision = 12, scale = 2)
    private BigDecimal montoCierre;

    // Total de ventas del turno; se escribe recién al cerrar (abierto vale cero).
    @Column(name = "monto_ventas", precision = 12, scale = 2)
    private BigDecimal montoVentas;

    // Total de egresos del turno; se escribe recién al cerrar (abierto vale cero).
    @Column(name = "monto_retiros", precision = 12, scale = 2)
    private BigDecimal montoRetiros;

    // Columna mapeada para transferencias; el resto del código Java no la lee ni la escribe, queda en cero.
    @Column(name = "monto_transferencias", precision = 12, scale = 2)
    private BigDecimal montoTransferencias;

    // 'ABIERTO' o 'CERRADO' (constantes en EstadoCaja).
    @Column(name = "estado", length = 10)
    private String estado;

    // Nota del cajero al cierre, seguida de la diferencia de caja calculada.
    @Column(name = "observaciones", columnDefinition = "TEXT")
    private String observaciones;

    /** Constructor vacío (también lo usa JPA): deja los montos en cero. */
    public CajaTurno() {
        // Todo en cero para evitar NullPointerException en los cálculos.
        this.montoApertura = BigDecimal.ZERO;
        this.montoVentas = BigDecimal.ZERO;
        this.montoRetiros = BigDecimal.ZERO;
        this.montoTransferencias = BigDecimal.ZERO;
        this.montoCierre = BigDecimal.ZERO;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
        if (usuario != null) this.usuarioId = usuario.getId();
    }

    public Integer getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Integer usuarioId) { this.usuarioId = usuarioId; }

    public LocalDateTime getFechaApertura() { return fechaApertura; }
    public void setFechaApertura(LocalDateTime fechaApertura) { this.fechaApertura = fechaApertura; }

    public LocalDateTime getFechaCierre() { return fechaCierre; }
    public void setFechaCierre(LocalDateTime fechaCierre) { this.fechaCierre = fechaCierre; }

    public BigDecimal getMontoApertura() { return montoApertura; }
    public void setMontoApertura(BigDecimal montoApertura) { this.montoApertura = montoApertura; }

    public BigDecimal getMontoCierre() { return montoCierre; }
    public void setMontoCierre(BigDecimal montoCierre) { this.montoCierre = montoCierre; }

    public BigDecimal getMontoVentas() { return montoVentas; }
    public void setMontoVentas(BigDecimal montoVentas) { this.montoVentas = montoVentas; }

    public BigDecimal getMontoRetiros() { return montoRetiros; }
    public void setMontoRetiros(BigDecimal montoRetiros) { this.montoRetiros = montoRetiros; }

    public BigDecimal getMontoTransferencias() { return montoTransferencias; }
    public void setMontoTransferencias(BigDecimal montoTransferencias) { this.montoTransferencias = montoTransferencias; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    // Esta entidad no calcula el efectivo esperado ni la diferencia de caja a propósito:
    // apertura + ventas - retiros no contempla los INGRESO manuales ni los pagos a
    // proveedores, y monto_ventas/monto_retiros recién se escriben al cerrar (con el
    // turno abierto valen cero). Ambos valores salen de CajaService.calcularEfectivoEsperado()
    // y CajaService.calcularDiferencia(), fuente única que también usa el arqueo de cierre.

    /** Texto corto para listas y combos: "Turno Caja {id} - {nombre del cajero}". */
    @Override
    public String toString() {
        String nombreUsuario = (usuario != null && usuario.getNombreCompleto() != null)
            ? usuario.getNombreCompleto()
            : "N/A";
        return "Turno Caja " + id + " - " + nombreUsuario;
    }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((CajaTurno) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return CajaTurno.class.hashCode();
    }
}
