package com.kiosco.model;

import javax.persistence.*;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA una categoría de productos (una fila de la tabla categorias).
//
// Ej: Bebidas, Golosinas, Helados.
// Tiene un código rápido (hasta 10 letras) y la marca "activa": desactivarla la oculta sin
// tocar sus productos. Tabla: categorias.
//
// Quién lo usa:
//   - CategoriaDAO, ProductoDAO (lee y guarda en la base).
//   - CategoriaService, ProductoService.
//   - pantallas: CategoriaDialog, CategoriasFrame, PriceUpdateFrame y otras.
//   - otras clases del modelo: Producto.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - Boolean (con mayúscula): sí / no / vacío (null). boolean (minúscula): solo sí / no.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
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

    // Alta de la categoría; la completa la base al insertar (Java no la escribe).
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public Categoria() {}

    // Crea una categoría con id y nombre; sirve para armar un objeto chico (solo número y nombre), por ejemplo para un combo.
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

    // Seguro si está vacío: la columna admite NULL, y una categoría sin marca no está activa.
    public boolean isActiva() { return activa != null && activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    // Muestra el nombre; es lo que se ve en combos y listas. Vacío si no tiene nombre.
    @Override
    public String toString() { return nombre != null ? nombre : ""; }
}
