package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.dao.AuditoriaDAO;
import com.kiosco.infra.BaseDeDatos;
import com.kiosco.infra.GestorDePermisos;
import com.kiosco.model.Auditoria;
import com.kiosco.model.Usuario;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import javax.persistence.EntityManager;


/**
 * Consulta y registro de la auditoría: la bitácora de acciones relevantes del sistema
 * (quién hizo qué, sobre qué tabla y cuándo). Se apoya en AuditoriaDAO (DAO = clase de
 * acceso a datos) y exige el permiso AUDITORIA_VER para consultar.
 *
 * <p>Tiene dos mitades con reglas distintas:
 * <ul>
 *   <li>Escritura. No exige permiso. Hay dos formas:
 *     <ul>
 *       <li>{@code registrarEnLaTransaccion} y {@code registrarAnulacionVenta}: para lo que
 *           mueve plata (anulación, devolución, cierre de caja, ingresos y retiros, ajuste
 *           masivo). Se escribe en la misma transacción: o quedan la operación y su
 *           registro, o ninguno.</li>
 *       <li>{@code registrarAccion}: para el resto. Se escribe después y nunca lanza
 *           excepciones; si no se puede escribir, se deja un error en el log.</li>
 *     </ul></li>
 *   <li>Lectura ({@code buscar}, {@code getAccionesDistintas}): alimenta la pantalla de
 *       logs. Exige AUDITORIA_VER, que se consulta con {@code GestorDePermisos}.</li>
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

    public AuditoriaService() {
        this.auditoriaDAO = new AuditoriaDAO();
    }

    /**
     * Corta la operación si el usuario no tiene el permiso AUDITORIA_VER. La validación
     * va en el service y no sólo en la pantalla, para que ninguna otra vía pueda leer
     * la bitácora sin permiso.
     *
     * @throws SinPermisoException si el usuario es null o no tiene el permiso
     */
    private void exigirVerAuditoria(Usuario usuario) {
        GestorDePermisos.instancia().exigir(usuario, Permisos.AUDITORIA_VER,
            "No tiene permiso para ver la auditoría del sistema.");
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
        return BaseDeDatos.leer("Error en getAccionesDistintas", em ->
            em.createQuery(
                "SELECT DISTINCT a.accion FROM Auditoria a ORDER BY a.accion", String.class)
                .getResultList());
    }

    /**
     * Deja constancia de la anulación de una venta, DENTRO de la transacción que la anula
     * (ver {@link #registrarEnLaTransaccion}). Escribe en la tabla 'ventas' con el id de la
     * venta, el texto "ANULACION_VENTA: " seguido del detalle recibido, y "localhost" como
     * dirección (el sistema es de escritorio y no tiene un cliente remoto).
     *
     * @param em       la transacción abierta de la anulación
     * @param usuario  quien anuló la venta
     * @param ventaId  id de la venta anulada
     * @param detalles texto libre con el motivo u otros datos de la anulación
     */
    public void registrarAnulacionVenta(EntityManager em, Usuario usuario, Integer ventaId, String detalles) {
        auditoriaDAO.insert(em, usuario.getId(), "ventas", ventaId,
            AccionAuditoria.ANULAR_VENTA.name(), null, "ANULACION_VENTA: " + detalles, "localhost");
    }

    /**
     * Registra la acción DENTRO de la transacción de la operación que describe, para las que
     * mueven plata y no se pueden quedar sin rastro: anulación, devolución, cierre de caja,
     * ingresos y retiros, y ajuste masivo de precios. Se guardan las dos cosas o ninguna. Si la
     * auditoría no se puede escribir, la excepción sube y la operación entera se deshace (es
     * preferible avisar "no se pudo" a que quede una anulación que no figure en Logs).
     * <p>
     * El resto de las acciones usa {@link #registrarAccion}, que escribe aparte y, si falla,
     * solo deja el error en el log.
     *
     * @param em la transacción abierta de la operación; no se hace commit acá
     */
    public void registrarEnLaTransaccion(EntityManager em, Usuario usuario, AccionAuditoria accion,
                                         String tabla, String detalle) {
        registrarEnLaTransaccion(em, usuario, accion, tabla, detalle, null);
    }

    /**
     * Igual que el anterior, guardando además el estado ANTERIOR de lo que se modificó (para
     * un ajuste masivo, la lista {@code id:precio} que permite deshacerlo).
     */
    public void registrarEnLaTransaccion(EntityManager em, Usuario usuario, AccionAuditoria accion,
                                         String tabla, String detalle, String valoresAnteriores) {
        auditoriaDAO.insert(em, usuario.getId(), tabla, 0, accion.name(), valoresAnteriores, detalle, null);
    }

    /**
     * Registro de auditoría genérico, lo llama cada acción del sistema. Delega en
     * AuditoriaDAO.insert (JPA, la API estándar de persistencia). Deja valores_anteriores
     * e ip_address en null y registro_id en 0; fecha_accion la completa la base
     * (DEFAULT CURRENT_TIMESTAMP).
     * No lanza excepciones: un fallo de auditoría no debe romper la acción principal.
     *
     * @param usuario quien realizó la acción
     * @param accion  qué hizo (por ejemplo {@code AccionAuditoria.PROCESAR_VENTA})
     * @param tabla   tabla afectada
     * @param detalle texto libre que describe lo ocurrido
     */
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla, String detalle) {
        escribir(usuario, accion.name(), tabla, detalle, null);
    }

    /**
     * Igual que {@link #registrarAccion(Usuario, AccionAuditoria, String, String)} pero
     * guardando además el estado ANTERIOR de lo que se modificó.
     *
     * Es necesario en operaciones que tocan varios registros a la vez: sin el estado
     * previo, un ajuste masivo de precios mal tipeado (500% en vez de 5%) solo podría
     * deshacerse recalculando producto por producto a mano.
     *
     * @param valoresAnteriores texto libre con el estado previo; para un ajuste
     *        masivo, la lista {@code id:precio} de cada producto afectado.
     */
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla,
                                String detalle, String valoresAnteriores) {
        escribir(usuario, accion.name(), tabla, detalle, valoresAnteriores);
    }

    /**
     * Arma el texto de lo que cambió en una edición, campo por campo y solo lo que cambió:
     * "Precio venta: $1.600,00 → $1.700,00 · Stock: 10 → 15". Vacío si no cambió nada.
     * Así Logs contesta "de cuánto a cuánto", no solo "quién editó qué" (diagnóstico R2-15).
     *
     * @param antes valores antes de guardar, en el orden en que se quieren mostrar
     * @param ahora valores después, con las mismas claves
     */
    public static String describirCambios(java.util.Map<String, String> antes, java.util.Map<String, String> ahora) {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> campo : ahora.entrySet()) {
            String viejo = antes.get(campo.getKey());
            if (java.util.Objects.equals(viejo, campo.getValue())) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(campo.getKey()).append(": ").append(viejo).append(" → ").append(campo.getValue());
        }
        return sb.toString();
    }

    /** Un texto para mostrar en "antes → ahora": "(vacío)" si no hay nada cargado. */
    public static String oVacio(String texto) {
        return texto == null || texto.trim().isEmpty() ? "(vacío)" : texto.trim();
    }

    /** "Cliente: Ana Pérez" en un alta; "Cliente: Ana Pérez | Teléfono: … → …" en una edición. */
    public static String detalleConCambios(String encabezado, java.util.Map<String, String> antes,
                                           java.util.Map<String, String> ahora) {
        if (antes == null) return encabezado;
        String cambios = describirCambios(antes, ahora);
        return encabezado + (cambios.isEmpty() ? " | sin cambios" : " | " + cambios);
    }

    /** Guarda la fila de auditoría; si la base falla, solo queda el error en el log. */
    private void escribir(Usuario usuario, String accion, String tabla,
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
