package com.kiosco.service;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import com.kiosco.dao.AuditoriaDAO;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.util.HibernateUtil;

import javax.persistence.EntityManager;

public class AuditoriaService {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(AuditoriaService.class);

    private final AuditoriaDAO auditoriaDAO;
    
    public AuditoriaService() {
        this.auditoriaDAO = new AuditoriaDAO();
    }
    
    /**
     * Tope de filas que devuelve la consulta de logs. No es paginación: si el rango
     * elegido tiene más, la pantalla avisa que está truncado y el usuario achica el
     * rango. Para una pantalla de logs alcanza, y evita el "cargar más" que nadie pidió.
     */
    public static final int MAX_LOGS = 500;

    /**
     * Logs de un rango de fechas, opcionalmente por acción y/o usuario.
     * Devuelve como mucho {@link #MAX_LOGS} filas, las más recientes primero.
     *
     * Reemplaza al findAll() que traía la tabla de auditoría completa.
     *
     * @param accion    null = todas
     * @param usuarioId null = todos
     */
    public List<Auditoria> buscar(LocalDate desde, LocalDate hasta,
                                  String accion, Integer usuarioId) throws SQLException {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha desde y hasta.");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'.");
        }
        // 'hasta' es inclusive para el usuario: se pasa el inicio del día siguiente y el
        // DAO compara con < (mismo criterio que VentaDAO/MovimientoStockDAO).
        return auditoriaDAO.findByFecha(
            desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(),
            accion, usuarioId, MAX_LOGS);
    }

    /** Valores únicos reales de la columna 'accion', para poblar el filtro de la UI. */
    public List<String> getAccionesDistintas() throws SQLException {
        EntityManager em = HibernateUtil.getEntityManager();
        try {
            return em.createQuery(
                "SELECT DISTINCT a.accion FROM Auditoria a ORDER BY a.accion", String.class)
                .getResultList();
        } catch (Exception e) {
            throw new SQLException("Error en getAccionesDistintas: " + e.getMessage(), e);
        } finally {
            em.close();
        }
    }
    
    public void registrarAnulacionVenta(Usuario usuario, Integer ventaId, String detalles) {
        try {
            auditoriaDAO.insert(
                usuario.getId(),
                "ventas",
                ventaId,
                "UPDATE", // Anulación es una actualización de estado
                null, // valores_anteriores
                "ANULACION_VENTA: " + detalles,
                "localhost"
            );
        } catch (SQLException e) {
            log.error("No se pudo registrar la auditoría de la anulación de la venta #{}: {}",
                    ventaId, e.getMessage(), e);
        }
    }
    /**
     * Registro de auditoría genérico (lo llama cada acción del sistema). Delega en
     * AuditoriaDAO.insert (JPA). Escribe EXACTO las mismas columnas que la versión
     * JDBC anterior: valores_anteriores e ip_address van null (no las escribía),
     * registro_id = 0, fecha_accion la pone la BD (DEFAULT CURRENT_TIMESTAMP).
     * Fire-and-forget: un fallo de auditoría no debe romper la acción principal.
     */
    public void registrarAccion(Usuario usuario, String accion, String tabla, String detalle) {
        registrarAccion(usuario, accion, tabla, detalle, null);
    }

    /**
     * Igual que {@link #registrarAccion(Usuario, String, String, String)} pero
     * dejando además el estado ANTERIOR de lo que se modificó.
     *
     * La columna {@code valores_anteriores} existe desde siempre y venía yendo en
     * null en todas las acciones. Hace falta para las operaciones que tocan varios
     * registros de una vez: sin el estado previo, un ajuste masivo de precios mal
     * tipeado (500% en vez de 5%) no se puede deshacer más que recalculando
     * producto por producto a mano.
     *
     * @param valoresAnteriores texto libre con el estado previo; para un ajuste
     *        masivo, la lista {@code id:precio} de cada producto afectado.
     */
    public void registrarAccion(Usuario usuario, String accion, String tabla,
                                String detalle, String valoresAnteriores) {
        try {
            auditoriaDAO.insert(usuario.getId(), tabla, 0, accion, valoresAnteriores, detalle, null);
        } catch (SQLException e) {
            // ERROR y no WARN: es fire-and-forget para no romper la operación principal,
            // pero que la auditoría no se escriba SÍ es un fallo — queda una acción del
            // sistema sin rastro. Antes esto era un printStackTrace que se perdía en una
            // consola que nadie mira.
            //
            // Se registra QUÉ falló (acción, tabla, usuario), no el 'detalle': ese campo
            // lleva datos del negocio (montos, nombres de cliente, saldos) que no tienen
            // por qué quedar duplicados en un archivo de texto.
            log.error("No se pudo registrar la auditoría de '{}' sobre {} (usuario {}): {}",
                    accion, tabla, usuario != null ? usuario.getUsername() : "?", e.getMessage(), e);
        }
    }
}
