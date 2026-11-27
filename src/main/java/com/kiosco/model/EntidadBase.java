package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.MappedSuperclass;

import org.hibernate.Hibernate;

// DA a todas las tablas su número único (id) y la forma de comparar dos objetos.
// Lo que tienen todas las tablas con id automático: el id y cómo saber si dos objetos son la
// misma fila. Las demás entidades heredan de acá para no repetir ese código.
// Ej: dos objetos Producto con id 12 son "iguales" (son la misma fila).
// @MappedSuperclass: el id va en la tabla de cada una; no existe una tabla "entidad_base".
//
// Quién lo usa:
//   - otras clases del modelo: Auditoria, CajaMovimiento, CajaTurno y más.

@MappedSuperclass
public abstract class EntidadBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    // ¿Son el mismo registro? Dos objetos son iguales si son de la misma tabla y tienen el mismo id.
    // Ej: dos objetos Cliente con id 7 → iguales (son la misma fila de la base).
    // Uno todavía sin guardar (id vacío) solo es igual a sí mismo.
    // (Hibernate.getClass: por si Hibernate armó un objeto "de reemplazo" para la misma fila.)
    @Override
    public boolean equals(Object objeto) {
        if (this == objeto) return true;
        if (objeto == null || Hibernate.getClass(this) != Hibernate.getClass(objeto)) return false;
        Integer otroId = ((EntidadBase) objeto).getId();
        return id != null && id.equals(otroId);
    }

    // Un número que Java usa para ordenar los objetos en listas rápidas (HashSet, HashMap).
    // Es el mismo para toda la tabla, a propósito: si dependiera del id, cambiaría al guardar
    // (de vacío a 7) y el objeto "se perdería" dentro de esa lista.
    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
