package com.kiosco.constants;

/**
 * Nombres de permisos del sistema. Coinciden 1:1 con la columna {@code permisos.nombre}
 * de la base de datos. Usar estas constantes en vez de literales evita errores de tipeo
 * (por ejemplo confundir "ANULAR_VENTAS" con "VENTAS_ANULAR").
 * Un permiso es una autorización puntual (p. ej. anular una venta). Cada permiso se asigna
 * a los roles (Administrador, Encargado, Vendedor) desde la base, y cada usuario tiene un
 * rol. Los Services y las pantallas consultan estas constantes antes de ejecutar la acción;
 * si falta el permiso se lanza {@link SinPermisoException}.
 */
public final class Permisos {
    private Permisos() {}

    // Caja
    public static final String CAJA_APERTURA_CIERRE = "CAJA_APERTURA_CIERRE";
    public static final String CAJA_MOVIMIENTOS     = "CAJA_MOVIMIENTOS";
    public static final String CAJA_REPORTES        = "CAJA_REPORTES";

    // Ventas
    public static final String VENTAS_NUEVA         = "VENTAS_NUEVA";
    public static final String VENTAS_ANULAR        = "VENTAS_ANULAR";
    public static final String VENTAS_HISTORIAL     = "VENTAS_HISTORIAL";
    public static final String DEVOLVER_VENTAS      = "DEVOLVER_VENTAS";

    // Productos
    public static final String PRODUCTOS_GESTION    = "PRODUCTOS_GESTION";
    public static final String PRODUCTOS_PRECIOS    = "PRODUCTOS_PRECIOS";
    public static final String PRODUCTOS_STOCK      = "PRODUCTOS_STOCK";
    public static final String CATEGORIAS_GESTION   = "CATEGORIAS_GESTION";

    // Compras / Proveedores
    public static final String COMPRAS_NUEVA        = "COMPRAS_NUEVA";
    public static final String COMPRAS_HISTORIAL    = "COMPRAS_HISTORIAL";
    public static final String COMPRAS_ANULAR       = "COMPRAS_ANULAR";
    public static final String PROVEEDORES_GESTION  = "PROVEEDORES_GESTION";
    public static final String CUENTAS_PAGAR        = "CUENTAS_PAGAR";

    // Clientes
    public static final String CLIENTES_GESTION     = "CLIENTES_GESTION";

    // Separado de CLIENTES_GESTION a propósito: crear/editar un cliente (corregir un
    // teléfono, un domicilio) es trabajo diario de cualquier vendedor; desactivarlo o
    // borrarlo definitivamente es una decisión de más peso (puede ocultar historial de
    // ventas, o -en el borrado físico- perderlo sin vuelta atrás) y debería quedar
    // reservada a quien administra el negocio. Solo Administrador y Encargado.
    public static final String CLIENTES_ELIMINAR    = "CLIENTES_ELIMINAR";

    // Cuentas corrientes (fiado). Separado de CLIENTES_GESTION a propósito: editar los
    // datos de un cliente y perdonarle la deuda / subirle el límite de crédito no son
    // la misma facultad. Lo tienen Administrador y Encargado, no Vendedor.
    // No confundir con CUENTAS_PAGAR, que es la deuda A PROVEEDORES (el otro lado).
    public static final String CUENTAS_CORRIENTES_GESTION = "CUENTAS_CORRIENTES_GESTION";

    // Reportes
    public static final String REPORTES_VER         = "REPORTES_VER";
    public static final String REPORTES_EXPORTAR    = "REPORTES_EXPORTAR";

    // Administración
    public static final String USUARIOS_GESTION     = "USUARIOS_GESTION";
    public static final String ROLES_GESTION        = "ROLES_GESTION";
    public static final String AUDITORIA_VER        = "AUDITORIA_VER";
    public static final String CONFIGURACION_SISTEMA = "CONFIGURACION_SISTEMA";
}
