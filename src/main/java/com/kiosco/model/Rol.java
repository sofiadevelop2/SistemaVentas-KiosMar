package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Rol de usuario (por ejemplo administrador o cajero): un nombre que agrupa los permisos
 * que recibe quien lo tiene asignado. Así los permisos no se dan usuario por usuario,
 * sino que se asigna un rol y el usuario hereda lo que ese rol permite.
 *
 * Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a la tabla 'roles'. Cada {@code Usuario} tiene exactamente un rol. Esta clase
 * sólo guarda nombre y descripción: la lista de permisos del rol la resuelve
 * {@code PermissionManager} consultando la base, y la decisión de si un rol es el de
 * administrador la toma {@code Roles.esAdministrador} comparando el nombre.
 */
@Entity
@Table(name = "roles")
public class Rol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Nombre del rol; es único (no puede haber dos roles con el mismo nombre).
    @Column(name = "nombre", nullable = false, unique = true, length = 50)
    private String nombre;

    // Texto libre que explica para qué sirve el rol; es opcional.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // La base de datos asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public Rol() {}

    public Rol(Integer id, String nombre, String descripcion) {
        this.id = id;
        this.nombre = nombre;
        this.descripcion = descripcion;
    }

    // Getters y setters
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    /** Devuelve el nombre del rol, para que se muestre tal cual en listas y combos de pantalla. */
    @Override
    public String toString() {
        return nombre;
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
        Integer otroId = ((Rol) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Rol.class.hashCode();
    }
}
