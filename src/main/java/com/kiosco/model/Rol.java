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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA un rol de usuario: un nombre que junta permisos.
//
// Ej: ADMINISTRADOR, VENDEDOR.
// Los permisos no se dan persona por persona: se le da un rol y la persona tiene lo que ese rol
// permite. Cada usuario tiene un rol. Tabla: roles (y roles_permisos).
//
// Quién lo usa:
//   - UsuarioDAO (lee y guarda en la base).
//   - UsuarioService.
//   - pantallas: UsuarioDialog, UsuariosFrame.
//   - otras clases del modelo: Usuario.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToMany: "muchos con muchos". Ej: un rol tiene muchos permisos y un permiso está en muchos roles.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - @JoinTable: la tabla del medio que une los dos lados (ej. roles_permisos).
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - List / Set: una lista de cosas (Set = sin repetidos).
// ═══════════════════════════════════════════════════════════════════════════════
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
