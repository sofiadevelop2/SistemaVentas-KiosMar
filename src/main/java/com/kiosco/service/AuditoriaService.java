package com.kiosco.service;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.dao.AuditoriaDAO;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;
import com.kiosco.infra.HibernateUtil;

import javax.persistence.EntityManager;

/**
 * Consulta y registro de la auditoría: la bitácora de acciones relevantes del sistema
 * (quién hizo qué, sobre qué tabla y cuándo). Se apoya en AuditoriaDAO (DAO = clase de
 * acceso a datos) y exige el permiso AUDITORIA_VER para consultar.
 *
 * <p>Tiene dos mitades con reglas distintas:
 * <ul>
 *   <li>Escritura ({@code registrarAccion}, {@code registrarAnulacionVenta}): la llaman
 *       los demás services después de cada acción importante (vender, anular, ajustar
 *       precios, etc.). No exige permiso y nunca lanza excepciones, porque un fallo de
 *       auditoría no debe deshacer ni romper la operación principal; si no se puede
 *       escribir, se deja un error en el log.</li>
 *   <li>Lectura ({@code buscar}, {@code getAccionesDistintas}): alimenta la pantalla de
 *       logs. Exige AUDITORIA_VER, que se consulta con {@code UsuarioService}.</li>
 * </ul>
 *
 * <p>La tabla de auditoría sólo crece, por eso las consultas siempre llevan rango de
 * fechas y un tope de filas.
 */
public class AuditoriaService {

    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(AuditoriaService.class);

    // Acceso a la tabla de auditoría (inserta filas y las busca por fecha, acción y usuario).
    private final AuditoriaDAO auditoriaDAO;

    // Se crea de forma perezosa y no en el constructor: UsuarioService construye a su vez
    // un AuditoriaService (para auditar acciones de usuarios); si ambos se instanciaran
    // mutuamente en el constructor habría recursión infinita (StackOverflowError).
    // Mismo patrón que UsuarioService.caja() para CajaService.
    private UsuarioService usuarioService;

    public AuditoriaService() {
        this.auditoriaDAO = new AuditoriaDAO();
    }

    // Devuelve el UsuarioService, creándolo la primera vez que se necesita.
    private UsuarioService usuarios() {
        if (usuarioService == null) usuarioService = new UsuarioService();
        return usuarioService;
    }

    /**
     * Corta la operación si el usuario no tiene el permiso AUDITORIA_VER. La validación
     * va en el service y no sólo en la pantalla, para que ninguna otra vía pueda leer
     * la bitácora sin permiso.
     *
     * @throws SinPermisoException si el usuario es null o no tiene el permiso
     */
    private void exigirVerAuditoria(Usuario usuario) {
        if (!usuarios().hasPermission(usuario, Permisos.AUDITORIA_VER)) {
            throw new SinPermisoException(Permisos.AUDITORIA_VER,
                "No tiene permiso para ver la auditoría del sistema.");
        }
    }
    
    /**
     * Tope de filas que devuelve la consulta de logs. No es paginación: si el rango
     * elegido tiene más, la pantalla avisa que está truncado y el usuario achica el
     * rango.
     */
    public static final int MAX_LOGS = 500;

