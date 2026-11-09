package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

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
public class Categoria extends EntidadBase {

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
        setId(id);
        this.nombre = nombre;
    }

    // ── Getters y Setters ────────────────────────────────────────────────────

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public String getCodigoRapido() { return codigoRapido; }
    public void setCodigoRapido(String codigoRapido) { this.codigoRapido = codigoRapido; }

    /** Null-safe: la columna admite NULL, y una categoría sin marca no está activa. */
    public boolean isActiva() { return activa != null && activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    /** Muestra el nombre; es lo que se ve en combos y listas. Vacío si no tiene nombre. */
    @Override
    public String toString() { return nombre != null ? nombre : ""; }
}
