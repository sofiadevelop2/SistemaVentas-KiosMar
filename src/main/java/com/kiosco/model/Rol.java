package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.JoinColumn;
import javax.persistence.JoinTable;
import javax.persistence.ManyToMany;
import javax.persistence.Table;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Rol de usuario (por ejemplo administrador o cajero): un nombre que agrupa los permisos
 * que recibe quien lo tiene asignado. Así los permisos no se dan usuario por usuario,
 * sino que se asigna un rol y el usuario hereda lo que ese rol permite.
 *
 * Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a la tabla 'roles'. Cada {@code Usuario} tiene exactamente un rol. Sus permisos
 * están en {@link #permisos} (tabla intermedia {@code roles_permisos}); quien los consulta
 * es {@code PermissionManager}. La decisión de si un rol es el de administrador la toma
 * {@code Roles.esAdministrador} comparando el nombre.
 */
@Entity
@Table(name = "roles")
public class Rol extends EntidadBase {

    // Nombre del rol; es único (no puede haber dos roles con el mismo nombre).
    @Column(name = "nombre", nullable = false, unique = true, length = 50)
    private String nombre;

    // Texto libre que explica para qué sirve el rol; es opcional.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // La base de datos asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Permisos que habilita este rol. LAZY: no se cargan al leer un usuario o llenar un
    // combo de roles; solo los recorre la consulta JPQL de PermissionManager.
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "roles_permisos",
        joinColumns = @JoinColumn(name = "rol_id"),
        inverseJoinColumns = @JoinColumn(name = "permiso_id"))
    private Set<Permiso> permisos = new HashSet<>();

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public Rol() {}

    public Rol(Integer id, String nombre, String descripcion) {
        setId(id);
        this.nombre = nombre;
        this.descripcion = descripcion;
    }

    // Getters y setters

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    /** Devuelve el nombre del rol, para que se muestre tal cual en listas y combos de pantalla. */
    @Override
    public String toString() {
        return nombre;
    }
}
