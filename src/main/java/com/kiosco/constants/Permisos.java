package com.kiosco.constants;

// NOMBRA cada permiso del sistema (qué se puede hacer).
// Ej: anular una venta pide VENTAS_ANULAR. Lo tienen Administrador y Encargado; la vendedora NO.

// Funciona así:
// - Cada usuario tiene un rol (Administrador, Encargado o Vendedor).
// - Cada rol tiene su lista de permisos.
// - Antes de hacer algo, el programa pregunta: "¿este usuario tiene el permiso?". Si no, avisa
//   "No tiene permiso..." y no lo hace.

// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.

public final class Permisos {

    private Permisos() {}

    // ── Caja ──
    // Abrir y cerrar.
    public static final String CAJA_APERTURA_CIERRE = "CAJA_APERTURA_CIERRE";
    // Ingresos, retiros y cobrar fiado.
    public static final String CAJA_MOVIMIENTOS     = "CAJA_MOVIMIENTOS";
    // Ver historial.
    public static final String CAJA_REPORTES        = "CAJA_REPORTES";

    // ── Ventas ──
    // Vender en el Punto de Venta.
    public static final String VENTAS_NUEVA         = "VENTAS_NUEVA";
    // Anular y devolver ventas de turnos cerrados.
    public static final String VENTAS_ANULAR        = "VENTAS_ANULAR";
    // Ver el historial.
    public static final String VENTAS_HISTORIAL     = "VENTAS_HISTORIAL";
    // Devolver productos de una venta.
    public static final String DEVOLVER_VENTAS      = "DEVOLVER_VENTAS";

    // ── Productos ──
    // Crear, editar y dar de baja.
    public static final String PRODUCTOS_GESTION    = "PRODUCTOS_GESTION";
    // Actualización masiva de precios (solo Administrador).
    public static final String PRODUCTOS_PRECIOS    = "PRODUCTOS_PRECIOS";
    // Ver los movimientos de stock.
    public static final String PRODUCTOS_STOCK      = "PRODUCTOS_STOCK";
    // Crear, editar y dar de baja categorías.
    public static final String CATEGORIAS_GESTION   = "CATEGORIAS_GESTION";

    // ── Compras y proveedores ──
    // Registrar una compra.
    public static final String COMPRAS_NUEVA        = "COMPRAS_NUEVA";
    // Ver el historial.
    public static final String COMPRAS_HISTORIAL    = "COMPRAS_HISTORIAL";
    // Anular una compra (solo Administrador).
    public static final String COMPRAS_ANULAR       = "COMPRAS_ANULAR";
    // Crear, editar y dar de baja proveedores.
    public static final String PROVEEDORES_GESTION  = "PROVEEDORES_GESTION";
    // Pagarles a los prov (Cuentas a Pagar, solo Administrador).
    public static final String CUENTAS_PAGAR        = "CUENTAS_PAGAR";

    // ── Clientes ──
    // Crear, editar clientes y ver el fiado. Lo tienen los tres roles.
    public static final String CLIENTES_GESTION     = "CLIENTES_GESTION";
    // Desactivar o borrar. Va aparte porque es más grave: corregirun dato lo
    // hace cualquiera; borrar un cliente, solo Administrador y Encargado.
    public static final String CLIENTES_ELIMINAR    = "CLIENTES_ELIMINAR";
    // Cambiar hasta cuánto puede fiar un cliente (Administrador y Encargado).
    public static final String CUENTAS_CORRIENTES_GESTION = "CUENTAS_CORRIENTES_GESTION";

    // ── Reportes ──
    // Ver reportes.
    public static final String REPORTES_VER         = "REPORTES_VER";
    // Exportar e imprimir reportes.
    public static final String REPORTES_EXPORTAR    = "REPORTES_EXPORTAR";

    // ── Administración ──
    // Crear, editar y dar de baja (solo Administrador).
    public static final String USUARIOS_GESTION     = "USUARIOS_GESTION";
    // Cambiar permisos de cada rol. Está en la base y no tiene pantalla.
    public static final String ROLES_GESTION        = "ROLES_GESTION";
    // Ver Logs.
    public static final String AUDITORIA_VER        = "AUDITORIA_VER";
    // Cambiar la configuración y hacer copias de seguridad (solo Administrador).
    public static final String CONFIGURACION_SISTEMA = "CONFIGURACION_SISTEMA";
}
