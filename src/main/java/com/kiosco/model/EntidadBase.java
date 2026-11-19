package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.MappedSuperclass;

import org.hibernate.Hibernate;

/**
 * Lo que tienen en común todas las entidades con id autonumérico: el id y la regla de
 * igualdad. Cada entidad hereda de acá en lugar de repetir el mismo código.
 *
 * @MappedSuperclass: JPA lleva el campo id a la tabla de cada subclase
 * (columna id, generada por la base con AUTO_INCREMENT). No hay una tabla
 * "entidad_base".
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
