package com.kiosco.constants;

/**
 * Todas las acciones que quedan en Logs. Cada acción trae su frase.
 * Ejemplo: ABRIR_CAJA trae "abrió la caja", y en Logs se lee "Ana Pérez abrió la caja".
 *
 * Cómo funciona:
 * - El constructor guarda la frase de cada acción cuando arranca el programa.
 * - En la base se guarda el nombre de la acción (por ejemplo "ABRIR_CAJA").
 * - fraseDe recibe ese nombre, lo busca en la lista con values() y name(), y devuelve su frase.
 *
 * Para agregar una acción nueva alcanza con agregar una línea en la lista. Y el compilador no
 * deja usar una acción que no esté acá.
 */
public enum AccionAuditoria {
    // Caja
    ABRIR_CAJA("abrió la caja"),
    CERRAR_CAJA("cerró la caja"),
    INGRESO_CAJA("registró un ingreso de caja"),
    RETIRO_CAJA("registró un retiro de caja"),

    // Ventas
    PROCESAR_VENTA("registró una venta"),
    ANULAR_VENTA("anuló una venta"),
    DEVOLUCION_ITEM("registró la devolución de un ítem"),
    ERROR_TICKET("no pudo imprimir un ticket"),

    // Compras y proveedores
    REGISTRAR_COMPRA("registró una compra"),
    CANCELAR_COMPRA("canceló una compra"),
    PAGO_PROVEEDOR("registró un pago a proveedor"),
    ANULAR_PAGO_PROVEEDOR("anuló un pago a proveedor"),

    // Fiado
    CC_PAGO("registró un pago en cuenta corriente"),
    UPDATE_LIMITE_CC("cambió el límite de la cuenta corriente"),

    // Productos
    CREAR_PRODUCTO("creó el producto"),
    EDITAR_PRODUCTO("editó el producto"),
    ELIMINAR_PRODUCTO("eliminó el producto"),
    ACTIVAR_PRODUCTO("reactivó el producto"),
    DESACTIVAR_PRODUCTO("desactivó el producto"),
    UPDATE_MASIVO("hizo una actualización masiva de productos"),

    // Clientes
    CREAR_CLIENTE("creó el cliente"),
    EDITAR_CLIENTE("editó al cliente"),
    ELIMINAR_CLIENTE("eliminó al cliente"),
    ACTIVAR_CLIENTE("reactivó al cliente"),
    DESACTIVAR_CLIENTE("desactivó al cliente"),

    // Categorías
    CREAR_CATEGORIA("creó la categoría"),
    EDITAR_CATEGORIA("editó la categoría"),
    ELIMINAR_CATEGORIA("eliminó la categoría"),
    ACTIVAR_CATEGORIA("reactivó la categoría"),
    DESACTIVAR_CATEGORIA("desactivó la categoría"),

    // Proveedores (ficha)
    CREAR_PROVEEDOR("creó el proveedor"),
    EDITAR_PROVEEDOR("editó el proveedor"),
    ELIMINAR_PROVEEDOR("eliminó el proveedor"),
    ACTIVAR_PROVEEDOR("reactivó el proveedor"),
    DESACTIVAR_PROVEEDOR("desactivó el proveedor"),

    // Usuarios y sesión
    CREAR_USUARIO("creó el usuario"),
    EDITAR_USUARIO("editó el usuario"),
    ELIMINAR_USUARIO("eliminó el usuario"),
    ACTIVAR_USUARIO("reactivó al usuario"),
    DESACTIVAR_USUARIO("desactivó al usuario"),
    CAMBIO_ROL("cambió el rol de un usuario"),
    INICIO_SESION("inició sesión"),
    CIERRE_SESION("cerró sesión"),
    ACCESO_DENEGADO("intentó algo que su rol no permite"),
    CUENTA_BLOQUEADA("quedó con la cuenta bloqueada por contraseñas incorrectas"),
    CAMBIO_PASSWORD_PROPIA("cambió su propia contraseña"),
    RESET_PASSWORD("blanqueó la contraseña de otro usuario"),
    RESET_PASSWORD_EMERGENCIA("blanqueó una contraseña con la herramienta de emergencia"),

    // Sistema
    CAMBIO_CONFIGURACION("cambió la configuración"),
    EXPORTAR_REPORTE_STOCK_CSV("exportó el reporte de stock a CSV"),
    EXPORTAR_REPORTE_STOCK_TXT("exportó el reporte de stock a texto"),
    EXPORTAR_REPORTE_CSV("exportó un reporte a CSV"),
    IMPRIMIR_REPORTE("imprimió un reporte");

    /** La frase de la acción. Ejemplo: "abrió la caja". */
    private final String frase;

    /** Guarda la frase de cada acción. Ejemplo: ABRIR_CAJA("abrió la caja") guarda "abrió la caja". */
    AccionAuditoria(String frase) {
        this.frase = frase;
    }

    /** Devuelve la frase. Ejemplo: ABRIR_CAJA.frase() → "abrió la caja". */
    public String frase() {
        return frase;
    }

    /**
     * Recibe el nombre guardado en la base y devuelve la frase. Lo usa la pantalla de Logs.
     * Ejemplo: fraseDe("ABRIR_CAJA", "caja_turnos") → "abrió la caja".
     * 1) Limpia el nombre: sin espacios y en mayúsculas.
     * 2) Si está vacío, devuelve "hizo una acción sin identificar".
     * 3) Lo busca en la lista y devuelve su frase.
     * 4) Si no está en la lista (alguien lo escribió a mano en la base), lo muestra legible
     *    con la tabla al final. Ejemplo: "AJUSTE_RARO" en productos → "ajuste raro en productos".
     */
    public static String fraseDe(String codigo, String tabla) {
        // 1) Limpiar: "  abrir_caja " queda "ABRIR_CAJA".
        String limpio = codigo == null ? "" : codigo.trim().toUpperCase();

        // 2) Vacío.
        if (limpio.isEmpty())
            return "hizo una acción sin identificar" + enTabla(tabla);

        // 3) Buscarlo: values() es la lista de acciones y name() el nombre de cada una.
        for (AccionAuditoria accion : values()) {
            if (accion.name().equals(limpio))
                return accion.frase();
        }

        // 4) No está en la lista: legible y con la tabla.
        return limpio.toLowerCase().replace("_", " ") + enTabla(tabla);
    }

    /**
     * El pedacito que se pega al final cuando la acción es desconocida.
     * Ejemplo: con "productos" → " en productos". Sin tabla → nada.
     */
    private static String enTabla(String tabla) {
        return (tabla == null || tabla.isBlank()) ? "" : " en " + tabla;
    }
}
