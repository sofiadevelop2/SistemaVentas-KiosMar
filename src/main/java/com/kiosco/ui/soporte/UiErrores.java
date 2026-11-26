package com.kiosco.ui.soporte;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.infra.HibernateUtil;
import com.kiosco.util.MensajesDeError;

import java.awt.Component;

import javax.swing.JOptionPane;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Avisa al usuario que algo falló, siempre igual, y lo anota en el registro (kiosco.log).
// Ejemplo: UiErrores.operacion(this, "guardar el cliente", e) → "No se pudo guardar el cliente."
// - operacion: lo pedido no se hizo por una falla → se anota como ERROR. Si en realidad fue una
//   regla (dato mal cargado, "no se puede ahora"), se muestra el motivo en amarillo y no se anota
//   como falla.
// - carga: falló algo secundario y la pantalla sigue andando → WARN.
// - sinPermiso: no tiene permiso; no es una falla → INFO. operacion y carga lo detectan solas.
// Si la base no responde, se muestra "Revisá que MySQL esté iniciado..." en vez del texto
// técnico. Otra falla técnica: "No se pudo ..." sin el detalle (que queda en el registro).
//
// Quién lo usa: AperturaCajaDialog, BloqueoInactividad, CambiarPasswordDialog, CierreCajaDialog, ConfiguracionFrame y otras.
//
// PALABRAS QUE VAS A VER ACÁ
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class UiErrores {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(UiErrores.class);

    private UiErrores() {}

    // Lo que pidió el usuario no se hizo.
    // Ejemplo: operacion(this, "cerrar la caja", e).
    // 1) Sin permiso: el aviso de permiso.
    // 2) Una regla (dato mal cargado, "no se puede ahora"): el motivo del service tal cual, en
    //    amarillo. Ejemplo: "No hay caja abierta para cerrar."
    // 3) Una falla: se anota en el registro como ERROR y se muestra "No se pudo cerrar la caja." (o
    //    "Revisá que MySQL esté iniciado..." si la base no responde).
    // accion = qué se intentaba, en infinitivo y minúscula: se usa tal cual en el mensaje.
    public static void operacion(Component padre, String accion, Exception e) {
        // 1) Sin permiso.
        if (e instanceof SinPermisoException) {
            sinPermiso(padre, (SinPermisoException) e);
            return;
        }
        // 2) Regla.
        if (esReglaDeNegocio(e)) {
            Avisos.advertencia(padre, e.getMessage());
            return;
        }
        // 3) Falla.
        log.error("Fallo al {}: {}", accion, detalle(e), e);
        String mensajeConexion = MensajesDeError.siEsFalloDeConexion(e);
        JOptionPane.showMessageDialog(padre,
            mensajeConexion != null ? mensajeConexion : MensajesDeError.fallaTecnica(accion),
            "Error", JOptionPane.ERROR_MESSAGE);
    }

    // ¿Es una regla y no una falla? Los services usan IllegalArgumentException para un dato mal
    // cargado e IllegalStateException para algo que no se puede hacer ahora: los corrige el usuario.
    private static boolean esReglaDeNegocio(Exception e) {
        return e instanceof IllegalArgumentException || e instanceof IllegalStateException;
    }

    // No se pudo traer algo, pero la pantalla sigue andando (un combo vacío, una tabla sin actualizar).
    // Ejemplo: carga(this, "los proveedores", e) → "No se pudieron cargar los proveedores." y en el
    // registro como WARN. Sin permiso o sin base, el aviso que corresponde.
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

    // No tiene permiso: título "Acción no autorizada" y el mensaje del service.
    // Ejemplo: "No tiene permiso para anular ventas."
    // No se anota como error (el sistema hizo lo que debía), solo como INFO. Si en realidad la base no
    // responde (y por eso no se pudo leer el permiso), se muestra el aviso de conexión.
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

    // Para mostrar un texto con saltos de línea en una etiqueta (que ignora el "\n").
    // Ejemplo: "Línea 1\nLínea 2" → "<html>Línea 1<br>Línea 2</html>". Sin saltos, queda igual.
    public static String paraEtiqueta(String texto) {
        if (texto == null || !texto.contains("\n")) return texto;
        String seguro = texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html>" + seguro.replace("\n", "<br>") + "</html>";
    }

    // El mensaje del error para el registro; si no trae, al menos de qué tipo fue.
    // Ejemplo: "Detalle: NullPointerException".
    private static String detalle(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank())
            ? "Detalle: " + e.getClass().getSimpleName()
            : msg;
    }
}
