package com.kiosco.infra;

import java.sql.SQLException;

import javax.persistence.EntityManager;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El "portero" de la base de datos: abre la conexión, deja hacer el trabajo y la cierra.
// Cada vez que un DAO usa la base pasan siempre los mismos pasos (abrir, trabajar, cerrar).
// Esos pasos están escritos UNA vez acá; el DAO solo escribe "el trabajo".
//
// Ej: un DAO que lee
//   return BaseDeDatos.leer("Error al buscar categorías", em ->
//       em.createQuery("SELECT c FROM Categoria c", Categoria.class).getResultList());
// Ej: un DAO que guarda
//   BaseDeDatos.enTransaccion("Error al guardar cliente", em -> em.persist(cliente));
//
// Así nunca queda una conexión abierta por olvido.
//
// Quién lo usa: todos los DAO. La conexión en sí la da HibernateUtil.
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - em -> ...: una "lambda": un pedazo de código que se le pasa a otro método para que lo
//   ejecute. Acá es "el trabajo" que se hace con la conexión.
// - transacción: un grupo de cambios que se guarda TODO junto, o NADA.
// - commit: confirmar la transacción (recién ahí queda guardado).
// - rollback: deshacer la transacción (como si nunca hubiera pasado).
// - try / catch / finally: intentar algo / qué hacer si falla / qué hacer SIEMPRE al final.
// - throw: avisar un error hacia arriba (al service, que lo muestra en pantalla).
// - <T>: "cualquier tipo". Ej: leer puede devolver una lista de clientes o un número.
// - interface: un "molde" que dice qué forma tiene algo, sin el código adentro.
// ═══════════════════════════════════════════════════════════════════════════════
public final class BaseDeDatos {

    // Nadie crea objetos de esta clase: se usa directo, BaseDeDatos.leer(...).
    private BaseDeDatos() {}

    // ─── Los "moldes" del trabajo ───

    // Molde de un trabajo que LEE y devuelve algo. Es lo que se escribe como lambda:
    // em -> em.createQuery(...).getResultList()
    @FunctionalInterface
    public interface Consulta<T> {
        T con(EntityManager em) throws SQLException;
    }

    // Molde de un trabajo que GUARDA y no devuelve nada. Ej: em -> em.persist(cliente)
    @FunctionalInterface
    public interface Trabajo {
        void con(EntityManager em) throws SQLException;
    }

    // ─── Leer ───

    // Para leer (no cambia nada, así que no hace falta transacción).
    // Ej: leer("Error al buscar clientes", em -> ...) → la lista de clientes.
    // Si falla, avisa: "Error al buscar clientes: <qué pasó>".
    public static <T> T leer(String errorAlLeer, Consulta<T> consulta) throws SQLException {
        // 1) Abrir la conexión.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            // 2) Hacer el trabajo y devolver lo que encontró.
            return consulta.con(em);
        } catch (Exception e) {
            // Si falla: avisar con el texto que se pasó.
            throw new SQLException(errorAlLeer + ": " + e.getMessage(), e);
        } finally {
            // 3) Siempre (haya error o no): cerrar la conexión.
            em.close();
        }
    }

    // ─── Guardar ───

    // Para guardar, cambiar o borrar. Usa una transacción: o se guarda todo, o nada.
    // Ej: guardar un cliente y su cuenta para fiar → quedan los dos, o ninguno.
    public static void enTransaccion(String errorAlGuardar, Trabajo trabajo) throws SQLException {
        // 1) Abrir la conexión y empezar la transacción.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            // 2) Hacer el trabajo.
            trabajo.con(em);
            // 3) Confirmar: recién acá queda guardado.
            em.getTransaction().commit();
        } catch (Exception e) {
            // Si falla: deshacer todo y avisar.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw new SQLException(errorAlGuardar + ": " + e.getMessage(), e);
        } finally {
            // 4) Siempre: cerrar la conexión.
            em.close();
        }
    }
}
