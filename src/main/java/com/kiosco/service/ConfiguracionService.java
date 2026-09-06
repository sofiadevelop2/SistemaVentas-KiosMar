package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.ConfiguracionDAO;
import com.kiosco.model.Usuario;
import com.kiosco.model.ConfiguracionItem;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class ConfiguracionService {

    private final ConfiguracionDAO configuracionDAO;
    private final UsuarioService usuarioService;

    public ConfiguracionService() {
        this.configuracionDAO = new ConfiguracionDAO();
        this.usuarioService = new UsuarioService();
    }

    public Map<String, String> findAllAsMap() throws SQLException {
        return configuracionDAO.findAllAsMap();
    }

    public List<ConfiguracionItem> findAll() throws SQLException {
        return configuracionDAO.findAll();
    }

    /**
     * Días que se le dan al cliente para saldar el fiado antes de considerarlo
     * vencido. Global para todo el kiosco: es una sola decisión, editable desde
     * Configuración, y no cierra la puerta a un plazo por cliente más adelante
     * —la definición de "vencida" vive en un solo método
     * ({@code CuentaCorrienteService.resumenVencidas}), así que cambiar de dónde
     * sale el plazo no obliga a tocar las pantallas que lo muestran.
     */
    public static final String DIAS_PLAZO_FIADO = "dias_plazo_fiado";

    /** Si la clave no está cargada. Un mes es el plazo habitual de un fiado de kiosco. */
    public static final int DIAS_PLAZO_FIADO_DEFAULT = 30;

    /**
     * Porcentaje del stock mínimo a partir del cual se avisa. 100 = avisar al
     * llegar al mínimo (el comportamiento histórico); 150 = avisar a mitad de
     * camino, antes de tocar el mínimo.
     *
     * La clave estaba en la tabla desde el principio y NINGÚN código la leía: la
     * fórmula tenía el 100 cableado, así que la pantalla de Configuración prometía
     * un umbral ajustable que no existía.
     */
    public static final String STOCK_BAJO_PORCENTAJE = "stock_bajo_porcentaje";

    /** Sin la clave, el comportamiento histórico: avisar al llegar al mínimo. */
    public static final int STOCK_BAJO_PORCENTAJE_DEFAULT = 100;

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

    public int getInt(String clave, int defaultValue) {
        String v = getString(clave, null);
        if (v == null) return defaultValue;
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    public double getDouble(String clave, double defaultValue) {
        String v = getString(clave, null);
        if (v == null) return defaultValue;
        try {
            return Double.parseDouble(v.trim().replace(',', '.'));
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    /**
     * Escribe un valor de configuración del sistema.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CONFIGURACION_SISTEMA
     */
    public void set(String clave, String valor, String descripcion, Usuario usuario)
            throws SQLException {
        if (!usuarioService.hasPermission(usuario, Permisos.CONFIGURACION_SISTEMA)) {
            throw new SinPermisoException(Permisos.CONFIGURACION_SISTEMA,
                "No tiene permiso para cambiar la configuración del sistema.");
        }
        configuracionDAO.upsert(clave, valor, descripcion);
    }
}
