package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.dao.ConfiguracionDAO;
import com.kiosco.model.Usuario;

import java.sql.SQLException;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Lee y guarda las opciones del sistema que se cambian desde la pantalla Configuración.
// Ejemplo: getInt("dias_plazo_fiado", 30) → 30 (o lo que haya puesto el dueño).
//
// Las opciones están en la tabla configuracion como pares nombre/valor, siempre como texto.
// Ejemplos: "dias_plazo_fiado" = "30", "nombre_negocio" = "KiosMar".
//
// Mapa del archivo:
// - Las constantes: el nombre de cada opción y su valor si no está cargada.
// - getString / getInt: leer. Nunca fallan: si no está o la base falla, devuelven el valor
//   por defecto, así una opción rota no impide vender.
// - set: guardar. Pide el permiso CONFIGURACION_SISTEMA y deja el cambio en Logs.
//
// Quién lo usa:
//   - pantallas: ConfiguracionFrame, LoginFrame, MainWindow, PointOfSaleFrame y otras.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: BackupService, CuentaCorrienteService, ProductoService, TicketTexto y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ConfiguracionService {

    // Lee y escribe la tabla configuracion.
    private final ConfiguracionDAO configuracionDAO;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;
    // Para dejar en Logs quién cambió qué.
    private final AuditoriaService auditoriaService;

    // Crea el service con sus ayudantes.
    public ConfiguracionService() {
        this.configuracionDAO = new ConfiguracionDAO();
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
    }

    // Cuántos días tiene un cliente para pagar lo fiado antes de que figure como vencido.
    // Ejemplo: 30 → lo fiado el 1/10 vence el 31/10. Vale igual para todos los clientes.
    public static final String DIAS_PLAZO_FIADO = "dias_plazo_fiado";

    // Si no está cargado: 30 días (un mes, lo habitual en un kiosco).
    public static final int DIAS_PLAZO_FIADO_DEFAULT = 30;

    // Cuándo avisar "stock bajo", en % del stock mínimo.
    // Ejemplo: mínimo 10 y valor 150 → avisa al llegar a 15 (antes de tocar el mínimo). 100 = al llegar a 10.
    public static final String STOCK_BAJO_PORCENTAJE = "stock_bajo_porcentaje";

    // Si no está cargado: 100 (avisar al llegar al mínimo).
    public static final int STOCK_BAJO_PORCENTAJE_DEFAULT = 100;

    // El descuento más grande que puede hacer alguien que NO es administrador, en % del subtotal.
    // Ejemplo: 10 → en una venta de $1.000, la vendedora puede descontar hasta $100.
    public static final String DESCUENTO_MAXIMO_PORCENTAJE = "descuento_maximo_porcentaje";

    // Si no está cargado: 100 (sin tope).
    public static final int DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT = 100;

    // Minutos sin usar el sistema antes de bloquear la pantalla y pedir la contraseña.
    // Ejemplo: 15 → si nadie toca nada 15 minutos, se bloquea. 0 = nunca.
    public static final String BLOQUEO_INACTIVIDAD_MINUTOS = "bloqueo_inactividad_minutos";

    // Si no está cargado: 15 minutos (no molesta entre clientes y cubre si alguien se va).
    public static final int BLOQUEO_INACTIVIDAD_MINUTOS_DEFAULT = 15;

    // Lee una opción como texto.
    // Ejemplo: getString("nombre_negocio", "KIOSCO") → "KiosMar"; si no está cargada → "KIOSCO".
    // Si está vacía o la base falla, devuelve el valor por defecto (nunca corta con un error).
    public String getString(String clave, String defaultValue) {
        try {
            String valor = configuracionDAO.findValorByClave(clave);
            if (valor == null || valor.trim().isEmpty()) {
                return defaultValue;
            }
            return valor;
        } catch (SQLException | RuntimeException ex) {
            // Falla la base (o ni conectó: MySQL apagado, falta el .env). Se usa el valor por
            // defecto: así el login abre igual y el problema se muestra al intentar entrar.
            return defaultValue;
        }
    }

    // Lee una opción como número entero.
    // Ejemplo: getInt("dias_plazo_fiado", 30) → 30. Si dice "treinta" (no es número) → 30.
    public int getInt(String clave, int defaultValue) {
        String valor = getString(clave, null);
        if (valor == null) return defaultValue;
        try {
            return Integer.parseInt(valor.trim());
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    // Guarda una opción: si ya existe la cambia, si no la crea.
    // Ejemplo: set("dias_plazo_fiado", "15", "Días de plazo del fiado", admin).
    // 1) Revisa el permiso CONFIGURACION_SISTEMA.
    // 2) Lee el valor anterior y guarda el nuevo.
    // 3) Si cambió, queda en Logs: "dias_plazo_fiado: 30 → 15". Las carpetas no se muestran (llevan
    //    el nombre de usuario de Windows): solo "(cambiada)".
    // No revisa si el valor tiene sentido; eso lo hace la pantalla.
    public void set(String clave, String valor, String descripcion, Usuario usuario)
            throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CONFIGURACION_SISTEMA,
            "No tiene permiso para cambiar la configuración del sistema.");
        // 2) Valor anterior y guardar. (Guardar escribe todas las opciones, cambien o no.)
        String anterior = getString(clave, null);
        configuracionDAO.upsert(clave, valor, descripcion);
        // 3) Si cambió, a Logs (las carpetas sin su valor).
        if (!java.util.Objects.equals(anterior, valor)) {
            boolean esRuta = clave.contains("path") || clave.contains("ruta") || clave.contains("carpeta");
            auditoriaService.registrarAccion(usuario, AccionAuditoria.CAMBIO_CONFIGURACION, "configuracion",
                esRuta ? clave + " (cambiada)" : clave + ": " + anterior + " → " + valor);
        }
    }
}
