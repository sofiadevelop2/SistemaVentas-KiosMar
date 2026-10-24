package com.kiosco.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

import org.hibernate.JDBCException;
import org.hibernate.Session;

import com.kiosco.model.ConfiguracionItem;
import com.kiosco.infra.HibernateUtil;

/**
 * DAO (objeto de acceso a datos: la clase que habla con la base) de la configuración del
 * sistema. Las opciones (por ejemplo, días de plazo del fiado o minutos de bloqueo por
 * inactividad) se guardan como pares clave-valor en la tabla {@code configuracion}, con
 * una descripción legible para mostrar en la pantalla de Configuración.
 *
 * <ul>
 *   <li>Usa SQL nativo (escrito a mano con JDBC) y no JPA, porque la tabla no está
 *       mapeada como entidad ({@code @Entity}).</li>
 *   <li>El SQL corre sobre la {@code Connection} (conexión JDBC con la base) que entrega
 *       el EntityManager. Esa conexión sale del pool de conexiones HikariCP, que reutiliza
 *       conexiones abiertas en lugar de abrir una nueva por cada consulta.</li>
 *   <li>El upsert (insertar o, si ya existe, actualizar) usa {@code ON DUPLICATE KEY
 *       UPDATE}, sintaxis propia de MySQL.</li>
 *   <li>Lo usa {@code ConfiguracionService}, que es quien exige el permiso para
 *       modificar; este DAO no controla permisos.</li>
 * </ul>
 */
public class ConfiguracionDAO {

    /**
     * Bloque de trabajo JDBC que recibe la conexión y devuelve un resultado. Permite
     * escribir cada consulta como una lambda y que {@link #conEm} se ocupe de abrir y
     * cerrar el EntityManager.
     */
    @FunctionalInterface
    private interface SqlWork<T> {
        T execute(Connection conn) throws SQLException;
    }

    /**
     * Ejecuta una lectura sobre la Connection del EntityManager y cierra el EntityManager
     * al terminar. Hibernate envuelve los errores de SQL en una {@code JDBCException}; acá
     * se desenvuelve y se re-lanza la {@code SQLException} original, para que quien llama
     * reciba el mismo tipo de error que con JDBC puro.
     */
    private <T> T conEm(SqlWork<T> work) throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.unwrap(Session.class).doReturningWork(work::execute);
        } catch (JDBCException e) {
            throw e.getSQLException();
        } finally {
            em.close();
        }
    }

    /**
     * Todas las opciones de configuración (clave, valor, descripción), ordenadas por clave.
     * Es lo que muestra la pantalla de Configuración para que se puedan editar.
     */
    public List<ConfiguracionItem> findAll() throws SQLException {
        String sql = "SELECT clave, valor, descripcion FROM configuracion ORDER BY clave";
        return conEm(conn -> {
            List<ConfiguracionItem> list = new ArrayList<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql);
                 ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    ConfiguracionItem it = new ConfiguracionItem();
                    it.setClave(rs.getString("clave"));
                    it.setValor(rs.getString("valor"));
                    it.setDescripcion(rs.getString("descripcion"));
                    list.add(it);
                }
            }
            return list;
        });
    }

    /**
     * Todas las opciones como mapa clave-valor (sin descripción), conservando el orden por
     * clave. Se usa un {@code LinkedHashMap} justamente para que el orden del
     * {@code ORDER BY} no se pierda al pasar a mapa.
     */
    public Map<String, String> findAllAsMap() throws SQLException {
        String sql = "SELECT clave, valor FROM configuracion ORDER BY clave";
        return conEm(conn -> {
            Map<String, String> map = new LinkedHashMap<>();
            try (PreparedStatement pstmt = conn.prepareStatement(sql);
                 ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("clave"), rs.getString("valor"));
                }
            }
            return map;
        });
    }

    /**
     * Valor guardado para una clave.
     *
     * @param clave nombre de la opción (por ejemplo {@code dias_plazo_fiado})
     * @return el valor tal como está en la base (texto), o {@code null} si la clave no existe.
     *         Decidir qué valor por defecto usar en ese caso es tarea del service
     */
    public String findValorByClave(String clave) throws SQLException {
        String sql = "SELECT valor FROM configuracion WHERE clave = ?";
        return conEm(conn -> {
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, clave);
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString("valor");
                    }
                }
            }
            return null;
        });
    }

    /**
     * Inserta la clave o, si ya existe, actualiza su valor (upsert), en una sola sentencia
     * y dentro de una transacción propia.
     *
     * <p>La descripción solo se pisa si viene informada: {@code COALESCE} devuelve el
     * primer valor no nulo, así que con {@code descripcion == null} se conserva la que ya
     * estaba guardada. Así se puede cambiar un valor sin tener que reenviar su descripción.</p>
     *
     * @param clave       nombre de la opción; obligatorio
     * @param valor       nuevo valor, siempre como texto
     * @param descripcion texto explicativo de la opción; puede ser {@code null}
     * @throws IllegalArgumentException si la clave es nula o está en blanco
     * @throws SQLException             si falla la base; antes se hace rollback (se deshace
     *                                  la transacción para no dejar cambios a medias)
     */
    public void upsert(String clave, String valor, String descripcion) throws SQLException {
        if (clave == null || clave.trim().isEmpty()) {
            throw new IllegalArgumentException("clave requerida");
        }
        String sql = "INSERT INTO configuracion (clave, valor, descripcion) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE valor = VALUES(valor), descripcion = COALESCE(VALUES(descripcion), descripcion)";

        // 1) abrir transacción, 2) ejecutar el SQL nativo, 3) confirmar (commit).
        // Si algo falla se deshace (rollback) y siempre se cierra el EntityManager.
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            em.getTransaction().begin();
            em.unwrap(Session.class).doWork(conn -> {
                try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                    pstmt.setString(1, clave);
                    pstmt.setString(2, valor);
                    pstmt.setString(3, descripcion);
                    pstmt.executeUpdate();
                }
            });
            em.getTransaction().commit();
        } catch (JDBCException e) {
            // Error de SQL: se deshace y se entrega la SQLException original.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e.getSQLException();
        } catch (RuntimeException e) {
            // Cualquier otro error inesperado: se deshace y se propaga tal cual.
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            throw e;
        } finally {
            em.close();
        }
    }
}
