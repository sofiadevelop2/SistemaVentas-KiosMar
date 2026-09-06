package com.kiosco.service;

import java.sql.SQLException;
import java.util.List;
import java.security.SecureRandom;
import java.util.regex.Pattern;

import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.util.PasswordUtils;
import com.kiosco.util.PermissionManager;
import com.kiosco.util.ValidationUtils;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;

public class UsuarioService {
    
    private final UsuarioDAO usuarioDAO;
    private final AuditoriaService auditoriaService;

    /**
     * CajaService se crea perezosamente y NO en el constructor: CajaService necesita a
     * su vez un UsuarioService para validar permisos, y construirse mutuamente en los
     * constructores daba recursión infinita (UsuarioService -> CajaService ->
     * UsuarioService -> ...) que reventaba con StackOverflowError al primer new.
     * Se usa en un solo lugar (la regla "no cambiar de rol con caja abierta").
     */
    private CajaService cajaService;

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");

    public UsuarioService() {
        this.usuarioDAO = new UsuarioDAO();
        this.auditoriaService = new AuditoriaService();
    }

    private CajaService caja() {
        if (cajaService == null) cajaService = new CajaService();
        return cajaService;
    }

    // === AUTENTICACIÓN CON HASH ===
    /**
     * Autentica un usuario verificando el hash BCrypt de la contraseña.
     * No revela si falló por usuario inexistente o contraseña incorrecta.
     */
    public Usuario autenticar(String username, String passwordIngresado) throws Exception {
        if (username == null || username.trim().isEmpty())
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        
        Usuario usuario = usuarioDAO.findByUsername(username.trim().toLowerCase());
        
        if (usuario == null)
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        
        if (!usuario.isActivo())
            throw new IllegalStateException("El usuario está inactivo.");
        
        // Solo se acepta BCrypt. Antes había un fallback que comparaba el texto plano
        // cuando el valor guardado no era un hash — eso hacía que las contraseñas mal
        // guardadas (bug de UsuarioDialog/UsuariosFrame) siguieran funcionando y por
        // eso nadie notaba que estaban en plano. Ya no: un valor que no sea hash BCrypt
        // NO autentica, hay que restablecer la contraseña.
        //
        // El chequeo de prefijo usa PasswordUtils.esHashBCrypt ("$2") y no un
        // startsWith("$2a$") propio: un hash con variante $2b$/$2y$ es BCrypt válido
        // y con el criterio viejo caía al fallback.
        String hashAlmacenado = usuario.getPasswordHash();

        if (!PasswordUtils.esHashBCrypt(hashAlmacenado))
            throw new IllegalStateException(
                "La contraseña de este usuario debe restablecerse. " +
                "Pedile a un administrador que te asigne una nueva.");

        if (!PasswordUtils.verificar(passwordIngresado, hashAlmacenado))
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");

        return usuario;
    }
    
    /**
     * Exige USUARIOS_GESTION. Solo Administrador lo tiene: crear usuarios, borrarlos,
     * desactivarlos y cambiarles la contraseña son facultades de administración, no de
     * operación diaria. Las búsquedas (findAll, findById, findByFiltro, findAllRoles)
     * NO se validan: las usa la propia pantalla de usuarios para listar, y autenticar()
     * necesita leer sin sesión previa.
     */
    private void exigirGestionUsuarios(Usuario usuarioActual, String accion) {
        if (!hasPermission(usuarioActual, Permisos.USUARIOS_GESTION)) {
            throw new SinPermisoException(Permisos.USUARIOS_GESTION,
                "No tiene permiso para " + accion + ".");
        }
    }

