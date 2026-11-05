package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Un permiso del catálogo (por ejemplo {@code VENTAS_ANULAR}): una acción protegida que
 * se le habilita a un {@link Rol}. Entidad JPA mapeada a la tabla {@code permisos}.
 *
 * <p>Qué rol tiene qué permiso lo guarda {@code Rol.permisos} (tabla
 * {@code roles_permisos}); quien lo consulta es {@code PermissionManager}.</p>
 */
@Entity
@Table(name = "permisos")
public class Permiso {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Nombre del permiso, el que se compara en el código (ver constants.Permisos); es único.
    @Column(name = "nombre", nullable = false, unique = true, length = 100)
    private String nombre;

    @Column(name = "descripcion", length = 200)
    private String descripcion;

    // Área del sistema a la que pertenece (CAJA, VENTAS, ...); es opcional.
    @Column(name = "modulo", length = 50)
    private String modulo;

    // La base de datos asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Constructor vacío que JPA necesita para crear instancias al leer filas de la base. */
    public Permiso() {}

    public Integer getId() { return id; }

    public String getNombre() { return nombre; }

    public String getDescripcion() { return descripcion; }

    public String getModulo() { return modulo; }

    /** Devuelve el nombre del permiso, para mostrarlo tal cual. */
    @Override
    public String toString() {
        return nombre;
    }
}
