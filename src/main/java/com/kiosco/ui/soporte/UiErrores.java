package com.kiosco.ui.soporte;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.MensajesDeError;

import java.awt.Component;

import javax.swing.JOptionPane;

/**
 * Avisa al usuario que algo falló, siempre igual, y lo anota en el registro (kiosco.log).
 * Ejemplo: UiErrores.operacion(this, "guardar el cliente", e) → "No se pudo guardar el cliente."
 * - operacion: lo pedido no se hizo por una falla → se anota como ERROR. Si en realidad fue una
 *   regla (dato mal cargado, "no se puede ahora"), se muestra el motivo en amarillo y no se anota
 *   como falla.
 * - carga: falló algo secundario y la pantalla sigue andando → WARN.
 * - sinPermiso: no tiene permiso; no es una falla → INFO. operacion y carga lo detectan solas.
 * Si la base no responde, se muestra "Revisá que MySQL esté iniciado..." en vez del texto
 * técnico. Otra falla técnica: "No se pudo ..." sin el detalle (que queda en el registro).
 */
public final class UiErrores {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(UiErrores.class);

    private UiErrores() {}

    /**
     * La operación que el usuario pidió no se completó.
     *
     * @param padre componente sobre el que centrar el diálogo (puede ser null)
     * @param accion qué se estaba intentando, en infinitivo y en minúscula:
     * "guardar el cliente", "cerrar la caja". Se usa tal cual en
     * el mensaje y en el log, así que tiene que leerse solo.
     * @param e la excepción atrapada; si es de falta de permiso se muestra como tal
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
     * inválido (IllegalArgumentException) u operación que no se puede hacer ahora
     * (IllegalStateException). El usuario las corrige; no son fallas del sistema.
     */
    private static boolean esReglaDeNegocio(Exception e) {
        return e instanceof IllegalArgumentException || e instanceof IllegalStateException;
    }

    /**
     * Falló una carga secundaria y la aplicación sigue operando: un combo que
     * quedó vacío, una tabla que no se refrescó, un total que no se recalculó.
     *
     * @param queSeCargaba qué no se pudo traer: "los proveedores", "el detalle
     * de la compra".
     * @param e la excepción atrapada; si es de falta de permiso se muestra como tal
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