    // === VALIDACIONES ===
    private void validarFormato(Usuario usuario, String passwordNuevo) {
        if (usuario.getUsername() == null || usuario.getUsername().isEmpty())
            throw new IllegalArgumentException("El nombre de usuario es obligatorio.");
        
        if (!USERNAME_PATTERN.matcher(usuario.getUsername()).matches())
            throw new IllegalArgumentException(
                "El usuario solo puede contener letras, números y guión bajo (_), " +
                "entre 3 y 20 caracteres.");
        
        if (usuario.getNombre() == null || usuario.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre es obligatorio.");
        
        if (usuario.getApellido() == null || usuario.getApellido().trim().isEmpty())
            throw new IllegalArgumentException("El apellido es obligatorio.");
        
        if (usuario.getRol() == null || usuario.getRol().getId() == null)
            throw new IllegalArgumentException("Debe seleccionar un rol.");
        
        if (usuario.getEmail() != null && !usuario.getEmail().isEmpty())
            ValidationUtils.validarEmail(usuario.getEmail(), "Email");
        
        // Validar contraseña solo si se ingresó
        if (passwordNuevo != null && !passwordNuevo.isEmpty()) {
            if (passwordNuevo.length() < 4 || passwordNuevo.length() > 20)
                throw new IllegalArgumentException(
                    "La contraseña debe tener entre 4 y 20 caracteres.");
        }
    }
    
    private void validarDuplicados(Usuario usuario) throws SQLException {
        if (usuarioDAO.existeUsername(usuario.getUsername(), usuario.getId()))
            throw new IllegalArgumentException(
                "Ya existe un usuario con ese nombre de usuario.");
        
        if (usuario.getEmail() != null && !usuario.getEmail().isEmpty()) {
            if (usuarioDAO.existeEmail(usuario.getEmail(), usuario.getId()))
                throw new IllegalArgumentException(
                    "Ya existe un usuario con ese email.");
        }
    }
    
    // === CRUD CON SEGURIDAD ===
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso USUARIOS_GESTION
     */
    public Usuario save(Usuario usuario, String passwordNuevo, Usuario usuarioActual) throws Exception {
        exigirGestionUsuarios(usuarioActual, "crear o editar usuarios");
        // Normalización
        usuario.setUsername(usuario.getUsername().trim().toLowerCase());
        if (usuario.getEmail() != null)
            usuario.setEmail(usuario.getEmail().trim().toLowerCase());
        
        // Formato
        validarFormato(usuario, passwordNuevo);
        
        // Bloquear autoedición de rol
        boolean esEdicion = usuario.getId() != null;
        boolean cambiandoRol = false;
        
        if (esEdicion) {
            // No puede cambiar su propio rol
            if (usuario.getId().equals(usuarioActual.getId())) {
                Usuario original = usuarioDAO.findById(usuario.getId());
                if (original != null && 
                    !original.getRol().getId().equals(usuario.getRol().getId())) {
                    throw new IllegalStateException("No podés cambiar tu propio rol.");
                }
            }
            
            // Verificar si está cambiando el rol
            Usuario original = usuarioDAO.findById(usuario.getId());
            if (original != null && 
                !original.getRol().getId().equals(usuario.getRol().getId())) {
                cambiandoRol = true;
                
                // Verificar si el usuario afectado tiene caja abierta
                CajaTurno turnoAbierto = caja().getTurnoActivo();
                if (turnoAbierto != null && turnoAbierto.getUsuario() != null &&
                    turnoAbierto.getUsuario().getId().equals(usuario.getId())) {
                    throw new IllegalStateException(
                        "No se puede cambiar el rol: el usuario tiene una caja abierta. " +
                        "Debe cerrar la caja primero.");
                }
            }
        }
        
        // Duplicados
        validarDuplicados(usuario);
        
        // Hash de contraseña
        boolean esNuevo = usuario.getId() == null;
        if (esNuevo) {
            // Nuevo usuario: contraseña obligatoria
            if (passwordNuevo == null || passwordNuevo.isEmpty())
                throw new IllegalArgumentException(
                    "La contraseña es obligatoria para usuarios nuevos.");
            usuario.setPasswordHash(PasswordUtils.hashear(passwordNuevo));
            usuario.setDebeCambiarPassword(false);
            
        } else if (passwordNuevo != null && !passwordNuevo.isEmpty()) {
            // Edición con cambio de contraseña
            usuario.setPasswordHash(PasswordUtils.hashear(passwordNuevo));
            usuario.setDebeCambiarPassword(false);
            // Si no se ingresó nueva contraseña, el hash existente se mantiene
        } else {
            // Mantener hash existente - cargarlo del original
            Usuario original = usuarioDAO.findById(usuario.getId());
            if (original != null) {
                usuario.setPasswordHash(original.getPasswordHash());
                usuario.setDebeCambiarPassword(original.isDebeCambiarPassword());
            }
        }
        
        usuarioDAO.save(usuario);

        PermissionManager.getInstance().invalidateUserCache(usuario.getId());

        auditoriaService.registrarAccion(usuarioActual,
            esNuevo ? "CREAR_USUARIO" : "EDITAR_USUARIO",
            "usuarios", "Usuario: " + usuario.getUsername());

        // Si cambió el rol, registrar
        if (cambiandoRol) {
            auditoriaService.registrarAccion(usuarioActual, "CAMBIO_ROL",
                "usuarios", "Usuario " + usuario.getUsername() + " cambió de rol.");
        }

        return usuario;
    }
    
    /** Largo mínimo de contraseña, el mismo que valida el alta de usuarios. */
    private static final int PASSWORD_MIN = 4;
    private static final int PASSWORD_MAX = 20;

    /**
     * Cambio de la PROPIA contraseña: verifica la vigente y la reemplaza.
     *
     * NO exige USUARIOS_GESTION a propósito, y es la única operación sobre usuarios
     * que no lo hace. Ese permiso lo tiene solo Administrador, y acá quien opera es
     * el dueño de la cuenta cambiando lo suyo — un vendedor obligado a renovar su
     * contraseña temporal quedaría trabado si se le exigiera permiso de
     * administración. Lo que autoriza la operación no es un permiso sino conocer la
     * contraseña actual, que se verifica contra el hash antes de tocar nada.
     *
     * Deja debe_cambiar_password en false: es justamente el acto que levanta esa marca.
     *
     * Reemplaza a updatePassword(id, pass, usuarioActual), que quedó sin callers al
     * repuntar el botón de reseteo y no servía para este caso: exigía el permiso de
     * administración que acá hay que evitar.
     */
    public Usuario cambiarPasswordPropia(Usuario usuario, String passwordActual,
                                         String passwordNueva) throws Exception {
        if (usuario == null || usuario.getId() == null)
            throw new IllegalArgumentException("No hay usuario para cambiar la contraseña.");

        // Se relee de la base: el objeto en memoria puede venir de una sesión vieja y
        // no reflejar el hash vigente (por ejemplo si un admin acaba de resetearla).
        Usuario actual = usuarioDAO.findById(usuario.getId());
        if (actual == null)
            throw new IllegalArgumentException("Usuario no encontrado.");

        if (passwordActual == null || passwordActual.isEmpty())
            throw new IllegalArgumentException("Ingresá tu contraseña actual.");
        if (!PasswordUtils.verificar(passwordActual, actual.getPasswordHash()))
            throw new IllegalArgumentException("La contraseña actual no es correcta.");

        if (passwordNueva == null || passwordNueva.length() < PASSWORD_MIN
                || passwordNueva.length() > PASSWORD_MAX)
            throw new IllegalArgumentException(
                "La contraseña debe tener entre " + PASSWORD_MIN + " y " + PASSWORD_MAX + " caracteres.");
        if (passwordNueva.equals(passwordActual))
            throw new IllegalArgumentException("La contraseña nueva debe ser distinta de la actual.");

        // updatePassword del DAO ya deja debe_cambiar_password en false.
        usuarioDAO.updatePassword(actual.getId(), PasswordUtils.hashear(passwordNueva));

        auditoriaService.registrarAccion(actual, "CAMBIO_PASSWORD_PROPIA",
            "usuarios", "Usuario: " + actual.getUsername());

        // Se devuelve el usuario ya actualizado para que el caller siga con un objeto
        // consistente (debe_cambiar_password en false) y no reabra el diálogo.
        return usuarioDAO.findById(actual.getId());
    }
    
    /**
     * Resetea la contraseña de un usuario generando una temporal.
     * El usuario debe cambiarla al próximo login.
     *
     * @throws SinPermisoException si el usuario no tiene el permiso USUARIOS_GESTION
     */
    public String resetearPassword(Integer usuarioId, Usuario admin) throws Exception {
        // No tenía chequeo de permiso: cuando se blindaron los Services este método
        // estaba muerto (sin callers) y quedó afuera de esa pasada. Al conectarlo hay
        // que ponerlo, porque resetear la contraseña de otro es de las operaciones
        // más sensibles del sistema.
        exigirGestionUsuarios(admin, "resetear contraseñas");

        Usuario usuario = usuarioDAO.findById(usuarioId);
        if (usuario == null)
            throw new IllegalArgumentException("Usuario no encontrado.");
        
        // Generar contraseña temporal legible
        String temporal = generarPasswordTemporal();
        String hash = PasswordUtils.hashear(temporal);
        
        // Guardar hash y marcar para cambio obligatorio.
        //
        // OJO: NO sirve setear los campos y llamar a usuarioDAO.save(). save() en modo
        // UPDATE deja password y debe_cambiar_password intactos a propósito, así que
        // este método NO RESETEABA NADA: la contraseña vieja seguía funcionando. Pasó
        // desapercibido porque estuvo sin callers desde que se escribió.
        usuarioDAO.updatePassword(usuario.getId(), hash, true);
        
        auditoriaService.registrarAccion(admin, "RESET_PASSWORD",
            "usuarios", "Usuario: " + usuario.getUsername());

        // Retorna la contraseña en texto para que el admin se la dé al usuario
        return temporal;
    }
    
    /**
     * Contraseña temporal de 8 caracteres, con SecureRandom.
     *
     * Antes usaba java.util.Random, que es un generador predecible: conocida (o
     * adivinada) su semilla, se reproduce la secuencia entera. Para algo que es
     * literalmente una credencial de acceso, eso no alcanza. Mientras el método
     * estuvo muerto daba igual; al conectarlo, deja de dar igual.
     *
     * El alfabeto excluye O/0, I/1/L y similares porque esta contraseña se dicta o
     * se escribe en un papel: la confusión visual genera llamados al soporte, no
     * seguridad. Se compensa con 8 caracteres en vez de 6.
     */
    private String generarPasswordTemporal() {
        String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++)
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        return sb.toString();
    }
    
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso USUARIOS_GESTION
     */
    public void toggleActivo(Integer id, boolean activo, Usuario usuarioActual) throws SQLException {
        exigirGestionUsuarios(usuarioActual, "activar o desactivar usuarios");
        usuarioDAO.toggleActivo(id, activo);
        PermissionManager.getInstance().invalidateUserCache(id);
    }
    
