package com.kiosco.service;

import com.kiosco.infra.HibernateUtil;
import com.kiosco.model.Categoria;

import javax.persistence.EntityManager;

/**
 * Datos que varios tests necesitan para poder guardar un producto por el service, que desde la
 * tanda 281 exige categoría y precio de costo. Se crean directo en la base, sin pasar por las
 * validaciones de categoría, porque no son lo que se prueba.
 */
final class DatosDePrueba {

    private DatosDePrueba() {}

    /** Una categoría activa nueva, con nombre único (solo letras, como pide la regla). */
    static Categoria categoria() {
        String unico = Long.toString(System.nanoTime(), 26).chars()
            .mapToObj(c -> String.valueOf((char) (Character.isDigit(c) ? 'a' + (c - '0') : c + 10)))
            .collect(java.util.stream.Collectors.joining());
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            Categoria c = new Categoria();
            c.setNombre("Prueba " + unico);
            c.setActiva(true);
            em.persist(c);
            em.getTransaction().commit();
            return c;
        } finally {
            em.close();
        }
    }
}
