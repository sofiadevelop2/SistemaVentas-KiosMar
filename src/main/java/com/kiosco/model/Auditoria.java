package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'auditoria'.
 *
 * usuario es @ManyToOne EAGER (la UI usa getUsuario().getNombreCompleto()/getId()).
 * 'accion' era ENUM('INSERT','UPDATE','DELETE') → migrado a VARCHAR(50) para que
 * 'validate' acepte el mapeo String y para no perder las acciones largas que
 * registra el service (CC_PAGO, UPDATE_LIMITE_CC, EXPORTAR_REPORTE_STOCK_CSV, ...).
 * 'fecha_accion' la estampa la BD (DEFAULT CURRENT_TIMESTAMP): insertable/updatable=false.
 * La columna 'mensaje' de la tabla queda sin mapear (no se usa en el dominio).
 */
@Entity
@Table(name = "auditoria")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "tabla_afectada", nullable = false, length = 50)
    private String tablaAfectada;

    @Column(name = "registro_id", nullable = false)
    private Integer registroId;

    @Column(name = "accion", nullable = false, length = 50)
    private String accion; // INSERT, UPDATE, DELETE u otras acciones del service

    @Column(name = "valores_anteriores", columnDefinition = "TEXT")
    private String valoresAnteriores;

    @Column(name = "valores_nuevos", columnDefinition = "TEXT")
    private String valoresNuevos;

    @Column(name = "fecha_accion", insertable = false, updatable = false)
    private LocalDateTime fechaAccion;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    public Auditoria() {}

    public Auditoria(Usuario usuario, String tablaAfectada, Integer registroId,
                    String accion, String valoresAnteriores, String valoresNuevos,
                    String ipAddress) {
        this.usuario = usuario;
        this.tablaAfectada = tablaAfectada;
        this.registroId = registroId;
        this.accion = accion;
        this.valoresAnteriores = valoresAnteriores;
        this.valoresNuevos = valoresNuevos;
        this.ipAddress = ipAddress;
        this.fechaAccion = LocalDateTime.now();
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public String getTablaAfectada() { return tablaAfectada; }
    public void setTablaAfectada(String tablaAfectada) { this.tablaAfectada = tablaAfectada; }

    public Integer getRegistroId() { return registroId; }
    public void setRegistroId(Integer registroId) { this.registroId = registroId; }

    public String getAccion() { return accion; }
    public void setAccion(String accion) { this.accion = accion; }

    public String getValoresAnteriores() { return valoresAnteriores; }
    public void setValoresAnteriores(String valoresAnteriores) { this.valoresAnteriores = valoresAnteriores; }

    public String getValoresNuevos() { return valoresNuevos; }
    public void setValoresNuevos(String valoresNuevos) { this.valoresNuevos = valoresNuevos; }

    public LocalDateTime getFechaAccion() { return fechaAccion; }
    public void setFechaAccion(LocalDateTime fechaAccion) { this.fechaAccion = fechaAccion; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    @Override
    public String toString() {
        return String.format("%s - %s en %s (ID: %d) - %s",
            accion, tablaAfectada, fechaAccion, registroId,
            usuario != null ? usuario.getUsername() : "Usuario");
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
        Integer otroId = ((Auditoria) o).getId();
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
        return Auditoria.class.hashCode();
    }
}
