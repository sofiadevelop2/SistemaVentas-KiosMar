package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

/**
 * Reglas de negocio de los proveedores (a quienes el kiosco les compra mercadería).
 * Las pantallas piden acá y este service valida y aplica permisos antes de pasarle el
 * trabajo a {@code ProveedorDAO} (DAO = clase de acceso a datos: la que lee y escribe la
 * tabla {@code proveedores}).
 *
 * <ul>
 *   <li>Alta y edición con validación: nombre, CUIT (válido) y teléfono obligatorios, email
 *       correcto si se carga, y nombre y CUIT sin repetirse.
 *       CUIT es la clave tributaria argentina de 11 dígitos; se valida su dígito
 *       verificador para detectar errores de tipeo.</li>
 *   <li>Baja lógica (desactivar sin borrar) y borrado real, con las restricciones que
 *       protegen el historial de compras.</li>
 *   <li>Las operaciones de escritura exigen el permiso {@code PROVEEDORES_GESTION}
 *       (si falta, se lanza {@code SinPermisoException}) y quedan registradas en
 *       {@code AuditoriaService}. Las consultas no piden permiso.</li>
 * </ul>
 */
public class ProveedorService {
    
    /** Acceso a la tabla de proveedores. */
    private final ProveedorDAO proveedorDAO;
    /** Registro de quién hizo cada acción de escritura. */
    private final AuditoriaService auditoriaService;
    /** Verifica los permisos del usuario. */
    private final UsuarioService usuarioService;
    
    public ProveedorService() {
        this.proveedorDAO = new ProveedorDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    /** Búsqueda por texto libre en nombre, CUIT, teléfono, email y dirección. */
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
    return proveedorDAO.findByFiltro(filtro);
}
    /** Todos los proveedores, activos e inactivos, ordenados por nombre. */
    public List<Proveedor> findAll() throws SQLException {
        return proveedorDAO.findAll();
    }

    /**
     * Los proveedores que se pueden elegir al cargar un producto o una compra: solo los
     * activos. Uno desactivado sigue en la base (y en su historial), pero no se ofrece.
     */
    public List<Proveedor> findActivos() throws SQLException {
        return findAll().stream().filter(Proveedor::isActivo).collect(Collectors.toList());
    }
    
    /**
     * @return el proveedor, o null si no existe ese id.
     */
    /** Los datos del proveedor que se muestran en Logs al editarlo. */
    private static java.util.Map<String, String> datosParaAuditoria(Proveedor p) {
        java.util.Map<String, String> d = new java.util.LinkedHashMap<>();
        d.put("Nombre", AuditoriaService.oVacio(p.getNombre()));
        d.put("CUIT", AuditoriaService.oVacio(p.getCuit()));
        d.put("Teléfono", AuditoriaService.oVacio(p.getTelefono()));
        d.put("Email", AuditoriaService.oVacio(p.getEmail()));
        d.put("Dirección", AuditoriaService.oVacio(p.getDireccion()));
        d.put("Activo", p.isActivo() ? "Sí" : "No");
        return d;
    }

    public Proveedor findById(Integer id) throws SQLException {
        return proveedorDAO.findById(id);
    }
    
