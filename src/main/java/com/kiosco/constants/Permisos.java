package com.kiosco.constants;

// qué puede hacer cada uno.
// Eje: anular una venta pide VENTAS_ANULAR. Lo tienen Administrador y Encargado; la vendedora NO.

// Funciona así:
// - Cada usuario tiene un rol (Administrador, Encargado o Vendedor).
// - Cada rol tiene su lista de permisos.
// - Antes de hacer algo, el programa pregunta: "¿este usuario tiene el permiso?". Sino avisa
//   "No tiene permiso..." y no lo hace.

public final class Permisos {

    // Esta clase solo guarda palabras: no se crean objetos.
    private Permisos() {}

    // abrir y cerrar la caja.
    public static final String CAJA_APERTURA_CIERRE = "CAJA_APERTURA_CIERRE";
    // Ingresos, retiros y cobrar fiado. */
    public static final String CAJA_MOVIMIENTOS     = "CAJA_MOVIMIENTOS";
    // historial de caja.
    public static final String CAJA_REPORTES        = "CAJA_REPORTES";


    // Vender en el Punto de Venta.
    public static final String VENTAS_NUEVA         = "VENTAS_NUEVA";
    // Anular y devolver ventas de turnos ya cerrados.
    public static final String VENTAS_ANULAR        = "VENTAS_ANULAR";
    // Ver el historial
    public static final String VENTAS_HISTORIAL     = "VENTAS_HISTORIAL";
    // Devolver productos
    public static final String DEVOLVER_VENTAS      = "DEVOLVER_VENTAS";


    // Crear, editar y dar de baja
    public static final String PRODUCTOS_GESTION    = "PRODUCTOS_GESTION";
    // Actualización masiva de precios (solo Administrador).
    public static final String PRODUCTOS_PRECIOS    = "PRODUCTOS_PRECIOS";
    // Ver los mov de stock.
    public static final String PRODUCTOS_STOCK      = "PRODUCTOS_STOCK";
    // Crear, editar y dar de baja categorías.
    public static final String CATEGORIAS_GESTION   = "CATEGORIAS_GESTION";


    // Registrar una compra.
    public static final String COMPRAS_NUEVA        = "COMPRAS_NUEVA";
    // historial de compras.
    public static final String COMPRAS_HISTORIAL    = "COMPRAS_HISTORIAL";
    // Anular compra (solo Administrador).
    public static final String COMPRAS_ANULAR       = "COMPRAS_ANULAR";
    // Crear, editar y dar de baja proveedores.
    public static final String PROVEEDORES_GESTION  = "PROVEEDORES_GESTION";
    // Pagarles a los prov (Cuentas a Pagar, solo Administrador).
    public static final String CUENTAS_PAGAR        = "CUENTAS_PAGAR";

 
    // Crear, editar clientes y ver el fiado. Lo tienen los tres roles.
    public static final String CLIENTES_GESTION     = "CLIENTES_GESTION";
    //Desactivar o borrar un cliente, borrar un cliente, solo Administrador y Encargado.
    public static final String CLIENTES_ELIMINAR    = "CLIENTES_ELIMINAR";
    // Cambiar hasta cuánto puede fiar un cliente (Administrador y Encargado).
    public static final String CUENTAS_CORRIENTES_GESTION = "CUENTAS_CORRIENTES_GESTION";


    // Ver reportes. 
    public static final String REPORTES_VER         = "REPORTES_VER";
    // Exportar e imprimir reportes.
    public static final String REPORTES_EXPORTAR    = "REPORTES_EXPORTAR";


    // Crear, editar y dar de baja usuarios (solo Administrador).
    public static final String USUARIOS_GESTION     = "USUARIOS_GESTION";
    // Cambiar los permisos de cada rol. Está en la base, no tiene pantalla.
    public static final String ROLES_GESTION        = "ROLES_GESTION";
    // Ver Logs.
    public static final String AUDITORIA_VER        = "AUDITORIA_VER";
    // Cambiar la configuración y hacer copias de seguridad (solo Administrador).
    public static final String CONFIGURACION_SISTEMA = "CONFIGURACION_SISTEMA";
}
