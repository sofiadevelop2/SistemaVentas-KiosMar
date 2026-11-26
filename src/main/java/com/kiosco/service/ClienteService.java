package com.kiosco.service;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.constants.Permisos;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import com.kiosco.dao.ClienteDAO;
import com.kiosco.model.Cliente;
import com.kiosco.model.Usuario;
import com.kiosco.util.ValidationUtils;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// APLICA las reglas de los clientes: crear, editar, desactivar y borrar.
//
// Ejemplo: save(cliente "Ana Pérez", DNI "30123456", tel "376 412-3456", admin) → la guarda,
// le crea su cuenta para fiar y queda en Logs.
//
// Los clientes son a quienes se les puede fiar. Por eso:
// - DNI obligatorio (7 u 8 dígitos) y al menos un contacto (teléfono o email), para poder
//   ubicar a quien debe plata.
// - No puede haber dos con el mismo DNI ni con el mismo nombre y apellido.
// - Con deuda no se puede desactivar; con ventas o fiado no se puede borrar (se perdería el
//   rastro de la plata).
//
// Mapa del archivo:
// - findByFiltroGlobal / findById / findAll / buscarPorNombreODni: buscar (no piden permiso).
// - validarFormato / validarDuplicados: datos válidos y sin repetir.
// - save: crear o editar (permiso CLIENTES_GESTION).
// - cambiarEstado / deleteFisico: desactivar o borrar (permiso CLIENTES_ELIMINAR).
//
// Quién lo usa:
//   - pantallas: ClientesFrame, CuentasCorrientesFrame, PointOfSaleFrame, VentaPresenter.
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
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ClienteService {
    // Lee y escribe la tabla clientes (y pregunta si debe o tiene historial).
    private final ClienteDAO clienteDAO;
    // Deja en Logs cada cambio.
    private final AuditoriaService auditoriaService;
    // Para revisar los permisos.
    private final UsuarioService usuarioService;
    
    // Crea el service con sus ayudantes.
    public ClienteService() {
        this.clienteDAO = new ClienteDAO();
        this.auditoriaService = new AuditoriaService();
        this.usuarioService = new UsuarioService();
    }

    // La búsqueda de la pantalla Clientes: por nombre, apellido, DNI, email o teléfono.
    // Ejemplo: findByFiltroGlobal("pérez", false) → los activos que se llaman o apellidan Pérez.
    // 1) Se queda con los activos (o, si soloInactivos, con los dados de baja).
    // 2) Si no se escribió nada, devuelve esos.
    // 3) Si no, los que contienen el texto (nombre, apellido y email sin importar mayúsculas).
    // Busca en memoria sobre la lista completa: alcanza para los clientes de un kiosco.
    public List<Cliente> findByFiltroGlobal(String texto, boolean soloInactivos) throws SQLException {
        List<Cliente> todos = findAll();
        
        // 1) Por estado.
        List<Cliente> filtradosPorEstado = todos.stream()
            .filter(cliente -> soloInactivos ? !cliente.isActivo() : cliente.isActivo())
            .collect(Collectors.toList());
            
        // 2) Sin texto.
        if (texto == null || texto.trim().isEmpty()) {
            return filtradosPorEstado;
        }

        // 3) Con texto.
        String lower = texto.toLowerCase();
        return filtradosPorEstado.stream()
            .filter(cliente -> (cliente.getNombre() != null && cliente.getNombre().toLowerCase().contains(lower)) ||
                         (cliente.getApellido() != null && cliente.getApellido().toLowerCase().contains(lower)) ||
                         (cliente.getDocumento() != null && cliente.getDocumento().contains(texto)) ||
                         (cliente.getEmail() != null && cliente.getEmail().toLowerCase().contains(lower)) ||
                         (cliente.getTelefono() != null && cliente.getTelefono().contains(texto)))
            .collect(Collectors.toList());
    }
    // Activa (activar = true) o da de baja (false) un cliente. No se borra: guarda sus ventas y su
    // cuenta, y se puede volver a activar.
    // 1) Permiso CLIENTES_ELIMINAR.
    // 2) Con deuda no se puede dar de baja.
    // 3) Cambia el estado y lo deja en Logs.
    public void cambiarEstado(Integer id, boolean activar, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_ELIMINAR,
            "No tiene permiso para activar o desactivar clientes.");
        // 2) ¿Debe algo?
        if (!activar) {
            if (clienteDAO.tieneDeudaActiva(id)) {
                throw new IllegalStateException(
                    "No se puede desactivar: el cliente tiene deuda pendiente " +
                    "en cuenta corriente.");
            }
        }
        
        // 3) Cambiar y Logs.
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
    
    // Borra el cliente de la base, sin vuelta atrás. Lo normal es darlo de baja (cambiarEstado);
    // esto es para corregir un error de carga (por ejemplo, un cliente repetido que nunca se usó).
    // 1) Permiso CLIENTES_ELIMINAR.
    // 2) Si tiene ventas o fiado, no se puede.
    // 3) Borra y lo deja en Logs.
    public void deleteFisico(Integer id, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_ELIMINAR,
            "No tiene permiso para eliminar clientes.");
        // 2) ¿Tiene ventas o fiado?
        if (clienteDAO.tieneHistorial(id)) {
            throw new IllegalStateException(
                "No se puede eliminar: el cliente tiene historial de ventas " +
                "o movimientos en cuenta corriente.");
        }
        
        // 3) Borrar y Logs.
        clienteDAO.delete(id);
        if(usuario != null) auditoriaService.registrarAccion(usuario, AccionAuditoria.ELIMINAR_CLIENTE, "clientes", "ID: " + id);
        
    }
    
    // ─── Validaciones ───

    // Revisa los campos. Si algo está mal, lanza un error con el motivo.
    // Ejemplo: sin teléfono ni email → "Debe completar al menos uno de los campos: Teléfono o Email".
    // 1) Que no pasen el largo de la base (nombre 100, apellido 100, teléfono 20, email 100, dirección 200).
    // 2) Nombre y apellido obligatorios, solo letras.
    // 3) DNI de 7 u 8 dígitos.
    // 4) Teléfono o email (al menos uno); el que se cargó, con su forma correcta.
    private void validarFormato(Cliente cliente) {
        // 1) Largos.
        ValidationUtils.validarLongitudMaxima(cliente.getNombre(), "Nombre", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getApellido(), "Apellido", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getTelefono(), "Teléfono", 20);
        ValidationUtils.validarLongitudMaxima(cliente.getEmail(), "Email", 100);
        ValidationUtils.validarLongitudMaxima(cliente.getDireccion(), "Dirección", 200);
        // 2) Nombre y apellido.
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getNombre(), "Nombre");
        ValidationUtils.validarCampoObligatorioLetras(
            cliente.getApellido(), "Apellido");
        // 3) DNI.
        ValidationUtils.validarDni(cliente.getDocumento(), "Documento");
        
        // 4) Teléfono o email.
        String tel = cliente.getTelefono() != null ? cliente.getTelefono().trim() : "";
        String mail = cliente.getEmail() != null ? cliente.getEmail().trim() : "";
        
        ValidationUtils.validarAlMenosUno(tel, mail, "Teléfono", "Email");
        
        if (!tel.isEmpty())
            ValidationUtils.validarTelefono(tel, "Teléfono");
        if (!mail.isEmpty())
            ValidationUtils.validarEmail(mail, "Email");
    }
    
    // Que no haya otro cliente con el mismo DNI, ni con el mismo nombre y apellido.
    // Ejemplo: ya existe Ana Pérez → "Ya existe un cliente con ese nombre y apellido."
    // Al editar no se cuenta a sí mismo. 1) DNI. 2) Nombre y apellido.
    private void validarDuplicados(Cliente cliente) throws SQLException {
        // 1) DNI repetido.
        if (clienteDAO.existeDocumento(
                cliente.getDocumento(), cliente.getId())) {
            throw new IllegalArgumentException(
                "Ya existe un cliente con ese documento.");
        }
        
        // 2) Nombre y apellido repetidos.
        if (clienteDAO.existeNombreCompleto(
                cliente.getNombre(), cliente.getApellido(), cliente.getId())) {
            throw new IllegalArgumentException(
                "Ya existe un cliente con ese nombre y apellido.");
        }
    }
    
    // ─── Guardar ───

    // Crea (si no tiene id) o edita (si tiene id) un cliente.
    // 1) Permiso CLIENTES_GESTION.
    // 2) Saca los espacios de más y pasa el email a minúscula (así no entra un repetido por un espacio).
    // 3) Revisa los campos.
    // 4) Que no se repita.
    // 5) Si al editar se destildó "Activo", mismas reglas que dar de baja (permiso y sin deuda).
    // 6) Guarda. Si es nuevo, se le crea también su cuenta para fiar.
    // 7) Logs: "Nuevo cliente" o "Editó cliente", con lo que cambió.
    public Cliente save(Cliente cliente, Usuario usuario) throws SQLException {
        // 1) Permiso.
        usuarioService.exigirPermiso(usuario, Permisos.CLIENTES_GESTION,
            "No tiene permiso para crear o editar clientes.");
        // 2) Sin espacios de más.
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
        
        // 3) Campos.
        validarFormato(cliente);
        
        // 4) Sin repetir.
        validarDuplicados(cliente);
        
        // 5) ¿Se destildó "Activo"? Es dar de baja.
        boolean esNuevo = (cliente.getId() == null);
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
        // 6) Datos de antes (para Logs) y guardar; si es nuevo, también su cuenta para fiar.
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(clienteDAO.findById(cliente.getId()));
        clienteDAO.save(cliente, usuario != null ? usuario.getId() : null);
        
        // 7) Logs.
        if (usuario != null) {
            AccionAuditoria accion = esNuevo ? AccionAuditoria.CREAR_CLIENTE : AccionAuditoria.EDITAR_CLIENTE;
            auditoriaService.registrarAccion(usuario, accion, "clientes", AuditoriaService.detalleConCambios(
                "Cliente: " + cliente.getNombreCompleto(), antes, datosParaAuditoria(cliente)));
        }
        
        return cliente;
    }
    // El cliente con ese id, o null si no existe.
    public Cliente findById(Integer id) throws SQLException { return clienteDAO.findById(id); }

    // Los datos del cliente que se comparan en Logs al editarlo.
    // Ejemplo: {Nombre: Ana, Apellido: Pérez, Documento: 30123456, ...}.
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

    // Todos los clientes, activos e inactivos, por apellido y nombre.
    public List<Cliente> findAll() throws SQLException { return clienteDAO.findAll(); }

    // Cuántos clientes muestra como máximo la lista de la pantalla de ventas: 10.
    private static final int MAX_SUGERENCIAS_POS = 10;

    // La búsqueda de la pantalla de ventas, mientras se tipea: clientes activos por nombre,
    // apellido, nombre completo o DNI. Hasta 10. Ejemplo: "ana pé" → [Ana Pérez].
    // Busca en la base (no en memoria) porque corre con cada tecla: tiene que ser rápido o la
    // pantalla se traba. Los inactivos no aparecen (no se les vende). Texto vacío → lista vacía.
    public List<Cliente> buscarPorNombreODni(String texto) throws SQLException {
        if (texto == null || texto.trim().isEmpty()) return List.of();
        return clienteDAO.buscarActivosParaPOS(texto, MAX_SUGERENCIAS_POS);
    }
}