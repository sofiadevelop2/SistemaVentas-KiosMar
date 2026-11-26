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


// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ESCRIBE y LEE Logs: la lista de quién hizo qué y cuándo.
// Ejemplo: rocio anula la venta V-00000123 → queda la fila "rocio · Anuló una venta · ventas · 23/11 18:30".
//
// Mapa del archivo:
// - Escribir (no pide permiso; lo usan todos los services):
//   - registrarEnLaTransaccion / registrarAnulacionVenta: para lo que mueve plata (anular,
//     devolver, cerrar caja, ingresos y retiros, ajuste de precios). Se guarda junto con la
//     operación: o quedan las dos cosas o ninguna.
//   - registrarAccion: para el resto. Se guarda después; si falla, no corta nada (solo se anota
//     el error en el registro del sistema).
// - describirCambios / detalleConCambios / oVacio: arman el texto "antes → ahora".
// - Leer (pide el permiso AUDITORIA_VER): buscar y getAccionesDistintas, para la pantalla Logs.
//
// La tabla solo crece, por eso siempre se busca por un rango de fechas y con un máximo de filas.
//
// Quién lo usa:
//   - pantallas: LogsActividadFrame.
//   - herramientas de consola: ResetPasswordEmergencia.
//   - otros services: CajaService, CategoriaService, ClienteService, CompraService y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - em (EntityManager): la conexión abierta con la base de datos.
// - BaseDeDatos.leer(..., em -> { ... }): abre la conexión, hace lo de adentro (solo leer) y la cierra.
// - em.createQuery("..."): armar una pregunta para la base (en un lenguaje parecido a SQL).
// - getResultList(): hacer la pregunta y traer una LISTA de resultados.
// - SELECT ... FROM ...: "traer ... de la tabla ...".
// - ORDER BY ... DESC / ASC: ordenar de mayor a menor / de menor a mayor.
// - StringBuilder: armar un texto de a pedacitos (append = agregar al final).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class AuditoriaService {

    // Para anotar errores en el registro del sistema (kiosco.log).
    private static final org.slf4j.Logger log =
        org.slf4j.LoggerFactory.getLogger(AuditoriaService.class);

    // Escribe y busca en la tabla auditoria.
    private final AuditoriaDAO auditoriaDAO;

    // Crea el service.
    public AuditoriaService() {
        this.auditoriaDAO = new AuditoriaDAO();
    }

    // Si el usuario no tiene el permiso AUDITORIA_VER, corta con un error.
    // Va en el service (no solo en la pantalla) para que nadie pueda leer Logs sin permiso.
    private void exigirVerAuditoria(Usuario usuario) {
        GestorDePermisos.instancia().exigir(usuario, Permisos.AUDITORIA_VER,
            "No tiene permiso para ver la auditoría del sistema.");
    }
    
    // Cuántas filas como máximo trae una búsqueda: 500. Si hay más, la pantalla avisa y el
    // usuario elige un rango de fechas más corto.
    public static final int MAX_LOGS = 500;

    // Busca en Logs entre dos fechas (las dos incluidas), y si se pide, de una acción o un usuario.
    // Ejemplo: buscar(1/11, 23/11, "ANULAR_VENTA", null, admin) → las anulaciones de noviembre.
    // accion null = todas; usuarioId null = todos. Trae hasta 500, las más nuevas primero.
    // 1) Permiso AUDITORIA_VER.
    // 2) Las dos fechas, y "hasta" no antes que "desde".
    // 3) Busca. A "hasta" se le suma un día, para que el último día entre completo.
    public List<Auditoria> buscar(LocalDate desde, LocalDate hasta,
                                  String accion, Integer usuarioId, Usuario usuario) throws SQLException {
        // 1) Permiso.
        exigirVerAuditoria(usuario);
        // 2) Fechas.
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debe especificar fecha desde y hasta.");
        }
        if (hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El rango es inválido: 'hasta' no puede ser anterior a 'desde'.");
        }
        // 3) Buscar. "hasta" incluye todo ese día: se pasa el comienzo del día siguiente.
        return auditoriaDAO.findByFecha(
            desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(),
            accion, usuarioId, MAX_LOGS);
    }

    // Las acciones que aparecen en Logs, sin repetir, para el filtro de la pantalla.
    // Ejemplo: ["ANULAR_VENTA", "LOGIN", "PROCESAR_VENTA", ...]. Pide AUDITORIA_VER.
    public List<String> getAccionesDistintas(Usuario usuario) throws SQLException {
        exigirVerAuditoria(usuario);
        return BaseDeDatos.leer("Error en getAccionesDistintas", em ->
            em.createQuery(
                "SELECT DISTINCT a.accion FROM Auditoria a ORDER BY a.accion", String.class)
                .getResultList());
    }

    // Deja en Logs la anulación de una venta, dentro de la misma transacción que la anula.
    // Ejemplo: registrarAnulacionVenta(em, rocio, 123, "Motivo: se equivocó de producto").
    // Guarda: tabla "ventas", el id de la venta y "ANULACION_VENTA: " + el detalle.
    // La dirección es "localhost" porque el sistema corre en la misma PC.
    public void registrarAnulacionVenta(EntityManager em, Usuario usuario, Integer ventaId, String detalles) {
        auditoriaDAO.insert(em, usuario.getId(), "ventas", ventaId,
            AccionAuditoria.ANULAR_VENTA.name(), null, "ANULACION_VENTA: " + detalles, "localhost");
    }

    // Deja en Logs una acción, dentro de la transacción de la operación. Para lo que mueve plata:
    // anular, devolver, cerrar caja, ingresos y retiros, ajuste de precios.
    // Se guardan las dos cosas o ninguna: si Logs no se puede escribir, la operación se deshace.
    // Es mejor avisar "no se pudo" que tener una anulación que no figure en Logs.
    // No hace commit: lo hace quien abrió la transacción.
    public void registrarEnLaTransaccion(EntityManager em, Usuario usuario, AccionAuditoria accion,
                                         String tabla, String detalle) {
        registrarEnLaTransaccion(em, usuario, accion, tabla, detalle, null);
    }

    // Igual que el anterior, guardando además el estado ANTERIOR de lo que se modificó (para
    // un ajuste masivo, la lista id:precio que permite deshacerlo).
    public void registrarEnLaTransaccion(EntityManager em, Usuario usuario, AccionAuditoria accion,
                                         // Igual, pero guardando además cómo estaba antes.
                                         // Ejemplo: en un ajuste de precios, "12:1500, 13:800" (id:precio anterior), para poder deshacerlo.
                                         String tabla, String detalle, String valoresAnteriores) {
        auditoriaDAO.insert(em, usuario.getId(), tabla, 0, accion.name(), valoresAnteriores, detalle, null);
    }

    // Deja en Logs una acción común. La llaman casi todos los services.
    // Ejemplo: registrarAccion(admin, CREAR_CLIENTE, "clientes", "Cliente: Ana Pérez").
    // Se guarda aparte y nunca corta con un error: si Logs falla, la acción principal sigue.
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla, String detalle) {
        escribir(usuario, accion.name(), tabla, detalle, null);
    }

    // Igual que registrarAccion(Usuario, AccionAuditoria, String, String) pero
    // guardando además el estado ANTERIOR de lo que se modificó.
    //
    // Es necesario en operaciones que tocan varios registros a la vez: sin el estado
    // previo, un ajuste masivo de precios mal tipeado (500% en vez de 5%) solo podría
    // deshacerse recalculando producto por producto a mano.
    //
    // valoresAnteriores = texto libre con el estado previo; para un ajuste
    // masivo, la lista id:precio de cada producto afectado.
    public void registrarAccion(Usuario usuario, AccionAuditoria accion, String tabla,
                                // Igual, pero guardando además cómo estaba antes.
                                // Sirve cuando se cambian muchos registros a la vez: si alguien ajusta precios un 500% en vez
                                // de 5%, con esto se pueden volver a poner como estaban.
                                String detalle, String valoresAnteriores) {
        escribir(usuario, accion.name(), tabla, detalle, valoresAnteriores);
    }

    // Arma el texto de lo que cambió en una edición, solo los campos que cambiaron.
    // Ejemplo: "Precio venta: $1.600,00 → $1.700,00 · Stock: 10 → 15". Vacío si no cambió nada.
    // Así Logs dice "de cuánto a cuánto", no solo "quién editó".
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

    // Para mostrar en "antes → ahora": un texto vacío se muestra como "(vacío)".
    public static String oVacio(String texto) {
        return texto == null || texto.trim().isEmpty() ? "(vacío)" : texto.trim();
    }

    // El detalle completo para Logs.
    // Ejemplo alta: "Cliente: Ana Pérez". Ejemplo edición: "Cliente: Ana Pérez | Teléfono: 376111 → 376222".
    // Si se guardó sin cambiar nada: "Cliente: Ana Pérez | sin cambios".
    public static String detalleConCambios(String encabezado, java.util.Map<String, String> antes,
                                           java.util.Map<String, String> ahora) {
        if (antes == null) return encabezado;
        String cambios = describirCambios(antes, ahora);
        return encabezado + (cambios.isEmpty() ? " | sin cambios" : " | " + cambios);
    }

    // Guarda la fila en Logs.
    // Si la base falla, se anota el error en el registro del sistema (qué acción, qué tabla y qué
    // usuario, pero no el detalle: lleva montos y nombres de clientes) y se sigue.
    private void escribir(Usuario usuario, String accion, String tabla,
                          String detalle, String valoresAnteriores) {
        try {
            auditoriaDAO.insert(usuario.getId(), tabla, 0, accion, valoresAnteriores, detalle, null);
        } catch (SQLException e) {
            // No se pudo escribir Logs: se anota como error (quedó una acción sin rastro), sin
            // el detalle, que lleva datos del negocio.
            log.error("No se pudo registrar la auditoría de '{}' sobre {} (usuario {}): {}",
                    accion, tabla, usuario != null ? usuario.getUsername() : "?", e.getMessage(), e);
        }
    }
}
