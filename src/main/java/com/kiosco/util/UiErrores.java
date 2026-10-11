package com.kiosco.util;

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
     * Rechazo por falta de permiso.
     *
     * No se loguea como error porque no lo es: el sistema funcionó exactamente
     * como debía. El título dice qué pasó y el cuerpo es el mensaje del Service,
     * sin el prefijo "Error al..." que haría parecer que algo se rompió.
     */
    public static void sinPermiso(Component padre, SinPermisoException e) {
        log.info("Acceso denegado por falta del permiso {}", e.getPermiso());
        JOptionPane.showMessageDialog(padre, e.getMessage(),
            "Acción no autorizada", JOptionPane.WARNING_MESSAGE);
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

    /**
     * Detecta si la falla se debe a que la base de datos está caída o inalcanzable. En ese
     * caso el mensaje de la excepción es técnico (Hibernate, HikariCP o el driver JDBC:
     * "Unable to create requested service...", "Communications link failure...") y no le
     * sirve a un cajero. Se detecta recorriendo las causas por nombre de clase (sin depender
     * de HikariCP ni del driver de MySQL desde la capa de pantallas) y se devuelve un
     * mensaje en español llano.
     *
     * @return el mensaje amigable si la cadena de causas es de conexión, o
     *         null si no lo es (para que el caller siga con su mensaje normal).
     */
    public static String mensajeSiEsFalloDeConexion(Throwable e) {
        Throwable actual = e;
        int saltos = 0;
        while (actual != null && saltos < 10) {
            String nombreClase = actual.getClass().getName();
            if (nombreClase.contains("Communications")
                    || nombreClase.contains("ConnectException")
                    || nombreClase.contains("PoolInitializationException")
                    || nombreClase.contains("JdbcConnectionException")) {
                return "No se pudo conectar con la base de datos.\n\n" +
                    "Verificá que el servidor de MySQL esté encendido y que la red " +
                    "esté funcionando, y volvé a intentar.";
            }
            actual = actual.getCause();
            saltos++;
        }
        return null;
    }
}
