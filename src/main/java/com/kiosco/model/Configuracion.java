package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Una opción del sistema como par nombre/valor. Ejemplo: dias_plazo_fiado = "30".
 * El valor siempre es texto: pasarlo a número o elegir un valor por defecto lo hace
 * ConfiguracionService. Tabla: configuracion.
 */
@Entity
@Table(name = "configuracion")
public class Configuracion extends EntidadBase {

    // Nombre de la opción; es único (una fila por opción).
    @Column(name = "clave", nullable = false, unique = true, length = 100)
    private String clave;

    @Column(name = "valor", columnDefinition = "TEXT")
    private String valor;

    // Texto que explica para qué sirve la opción; es opcional.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // La base la pone al insertar y la actualiza sola en cada cambio; JPA no la escribe.
    @Column(name = "fecha_actualizacion", insertable = false, updatable = false)
    private LocalDateTime fechaActualizacion;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public Configuracion() {}

    public Configuracion(String clave, String valor, String descripcion) {
        this.clave = clave;
        this.valor = valor;
        this.descripcion = descripcion;
    }

    public String getClave() { return clave; }

    public String getValor() { return valor; }
    public void setValor(String valor) { this.valor = valor; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
}
