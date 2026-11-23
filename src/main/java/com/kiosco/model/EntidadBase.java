package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.MappedSuperclass;

import org.hibernate.Hibernate;

/**
 * Lo que tienen todas las tablas con id automático: el id y cómo saber si dos objetos son la
 * misma fila. Las demás entidades heredan de acá para no repetir ese código.
 * Ejemplo: dos objetos Producto con id 12 son "iguales" (son la misma fila).
 * @MappedSuperclass: el id va en la tabla de cada una; no existe una tabla "entidad_base".
 */
@MappedSuperclass
public abstract class EntidadBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id null
     * (entidad aún no guardada) solo es igual a sí misma.
     */
    @Override
    public boolean equals(Object objeto) {
        if (this == objeto) return true;
        if (objeto == null || Hibernate.getClass(this) != Hibernate.getClass(objeto)) return false;
        Integer otroId = ((EntidadBase) objeto).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al guardar
     * (null → valor) y la entidad se perdería dentro de un HashSet. Se usa
     * Hibernate.getClass() para que un proxy dé el mismo número que la clase real.
     */
    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
