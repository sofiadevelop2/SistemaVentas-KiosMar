package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Configuracion;

import java.sql.SQLException;
import java.util.List;


// Lee y guarda las opciones del sistema, como "nombre = valor".
// Ej: "dias_plazo_fiado" = "30".
// No revisa permisos: eso lo hace ConfiguracionService.
// Camino: ConfiguracionService → este DAO → la base (la conexión la abre y cierra BaseDeDatos).
public class ConfiguracionDAO {

    // ─── Leer ───

    // El valor de una opción, o null si no existe. Ej: "nombre_negocio" → "KiosMar".
    public String findValorByClave(String clave) throws SQLException {
        List<String> valores = BaseDeDatos.leer("Error al leer la configuración " + clave, em ->
            em.createQuery("SELECT c.valor FROM Configuracion c WHERE c.clave = :clave", String.class)
                .setParameter("clave", clave)
                .getResultList());
        return valores.isEmpty() ? null : valores.get(0);
    }

    // ─── Guardar ───

    // Guarda una opción: si existe, le cambia el valor; si no, la crea.
    // Ej: upsert("dias_plazo_fiado", "15", null). La descripción solo cambia si viene.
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
