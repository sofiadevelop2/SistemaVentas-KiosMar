package com.kiosco.dao;

import com.kiosco.infra.BaseDeDatos;
import com.kiosco.model.Configuracion;

import java.sql.SQLException;
import java.util.List;


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE la tabla de configuración (lo que se ve en la pantalla Configuración).
// Cada fila es una opción con su valor: "nombre de la opción" = "valor".
// Ej: "nombre_negocio" = "KiosMar" · "dias_plazo_fiado" = "30"
//
// Quién lo usa: ConfiguracionService (que revisa los permisos).
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - BaseDeDatos.enTransaccion(..., em -> { ... }): abre la conexión, hace lo de adentro y lo confirma; si algo falla, deshace todo.
// - em.persist(x): guardar x en la base (una fila nueva).
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - setParameter("x", valor): completar el hueco :x de la pregunta con un valor.
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - WHERE: "solo los que cumplen...".
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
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
