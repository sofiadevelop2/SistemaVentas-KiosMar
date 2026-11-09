package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.model.Usuario;

import java.util.function.Function;

import javax.swing.JInternalFrame;

/**
 * Las pantallas del menú principal, en el orden en que aparecen. Cada una dice en qué grupo
 * va, qué texto y atajo muestra, qué permiso hace falta, qué encabezado lleva al abrirse y
 * cómo se crea.
 *
 * <p>{@code MainWindow} arma el menú, los atajos y los encabezados recorriendo esta lista:
 * agregar una pantalla es una línea acá, sin tocar {@code MainWindow} (principio
 * Abierto/Cerrado).</p>
 */
public enum Modulo {

    PUNTO_DE_VENTA("Operación diaria", "Punto de Venta", "F1", Permisos.VENTAS_NUEVA, "Ventas", PointOfSaleFrame::new),
    CONTROL_DE_CAJA("Operación diaria", "Control de Caja", "F2", Permisos.CAJA_APERTURA_CIERRE, "Caja", Modulo::ventanaControlDeCaja),
    HISTORIAL_DE_VENTAS("Operación diaria", "Historial de Ventas", null, Permisos.VENTAS_HISTORIAL, "Ventas", HistorialVentasFrame::new),
    HISTORIAL_DE_CAJA("Operación diaria", "Historial de Caja", null, Permisos.CAJA_REPORTES, "Historial de Caja", HistorialCajaFrame::new),

    PRODUCTOS("Catálogo", "Productos", null, Permisos.PRODUCTOS_GESTION, "Productos", ProductManagementFrame::new),
    CATEGORIAS("Catálogo", "Categorías", null, Permisos.CATEGORIAS_GESTION, "Categorías", CategoriasFrame::new),
    MOVIMIENTOS_DE_STOCK("Catálogo", "Movimientos de Stock", null, Permisos.PRODUCTOS_STOCK, "Movimientos de Stock", MovimientosStockFrame::new),
    PROVEEDORES("Catálogo", "Proveedores", null, Permisos.PROVEEDORES_GESTION, "Proveedores", ProveedoresFrame::new),

    CLIENTES("Clientes", "Clientes", null, Permisos.CLIENTES_GESTION, "Clientes", ClientesFrame::new),
    CUENTAS_CORRIENTES("Clientes", "Cuentas Corrientes (Fiado)", null, Permisos.CLIENTES_GESTION, "Cuentas Corrientes", CuentasCorrientesFrame::new),

    NUEVA_COMPRA("Compras", "Nueva Compra (Stock)", null, Permisos.COMPRAS_NUEVA, "Compras", NuevaCompraFrame::new),
    HISTORIAL_DE_COMPRAS("Compras", "Historial de Compras", null, Permisos.COMPRAS_HISTORIAL, "Historial de Compras", HistorialComprasFrame::new),
    CUENTAS_A_PAGAR("Compras", "Cuentas a Pagar", null, Permisos.CUENTAS_PAGAR, "Cuentas a Pagar Proveedores", CuentasPagarFrame::new),

    REPORTES("Reportes", "Reportes", null, Permisos.REPORTES_VER, "Reportes", ReportesFrame::new),

    USUARIOS("Sistema", "Usuarios", null, Permisos.USUARIOS_GESTION, "Usuarios", UsuariosFrame::new),
    AUDITORIA("Sistema", "Auditoría / Logs", null, Permisos.AUDITORIA_VER, "Logs", LogsActividadFrame::new),
    CONFIGURACION("Sistema", "Configuración del Sistema", null, Permisos.CONFIGURACION_SISTEMA, "Configuración del Sistema", ConfiguracionFrame::new);

    private final String grupo;
    private final String titulo;
    private final String atajo;
    private final String permiso;
    private final String encabezado;
    private final Function<Usuario, JInternalFrame> creador;

    Modulo(String grupo, String titulo, String atajo, String permiso, String encabezado,
           Function<Usuario, JInternalFrame> creador) {
        this.grupo = grupo;
        this.titulo = titulo;
        this.atajo = atajo;
        this.permiso = permiso;
        this.encabezado = encabezado;
        this.creador = creador;
    }

    /** Título del grupo del menú (por ejemplo "Catálogo"). */
    public String getGrupo() { return grupo; }

    /** Texto del ítem en el menú. */
    public String getTitulo() { return titulo; }

    /** Tecla de acceso directo ("F1") o {@code null} si no tiene. */
    public String getAtajo() { return atajo; }

    /** Permiso que tiene que tener el rol para ver y abrir la pantalla. */
    public String getPermiso() { return permiso; }

    /** Texto de la franja superior de la pantalla abierta. */
    public String getEncabezado() { return encabezado; }

    /** Crea la pantalla para ese usuario, lista para mostrarse. */
    public JInternalFrame crearPantalla(Usuario usuario) {
        return creador.apply(usuario);
    }

    /** Control de Caja es un panel: se lo pone dentro de una ventana interna como las demás. */
    private static JInternalFrame ventanaControlDeCaja(Usuario usuario) {
        JInternalFrame ventana = new JInternalFrame("Control de Caja", true, true, true, true);
        ventana.setContentPane(new ControlCajaPanel(usuario));
        ventana.setSize(850, 650);
        return ventana;
    }
}
