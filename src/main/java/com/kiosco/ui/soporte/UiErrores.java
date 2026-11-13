package com.kiosco.ui.soporte;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.MensajesDeError;

import java.awt.Component;

import javax.swing.JOptionPane;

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
 *   <li>{@link #operacion} → ERROR. Lo que el usuario pidió no se hizo por una falla. Si en
 *       cambio se rechazó por una regla de negocio ({@code IllegalArgumentException}: dato
 *       inválido; {@code IllegalStateException}: no se puede hacer ahora), se muestra como
 *       aviso amarillo con el motivo, sin registrarlo como falla.</li>
 *   <li>{@link #carga} → WARN. Falló algo secundario y la pantalla sigue usable.</li>
 *   <li>{@link #sinPermiso} → INFO. No es una falla del sistema.</li>
 * </ul>
 * Una falta de permiso no es ninguna de las dos primeras: el sistema funcionó como debía.
 * Por eso {@code operacion()} y {@code carga()} la detectan y la desvían a
 * {@code sinPermiso()}, así un catch genérico no puede presentarla como si el programa se
 * hubiera roto.
 * <p>
 * Si la causa es una base de datos inalcanzable, el mensaje técnico se reemplaza por uno en
 * lenguaje llano (ver {@link MensajesDeError#siEsFalloDeConexion}). Cualquier otra falla técnica
 * se muestra como "No se pudo …" sin el texto de la excepción, que no le sirve al usuario y puede
 * nombrar tablas o el usuario de la base. El detalle completo, con el rastro de la excepción,
 * queda siempre en el log.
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
        if (esReglaDeNegocio(e)) {
            Avisos.advertencia(padre, e.getMessage());
            return;
        }
        log.error("Fallo al {}: {}", accion, detalle(e), e);
        String mensajeConexion = MensajesDeError.siEsFalloDeConexion(e);
        JOptionPane.showMessageDialog(padre,
            mensajeConexion != null ? mensajeConexion : MensajesDeError.fallaTecnica(accion),
            "Error", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Las reglas de negocio de los services usan las excepciones estándar de Java: dato
     * inválido ({@code IllegalArgumentException}) u operación que no se puede hacer ahora
     * ({@code IllegalStateException}). El usuario las corrige; no son fallas del sistema.
     */
    private static boolean esReglaDeNegocio(Exception e) {
        return e instanceof IllegalArgumentException || e instanceof IllegalStateException;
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
        String mensajeConexion = MensajesDeError.siEsFalloDeConexion(e);
        JOptionPane.showMessageDialog(padre,
            mensajeConexion != null ? mensajeConexion
                : "No se pudieron cargar " + queSeCargaba + ".\n\n" + MensajesDeError.DETALLE_EN_EL_REGISTRO,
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
        if (!HibernateUtil.baseResponde()) {
            log.warn("Permiso {} no verificable: la base no responde", e.getPermiso());
            JOptionPane.showMessageDialog(padre, MensajesDeError.SIN_CONEXION, "Sin conexión", JOptionPane.ERROR_MESSAGE);
            return;
        }
        log.info("Acceso denegado por falta del permiso {}", e.getPermiso());
        JOptionPane.showMessageDialog(padre, e.getMessage(),
            "Acción no autorizada", JOptionPane.WARNING_MESSAGE);
    }

    /**
     * Texto para una etiqueta (JLabel): si trae saltos de línea, se muestra en varias líneas
     * (un JLabel ignora el "\n"). Si no, queda igual.
     */
    public static String paraEtiqueta(String texto) {
        if (texto == null || !texto.contains("\n")) return texto;
        String seguro = texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html>" + seguro.replace("\n", "<br>") + "</html>";
    }

    /**
     * Mensaje del error para el log. Si la excepción no trae mensaje, en lugar de "null" se
     * indica al menos de qué tipo fue.
     */
    private static String detalle(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank())
            ? "Detalle: " + e.getClass().getSimpleName()
            : msg;
    }
}
