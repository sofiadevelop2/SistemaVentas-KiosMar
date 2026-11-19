package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import com.kiosco.dao.ClienteDAO;
import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

/**
 * Reglas de negocio de los clientes: alta y edición con validación (formato, DNI y nombre
 * duplicados, teléfono o email obligatorio), baja lógica y borrado físico. Exige los
 * permisos CLIENTES_GESTION y CLIENTES_ELIMINAR, y registra los cambios en
 * AuditoriaService. Persiste con ClienteDAO (DAO = clase de acceso a datos).
 *
 * Los clientes son las personas a las que se les puede vender a cuenta corriente (fiado) y
 * de las que se guardan datos de contacto. Por eso:
 * - Se exige DNI (7 u 8 dígitos) y al menos un medio de contacto (teléfono o email), para poder
 *   ubicar a quien debe plata.
 * - No se permiten dos clientes con el mismo DNI ni con el mismo nombre y apellido.
 * - Un cliente con deuda pendiente no puede desactivarse, y uno con historial de ventas o de
 *   cuenta corriente no puede borrarse, para no perder el rastro del dinero.
 * Las lecturas (búsquedas) no exigen permiso. Hay una búsqueda específica para el autocompletado
 * de la pantalla de ventas (POS, punto de venta).
 */
public class ClienteService {
    /** Acceso a la tabla de clientes y a las consultas de deuda e historial. */
    private final ClienteDAO clienteDAO;
    /** Deja constancia de altas, ediciones, bajas y borrados. */
    private final AuditoriaService auditoriaService;
    /** Consulta de permisos del usuario. */
    private final UsuarioService usuarioService;
    
    public ClienteService() {
        this.clienteDAO = new ClienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    /**
     * Búsqueda global para la pantalla de clientes: filtra por nombre, apellido, DNI, email o
     * teléfono. Primero se queda con los activos (o con los inactivos si soloInactivos) y
     * después aplica el texto. Nombre, apellido y email ignoran mayúsculas; DNI y teléfono se
     * comparan tal cual. Con texto vacío devuelve todos los del estado pedido.
     * Filtra en memoria sobre la lista completa: alcanza para el tamaño de una cartera de kiosco.
     *
     * @param texto fragmento a buscar (puede ser null o vacío)
     * @param soloInactivos true para ver los dados de baja, false para ver los activos
     */
    public List<Cliente> findByFiltroGlobal(String texto, boolean soloInactivos) throws SQLException {
        List<Cliente> todos = findAll();
        
        // Primero se filtra por estado (activo/inactivo)
        List<Cliente> filtradosPorEstado = todos.stream()
            .filter(cliente -> soloInactivos ? !cliente.isActivo() : cliente.isActivo())
            .collect(Collectors.toList());
            
        if (texto == null || texto.trim().isEmpty()) {
            return filtradosPorEstado;
        }

        String lower = texto.toLowerCase();
        return filtradosPorEstado.stream()
            .filter(cliente -> (cliente.getNombre() != null && cliente.getNombre().toLowerCase().contains(lower)) ||
                         (cliente.getApellido() != null && cliente.getApellido().toLowerCase().contains(lower)) ||
                         (cliente.getDocumento() != null && cliente.getDocumento().contains(texto)) ||
                         (cliente.getEmail() != null && cliente.getEmail().toLowerCase().contains(lower)) ||
                         (cliente.getTelefono() != null && cliente.getTelefono().contains(texto)))
            .collect(Collectors.toList());
    }
    /**
     * Baja logica. No se puede desactivar un cliente con deuda pendiente.
     * La baja lógica solo marca al cliente como inactivo: conserva sus ventas y su cuenta
     * corriente, y se puede revertir activándolo de nuevo.
     *
     * @param activar true para reactivar, false para dar de baja
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_ELIMINAR
     * @throws IllegalStateException si se quiere desactivar y tiene saldo de deuda en cuenta corriente
     */
    public void cambiarEstado(Integer id, boolean activar, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_ELIMINAR,
            "No tiene permiso para activar o desactivar clientes.");
        // Un cliente con deuda pendiente no puede desactivarse
        if (!activar) {
            if (clienteDAO.tieneDeudaActiva(id)) {
                throw new IllegalStateException(
                    "No se puede desactivar: el cliente tiene deuda pendiente " +
                    "en cuenta corriente.");
            }
        }
        
        Cliente cliente = findById(id);
        if (cliente != null) {
            cliente.setActivo(activar);
            clienteDAO.save(cliente);
            if(usuario != null) {
                AccionAuditoria accion = activar ? AccionAuditoria.ACTIVAR_CLIENTE : AccionAuditoria.DESACTIVAR_CLIENTE;
                auditoriaService.registrarAccion(usuario, accion, "clientes", "ID: " + id);
            }
        }
        
    }
    
