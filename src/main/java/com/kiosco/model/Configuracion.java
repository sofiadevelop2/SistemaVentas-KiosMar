package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Una opción de configuración del sistema guardada como par clave-valor (por ejemplo
 * {@code dias_plazo_fiado = 30}). Entidad JPA mapeada a la tabla {@code configuracion}.
 *
 * <p>El valor siempre es texto: convertirlo a número o decidir un valor por defecto es
 * tarea de {@code ConfiguracionService}.</p>
 */
@Entity
@Table(name = "configuracion")
public class Configuracion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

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

    public Integer getId() { return id; }

    public String getClave() { return clave; }

    public String getValor() { return valor; }
    public void setValor(String valor) { this.valor = valor; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
}
