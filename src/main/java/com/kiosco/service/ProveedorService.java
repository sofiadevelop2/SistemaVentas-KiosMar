package com.kiosco.service;

import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import java.sql.SQLException;
import java.util.List;

import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

public class ProveedorService {
    
    private final ProveedorDAO proveedorDAO;
    private final AuditoriaService auditoriaService;
    private final UsuarioService usuarioService;
    
    public ProveedorService() {
        this.proveedorDAO = new ProveedorDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
    return proveedorDAO.findByFiltro(filtro);
}
    public List<Proveedor> findAll() throws SQLException {
        return proveedorDAO.findAll();
    }
    
    /**
     * @return el proveedor, o null si no existe ese id.
     */
    public Proveedor findById(Integer id) throws SQLException {
        return proveedorDAO.findById(id);
    }
    
    // === VALIDACIONES ===
    private void validarFormato(Proveedor proveedor) {
        if (proveedor.getNombre() == null || proveedor.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del proveedor es obligatorio.");
        
        // CUIT es obligatorio y debe ser válido
        ValidationUtils.validarCUIT(proveedor.getCuit(), "CUIT");
        
        // Teléfono y email si están presentes
        if (proveedor.getTelefono() != null && !proveedor.getTelefono().isEmpty())
            ValidationUtils.validarTelefono(proveedor.getTelefono(), "Teléfono");
        
        if (proveedor.getEmail() != null && !proveedor.getEmail().isEmpty())
            ValidationUtils.validarEmail(proveedor.getEmail(), "Email");
    }
    
    private void validarDuplicados(Proveedor proveedor) throws SQLException {
        // Verificar nombre duplicado (case-insensitive)
        if (proveedorDAO.existeNombre(proveedor.getNombre(), proveedor.getId()))
            throw new IllegalArgumentException(
                "Ya existe un proveedor con el nombre: " + proveedor.getNombre());
        
        // Verificar CUIT duplicado (si se proporcionó)
        if (proveedor.getCuit() != null && !proveedor.getCuit().isEmpty()) {
            if (proveedorDAO.existeCUIT(proveedor.getCuit(), proveedor.getId()))
                throw new IllegalArgumentException(
                    "Ya existe un proveedor con el CUIT: " + proveedor.getCuit());
        }
    }
    
    // === CRUD CON VALIDACIONES ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso PROVEEDORES_GESTION
     */
    public Proveedor save(Proveedor proveedor, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PROVEEDORES_GESTION)) {
            throw new SinPermisoException(Permisos.PROVEEDORES_GESTION,
                "No tiene permiso para crear o editar proveedores.");
        }
        // Normalización
        proveedor.setNombre(proveedor.getNombre().trim());
        if (proveedor.getCuit() != null && !proveedor.getCuit().trim().isEmpty())
            proveedor.setCuit(ValidationUtils.normalizarCUIT(proveedor.getCuit()));
        if (proveedor.getEmail() != null)
            proveedor.setEmail(proveedor.getEmail().trim().toLowerCase());
        
        // Validaciones
        validarFormato(proveedor);
        validarDuplicados(proveedor);
        
        boolean esNuevo = proveedor.getId() == null;
        proveedorDAO.save(proveedor);
        
        auditoriaService.registrarAccion(usuario,
            esNuevo ? "CREAR_PROVEEDOR" : "EDITAR_PROVEEDOR",
            "proveedores", "Proveedor: " + proveedor.getNombre());
        
        return proveedor;
    }
    
    /**
     * Cambia el estado activo/inactivo de un proveedor.
     * No permite desactivar si tiene compras pendientes de pago.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso PROVEEDORES_GESTION
     */
    public void cambiarEstado(Integer proveedorId, boolean activar, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PROVEEDORES_GESTION)) {
            throw new SinPermisoException(Permisos.PROVEEDORES_GESTION,
                "No tiene permiso para activar o desactivar proveedores.");
        }
        if (!activar) {
            // Verificar compras pendientes antes de desactivar
            boolean tieneDeuda = proveedorDAO.tieneComprasPendientes(proveedorId);
            if (tieneDeuda)
                throw new IllegalStateException(
                    "No se puede desactivar: el proveedor tiene compras pendientes de pago.");
        }
        
        proveedorDAO.cambiarEstado(proveedorId, activar);
        
        auditoriaService.registrarAccion(usuario,
            activar ? "ACTIVAR_PROVEEDOR" : "DESACTIVAR_PROVEEDOR",
            "proveedores", "ProveedorId: " + proveedorId);
        
    }
    
    /**
     * Elimina un proveedor si no tiene historial de compras.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso PROVEEDORES_GESTION
     */
    public void delete(Integer proveedorId, Usuario usuario) throws Exception {
        if (!usuarioService.hasPermission(usuario, Permisos.PROVEEDORES_GESTION)) {
            throw new SinPermisoException(Permisos.PROVEEDORES_GESTION,
                "No tiene permiso para eliminar proveedores.");
        }
        if (proveedorDAO.tieneHistorial(proveedorId))
            throw new IllegalStateException(
                "No se puede eliminar: el proveedor tiene compras registradas " +
                "o productos asignados. Usá \"Desactivar\" para dejar de operar " +
                "con él sin perder el historial.");
        
        proveedorDAO.delete(proveedorId);
        
        auditoriaService.registrarAccion(usuario, "ELIMINAR_PROVEEDOR",
            "proveedores", "ProveedorId: " + proveedorId);
        
    }
    
    public List<Proveedor> findByNombre(String nombre) throws SQLException {
        return proveedorDAO.findByName(nombre);
    }
    
    public List<Proveedor> buscar(String termino) throws SQLException {
        return proveedorDAO.findByName(termino);
    }
}
