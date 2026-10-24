package com.kiosco.ui.soporte;

import com.kiosco.infra.HibernateUtil;
import java.awt.Component;

import javax.swing.JOptionPane;

import com.kiosco.constants.SinPermisoException;

/**
 * Punto único para avisarle al usuario que algo falló.
 * <p>
 * Las pantallas atrapan las excepciones que suben desde los services y llaman acá en lugar
 * de armar su propio {@code JOptionPane}; así todos los errores se ven y se registran igual.
 * <p>
 * Centraliza, para la capa de pantallas (UI, interfaz de usuario), qué diálogo se muestra
 * y con qué severidad se registra en el log (SLF4J, biblioteca de logging), de modo que
 * ambas cosas coincidan y el formato del mensaje se cambie en un solo lugar.
 *
 * La severidad se elige según la consecuencia real:
 * <ul>
 *   <li>{@link #operacion} → ERROR. Lo que el usuario pidió no se hizo.</li>
 *   <li>{@link #carga} → WARN. Falló algo secundario y la pantalla sigue usable.</li>
 *   <li>{@link #sinPermiso} → INFO. No es una falla del sistema.</li>
 * </ul>
 * Una falta de permiso no es ninguna de las dos primeras: el sistema funcionó como debía.
 * Por eso {@code operacion()} y {@code carga()} la detectan y la desvían a
 * {@code sinPermiso()}, así un catch genérico no puede presentarla como si el programa se
 * hubiera roto.
 * <p>
 * Si la causa es una base de datos inalcanzable, el mensaje técnico se reemplaza por uno en
 * lenguaje llano (ver {@link #mensajeSiEsFalloDeConexion}). El detalle completo, con el
 * rastro de la excepción, queda siempre en el log.
 */
public final class UiErrores {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(UiErrores.class);

    private UiErrores() {}

    /**
     * La operación que el usuario pidió no se completó.
     *
     * @param padre  componente sobre el que centrar el diálogo (puede ser null)
     * @param accion qué se estaba intentando, en infinitivo y en minúscula:
     *               "guardar el cliente", "cerrar la caja". Se usa tal cual en
     *               el mensaje y en el log, así que tiene que leerse solo.
     * @param e      la excepción atrapada; si es de falta de permiso se muestra como tal
     */
    public static void operacion(Component padre, String accion, Exception e) {
        if (e instanceof SinPermisoException) {
            sinPermiso(padre, (SinPermisoException) e);
            return;
        }
        log.error("Fallo al {}: {}", accion, detalle(e), e);
        String mensajeConexion = mensajeSiEsFalloDeConexion(e);
        JOptionPane.showMessageDialog(padre,
            mensajeConexion != null ? mensajeConexion : "No se pudo " + accion + ".\n\n" + detalle(e),
            "Error", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Falló una carga secundaria y la aplicación sigue operando: un combo que
     * quedó vacío, una tabla que no se refrescó, un total que no se recalculó.
     *
     * @param queSeCargaba qué no se pudo traer: "los proveedores", "el detalle
     *                     de la compra".
     * @param e            la excepción atrapada; si es de falta de permiso se muestra como tal
     */
    public static void carga(Component padre, String queSeCargaba, Exception e) {
        if (e instanceof SinPermisoException) {
            sinPermiso(padre, (SinPermisoException) e);
            return;
        }
        log.warn("No se pudieron cargar {}: {}", queSeCargaba, detalle(e), e);
        String mensajeConexion = mensajeSiEsFalloDeConexion(e);
        JOptionPane.showMessageDialog(padre,
            mensajeConexion != null ? mensajeConexion : "No se pudieron cargar " + queSeCargaba + ".\n\n" + detalle(e),
            "Error", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Rechazo por falta de permiso. Si en realidad la base no responde (y por eso no se pudo
     * leer el permiso), se muestra el aviso de conexión en su lugar.
     *
     * No se loguea como error porque no lo es: el sistema funcionó exactamente
     * como debía. El título dice qué pasó y el cuerpo es el mensaje del Service,
     * sin el prefijo "Error al..." que haría parecer que algo se rompió.
     */
    public static void sinPermiso(Component padre, SinPermisoException e) {
        if (!baseResponde.getAsBoolean()) {
            log.warn("Permiso {} no verificable: la base no responde", e.getPermiso());
            JOptionPane.showMessageDialog(padre, MENSAJE_SIN_CONEXION, "Sin conexión", JOptionPane.ERROR_MESSAGE);
            return;
        }
        log.info("Acceso denegado por falta del permiso {}", e.getPermiso());
        JOptionPane.showMessageDialog(padre, e.getMessage(),
            "Acción no autorizada", JOptionPane.WARNING_MESSAGE);
    }

    /**
     * Prueba rápida de que la base responde (ver {@code HibernateUtil.baseResponde}). Es un
     * campo para que los tests lo reemplacen sin necesitar un MySQL caído.
     */
    static java.util.function.BooleanSupplier baseResponde = HibernateUtil::baseResponde;

    /**
     * Texto para un rechazo por permiso, sin abrir diálogos (lo usa el punto de venta).
     * <p>
     * Con la base caída, {@code PermissionManager} no puede leer los permisos y niega por
     * seguridad: sin esta verificación el usuario vería "Acción no autorizada" y buscaría un
     * problema de permisos que no existe. Si la base no responde, se devuelve el aviso de
     * conexión; si responde, el rechazo es real y se devuelve su mensaje.
     */
    public static String textoSinPermiso(SinPermisoException e) {
        return baseResponde.getAsBoolean() ? "Acción no autorizada: " + e.getMessage() : MENSAJE_SIN_CONEXION;
    }

    /**
     * Mensaje del error para mostrarle al usuario. Si la excepción no trae mensaje,
     * en lugar de "null" se indica al menos de qué tipo fue, que es lo que el usuario
     * puede informar al pedir ayuda.
     */
    private static String detalle(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank())
            ? "Detalle: " + e.getClass().getSimpleName()
            : msg;
    }

    /** Texto que ve el usuario cuando la base no responde (el detalle técnico va al log). */
    public static final String MENSAJE_SIN_CONEXION = "Se perdió la conexión con la base de datos.\n\n"
        + "Revisá que MySQL esté iniciado (WampServer en verde) y volvé a intentar.\n"
        + "Lo que estabas haciendo NO se guardó; si era una venta, el carrito sigue cargado.";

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
     * No se depende de HikariCP ni del driver de MySQL desde la capa de pantallas.
     *
     * @return el mensaje amigable si la cadena de causas es de conexión, o
     *         null si no lo es (para que el caller siga con su mensaje normal).
     */
    public static String mensajeSiEsFalloDeConexion(Throwable e) {
        Throwable actual = e;
        int saltos = 0;
        while (actual != null && saltos < 15) {
            if (actual instanceof java.sql.SQLException) {
                String estado = ((java.sql.SQLException) actual).getSQLState();
                if (estado != null && estado.startsWith("08")) return MENSAJE_SIN_CONEXION;
            }
            String nombreClase = actual.getClass().getName().toLowerCase(java.util.Locale.ROOT);
            if (nombreClase.contains("communications")
                    || nombreClase.contains("connectexception")
                    || nombreClase.contains("sockettimeout")
                    || nombreClase.contains("poolinitializationexception")
                    || nombreClase.contains("jdbcconnectionexception")
                    || nombreClase.contains("sqltransientconnectionexception")) {
                return MENSAJE_SIN_CONEXION;
            }
            actual = actual.getCause();
            saltos++;
        }
        return null;
    }
}
