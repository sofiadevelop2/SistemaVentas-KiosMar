package com.kiosco.util;

import com.kiosco.constants.SinPermisoException;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Textos de error para el usuario que no dependen de ninguna pantalla: los usan tanto la UI
 * ({@code UiErrores}) como el presenter del punto de venta, que no puede conocer Swing.
 * Solo arma texto; mostrarlo es tarea de quien lo pide.
 */
public final class MensajesDeError {

    /** Texto que ve el usuario cuando la base no responde (el detalle técnico va al log). */
    public static final String SIN_CONEXION = "Se perdió la conexión con la base de datos.\n\n"
        + "Revisá que MySQL esté iniciado (WampServer en verde) y volvé a intentar.\n"
        + "Lo que estabas haciendo NO se guardó; si era una venta, el carrito sigue cargado.";

    /**
     * Se agrega al "No se pudo …" de una falla técnica (no de conexión ni de regla de negocio).
     * El texto de Hibernate o del driver no le sirve al cajero y puede mostrar nombres internos
     * (usuario de la base, tablas, columnas); completo queda en {@code ~/.kiosco-sistema/logs/kiosco.log}.
     */
    public static final String DETALLE_EN_EL_REGISTRO = "El detalle quedó en el registro del sistema.";

    private MensajesDeError() {}

    /**
     * Texto para una falla técnica: qué no se pudo hacer, sin el mensaje de la excepción.
     *
     * @param accion en infinitivo y minúscula: "guardar la venta", "buscar el producto"
     */
    public static String fallaTecnica(String accion) {
        return "No se pudo " + accion + ".\n\n" + DETALLE_EN_EL_REGISTRO;
    }

    /**
     * Versión corta, para la etiqueta roja de un diálogo chico: qué no se pudo hacer y, en la
     * línea siguiente, qué revisar. Sin el texto de la excepción, que va al log.
     *
     * @param accion en infinitivo y minúscula: "cambiar la contraseña"
     */
    public static String fallaBreve(String accion, Throwable e) {
        return "No se pudo " + accion + ".\n" + (siEsFalloDeConexion(e) != null
            ? "Revisá que MySQL esté iniciado (WampServer en verde)."
            : DETALLE_EN_EL_REGISTRO);
    }

    /**
     * Texto para un rechazo por permiso. Con la base caída, {@code GestorDePermisos} no puede
     * leer los permisos y niega por seguridad: sin esta verificación el usuario vería "Acción no
     * autorizada" y buscaría un problema de permisos que no existe.
     *
     * @param baseResponde si la base contesta ahora; si no, el texto es el de conexión
     */
    public static String sinPermiso(SinPermisoException e, boolean baseResponde) {
        return baseResponde ? "Acción no autorizada: " + e.getMessage() : SIN_CONEXION;
    }

    /**
     * Detecta si la falla se debe a que la base de datos está caída, colgada o inalcanzable.
     * En ese caso el mensaje de la excepción es técnico (Hibernate, HikariCP o el driver JDBC:
     * "could not extract ResultSet", "Communications link failure...") y no le sirve a un
     * cajero. Se recorren las causas buscando:
     * <ul>
     *   <li>el SQLState de conexión del estándar SQL (empieza con "08"), que informa
     *       cualquier driver JDBC;</li>
     *   <li>o, por nombre de clase y sin distinguir mayúsculas (Hibernate la llama
     *       {@code JDBCConnectionException}), las clases de conexión y de tiempo agotado.</li>
     * </ul>
     * No se depende de HikariCP ni del driver de MySQL.
     *
     * @return {@link #SIN_CONEXION} si la cadena de causas es de conexión, o null si no lo es
     *         (para que quien llama siga con su mensaje normal)
     */
    public static String siEsFalloDeConexion(Throwable e) {
        Throwable actual = e;
        int saltos = 0;
        while (actual != null && saltos < 15) {
            if (actual instanceof SQLException) {
                String estado = ((SQLException) actual).getSQLState();
                if (estado != null && estado.startsWith("08")) return SIN_CONEXION;
            }
            String nombreClase = actual.getClass().getName().toLowerCase(Locale.ROOT);
            if (nombreClase.contains("communications")
                    || nombreClase.contains("connectexception")
                    || nombreClase.contains("sockettimeout")
                    || nombreClase.contains("poolinitializationexception")
                    || nombreClase.contains("jdbcconnectionexception")
                    || nombreClase.contains("sqltransientconnectionexception")) {
                return SIN_CONEXION;
            }
            actual = actual.getCause();
            saltos++;
        }
        return null;
    }
}
