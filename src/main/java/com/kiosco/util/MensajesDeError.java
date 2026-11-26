package com.kiosco.util;

import com.kiosco.constants.SinPermisoException;

import java.sql.SQLException;
import java.util.Locale;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Los textos de error que ve el usuario, escritos en UN solo lugar.
// Ej: fallaTecnica("guardar la venta") → "No se pudo guardar la venta. El detalle quedó en el
// registro del sistema."
// Solo arma el texto; mostrarlo lo hace quien lo pide.
//
// Quién lo usa: las pantallas (UiErrores) y el Punto de Venta (VentaPresenter).
//
// PALABRAS QUE VAS A VER ACÁ
// - Throwable / Exception: un error que pasó en el programa.
// - getCause(): el error "de adentro" (a veces un error envuelve a otro).
// - SinPermisoException: el error "no tenés permiso".
// - static final String: un texto fijo que no cambia nunca.
// ═══════════════════════════════════════════════════════════════════════════════
public final class MensajesDeError {

    // Lo que ve el usuario cuando la base no responde: revisar que WampServer esté en verde.
    public static final String SIN_CONEXION = "Se perdió la conexión con la base de datos.\n\n"
        + "Revisá que MySQL esté iniciado (WampServer en verde) y volvé a intentar.\n"
        + "Lo que estabas haciendo NO se guardó; si era una venta, el carrito sigue cargado.";

    // Se agrega al final de una falla técnica. El detalle técnico no le sirve al cajero (y puede
    // mostrar nombres internos de la base), así que queda en ~/.kiosco-sistema/logs/kiosco.log.
    public static final String DETALLE_EN_EL_REGISTRO = "El detalle quedó en el registro del sistema.";

    private MensajesDeError() {}

    // Texto para una falla técnica, sin el mensaje técnico.
    // Ejemplo: fallaTecnica("buscar el producto") → "No se pudo buscar el producto." + el aviso del registro.
    // La acción va en infinitivo y minúscula.
    public static String fallaTecnica(String accion) {
        return "No se pudo " + accion + ".\n\n" + DETALLE_EN_EL_REGISTRO;
    }

    // Versión corta, para el texto rojo de un diálogo chico.
    // Ejemplo: fallaBreve("cambiar la contraseña", e) → "No se pudo cambiar la contraseña." y abajo,
    // si fue la conexión, "Revisá que MySQL esté iniciado..."; si no, el aviso del registro.
    public static String fallaBreve(String accion, Throwable e) {
        return "No se pudo " + accion + ".\n" + (siEsFalloDeConexion(e) != null
            ? "Revisá que MySQL esté iniciado (WampServer en verde)."
            : DETALLE_EN_EL_REGISTRO);
    }

    // Texto para "no tenés permiso".
    // Ejemplo: sinPermiso(e, true) → "Acción no autorizada: No tiene permiso para anular ventas."
    // Si la base no responde, devuelve el texto de conexión: con la base caída no se pueden leer
    // los permisos y se niega todo, pero el problema real es la conexión, no el permiso.
    public static String sinPermiso(SinPermisoException e, boolean baseResponde) {
        return baseResponde ? "Acción no autorizada: " + e.getMessage() : SIN_CONEXION;
    }

    // ¿El error fue porque la base está caída o no contesta?
    // Ejemplo: "Communications link failure" → devuelve SIN_CONEXION; un error de otro tipo → null.
    // 1) Recorre el error y sus causas (un error puede venir envuelto en otro), hasta 15.
    // 2) Si alguno trae un código SQL que empieza con "08" (en SQL, "08" = falla de conexión) → conexión.
    // 3) Si el nombre de la clase del error habla de conexión o de tiempo agotado → conexión.
    // Devuelve null si no es de conexión, para que quien llama muestre su mensaje normal.
    public static String siEsFalloDeConexion(Throwable e) {
        Throwable actual = e;
        int saltos = 0;
        // 1) El error y sus causas.
        while (actual != null && saltos < 15) {
            // 2) ¿Código SQL de conexión?
            if (actual instanceof SQLException) {
                String estado = ((SQLException) actual).getSQLState();
                if (estado != null && estado.startsWith("08")) return SIN_CONEXION;
            }
            // 3) ¿Nombre de clase de conexión?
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
