package com.kiosco.constants;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// NOMBRA las acciones que se anotan en Logs y les da su frase.
//
// Ejemplo: ABRIR_CAJA → "abrió la caja". En Logs se lee: "Ana Pérez abrió la caja".
//
// - Para agregar una acción nueva, se agrega una línea a la lista.
// - NO se puede usar una acción que no esté acá: el programa ni siquiera compila.
//
// En la base se guarda la palabra ("ABRIR_CAJA") y en pantalla se muestra la frase ("abrió la caja").
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - enum: una lista FIJA de opciones (no se pueden inventar otras).
// - values(): todas las opciones de la lista.
// - name(): el nombre de la opción como texto. Ej: ABRIR_CAJA.name() → "ABRIR_CAJA".
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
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

    // La frase de la acción. Ej: "abrió la caja".
    private final String frase;

    // A cada acción le pone su frase. Ej: ABRIR_CAJA("abrió la caja").
    AccionAuditoria(String frase) {
        this.frase = frase;
    }

    // Devuelve la frase. Ej: ABRIR_CAJA.frase() → "abrió la caja".
    public String frase() {
        return frase;
    }

    // Busca la frase de una palabra guardada en la base. La usa la pantalla de Logs.
    // Ejemplo: fraseDe("ABRIR_CAJA", "caja_turnos") → "abrió la caja".
    // 1) Limpia la palabra: sin espacios y en mayúsculas.
    // 2) Si no hay palabra → "hizo una acción sin identificar".
    // 3) La busca en la lista y devuelve su frase.
    // 4) Si no está en la lista → la muestra igual, más fácil de leer.
    //    Ejemplo: "AJUSTE_RARO" en productos → "ajuste raro en productos".
    public static String fraseDe(String codigo, String tabla) {
        // 1) Limpiar: "  abrir_caja " queda "ABRIR_CAJA".
        String limpio = codigo == null ? "" : codigo.trim().toUpperCase();

        // 2) Vacío.
        if (limpio.isEmpty())
            return "hizo una acción sin identificar" + enTabla(tabla);

        // 3) Buscarla en la lista, una por una.
        for (AccionAuditoria accion : values()) {
            if (accion.name().equals(limpio))
                return accion.frase();
        }

        // 4) No está en la lista: legible y con la tabla.
        return limpio.toLowerCase().replace("_", " ") + enTabla(tabla);
    }

    // El final que se agrega si la acción no está en la lista.
    // Ej: "productos" → " en productos". Sin tabla → nada.
    private static String enTabla(String tabla) {
        return (tabla == null || tabla.isBlank()) ? "" : " en " + tabla;
    }
}
