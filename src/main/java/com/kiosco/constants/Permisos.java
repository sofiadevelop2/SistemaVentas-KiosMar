package com.kiosco.constants;

/**
 * Los nombres de los permisos del sistema. Son los mismos que la columna permisos.nombre.
 *
 * Cada rol (Administrador, Encargado, Vendedor) tiene una lista de permisos, y cada usuario
 * tiene un rol. Antes de hacer algo, el service pregunta si el usuario tiene el permiso; si
 * no, lanza SinPermisoException.
 * Ejemplo: anular una venta pide VENTAS_ANULAR (lo tienen Administrador y Encargado).
 *
 * Se usan estas constantes y no el texto suelto para no equivocarse al escribir: si alguien
 * pone Permisos.VENTAS_ANULR, no compila.
 */
public final class Permisos {

    /** Nadie crea objetos de esta clase: solo guarda los nombres. */
    private Permisos() {}

    // ── Caja ──
    /** Abrir y cerrar la caja. */
    public static final String CAJA_APERTURA_CIERRE = "CAJA_APERTURA_CIERRE";
    /** Ingresos y retiros de caja, y cobrar fiado. */
    public static final String CAJA_MOVIMIENTOS     = "CAJA_MOVIMIENTOS";
    /** Ver el historial de caja. */
    public static final String CAJA_REPORTES        = "CAJA_REPORTES";

    // ── Ventas ──
    /** Vender en el Punto de Venta. */
    public static final String VENTAS_NUEVA         = "VENTAS_NUEVA";
    /** Anular una venta, y devolver ventas de turnos ya cerrados. */
    public static final String VENTAS_ANULAR        = "VENTAS_ANULAR";
    /** Ver el historial de ventas. */
    public static final String VENTAS_HISTORIAL     = "VENTAS_HISTORIAL";
    /** Devolver productos de una venta. */
    public static final String DEVOLVER_VENTAS      = "DEVOLVER_VENTAS";

    // ── Productos ──
    /** Crear, editar y dar de baja productos. */
    public static final String PRODUCTOS_GESTION    = "PRODUCTOS_GESTION";
    /** Actualización masiva de precios (solo Administrador). */
    public static final String PRODUCTOS_PRECIOS    = "PRODUCTOS_PRECIOS";
    /** Ver los movimientos de stock. */
    public static final String PRODUCTOS_STOCK      = "PRODUCTOS_STOCK";
    /** Crear, editar y dar de baja categorías. */
    public static final String CATEGORIAS_GESTION   = "CATEGORIAS_GESTION";

    // ── Compras y proveedores ──
    /** Registrar una compra. */
    public static final String COMPRAS_NUEVA        = "COMPRAS_NUEVA";
    /** Ver el historial de compras. */
    public static final String COMPRAS_HISTORIAL    = "COMPRAS_HISTORIAL";
    /** Anular una compra (solo Administrador). */
    public static final String COMPRAS_ANULAR       = "COMPRAS_ANULAR";
    /** Crear, editar y dar de baja proveedores. */
    public static final String PROVEEDORES_GESTION  = "PROVEEDORES_GESTION";
    /** Pagarles a los proveedores (Cuentas a Pagar, solo Administrador). */
    public static final String CUENTAS_PAGAR        = "CUENTAS_PAGAR";

    // ── Clientes ──
    /** Crear y editar clientes, y ver el fiado. Lo tienen los tres roles. */
    public static final String CLIENTES_GESTION     = "CLIENTES_GESTION";
    /**
     * Desactivar o eliminar un cliente. Va aparte de CLIENTES_GESTION porque es una decisión
     * más grave: corregir un teléfono lo hace cualquiera; borrar un cliente, solo Administrador
     * y Encargado.
     */
    public static final String CLIENTES_ELIMINAR    = "CLIENTES_ELIMINAR";
    /**
     * Cambiar el límite de fiado de un cliente (Administrador y Encargado).
     * No confundir con CUENTAS_PAGAR, que es lo que el kiosco les debe a los proveedores.
     */
    public static final String CUENTAS_CORRIENTES_GESTION = "CUENTAS_CORRIENTES_GESTION";

    // ── Reportes ──
    /** Ver reportes. */
    public static final String REPORTES_VER         = "REPORTES_VER";
    /** Exportar e imprimir reportes. */
    public static final String REPORTES_EXPORTAR    = "REPORTES_EXPORTAR";

    // ── Administración ──
    /** Crear, editar y dar de baja usuarios (solo Administrador). */
    public static final String USUARIOS_GESTION     = "USUARIOS_GESTION";
    /** Editar los permisos de cada rol. Existe en la base, pero todavía no hay pantalla que lo use. */
    public static final String ROLES_GESTION        = "ROLES_GESTION";
    /** Ver Logs. */
    public static final String AUDITORIA_VER        = "AUDITORIA_VER";
    /** Cambiar la configuración y hacer copias de seguridad (solo Administrador). */
    public static final String CONFIGURACION_SISTEMA = "CONFIGURACION_SISTEMA";
}
