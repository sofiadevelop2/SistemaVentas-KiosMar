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

// REPRESENTA un rol de usuario: un nombre que junta permisos.
// Ej: ADMINISTRADOR, VENDEDOR.
// Los permisos no se dan persona por persona: se le da un rol y la persona tiene lo que ese rol
// permite. Cada usuario tiene un rol. 

// Tabla: roles (y roles_permisos).

// Quién lo usa:
//   - UsuarioDAO (lee y guarda en la base).
//   - UsuarioService.
//   - pantallas: UsuarioDialog, UsuariosFrame.
//   - otras clases del modelo: Usuario.

@Entity
@Table(name = "roles")
public class Rol extends EntidadBase {

    // Nombre del rol; es único (no puede haber dos roles con el mismo nombre).
    @Column(name = "nombre", nullable = false, unique = true, length = 50)
    private String nombre;

    // Texto libre que explica para qué sirve el rol; es opcional.
    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // La base de datos asigna el valor por defecto (la fecha y hora de ese momento); Java no lo escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Permisos que habilita este rol. LAZY: no se cargan al leer un usuario o llenar un
    // combo de roles; solo los recorre la consulta JPQL de GestorDePermisos (por eso Java
    // no lo lee y el editor avisaría "sin uso").
    @SuppressWarnings("unused")
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "roles_permisos",
        joinColumns = @JoinColumn(name = "rol_id"),
        inverseJoinColumns = @JoinColumn(name = "permiso_id"))
    private Set<Permiso> permisos = new HashSet<>();

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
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

    // Devuelve el nombre del rol, para que se muestre tal cual en listas y combos de pantalla.
    @Override
    public String toString() {
        return nombre;
    }
}