    /**
     * @throws SinPermisoException si el usuario no tiene el permiso USUARIOS_GESTION
     */
    public void delete(Integer usuarioId, Usuario usuarioActual) throws Exception {
        exigirGestionUsuarios(usuarioActual, "eliminar usuarios");
        // No puede eliminarse a sí mismo
        if (usuarioId.equals(usuarioActual.getId()))
            throw new IllegalStateException("No podés eliminar tu propio usuario.");
        
        // Verificar historial
        if (usuarioDAO.tieneHistorial(usuarioId))
            throw new IllegalStateException(
                "No se puede eliminar: el usuario tiene historial de ventas, " +
                "movimientos de caja o registros de auditoría.");
        
        usuarioDAO.delete(usuarioId);
        PermissionManager.getInstance().invalidateUserCache(usuarioId);
        
        auditoriaService.registrarAccion(usuarioActual, "ELIMINAR_USUARIO",
            "usuarios", "UsuarioId: " + usuarioId);
        
    }
    
    // === MÉTODOS DE BÚSQUEDA ===
    public List<Usuario> findAll() throws SQLException {
        return usuarioDAO.findAll();
    }
    
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return usuarioDAO.findByFiltro(filtro);
    }
    
    /**
     * @return el usuario, o null si no existe ese id.
     */
    public Usuario findById(Integer id) throws SQLException {
        return usuarioDAO.findById(id);
    }
    
    public List<Rol> findAllRoles() throws SQLException {
        return usuarioDAO.findAllRoles();
    }

    public boolean hasPermission(Usuario usuario, String permiso) {
        if (usuario == null) return false;
        return PermissionManager.getInstance().hasPermission(usuario, permiso);
    }
}