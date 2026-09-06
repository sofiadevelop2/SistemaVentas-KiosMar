package com.kiosco.util;

import java.awt.Component;

import javax.swing.JOptionPane;

import com.kiosco.constants.SinPermisoException;

/**
 * Punto único para avisarle al usuario que algo falló.
 *
 * Antes esto estaba copiado en 58 catch de la capa de UI, cada uno decidiendo
 * por su cuenta dos cosas acopladas: qué diálogo se muestra y con qué severidad
 * se loguea. Nada garantizaba que coincidieran, y cambiar el formato del mensaje
 * obligaba a tocar 58 lugares.
 *
 * La severidad no se elige por gusto sino por consecuencia real, con el mismo
 * criterio de la migración a SLF4J:
 *
 *   {@link #operacion} → ERROR. Lo que el usuario pidió no se hizo.
 *   {@link #carga}     → WARN.  Falló algo secundario y la pantalla sigue usable.
 *
 * Una falta de permiso no es ninguna de las dos: no es una falla del sistema.
 * Por eso {@code operacion()} la detecta y la desvía, así un catch genérico no
 * puede presentarla como si el programa se hubiera roto.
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
     */
    public static void operacion(Component padre, String accion, Exception e) {
        if (e instanceof SinPermisoException) {
            sinPermiso(padre, (SinPermisoException) e);
            return;
        }
        log.error("Fallo al {}: {}", accion, detalle(e), e);
        JOptionPane.showMessageDialog(padre,
            "No se pudo " + accion + ".\n\n" + detalle(e),
            "Error", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * Falló una carga secundaria y la aplicación sigue operando: un combo que
     * quedó vacío, una tabla que no se refrescó, un total que no se recalculó.
     *
     * @param queSeCargaba qué no se pudo traer: "los proveedores", "el detalle
     *                     de la compra".
     */
    public static void carga(Component padre, String queSeCargaba, Exception e) {
        if (e instanceof SinPermisoException) {
            sinPermiso(padre, (SinPermisoException) e);
            return;
        }
        log.warn("No se pudieron cargar {}: {}", queSeCargaba, detalle(e), e);
        JOptionPane.showMessageDialog(padre,
            "No se pudieron cargar " + queSeCargaba + ".\n\n" + detalle(e),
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
     * Mensaje del error para mostrarle al usuario. Si la excepción no trae
     * mensaje, mostrar "null" no le sirve a nadie: se dice al menos de qué tipo
     * fue, que es lo que va a repetir cuando pida ayuda.
     */
    private static String detalle(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank())
            ? "Detalle: " + e.getClass().getSimpleName()
            : msg;
    }
}
