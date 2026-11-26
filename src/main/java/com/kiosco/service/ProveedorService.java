package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import com.kiosco.dao.ProveedorDAO;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Las reglas para crear, editar, desactivar y borrar proveedores (a quienes el kiosco les compra).
// Ejemplo: save(proveedor "Distribuidora Norte", CUIT "20-12345678-6", admin) → lo guarda y queda en Logs.
//
// Mapa del archivo:
// - findByFiltro / findAll / findActivos / findById: buscar (no piden permiso).
// - validarFormato / validarDuplicados: datos válidos y sin repetir.
// - save: crear o editar. cambiarEstado: activar o desactivar. delete: borrar.
//   Los tres piden el permiso PROVEEDORES_GESTION y quedan en Logs.
//
// Datos obligatorios: nombre, CUIT válido y teléfono. El email es opcional (muchos
// distribuidores solo usan WhatsApp). El CUIT es el número de impuestos de 11 dígitos; se
// revisa su último dígito para detectar errores de tipeo.
//
// Quién lo usa:
//   - pantallas: NuevaCompraFrame, PriceUpdateFrame, ProductoEditFrame, ProductoRapidoDialog y otras.
//   - herramientas de consola: CargarDatosDemo.
//
// PALABRAS QUE VAS A VER ACÁ
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - exigirPermiso(usuario, PERMISO, "mensaje"): si el usuario no tiene ese permiso, corta con el mensaje (va al principio de cada operación).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - lista.stream().filter(...).map(...): recorrer una lista: filter = quedarse con algunos; map = transformar cada uno.
// ═══════════════════════════════════════════════════════════════════════════════
public class ProveedorService {
    
    // Lee y escribe la tabla proveedores.
    private final ProveedorDAO proveedorDAO;
    // Deja en Logs cada cambio.
    private final AuditoriaService auditoriaService;
    // Para revisar el permiso.
    private final UsuarioService usuarioService;
    
