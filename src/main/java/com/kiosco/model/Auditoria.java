package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Registro de auditoría: deja constancia de quién hizo qué acción sobre qué
 * registro de qué tabla, con los valores anteriores y nuevos. Es el "libro de
 * actas" del sistema: permite reconstruir quién cambió un precio, anuló una venta
 * o exportó un reporte, y cuándo.
 *
 * Entidad JPA (Java Persistence API, estándar de mapeo objeto-tabla que usa
 * Hibernate) mapeada a la tabla 'auditoria'. Cada instancia es una fila. Las filas
 * las escribe {@code AuditoriaDAO.insert} (en su propia transacción) a pedido de los
 * services, y las lee la pantalla de logs a través de {@code AuditoriaService}.
 * Colabora con Usuario.
 *
 * <ul>
 *   <li>El usuario se carga EAGER (junto con la auditoría, en la misma consulta) porque
 *   la UI (interfaz de usuario) muestra su nombre. Con LAZY (carga recién al pedirlo)
 *   fallaría si la sesión ya está cerrada.</li>
 *   <li>'accion' es VARCHAR(50) y no un ENUM, para admitir INSERT/UPDATE/DELETE y también
 *   acciones largas de los services (CC_PAGO, UPDATE_LIMITE_CC,
 *   EXPORTAR_REPORTE_STOCK_CSV, ...) sin tocar la estructura de la base.</li>
 *   <li>'fecha_accion' la estampa la base de datos (DEFAULT CURRENT_TIMESTAMP), por eso
 *   no es insertable ni actualizable desde JPA.</li>
 *   <li>La columna 'mensaje' de la tabla no se mapea porque el dominio no la usa.</li>
 * </ul>
 */
@Entity
@Table(name = "auditoria")
public class Auditoria {

    // Clave primaria; la genera la base con AUTO_INCREMENT (IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Usuario que realizó la acción.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Nombre de la tabla sobre la que se actuó (ej. ventas, productos).
    @Column(name = "tabla_afectada", nullable = false, length = 50)
    private String tablaAfectada;

    // Id de la fila afectada dentro de esa tabla (0 si la acción no apunta a una fila puntual).
    @Column(name = "registro_id", nullable = false)
    private Integer registroId;

    @Column(name = "accion", nullable = false, length = 50)
    private String accion; // INSERT, UPDATE, DELETE u otras acciones del service

    // Estado del registro antes de la acción, como texto libre (null en altas).
    @Column(name = "valores_anteriores", columnDefinition = "TEXT")
    private String valoresAnteriores;

    // Estado del registro después de la acción, como texto libre (null en bajas).
    @Column(name = "valores_nuevos", columnDefinition = "TEXT")
    private String valoresNuevos;

    // Momento de la acción; lo completa la base al insertar (ver nota de la clase).
    @Column(name = "fecha_accion", insertable = false, updatable = false)
    private LocalDateTime fechaAccion;

    // Dirección IP desde donde se hizo la acción; 45 caracteres alcanzan para IPv6.
    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    /** Constructor vacío que exige JPA para crear las instancias al leer de la base. */
    public Auditoria() {}

    /**
     * Arma un registro con todos sus datos. {@code fechaAccion} se completa con la hora
     * actual solo para que el objeto sea coherente en memoria; al insertar, la fecha
     * que vale es la que estampa la base.
     */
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

    /** Texto corto para listas y logs: acción, tabla, fecha, id del registro y usuario. */
    @Override
    public String toString() {
        return String.format("%s - %s en %s (ID: %d) - %s",
            accion, tablaAfectada, fechaAccion, registroId,
            usuario != null ? usuario.getUsername() : "Usuario");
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
        Integer otroId = ((Auditoria) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Auditoria.class.hashCode();
    }
}
