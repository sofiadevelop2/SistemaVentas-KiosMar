package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import com.kiosco.dao.ClienteDAO;
import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

public class ClienteService {
    private final ClienteDAO clienteDAO;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;
    
    public ClienteService() {
        this.clienteDAO = new ClienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // BÚSQUEDA TOTAL: Filtra por Nombre, Apellido, DNI, Email o Teléfono
    public List<Cliente> findByFiltroGlobal(String texto, boolean soloInactivos) throws SQLException {
        List<Cliente> todos = findAll();
        
        // Primero filtramos por estado (Activo/Inactivo)
        List<Cliente> filtradosPorEstado = todos.stream()
            .filter(c -> soloInactivos ? !c.isActivo() : c.isActivo())
            .collect(Collectors.toList());
            
        if (texto == null || texto.trim().isEmpty()) {
            return filtradosPorEstado;
        }

        String lower = texto.toLowerCase();
        return filtradosPorEstado.stream()
            .filter(c -> (c.getNombre() != null && c.getNombre().toLowerCase().contains(lower)) ||
                         (c.getApellido() != null && c.getApellido().toLowerCase().contains(lower)) ||
                         (c.getDocumento() != null && c.getDocumento().contains(texto)) ||
                         (c.getEmail() != null && c.getEmail().toLowerCase().contains(lower)) ||
                         (c.getTelefono() != null && c.getTelefono().contains(texto)))
            .collect(Collectors.toList());
    }
    /**
     * Baja logica. No se puede desactivar un cliente con deuda pendiente.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_GESTION
     */
    public void cambiarEstado(Integer id, boolean activar, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CLIENTES_GESTION)) {
            throw new SinPermisoException(Permisos.CLIENTES_GESTION,
                "No tiene permiso para activar o desactivar clientes.");
        }
        // Validar deuda antes de desactivar
        if (!activar) {
            if (clienteDAO.tieneDeudaActiva(id)) {
                throw new IllegalStateException(
                    "No se puede desactivar: el cliente tiene deuda pendiente " +
                    "en cuenta corriente.");
            }
        }
        
        Cliente c = findById(id);
        if (c != null) {
            c.setActivo(activar);
            clienteDAO.save(c);
            if(usuario != null) {
                String accion = activar ? "ACTIVAR_CLIENTE" : "DESACTIVAR_CLIENTE";
                auditoriaService.registrarAccion(usuario, accion, "clientes", "ID: " + id);
            }
        }
        
    }
    
    /**
     * Borrado definitivo, sin vuelta atras. La baja habitual es cambiarEstado().
     *
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_GESTION
     */
    public void deleteFisico(Integer id, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CLIENTES_GESTION)) {
            throw new SinPermisoException(Permisos.CLIENTES_GESTION,
                "No tiene permiso para eliminar clientes.");
        }
        if (clienteDAO.tieneHistorial(id)) {
            throw new IllegalStateException(
                "No se puede eliminar: el cliente tiene historial de ventas " +
                "o movimientos en cuenta corriente.");
        }
        
        clienteDAO.delete(id);
        if(usuario != null) auditoriaService.registrarAccion(usuario, "ELIMINAR_CLIENTE", "clientes", "ID: " + id);
        
    }
    // --- EL MÉTODO QUE FALTABA ---
    public Cliente findByDocumento(String documento) throws SQLException {
        // Opción A: Si el DAO lo tiene
        // return clienteDAO.findByDocumento(documento); 
        
        // Opción B (Más segura si no quieres tocar el DAO): Filtrar en memoria
        return clienteDAO.findAll().stream()
                .filter(c -> documento.equals(c.getDocumento()))
                .findFirst()
                .orElse(null);
    }
    
    // === VALIDACIONES ===
    private void validarFormato(Cliente cliente) {
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getNombre(), "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getApellido(), "Apellido");
        ValidationUtils.validarSoloNumerosLongitud(
            cliente.getDocumento(), "Documento", 8);
        
        String tel = cliente.getTelefono() != null ? cliente.getTelefono().trim() : "";
        String mail = cliente.getEmail() != null ? cliente.getEmail().trim() : "";
        
        // Teléfono O Email obligatorio
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        if (!tel.isEmpty())
            ValidationUtils.validarTelefono(tel, "Teléfono");
        if (!mail.isEmpty())
            ValidationUtils.validarEmail(mail, "Email");
    }
    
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
    
    // === SAVE CON VALIDACIONES ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso CLIENTES_GESTION
     */
    public Cliente save(Cliente cliente, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.CLIENTES_GESTION)) {
            throw new SinPermisoException(Permisos.CLIENTES_GESTION,
                "No tiene permiso para crear o editar clientes.");
        }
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
        clienteDAO.save(cliente);
        
        // 5. Auditoría
        if (usuario != null) {
            String accion = esNuevo ? "CREAR_CLIENTE" : "EDITAR_CLIENTE";
            auditoriaService.registrarAccion(usuario, accion, "clientes", 
                "Cliente: " + cliente.getNombreCompleto());
        }
        
        // 6. Notificar cambio
        
        return cliente;
    }
    /**
     * Busca clientes cuyo nombre coincida parcialmente con el texto provisto.
     * @param nombre Texto a buscar en el campo nombre.
     * @return Lista de clientes que coinciden con el criterio.
     * @throws SQLException Si ocurre un error en la base de datos.
     */
    public List<Cliente> findByNombre(String nombre) throws SQLException {
        if (nombre == null || nombre.trim().isEmpty()) {
            return List.of();
        }

        String lower = nombre.toLowerCase().trim();
        
        return clienteDAO.findAll().stream()
                .filter(c -> c.getNombre() != null && 
                            c.getNombre().toLowerCase().contains(lower))
                .collect(Collectors.toList());
    }
    public List<Cliente> findByNombreOApellido(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        
        String lower = texto.toLowerCase().trim();
        return clienteDAO.findAll().stream()
                .filter(c -> (c.getNombre() != null && c.getNombre().toLowerCase().contains(lower)) ||
                             (c.getApellido() != null && c.getApellido().toLowerCase().contains(lower)))
                .collect(Collectors.toList());
    }
    /**
     * @return el cliente, o null si no existe ese id.
     */
    public Cliente findById(Integer id) throws SQLException { return clienteDAO.findById(id); }
    public List<Cliente> findAll() throws SQLException { return clienteDAO.findAll(); }

    /** Cuántas coincidencias muestra el autocompletado de cliente del POS. */
    private static final int MAX_SUGERENCIAS_POS = 10;

    /**
     * Búsqueda para el POS: clientes activos cuyo nombre, apellido, nombre completo
     * o documento contengan el texto. Máximo {@value #MAX_SUGERENCIAS_POS}.
     *
     * Antes traía todos los clientes y filtraba en memoria, en cada tecla y sobre el
     * hilo de Swing. El match por nombre completo se conserva: lo hace el CONCAT del
     * DAO, no un stream.
     */
    public List<Cliente> buscarPorNombreODni(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return clienteDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }
}