    // Crea el service con sus ayudantes.
    public ProveedorService() {
        this.proveedorDAO = new ProveedorDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // Busca por nombre, CUIT, teléfono, email o dirección. Ejemplo: findByFiltro("norte") → [Distribuidora Norte].
    public List<Proveedor> findByFiltro(String filtro) throws SQLException {
        return proveedorDAO.findByFiltro(filtro);
    }

    // Todos los proveedores, activos e inactivos, por nombre.
    public List<Proveedor> findAll() throws SQLException {
        return proveedorDAO.findAll();
    }

    // Solo los activos: los que se pueden elegir al cargar un producto o una compra.
    // Uno desactivado sigue en la base (con sus compras viejas), pero no se ofrece.
    public List<Proveedor> findActivos() throws SQLException {
        return findAll().stream().filter(Proveedor::isActivo).collect(Collectors.toList());
    }
    
    // Los datos del proveedor que se comparan en Logs al editarlo.
    // Ejemplo: {Nombre: Distribuidora Norte, CUIT: 20-12345678-6, Teléfono: 376 412-3456, ...}.
    private static java.util.Map<String, String> datosParaAuditoria(Proveedor proveedor) {
        java.util.Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("Nombre", AuditoriaService.oVacio(proveedor.getNombre()));
        datos.put("CUIT", AuditoriaService.oVacio(proveedor.getCuit()));
        datos.put("Teléfono", AuditoriaService.oVacio(proveedor.getTelefono()));
        datos.put("Email", AuditoriaService.oVacio(proveedor.getEmail()));
        datos.put("Dirección", AuditoriaService.oVacio(proveedor.getDireccion()));
        datos.put("Activo", proveedor.isActivo() ? "Sí" : "No");
        return datos;
    }

    // El proveedor con ese id, o null si no existe.
    public Proveedor findById(Integer id) throws SQLException {
        return proveedorDAO.findById(id);
    }
    
    // ─── Validaciones ───

    // Revisa los campos (sin ir a la base). Si algo está mal, lanza un error con el motivo.
    // Ejemplo: CUIT "20-12345678-5" → "El CUIT inválido. El dígito verificador no coincide."
    // 1) Nombre obligatorio.
    // 2) Que no pasen el largo de la base: nombre 150, teléfono 20, email 100.
    // 3) CUIT obligatorio y válido.
    // 4) Teléfono obligatorio (es la forma de contactarlos).
    // 5) Email, solo si se cargó.
    private void validarFormato(Proveedor proveedor) {
        // 1) Nombre.
        if (proveedor.getNombre() == null || proveedor.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre del proveedor es obligatorio.");
        // 2) Largos.
        ValidationUtils.validarLongitudMaxima(proveedor.getNombre(), "Nombre", 150);
        ValidationUtils.validarLongitudMaxima(proveedor.getTelefono(), "Teléfono", 20);
        ValidationUtils.validarLongitudMaxima(proveedor.getEmail(), "Email", 100);
        
        // 3) CUIT.
        ValidationUtils.validarCUIT(proveedor.getCuit(), "CUIT");
        
        // 4) Teléfono.
        ValidationUtils.validarCampoObligatorioTelefono(proveedor.getTelefono(), "Teléfono");
        
        // 5) Email, si hay.
        if (proveedor.getEmail() != null && !proveedor.getEmail().isEmpty())
            ValidationUtils.validarEmail(proveedor.getEmail(), "Email");
    }
    
    // Que no haya otro proveedor con el mismo nombre (sin importar mayúsculas) ni el mismo CUIT.
    // Ejemplo: ya existe "Distribuidora Norte" → "Ya existe un proveedor con el nombre: ...".
    // Al editar no se cuenta a sí mismo.
    // 1) Nombre. 2) CUIT.
    private void validarDuplicados(Proveedor proveedor) throws SQLException {
        // 1) Nombre repetido.
        if (proveedorDAO.existeNombre(proveedor.getNombre(), proveedor.getId()))
            throw new IllegalArgumentException(
                "Ya existe un proveedor con el nombre: " + proveedor.getNombre());
        
        // 2) CUIT repetido.
        if (proveedor.getCuit() != null && !proveedor.getCuit().isEmpty()) {
            if (proveedorDAO.existeCUIT(proveedor.getCuit(), proveedor.getId()))
                throw new IllegalArgumentException(
                    "Ya existe un proveedor con el CUIT: " + proveedor.getCuit());
        }
    }
    
    // ─── Guardar, desactivar y borrar ───

    // Crea (si no tiene id) o edita (si tiene id) un proveedor.
    // 1) Permiso PROVEEDORES_GESTION.
    // 2) Deja los datos parejos, para no guardar lo mismo escrito de dos formas: nombre sin
    //    espacios de más, CUIT como "20-12345678-6", email en minúscula.
    // 3) Revisa los campos y que no se repitan.
    // 4) Si al editar se destildó "Activo", mismas reglas que desactivar.
    // 5) Guarda y deja en Logs lo que cambió.
    public Proveedor save(Proveedor proveedor, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para crear o editar proveedores.");
        // 2) Datos parejos.
        proveedor.setNombre(proveedor.getNombre().trim());
        if (proveedor.getCuit() != null && !proveedor.getCuit().trim().isEmpty())
            proveedor.setCuit(ValidationUtils.normalizarCUIT(proveedor.getCuit()));
        if (proveedor.getEmail() != null)
            proveedor.setEmail(proveedor.getEmail().trim().toLowerCase());
        
        // 3) Revisar.
        validarFormato(proveedor);
        validarDuplicados(proveedor);
        
        // 4) ¿Se destildó "Activo"? Es desactivar.
        boolean esNuevo = proveedor.getId() == null;
        if (!esNuevo && !proveedor.isActivo()) {
            Proveedor enBase = proveedorDAO.findById(proveedor.getId());
            if (enBase != null && enBase.isActivo()) validarQueSePuedaDesactivar(proveedor.getId());
        }

        // 5) Guardar y Logs (en una edición, con lo que cambió).
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(proveedorDAO.findById(proveedor.getId()));
        proveedorDAO.save(proveedor);
        
        auditoriaService.registrarAccion(usuario,
            esNuevo ? AccionAuditoria.CREAR_PROVEEDOR : AccionAuditoria.EDITAR_PROVEEDOR,
            "proveedores", AuditoriaService.detalleConCambios(
                "Proveedor: " + proveedor.getNombre(), antes, datosParaAuditoria(proveedor)));
        
        return proveedor;
    }
    
    // Un proveedor en uso no se desactiva.
    // 1) Si tiene productos activos (quedarían con un proveedor que no se ofrece) → error.
    // 2) Si tiene compras sin pagar → error.
    // Las compras viejas ya pagadas no impiden desactivarlo.
    private void validarQueSePuedaDesactivar(Integer proveedorId) throws SQLException {
        // 1) ¿Productos activos?
        if (proveedorDAO.tieneProductosActivos(proveedorId))
            throw new IllegalStateException(
                "No se puede desactivar: el proveedor tiene productos activos. " +
                "Asigná otro proveedor o desactivá los productos primero.");
        // 2) ¿Compras sin pagar?
        if (proveedorDAO.tieneComprasPendientes(proveedorId))
            throw new IllegalStateException(
                "No se puede desactivar: el proveedor tiene compras pendientes de pago.");
    }

    // Activa (activar = true) o desactiva (false) un proveedor. No se borra: queda con sus compras.
    // 1) Permiso PROVEEDORES_GESTION.
    // 2) Para desactivar: sin productos activos ni compras sin pagar.
    // 3) Cambia el estado.
    // 4) Logs.
    public void cambiarEstado(Integer proveedorId, boolean activar, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para activar o desactivar proveedores.");
        // 2) ¿Se puede desactivar?
        if (!activar) validarQueSePuedaDesactivar(proveedorId);
        
        // 3) Cambiar.
        proveedorDAO.cambiarEstado(proveedorId, activar);
        
        // 4) Logs.
        auditoriaService.registrarAccion(usuario,
            activar ? AccionAuditoria.ACTIVAR_PROVEEDOR : AccionAuditoria.DESACTIVAR_PROVEEDOR,
            "proveedores", "ProveedorId: " + proveedorId);
    }
    
    // Borra el proveedor de la base, sin vuelta atrás.
    // 1) Permiso PROVEEDORES_GESTION.
    // 2) Si tiene compras o productos, no se puede (quedarían sin proveedor): el mensaje dice
    //    que use "Desactivar".
    // 3) Borra.
    // 4) Logs.
    public void delete(Integer proveedorId, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.PROVEEDORES_GESTION,
            "No tiene permiso para eliminar proveedores.");
        // 2) ¿Tiene compras o productos?
        if (proveedorDAO.tieneHistorial(proveedorId))
            throw new IllegalStateException(
                "No se puede eliminar: el proveedor tiene compras registradas " +
                "o productos asignados. Usá \"Desactivar\" para dejar de operar " +
                "con él sin perder el historial.");
        
        // 3) Borrar.
        proveedorDAO.delete(proveedorId);
        
        // 4) Logs.
        auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_PROVEEDOR,
            "proveedores", "ProveedorId: " + proveedorId);
    }
    
    
}
