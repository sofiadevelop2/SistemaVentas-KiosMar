package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Configuracion;

import java.sql.SQLException;
import java.util.List;


/**
 * Lee y escribe la tabla configuracion: las opciones del sistema, como pares nombre/valor.
 * Ejemplo: findValorByClave("dias_plazo_fiado") → "30".
 * No revisa permisos: eso lo hace ConfiguracionService.
 */
public class ConfiguracionDAO {

    /**
     * El valor guardado de una opción, como texto, o null si no existe.
     * Ejemplo: findValorByClave("nombre_negocio") → "KiosMar". Qué hacer si es null lo decide el service.
     */
    public String findValorByClave(String clave) throws SQLException {
        List<String> valores = BaseDeDatos.leer("Error al leer la configuración " + clave, em ->
            em.createQuery("SELECT c.valor FROM Configuracion c WHERE c.clave = :clave", String.class)
                .setParameter("clave", clave)
                .getResultList());
        return valores.isEmpty() ? null : valores.get(0);
    }

    /**
     * Guarda una opción: si existe le cambia el valor; si no, la crea ("upsert" = update o insert).
     * Ejemplo: upsert("dias_plazo_fiado", "15", null).
     * La descripción solo se cambia si viene; con null queda la que estaba.
     * Sin clave → error.
     */
    public void upsert(String clave, String valor, String descripcion) throws SQLException {
        if (clave == null || clave.trim().isEmpty()) {
            throw new IllegalArgumentException("clave requerida");
        }
        BaseDeDatos.enTransaccion("Error al guardar la configuración " + clave, em -> {
            List<Configuracion> existentes = em.createQuery(
                "SELECT c FROM Configuracion c WHERE c.clave = :clave", Configuracion.class)
                .setParameter("clave", clave)
                .getResultList();
            if (existentes.isEmpty()) {
                em.persist(new Configuracion(clave, valor, descripcion));
            } else {
                Configuracion opcion = existentes.get(0);
                opcion.setValor(valor);
                if (descripcion != null) opcion.setDescripcion(descripcion);
            }
        });
    }
}
