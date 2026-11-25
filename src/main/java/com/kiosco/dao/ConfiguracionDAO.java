package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Configuracion;

import java.sql.SQLException;
import java.util.List;


// ESCRIBE y LEE la tabla de configuración (lo que se ve en la pantalla Configuración).
// Cada fila es una opción con su valor: "nombre de la opción" = "valor".
// Ej: "nombre_negocio" = "KiosMar" · "dias_plazo_fiado" = "30"
//
// Quién lo usa: ConfiguracionService (que revisa los permisos).
public class ConfiguracionDAO {

    // ─── Leer una opción ───

    // El valor de una opción, o null si no existe. Ej: "nombre_negocio" → "KiosMar".
    public String findValorByClave(String clave) throws SQLException {
        List<String> valores = BaseDeDatos.leer("Error al leer la configuración " + clave, em ->
            em.createQuery("SELECT c.valor FROM Configuracion c WHERE c.clave = :clave", String.class)  // el valor de esa opción
                .setParameter("clave", clave)
                .getResultList());
        return valores.isEmpty() ? null : valores.get(0);  // si no está → null
    }

    // ─── Guardar una opción ───

    // Guarda una opción: si ya existe le cambia el valor; si no, la crea.
    // Ej: "dias_plazo_fiado" = "15". La descripción solo cambia si viene una.
    public void upsert(String clave, String valor, String descripcion) throws SQLException {
        if (clave == null || clave.trim().isEmpty()) {
            throw new IllegalArgumentException("clave requerida");
        }
        BaseDeDatos.enTransaccion("Error al guardar la configuración " + clave, em -> {
            List<Configuracion> existentes = em.createQuery(
                "SELECT c FROM Configuracion c WHERE c.clave = :clave", Configuracion.class)  // ¿ya existe esa opción?
                .setParameter("clave", clave)
                .getResultList();
            if (existentes.isEmpty()) {
                em.persist(new Configuracion(clave, valor, descripcion));  // no existe → se crea
            } else {
                Configuracion opcion = existentes.get(0);
                opcion.setValor(valor);  // existe → se cambia el valor
                if (descripcion != null) opcion.setDescripcion(descripcion);
            }
        });
    }
}
