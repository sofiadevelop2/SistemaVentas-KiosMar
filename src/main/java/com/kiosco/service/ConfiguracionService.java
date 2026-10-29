package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.ConfiguracionDAO;
import com.kiosco.model.Usuario;
import com.kiosco.model.ConfiguracionItem;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Lectura y escritura de los parámetros de configuración del sistema (tabla de pares
 * clave/valor). Define las claves conocidas con su valor por defecto; escribir exige el
 * permiso CONFIGURACION_SISTEMA. Persiste con el DAO de configuración (DAO = clase de
 * acceso a datos).
 * <p>
 * Qué resuelve: hay valores que el kiosco necesita poder ajustar sin tocar el código (plazo
 * del fiado, alerta de stock bajo, descuento máximo, bloqueo por inactividad, ruta del backup).
 * Se guardan como pares clave/valor, siempre como texto, en la tabla de configuración.
 * <ul>
 *   <li>Leer ({@link #getString}, {@link #getInt}) nunca falla: si la clave no existe, está vacía,
 *       no es un número válido o la base da error, se devuelve el valor por defecto recibido.
 *       Así una configuración ausente o dañada no impide vender.</li>
 *   <li>Escribir ({@link #set}) exige el permiso {@code CONFIGURACION_SISTEMA} y inserta o
 *       actualiza la clave (upsert).</li>
 *   <li>Cada clave conocida tiene una constante con el nombre de la clave y otra con su valor por
 *       defecto, para que pantallas y services usen el mismo nombre y el mismo valor de reserva.</li>
 * </ul>
 */
public class ConfiguracionService {

    /** Acceso a la tabla de configuración. */
    private final ConfiguracionDAO configuracionDAO;
    /** Consulta de permisos del usuario. */
    private final UsuarioService usuarioService;
    /** Deja constancia de quién cambió cada opción. */
    private final AuditoriaService auditoriaService;

    public ConfiguracionService() {
        this.configuracionDAO = new ConfiguracionDAO();
        this.usuarioService = new UsuarioService();
        this.auditoriaService = new AuditoriaService();
    }

    /** @return toda la configuración como mapa clave a valor (los valores son texto). */
    public Map<String, String> findAllAsMap() throws SQLException {
        return configuracionDAO.findAllAsMap();
    }

    /** @return todas las filas de configuración, con clave, valor y descripción. */
    public List<ConfiguracionItem> findAll() throws SQLException {
        return configuracionDAO.findAll();
    }

    /**
     * Días que se le dan al cliente para saldar el fiado (venta a cuenta corriente)
     * antes de considerarlo vencido. Es global para todo el kiosco y se edita desde
     * Configuración. Un único valor para todos los clientes. Se guarda como número entero de días.
     */
    public static final String DIAS_PLAZO_FIADO = "dias_plazo_fiado";

    /** Si la clave no está cargada. Un mes es el plazo habitual de un fiado de kiosco. */
    public static final int DIAS_PLAZO_FIADO_DEFAULT = 30;

    /**
     * Porcentaje del stock mínimo a partir del cual se avisa. 100 = avisar al llegar
     * al mínimo; 150 = avisar a mitad de camino, antes de tocar el mínimo.
     * (Ejemplo: con mínimo 10 y valor 150, se avisa cuando el stock llega a 15.)
     */
    public static final String STOCK_BAJO_PORCENTAJE = "stock_bajo_porcentaje";

    /** Si la clave no está cargada: avisar al llegar al mínimo. */
    public static final int STOCK_BAJO_PORCENTAJE_DEFAULT = 100;

    /**
     * Descuento máximo, en % del subtotal de la venta, que puede aplicar cualquier
     * usuario que NO sea administrador. Lo fija el administrador desde Configuración y
     * rige para todos los demás usuarios. Se guarda como número entero.
     */
    public static final String DESCUENTO_MAXIMO_PORCENTAJE = "descuento_maximo_porcentaje";

    /** Sin la clave cargada, sin tope. 100 = se puede regalar la venta. */
    public static final int DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT = 100;

    /**
     * Minutos sin usar el sistema antes de bloquear la pantalla y pedir la contraseña.
     * 0 = nunca bloquear.
     */
    public static final String BLOQUEO_INACTIVIDAD_MINUTOS = "bloqueo_inactividad_minutos";

    /** Quince minutos: no molesta entre clientes y tapa el mostrador si alguien se va. */
    public static final int BLOQUEO_INACTIVIDAD_MINUTOS_DEFAULT = 15;

    /**
     * Lee un valor de configuración como texto.
     *
     * @param clave        nombre de la opción
     * @param defaultValue valor a devolver si la clave no existe, está vacía o falla la lectura
     * @return el valor guardado, o {@code defaultValue}; nunca lanza excepción (un error de
     *         base se trata como "no hay valor" para no frenar la operación del kiosco)
     */
    public String getString(String clave, String defaultValue) {
        try {
            String v = configuracionDAO.findValorByClave(clave);
            if (v == null || v.trim().isEmpty()) {
                return defaultValue;
            }
            return v;
        } catch (SQLException ex) {
            return defaultValue;
        }
    }

    /**
     * Lee un valor de configuración como número entero.
     *
     * @param defaultValue valor a devolver si la clave no existe o su contenido no es un entero válido
     */
    public int getInt(String clave, int defaultValue) {
        String v = getString(clave, null);
        if (v == null) return defaultValue;
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    /**
     * Escribe un valor de configuración del sistema.
     * Si la clave ya existe se actualiza su valor y, si no, se crea.
     * Este método no valida el contenido del valor. Si el valor cambió, queda en la auditoría
     * ({@code CAMBIO_CONFIGURACION}).
     *
     * @param descripcion texto explicativo de la opción que se guarda junto a la clave
     * @throws SinPermisoException si el usuario no tiene el permiso CONFIGURACION_SISTEMA
     */
    public void set(String clave, String valor, String descripcion, Usuario usuario)
            throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CONFIGURACION_SISTEMA)) {
            throw new SinPermisoException(Permisos.CONFIGURACION_SISTEMA,
                "No tiene permiso para cambiar la configuración del sistema.");
        }
        // Solo se audita lo que cambió (Guardar escribe todas las opciones, cambien o no).
        String anterior = getString(clave, null);
        configuracionDAO.upsert(clave, valor, descripcion);
        if (!java.util.Objects.equals(anterior, valor)) {
            // Las rutas de archivos se nombran sin su valor (llevan el usuario de Windows).
            boolean esRuta = clave.contains("path") || clave.contains("ruta") || clave.contains("carpeta");
            auditoriaService.registrarAccion(usuario, "CAMBIO_CONFIGURACION", "configuracion",
                esRuta ? clave + " (cambiada)" : clave + ": " + anterior + " → " + valor);
        }
    }
}
