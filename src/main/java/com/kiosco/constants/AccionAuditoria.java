package com.kiosco.constants;

/**
 * Las acciones que quedan en la auditoría, cada una con la frase que se muestra en Logs
 * ("Ana Pérez abrió la caja").
 *
 * <p>Código y frase viven juntos: una acción nueva es una línea acá, sin tocar los services
 * ni la pantalla de Logs, y el compilador no deja escribir un código que no exista
 * (principio Abierto/Cerrado).</p>
 *
 * <p>En la base se guarda {@link #name()}, el mismo texto de siempre: los registros viejos se
 * siguen leyendo.</p>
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
    IMPRIMIR_REPORTE("imprimió un reporte"),

    // Solo en registros de versiones anteriores del sistema: ya no se escriben, pero las
    // filas viejas de la base tienen que seguir leyéndose bien en Logs.
    APERTURA_CAJA_NOTAS("dejó una nota en la apertura de caja"),
    AJUSTE_STOCK("ajustó el stock"),
    ELIMINAR_CC("eliminó la cuenta corriente"),
    INSERT("dio de alta un registro", true),
    UPDATE("modificó un registro", true),
    DELETE("dio de baja un registro", true);

    private final String frase;
    // Las acciones genéricas de versiones viejas no dicen sobre qué actuaron: se nombra la tabla.
    private final boolean nombraLaTabla;

    AccionAuditoria(String frase) {
        this(frase, false);
    }

    AccionAuditoria(String frase, boolean nombraLaTabla) {
        this.frase = frase;
        this.nombraLaTabla = nombraLaTabla;
    }

    /** Lo que hizo el usuario, para completar "Ana Pérez ...". */
    public String frase(String tabla) {
        return nombraLaTabla ? frase + enTabla(tabla) : frase;
    }

    /**
     * La frase de un código leído de la base. Si el código no es una acción conocida (por
     * ejemplo, uno escrito a mano), se muestra legible: "AJUSTE_RARO" queda "ajuste raro".
     */
    public static String fraseDe(String codigo, String tabla) {
        String limpio = codigo == null ? "" : codigo.trim().toUpperCase();
        if (limpio.isEmpty()) return "hizo una acción sin identificar" + enTabla(tabla);
        for (AccionAuditoria accion : values()) {
            if (accion.name().equals(limpio)) return accion.frase(tabla);
        }
        return limpio.toLowerCase().replace("_", " ") + enTabla(tabla);
    }

    private static String enTabla(String tabla) {
        return (tabla == null || tabla.isBlank()) ? "" : " en " + tabla;
    }
}
