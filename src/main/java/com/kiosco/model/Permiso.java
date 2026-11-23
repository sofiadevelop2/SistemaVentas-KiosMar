package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Un permiso: algo que se puede hacer y está protegido. Ejemplo: VENTAS_ANULAR.
 * Se le da a un Rol (tabla roles_permisos), no a cada usuario. Lo consulta GestorDePermisos.
 * Tabla: permisos.
 */
@Entity
@Table(name = "permisos")
public class Permiso extends EntidadBase {

    // Nombre del permiso, el que se compara en el código (ver constants.Permisos); es único.
    @Column(name = "nombre", nullable = false, unique = true, length = 100)
    private String nombre;

    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // Área del sistema a la que pertenece (CAJA, VENTAS, ...); es opcional.
    @Column(name = "modulo", length = 50)
    private String modulo;

    // La base de datos asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public Permiso() {}

    public String getNombre() { return nombre; }

    public String getDescripcion() { return descripcion; }

    public String getModulo() { return modulo; }

    /** Devuelve el nombre del permiso, para mostrarlo tal cual. */
    @Override
    public String toString() {
        return nombre;
    }
}
