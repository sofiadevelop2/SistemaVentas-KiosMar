package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA una fila de Logs: quién hizo qué, sobre qué y cuándo.
//
// Ejemplo: rocio · ANULAR_VENTA · ventas 124 · "Motivo: se equivocó" · 23/11 18:30.
// - El usuario se carga junto (EAGER) porque la pantalla muestra su nombre.
// - La acción es texto (no un ENUM de la base): agregar una acción nueva no cambia la tabla.
// - La fecha la pone la base.
// Tabla: auditoria.
//
// Quién lo usa:
//   - AuditoriaDAO, UsuarioDAO (lee y guarda en la base).
//   - AuditoriaService.
//   - pantallas: LogsActividadFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "auditoria")
public class Auditoria extends EntidadBase {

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

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Auditoria() {}

    // Arma un registro con todos sus datos. fechaAccion se completa con la hora
    // actual solo para que el objeto sea coherente en memoria; al insertar, la fecha
    // que vale es la que estampa la base.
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

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public String getTablaAfectada() { return tablaAfectada; }
    public void setTablaAfectada(String tablaAfectada) { this.tablaAfectada = tablaAfectada; }

    public void setRegistroId(Integer registroId) { this.registroId = registroId; }

    public String getAccion() { return accion; }
    public void setAccion(String accion) { this.accion = accion; }

    public void setValoresAnteriores(String valoresAnteriores) { this.valoresAnteriores = valoresAnteriores; }

    public String getValoresNuevos() { return valoresNuevos; }
    public void setValoresNuevos(String valoresNuevos) { this.valoresNuevos = valoresNuevos; }

    public LocalDateTime getFechaAccion() { return fechaAccion; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    // Texto corto para listas y logs: acción, tabla, fecha, id del registro y usuario.
    @Override
    public String toString() {
        return String.format("%s - %s en %s (ID: %d) - %s",
            accion, tablaAfectada, fechaAccion, registroId,
            usuario != null ? usuario.getUsername() : "Usuario");
    }
}