    /**
     * Logs de un rango de fechas, opcionalmente por acción y/o usuario.
     * Devuelve como mucho {@link #MAX_LOGS} filas, las más recientes primero.
     *
     * @param desde     primer día del rango, inclusive
     * @param hasta     último día del rango, inclusive
     * @param accion    null = todas
     * @param usuarioId null = todos
     * @param usuario   quien consulta (se verifica su permiso)
     * @throws SinPermisoException si quien consulta no tiene el permiso AUDITORIA_VER
     * @throws IllegalArgumentException si falta alguna fecha o 'hasta' es anterior a 'desde'
     * @throws SQLException si falla la lectura en la base
     */
    public List<Auditoria> buscar(LocalDate desde, LocalDate hasta,
                                  String accion, Integer usuarioId, Usuario usuario) throws SQLException {
        // 1) permiso, 2) validar el rango, 3) consultar con tope de filas.
        exigirVerAuditoria(usuario);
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

    /**
     * Valores únicos de la columna 'accion', para poblar el filtro de la pantalla.
     * Abre su propio EntityManager (la "sesión" con la base) y lo cierra al terminar.
     *
     * @throws SinPermisoException si quien consulta no tiene el permiso AUDITORIA_VER
     * @throws SQLException si falla la consulta
     */
    public List<String> getAccionesDistintas(Usuario usuario) throws SQLException {
        exigirVerAuditoria(usuario);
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

    /**
     * Deja constancia de la anulación de una venta (se guarda como UPDATE, porque anular
     * cambia el estado de la venta). Escribe en la tabla 'ventas' con el id de la venta,
     * el texto "ANULACION_VENTA: " seguido del detalle recibido, y "localhost" como
     * dirección (el sistema es de escritorio y no tiene un cliente remoto). No lanza
     * excepciones: si no se puede escribir, sólo queda un error en el log.
     *
     * @param usuario  quien anuló la venta
     * @param ventaId  id de la venta anulada
     * @param detalles texto libre con el motivo u otros datos de la anulación
     */
    public void registrarAnulacionVenta(Usuario usuario, Integer ventaId, String detalles) {
        try {
            auditoriaDAO.insert(
                usuario.getId(),
                "ventas",
                ventaId,
                AccionAuditoria.ANULAR_VENTA.name(),
                null,
                "ANULACION_VENTA: " + detalles,
                "localhost"
            );
        } catch (SQLException e) {
            log.error("No se pudo registrar la auditoría de la anulación de la venta #{}: {}",
                    ventaId, e.getMessage(), e);
        }
    }

    /**
     * Registro de auditoría genérico, lo llama cada acción del sistema. Delega en
     * AuditoriaDAO.insert (JPA, la API estándar de persistencia). Deja valores_anteriores
     * e ip_address en null y registro_id en 0; fecha_accion la completa la base
     * (DEFAULT CURRENT_TIMESTAMP).
     * No lanza excepciones: un fallo de auditoría no debe romper la acción principal.
     *
     * @param usuario quien realizó la acción
     * @param accion  nombre corto de la acción (por ejemplo PROCESAR_VENTA)
     * @param tabla   tabla afectada
     * @param detalle texto libre que describe lo ocurrido
     */
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla, String detalle) {
        registrarAccion(usuario, accion.name(), tabla, detalle, null);
    }

    /** Igual que {@link #registrarAccion(Usuario, AccionAuditoria, String, String)}, con el estado anterior. */
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla,
                                String detalle, String valoresAnteriores) {
        registrarAccion(usuario, accion.name(), tabla, detalle, valoresAnteriores);
    }

    public void registrarAccion(Usuario usuario, String accion, String tabla, String detalle) {
        registrarAccion(usuario, accion, tabla, detalle, null);
    }

    /**
     * Igual que {@link #registrarAccion(Usuario, String, String, String)} pero
     * guardando además el estado ANTERIOR de lo que se modificó.
     *
     * Es necesario en operaciones que tocan varios registros a la vez: sin el estado
     * previo, un ajuste masivo de precios mal tipeado (500% en vez de 5%) solo podría
     * deshacerse recalculando producto por producto a mano.
     *
     * @param valoresAnteriores texto libre con el estado previo; para un ajuste
     *        masivo, la lista {@code id:precio} de cada producto afectado.
     */
    public void registrarAccion(Usuario usuario, String accion, String tabla,
                                String detalle, String valoresAnteriores) {
        try {
            auditoriaDAO.insert(usuario.getId(), tabla, 0, accion, valoresAnteriores, detalle, null);
        } catch (SQLException e) {
            // Se registra con nivel ERROR: la auditoría no interrumpe la operación principal,
            // pero que no se escriba es un fallo (queda una acción sin rastro).
            //
            // Se loguea QUÉ falló (acción, tabla, usuario) y no el 'detalle', que lleva
            // datos del negocio (montos, nombres de cliente, saldos) que no conviene
            // duplicar en un archivo de texto.
            log.error("No se pudo registrar la auditoría de '{}' sobre {} (usuario {}): {}",
                    accion, tabla, usuario != null ? usuario.getUsername() : "?", e.getMessage(), e);
        }
    }
}
