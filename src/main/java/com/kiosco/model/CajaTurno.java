package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'caja_turnos'.
 *
 * caja_turnos (id, usuario_id, fecha_apertura, fecha_cierre, monto_apertura,
 *   monto_cierre, monto_ventas, monto_retiros, monto_transferencias,
 *   estado ENUM('ABIERTO','CERRADO'), observaciones)
 *
 * usuario es @ManyToOne EAGER; usuarioId se conserva @Transient por
 * compatibilidad con el DAO JDBC. estado ENUM → String. Se preserva toda la
 * lógica de negocio del POJO original.
 */
@Entity
@Table(name = "caja_turnos")
public class CajaTurno {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Transient
    private Integer usuarioId; // Compatibilidad con el DAO

    @Column(name = "fecha_apertura")
    private LocalDateTime fechaApertura;

    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;

    @Column(name = "monto_apertura", precision = 12, scale = 2)
    private BigDecimal montoApertura;

    @Column(name = "monto_cierre", precision = 12, scale = 2)
    private BigDecimal montoCierre;

    @Column(name = "monto_ventas", precision = 12, scale = 2)
    private BigDecimal montoVentas;

    @Column(name = "monto_retiros", precision = 12, scale = 2)
    private BigDecimal montoRetiros;

    @Column(name = "monto_transferencias", precision = 12, scale = 2)
    private BigDecimal montoTransferencias;

    @Column(name = "estado", length = 10)
    private String estado;

    @Column(name = "observaciones", columnDefinition = "TEXT")
    private String observaciones;

    public CajaTurno() {
        // Inicializar en cero para evitar NullPointer en cálculos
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

    // ── Nada de aritmética de plata acá ─────────────────────────────────────
    //
    // Esta entidad tenía getMontoEsperado() y getDiferencia(), eliminados el
    // 2026-08-26. NO volver a agregarlos. Hacían
    // apertura + monto_ventas − monto_retiros, que deja afuera los INGRESO
    // manuales (plata real en el cajón que no viene de una venta) y toma los
    // egresos de una columna que no cuenta PAGO_PROVEEDOR. Además esas dos
    // columnas se escriben recién al cerrar: con el turno abierto están en cero.
    //
    // Eran la CUARTA definición del mismo número, y para cuando se borraron ya no
    // las llamaba nadie — dos pantallas habían migrado a CajaService dejando
    // comentarios que advertían contra ellas, pero desde otros archivos. El
    // problema de dejar un método así: se llama igual que lo que uno busca, es
    // público, y está en la clase que uno tiene abierta.
    //
    // El esperado y la diferencia salen de CajaService.calcularEfectivoEsperado()
    // y CajaService.calcularDiferencia(), que son la fuente única y la que usa el
    // arqueo de cierre.

    @Override
    public String toString() {
        String nombreUsuario = (usuario != null && usuario.getNombreCompleto() != null)
            ? usuario.getNombreCompleto()
            : "N/A";
        return "Turno Caja " + id + " - " + nombreUsuario;
    }

    /**
     * Igualdad por identidad de base: el id. Dos precauciones propias de JPA:
     *
     * 1. Hibernate.getClass() y no getClass() pelado. Una relacion LAZY entrega un
     *    proxy, que es una subclase generada, y el getClass() del proxy NO es igual
     *    al de la instancia real de la misma fila. Verificado contra esta base: el
     *    cliente id 1 cargado como proxy y cargado directo da getClass() distintos,
     *    asi que un equals() con getClass() los daria por distintos siendo la misma
     *    fila. Hibernate.getClass() desenvuelve el proxy y devuelve la clase real.
     *
     * 2. id null = entidad transitoria: solo es igual a si misma. Dos objetos nuevos
     *    con los mismos datos son cosas distintas mientras no se persistan, porque
     *    todavia no hay identidad de base que comparar.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((CajaTurno) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a proposito, y no derivado del id: al persistir, el id
     * pasa de null a un valor real, y un hashCode que dependiera de el cambiaria,
     * dejando a la entidad perdida dentro de cualquier HashSet donde ya estuviera.
     *
     * Se usa la clase literal y no getClass(), por lo mismo del punto 1: getClass()
     * sobre un proxy da otra clase, o sea otro hash, y el proxy y su instancia real
     * caerian en buckets distintos del Set.
     */
    @Override
    public int hashCode() {
        return CajaTurno.class.hashCode();
    }
}