    // --- Validaciones ---
    /**
     * Reglas de formato, sin consultar la base. Lanza {@code IllegalArgumentException} con
     * un mensaje para el usuario si falta el nombre, si el CUIT falta o es inválido
     * (formato y dígito verificador), si falta el teléfono o tiene un formato incorrecto, o
     * si el email cargado tiene un formato incorrecto. El email es opcional (decisión de Sofia:
     * muchos distribuidores solo usan WhatsApp); el teléfono, en cambio, es la forma de
     * contactarlos, y es obligatorio.
     */
    private void validarFormato(Proveedor proveedor) {
        if (proveedor.getNombre() == null || proveedor.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del proveedor es obligatorio.");
        // Largos máximos de las columnas de proveedores (el mensaje nombra el campo).
        ValidationUtils.validarLongitudMaxima(proveedor.getNombre(), "Nombre", 150);
        ValidationUtils.validarLongitudMaxima(proveedor.getTelefono(), "Teléfono", 20);
        ValidationUtils.validarLongitudMaxima(proveedor.getEmail(), "Email", 100);
        
        // CUIT es obligatorio y debe ser válido
        ValidationUtils.validarCUIT(proveedor.getCuit(), "CUIT");
        
        // Teléfono obligatorio; email solo si está presente
        ValidationUtils.validarCampoObligatorioTelefono(proveedor.getTelefono(), "Teléfono");
        
        if (proveedor.getEmail() != null && !proveedor.getEmail().isEmpty())
            ValidationUtils.validarEmail(proveedor.getEmail(), "Email");
    }
    
    /**
     * Impide dos proveedores con el mismo nombre (sin distinguir mayúsculas) o el mismo
     * CUIT (con o sin guiones). Se excluye el propio id para poder editar un proveedor
     * sin que choque consigo mismo.
     */
    private void validarDuplicados(Proveedor proveedor) throws SQLException {
        // Verificar nombre duplicado (sin distinguir mayúsculas)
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
    
    // --- Alta, edición y baja con validaciones ---
    /**
     * Crea o edita un proveedor (es nuevo si no tiene id) y registra la acción en la auditoría.
     *
     * <p>Pasos: 1) verificar permiso, 2) normalizar (nombre sin espacios sobrantes, CUIT
     * con formato XX-XXXXXXXX-X, email en minúsculas, para que el mismo dato no se guarde
     * escrito de dos formas), 3) validar formato, 4) validar duplicados, 5) guardar.</p>
     *
     * @return el proveedor guardado (con id si era nuevo)
     * @throws SinPermisoException      si el usuario no tiene el permiso PROVEEDORES_GESTION
     * @throws IllegalArgumentException si falla alguna validación o hay duplicados
     * @throws SQLException             si falla el guardado
     */
    public Proveedor save(Proveedor proveedor, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para crear o editar proveedores.");
        // 1) Normalización
        proveedor.setNombre(proveedor.getNombre().trim());
        if (proveedor.getCuit() != null && !proveedor.getCuit().trim().isEmpty())
            proveedor.setCuit(ValidationUtils.normalizarCUIT(proveedor.getCuit()));
        if (proveedor.getEmail() != null)
            proveedor.setEmail(proveedor.getEmail().trim().toLowerCase());
        
        // 2) Validaciones
        validarFormato(proveedor);
        validarDuplicados(proveedor);
        
        // 3) Destildar "Activo" en la ficha es desactivar: mismas reglas que el botón de baja.
        boolean esNuevo = proveedor.getId() == null;
        if (!esNuevo && !proveedor.isActivo()) {
            Proveedor enBase = proveedorDAO.findById(proveedor.getId());
            if (enBase != null && enBase.isActivo()) validarQueSePuedaDesactivar(proveedor.getId());
        }

        // 4) Guardar y auditar; en una edición, Logs dice qué cambió (diagnóstico R2-15)
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(proveedorDAO.findById(proveedor.getId()));
        proveedorDAO.save(proveedor);
        
        auditoriaService.registrarAccion(usuario,
            esNuevo ? AccionAuditoria.CREAR_PROVEEDOR : AccionAuditoria.EDITAR_PROVEEDOR,
            "proveedores", AuditoriaService.detalleConCambios(
                "Proveedor: " + proveedor.getNombre(), antes, datosParaAuditoria(proveedor)));
        
        return proveedor;
    }
    
    /**
     * Un proveedor en uso no se desactiva: ni con productos activos asignados (quedarían
     * con un proveedor que ya no se ofrece) ni con compras sin pagar. Vale para el botón de
     * baja y para la ficha. Las compras viejas ya pagadas no impiden desactivarlo.
     *
     * @throws IllegalStateException si tiene productos activos o compras pendientes
     */
    private void validarQueSePuedaDesactivar(Integer proveedorId) throws SQLException {
        if (proveedorDAO.tieneProductosActivos(proveedorId))
            throw new IllegalStateException(
                "No se puede desactivar: el proveedor tiene productos activos. " +
                "Asigná otro proveedor o desactivá los productos primero.");
        if (proveedorDAO.tieneComprasPendientes(proveedorId))
            throw new IllegalStateException(
                "No se puede desactivar: el proveedor tiene compras pendientes de pago.");
    }

    /**
     * Cambia el estado activo/inactivo de un proveedor (baja lógica: la fila se conserva
     * junto con su historial de compras). Se audita la acción.
     *
     * <p>Regla: no se puede desactivar un proveedor que tiene compras en estado PENDIENTE
     * (pedidas y todavía no recibidas), para no dejar compras en curso con un proveedor
     * dado de baja. Activar no tiene restricciones.</p>
     *
     * @param activar {@code true} para activar, {@code false} para desactivar
     * @throws SinPermisoException   si el usuario no tiene el permiso PROVEEDORES_GESTION
     * @throws IllegalStateException si al desactivar tiene compras pendientes
     */
    public void cambiarEstado(Integer proveedorId, boolean activar, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para activar o desactivar proveedores.");
        if (!activar) validarQueSePuedaDesactivar(proveedorId);
        
        proveedorDAO.cambiarEstado(proveedorId, activar);
        
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_PROVEEDOR : AccionAuditoria.DESACTIVAR_PROVEEDOR,
            "proveedores", "ProveedorId: " + proveedorId);
    }
    
    /**
     * Elimina definitivamente un proveedor, solo si no tiene compras registradas ni
     * productos asignados: borrarlo dejaría esos datos sin proveedor. Si tiene historial,
     * el mensaje indica usar "Desactivar", que lo saca de circulación sin perder nada.
     * Se audita la acción.
     *
     * @throws SinPermisoException   si el usuario no tiene el permiso PROVEEDORES_GESTION
     * @throws IllegalStateException si el proveedor tiene compras o productos asociados
     */
    public void delete(Integer proveedorId, Usuario usuario) throws SQLException {
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para eliminar proveedores.");
        if (proveedorDAO.tieneHistorial(proveedorId))
            throw new IllegalStateException(
                "No se puede eliminar: el proveedor tiene compras registradas " +
                "o productos asignados. Usá \"Desactivar\" para dejar de operar " +
                "con él sin perder el historial.");
        
        proveedorDAO.delete(proveedorId);
        
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_PROVEEDOR,
            "proveedores", "ProveedorId: " + proveedorId);
    }
    
    
}
