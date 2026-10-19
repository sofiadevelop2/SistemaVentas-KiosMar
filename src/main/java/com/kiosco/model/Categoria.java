package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Categoría de productos (ej. bebidas, golosinas) que agrupa el catálogo y permite
 * ordenarlo.
 *
 * Entidad JPA (Java Persistence API, mapeo objeto-tabla) mapeada a la tabla
 * 'categorias'; cada instancia es una fila. Tiene un código rápido corto (hasta 10
 * caracteres) para buscarla y escribirla sin recorrer listas, y una marca de activa:
 * desactivar una categoría la oculta sin borrar los productos que ya tiene. La fecha
 * de creación la asigna la base de datos. Colabora con Producto, y el acceso a la base
 * lo hace {@code CategoriaDAO}.
 */
@Entity
@Table(name = "categorias")
public class Categoria {

    // Clave primaria; la genera la base con AUTO_INCREMENT (IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Nombre visible de la categoría (obligatorio).
    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    // Texto libre opcional que aclara qué incluye la categoría.
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    // Código corto para buscar la categoría rápido (hasta 10 caracteres).
    @Column(name = "codigo_rapido", length = 10)
    private String codigoRapido;

    // Marca de activa; es Boolean (no boolean) porque la columna admite NULL.
    @Column(name = "activa")
    private Boolean activa;

    // Alta de la categoría; la completa la base al insertar (no insertable desde JPA).
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Constructor vacío que exige JPA para crear las instancias al leer de la base. */
    public Categoria() {}

    /** Crea una categoría con id y nombre; sirve para armar referencias livianas. */
    public Categoria(Integer id, String nombre) {
        this.id = id;
        this.nombre = nombre;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public String getCodigoRapido() { return codigoRapido; }
    public void setCodigoRapido(String codigoRapido) { this.codigoRapido = codigoRapido; }

    /** Null-safe: la columna admite NULL, y una categoría sin marca no está activa. */
    public boolean isActiva() { return activa != null && activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    /** Muestra el nombre; es lo que se ve en combos y listas. Vacío si no tiene nombre. */
    @Override
    public String toString() { return nombre != null ? nombre : ""; }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((Categoria) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Categoria.class.hashCode();
    }
}