    /**
     * Borrado definitivo, sin vuelta atras. La baja habitual es cambiarEstado().
     * Sirve para corregir cargas equivocadas (por ejemplo, un cliente duplicado que nunca se usó):
     * se bloquea si el cliente tiene ventas o movimientos de cuenta corriente.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_ELIMINAR
     * @throws IllegalStateException si el cliente tiene historial de ventas o de cuenta corriente
     */
    public void deleteFisico(Integer id, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_ELIMINAR,
            "No tiene permiso para eliminar clientes.");
        if (clienteDAO.tieneHistorial(id)) {
            throw new IllegalStateException(
                "No se puede eliminar: el cliente tiene historial de ventas " +
                "o movimientos en cuenta corriente.");
        }
        
        clienteDAO.delete(id);
        if(usuario != null) auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_CLIENTE, "clientes", "ID: " + id);
        
    }
    
    // --- Validaciones ---

    /**
     * Valida el formato de los datos del cliente: nombre y apellido obligatorios y solo letras;
     * documento (DNI) de 7 u 8 dígitos; y teléfono o email (al menos uno). Si el teléfono
     * o el email se completan, además se controla su formato.
     *
     * @throws IllegalArgumentException con un mensaje apto para mostrar al usuario
     */
    private void validarFormato(Cliente cliente) {
        // Largos máximos de las columnas de clientes: así el mensaje nombra el campo en lugar
        // del error técnico de la base.
        ValidationUtils.validarLongitudMaxima(cliente.getNombre(), "Nombre", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getApellido(), "Apellido", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getTelefono(), "Teléfono", 20);
        ValidationUtils.validarLongitudMaxima(cliente.getEmail(), "Email", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getDireccion(), "Dirección", 200);
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getNombre(), "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getApellido(), "Apellido");
        ValidationUtils.validarDni(cliente.getDocumento(), "Documento");
        
        String tel = cliente.getTelefono() != null ? cliente.getTelefono().trim() : "";
        String mail = cliente.getEmail() != null ? cliente.getEmail().trim() : "";
        
        // Teléfono O Email obligatorio
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        if (!tel.isEmpty())
            ValidationUtils.validarTelefono(tel, "Teléfono");
        if (!mail.isEmpty())
            ValidationUtils.validarEmail(mail, "Email");
    }
    
    /**
     * Evita clientes repetidos, por DNI y por nombre y apellido (sin distinguir mayúsculas).
     * Al editar, el DAO excluye al propio cliente por su id, así puede guardarse sin que
     * choque consigo mismo.
     *
     * @throws IllegalArgumentException si ya existe otro cliente con ese documento o ese nombre completo
     */
    private void validarDuplicados(Cliente cliente) throws SQLException {
        // Duplicado por DNI
        if (clienteDAO.existeDocumento(
                cliente.getDocumento(), cliente.getId())) {
            throw new IllegalArgumentException(
                "Ya existe un cliente con ese documento.");
        }
        
        // Duplicado por nombre completo
        if (clienteDAO.existeNombreCompleto(
                cliente.getNombre(), cliente.getApellido(), cliente.getId())) {
            throw new IllegalArgumentException(
                "Ya existe un cliente con ese nombre y apellido.");
        }
    }
    
    // --- Guardado con validaciones ---

    /**
     * Crea o edita un cliente (alta si no tiene id, edición si lo tiene).
     *
     * Pasos: 1) verificar el permiso, 2) normalizar los datos (recortar espacios, email en
     * minúsculas) antes de validar, para que no entren duplicados por un espacio de más,
     * 3) validar formato, 4) validar duplicados, 5) guardar, 6) auditar como
     * CREAR_CLIENTE o EDITAR_CLIENTE.
     *
     * @return el cliente guardado (con su id si era nuevo)
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_GESTION
     * @throws IllegalArgumentException si algún dato es inválido o está duplicado
     */
    public Cliente save(Cliente cliente, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_GESTION,
            "No tiene permiso para crear o editar clientes.");
        // 1. Normalización (siempre antes de validar)
        cliente.setNombre(cliente.getNombre().trim());
        cliente.setApellido(cliente.getApellido().trim());
        if (cliente.getEmail() != null)
            cliente.setEmail(cliente.getEmail().trim().toLowerCase());
        if (cliente.getDocumento() != null)
            cliente.setDocumento(cliente.getDocumento().trim());
        if (cliente.getTelefono() != null)
            cliente.setTelefono(cliente.getTelefono().trim());
        if (cliente.getDireccion() != null)
            cliente.setDireccion(cliente.getDireccion().trim());
        
        // 2. Formato
        validarFormato(cliente);
        
        // 3. Duplicados
        validarDuplicados(cliente);
        
        // 4. Persistencia
        boolean esNuevo = (cliente.getId() == null);
        // Destildar "Activo" en la ficha es dar de baja al cliente: mismas reglas que el
        // botón de baja (permiso propio y sin deuda pendiente).
        if (!esNuevo && !cliente.isActivo()) {
            Cliente enBase = clienteDAO.findById(cliente.getId());
            if (enBase != null && enBase.isActivo()) {
                usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_ELIMINAR,
                    "No tiene permiso para desactivar clientes.");
                if (clienteDAO.tieneDeudaActiva(cliente.getId()))
                    throw new IllegalStateException(
                        "No se puede desactivar: el cliente tiene deuda pendiente en cuenta corriente.");
            }
        }
        // Lo que había antes, para que Logs diga qué cambió (diagnóstico R2-15).
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(clienteDAO.findById(cliente.getId()));
        // Al dar de alta, el DAO le crea también su cuenta para fiar (misma transacción).
        clienteDAO.save(cliente, usuario != null ? usuario.getId() : null);
        
        // 5. Auditoría
        if (usuario != null) {
            AccionAuditoria accion = esNuevo ? AccionAuditoria.CREAR_CLIENTE : AccionAuditoria.EDITAR_CLIENTE;
            auditoriaService.registrarAccion(usuario, accion, "clientes", AuditoriaService.detalleConCambios(
                "Cliente: " + cliente.getNombreCompleto(), antes, datosParaAuditoria(cliente)));
        }
        
        return cliente;
    }
    /**
     * @return el cliente, o null si no existe ese id.
     */
    public Cliente findById(Integer id) throws SQLException { return clienteDAO.findById(id); }

    /** Los datos del cliente que se muestran en Logs al editarlo. */
    private static java.util.Map<String, String> datosParaAuditoria(Cliente cliente) {
        java.util.Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("Nombre", AuditoriaService.oVacio(cliente.getNombre()));
        datos.put("Apellido", AuditoriaService.oVacio(cliente.getApellido()));
        datos.put("Documento", AuditoriaService.oVacio(cliente.getDocumento()));
        datos.put("Teléfono", AuditoriaService.oVacio(cliente.getTelefono()));
        datos.put("Email", AuditoriaService.oVacio(cliente.getEmail()));
        datos.put("Dirección", AuditoriaService.oVacio(cliente.getDireccion()));
        datos.put("Activo", cliente.isActivo() ? "Sí" : "No");
        return datos;
    }

    /** @return todos los clientes, activos e inactivos, ordenados por apellido y nombre. */
    public List<Cliente> findAll() throws SQLException { return clienteDAO.findAll(); }

    /** Cuántas coincidencias muestra el autocompletado de cliente del POS. */
    private static final int MAX_SUGERENCIAS_POS = 10;

    /**
     * Búsqueda para el POS (punto de venta): clientes activos cuyo nombre, apellido,
     * nombre completo o documento contengan el texto. Máximo MAX_SUGERENCIAS_POS.
     *
     * Filtra en la base y no en memoria, porque se ejecuta en cada tecla del
     * autocompletado sobre el hilo de Swing (EDT, el hilo que dibuja la pantalla: si se
     * demora, la ventana se "congela"). El match por nombre completo lo hace el
     * CONCAT del DAO.
     * Se limita el resultado para que la lista desplegable sea manejable. Los clientes inactivos
     * no aparecen, porque no se les puede vender.
     *
     * @param texto lo que escribió el cajero; si está vacío devuelve una lista vacía
     */
    public List<Cliente> buscarPorNombreODni(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return clienteDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }
}