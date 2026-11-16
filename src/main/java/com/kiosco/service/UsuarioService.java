package com.kiosco.service;

import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Rol;
import com.kiosco.model.Usuario;
import com.kiosco.util.PasswordPolicy;
import com.kiosco.util.PasswordUtils;
import com.kiosco.infra.GestorDePermisos;
import com.kiosco.util.ValidationUtils;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;

/**
 * Reglas de negocio de los usuarios del sistema (las personas que operan el kiosco):
 * inicio de sesión, alta y edición, cambio y reseteo de contraseña, baja, y consulta de
 * permisos por rol. Colabora con {@code UsuarioDAO} (DAO = clase de acceso a datos: la que
 * lee y escribe la tabla de usuarios), con {@code AuditoriaService} y con
 * {@code GestorDePermisos} (responde qué puede hacer cada rol).
 *
 * <p>Reglas de seguridad:</p>
 * <ul>
 *   <li>Las contraseñas nunca se guardan en texto: se guarda un hash BCrypt (resultado de
 *       un algoritmo lento, pensado para contraseñas, del que no se puede recuperar el
 *       original). Al iniciar sesión se compara lo escrito contra el hash.</li>
 *   <li>Tras {@code MAX_INTENTOS_FALLIDOS} contraseñas incorrectas seguidas la cuenta se
 *       bloquea unos minutos, para frenar los intentos de adivinar una clave.</li>
 *   <li>Los mensajes de error del inicio de sesión no revelan si el usuario existe.</li>
 *   <li>Las operaciones de administración exigen el permiso {@code USUARIOS_GESTION}
 *       (si falta, se lanza {@code SinPermisoException}) y se registran en la auditoría.
 *       La única excepción es cambiar la PROPIA contraseña.</li>
 *   <li>Cada cambio que afecta permisos invalida la caché de permisos del usuario, para
 *       que el cambio rija de inmediato.</li>
 * </ul>
 */
public class UsuarioService {
    
    /** Acceso a la tabla de usuarios (y a roles). */
    private final UsuarioDAO usuarioDAO;
    /** Registro de quién hizo cada acción administrativa. */
    private final AuditoriaService auditoriaService;

    /** Para la regla "no desactivar ni cambiar de rol a quien tiene la caja abierta". */
    private final CajaService cajaService;

    /** Nombre de usuario válido: letras, números y guión bajo, de 3 a 20 caracteres. */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");

    // Después de MAX_INTENTOS_FALLIDOS contraseñas incorrectas seguidas, la cuenta
    // se bloquea MINUTOS_BLOQUEO minutos. El contador vive en la BD (ver Usuario),
    // así que reiniciar la aplicación no lo resetea.
    private static final int MAX_INTENTOS_FALLIDOS = 5;
    private static final int MINUTOS_BLOQUEO = 15;

    public UsuarioService() {
        this.usuarioDAO = new UsuarioDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
    }

    // --- Autenticación con hash ---
    /**
     * Inicia sesión: autentica un usuario verificando el hash BCrypt de la contraseña.
     * No revela si falló por usuario inexistente o contraseña incorrecta (en ambos casos
     * el mensaje es el mismo), para que nadie pueda averiguar qué usuarios existen.
     *
     * <p>Orden de los controles:</p>
     * <ul>
     *   <li>1) Se busca el usuario por nombre (sin distinguir mayúsculas). Si no existe o
     *       está inactivo se responde igual que con clave incorrecta y se "gasta" el mismo
     *       tiempo de verificación, porque si el rechazo fuera más rápido la diferencia de
     *       tiempo delataría qué nombres existen.</li>
     *   <li>2) Se controla el bloqueo vigente ANTES de mirar la contraseña.</li>
     *   <li>3) Se exige que lo guardado sea un hash BCrypt.</li>
     *   <li>4) Se verifica la contraseña. Si es incorrecta se suma un intento fallido y,
     *       al llegar al máximo, se bloquea la cuenta.</li>
     *   <li>5) Si es correcta se ponen en cero los intentos fallidos y, si el hash fue
     *       generado con un costo de cálculo menor al actual, se lo recalcula.</li>
     * </ul>
     *
     * @param username          nombre de usuario; se ignoran espacios y mayúsculas
     * @param passwordIngresado contraseña en texto, tal como la escribió la persona
     * @return el usuario autenticado
     * @throws IllegalArgumentException si usuario o contraseña son incorrectos, o el usuario está inactivo
     * @throws IllegalStateException    si la cuenta está bloqueada, o si su contraseña
     *                                  guardada no es un hash válido y debe restablecerse
     */
    public Usuario autenticar(String username, String passwordIngresado) throws SQLException {
        if (username == null || username.trim().isEmpty())
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        
        Usuario usuario = usuarioDAO.findByUsername(username.trim().toLowerCase());
        
        if (usuario == null) {
            // Se gasta el mismo tiempo que con un usuario real (ver PasswordUtils).
            PasswordUtils.gastarTiempoDeVerificacion(passwordIngresado);
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        }

        // Mismo mensaje que un usuario inexistente: decir "está inactivo" confirmaría que
        // el nombre existe. Quien lo desactivó ya lo ve en la pantalla de Usuarios.
        if (!usuario.isActivo()) {
            PasswordUtils.gastarTiempoDeVerificacion(passwordIngresado);
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        }

        exigirQueNoEsteBloqueado(usuario);

        // 3) Solo se acepta BCrypt: un valor guardado que no sea hash BCrypt NO autentica y
        // hay que restablecer la contraseña (no se compara texto plano).
        //
        // El chequeo de prefijo usa PasswordUtils.esHashBCrypt ("$2") y no un
        // startsWith("$2a$") propio, porque las variantes $2b$/$2y$ también son BCrypt válido.
        String hashAlmacenado = usuario.getPasswordHash();

        if (!PasswordUtils.esHashBCrypt(hashAlmacenado))
            throw new IllegalStateException(
                "La contraseña de este usuario debe restablecerse. " +
                "Pedile a un administrador que te asigne una nueva.");

        verificarContrasenia(usuario, passwordIngresado, hashAlmacenado);

        // 5) Ingreso correcto: la racha de fallos se pone en cero y queda quién entró y cuándo.
        usuarioDAO.limpiarIntentosFallidos(usuario.getId());
        auditoriaService.registrarAccion(usuario, AccionAuditoria.INICIO_SESION, "usuarios", "Usuario: " + usuario.getUsername());

        actualizarHashSiEsViejo(usuario, passwordIngresado, hashAlmacenado);
        return usuario;
    }

    /**
     * Si la cuenta sigue bloqueada por intentos fallidos, la rechaza; si el bloqueo ya venció,
     * lo limpia.
     *
     * @throws IllegalStateException si el bloqueo sigue vigente
     */
    private void exigirQueNoEsteBloqueado(Usuario usuario) throws SQLException {
        // Bloqueo por intentos fallidos: se chequea ANTES de verificar la
        // contraseña, para que ni una contraseña correcta desbloquee antes de
        // tiempo (evita que alguien use el "por las dudas, quizás ya pasó el
        // bloqueo" como forma de tantear si acertó).
        if (usuario.getBloqueadoHasta() != null) {
            if (java.time.LocalDateTime.now().isBefore(usuario.getBloqueadoHasta())) {
                long minutosRestantes = java.time.Duration.between(
                        java.time.LocalDateTime.now(), usuario.getBloqueadoHasta()).toMinutes() + 1;
                throw new IllegalStateException(
                    "Cuenta bloqueada por demasiados intentos fallidos. " +
                    "Volvé a intentar en " + minutosRestantes + " minuto(s).");
            }
            // Ya pasó el tiempo de bloqueo: se limpia antes de seguir, para no
            // volver a entrar a esta rama en cada intento.
            usuarioDAO.limpiarIntentosFallidos(usuario.getId());
            usuario.setBloqueadoHasta(null);
            usuario.setIntentosFallidos(0);
        }
    }

    /**
     * Compara la contraseña con el hash guardado. Si no coincide, suma el intento fallido y,
     * al llegar al máximo, bloquea la cuenta.
     *
     * @throws IllegalArgumentException si la contraseña es incorrecta
     * @throws IllegalStateException    si con este intento la cuenta quedó bloqueada
     */
    private void verificarContrasenia(Usuario usuario, String passwordIngresado, String hashAlmacenado)
            throws SQLException {
        // 4) Contraseña incorrecta: registrarIntentoFallido suma el intento y devuelve la
        //    hora de fin de bloqueo si con este intento se alcanzó el máximo (si no, null).
        if (!PasswordUtils.verificar(passwordIngresado, hashAlmacenado)) {
            java.time.LocalDateTime bloqueoAplicado =
                usuarioDAO.registrarIntentoFallido(usuario.getId(), MAX_INTENTOS_FALLIDOS, MINUTOS_BLOQUEO);
            if (bloqueoAplicado != null) {
                // El bloqueo queda en Logs (no cada intento, para no llenarlo): así el
                // administrador se entera de que alguien estuvo probando contraseñas (R2-16).
                auditoriaService.registrarAccion(usuario, AccionAuditoria.CUENTA_BLOQUEADA, "usuarios",
                    "Usuario: " + usuario.getUsername() + " | " + MAX_INTENTOS_FALLIDOS
                    + " contraseñas incorrectas seguidas | bloqueada " + MINUTOS_BLOQUEO + " minuto(s)");
                throw new IllegalStateException(
                    "Cuenta bloqueada por demasiados intentos fallidos. " +
                    "Volvé a intentar en " + MINUTOS_BLOQUEO + " minuto(s).");
            }
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        }
    }

    /** Recalcula el hash si fue generado con un costo menor al actual (mejor esfuerzo). */
    private void actualizarHashSiEsViejo(Usuario usuario, String passwordIngresado, String hashAlmacenado) {
        // Hash de costo viejo: se recalcula ahora que se conoce la contraseña en claro. Si falla
        // no se afecta el ingreso (el hash viejo sigue siendo válido). Se conserva la marca de
        // "debe cambiar contraseña" porque updatePassword(id, hash) la borraría.
        if (PasswordUtils.necesitaRehash(hashAlmacenado)) {
            try {
                usuarioDAO.updatePassword(usuario.getId(), PasswordUtils.hashear(passwordIngresado),
                    usuario.isDebeCambiarPassword());
            } catch (Exception ignorada) {
                // mejor esfuerzo: si falla, el ingreso sigue igual
            }
        }
    }
    
    /**
     * Exige USUARIOS_GESTION. Solo Administrador lo tiene: crear usuarios, borrarlos,
     * desactivarlos y cambiarles la contraseña son facultades de administración, no de
     * operación diaria. Las búsquedas (findAll, findById, findByFiltro, findAllRoles)
     * NO se validan: las usa la propia pantalla de usuarios para listar, y autenticar()
     * necesita leer sin sesión previa.
     */
    private void exigirGestionUsuarios(Usuario usuarioActual, String accion) {
        exigirPermiso(usuarioActual, Permisos.USUARIOS_GESTION, "No tiene permiso para " + accion + ".");
    }

    // --- Validaciones ---
    /**
     * Reglas de formato de un usuario, sin consultar la base. Lanza
     * {@code IllegalArgumentException} con un mensaje para el usuario si falta o es inválido
     * el nombre de usuario, el nombre, el apellido o el rol, o si el email cargado tiene
     * un formato incorrecto. Si se ingresó una contraseña, la valida con
     * {@code PasswordPolicy} (largo mínimo y máximo, no ser el nombre de usuario ni una
     * clave muy común).
     *
     * @param passwordNuevo contraseña en texto a validar; null o vacía si no se está cambiando
     */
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

        // Largos máximos de las columnas de usuarios (el mensaje nombra el campo).
        ValidationUtils.validarLongitudMaxima(usuario.getNombre(), "Nombre", 100);
        ValidationUtils.validarLongitudMaxima(usuario.getApellido(), "Apellido", 100);
        ValidationUtils.validarLongitudMaxima(usuario.getEmail(), "Email", 100);
        
        if (usuario.getEmail() != null && !usuario.getEmail().isEmpty())
            ValidationUtils.validarEmail(usuario.getEmail(), "Email");
        
        // Validar contraseña solo si se ingresó
        if (passwordNuevo != null && !passwordNuevo.isEmpty()) {
            PasswordPolicy.validar(passwordNuevo, usuario.getUsername());
        }
    }
    
    /**
     * Impide dos usuarios con el mismo nombre de usuario o el mismo email (el email es
     * opcional). Se excluye el propio id para poder editar sin chocar consigo mismo.
     */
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
    
    // --- Alta y edición con seguridad ---
    /**
     * Crea o edita un usuario (es nuevo si no tiene id) y registra la acción en la auditoría.
     *
     * <p>Reglas:</p>
     * <ul>
     *   <li>El nombre de usuario y el email se guardan en minúsculas y sin espacios
     *       sobrantes, para que no haya "Juan" y "juan" como cuentas distintas.</li>
     *   <li>Nadie puede cambiar su propio rol; lo debe hacer otro administrador.</li>
     *   <li>No se cambia el rol de un usuario que tiene la caja abierta, (el sistema
     *       lo bloquea con un mensaje); primero debe cerrar la caja.</li>
     *   <li>Usuario nuevo: la contraseña es obligatoria. Edición: si no se escribe una
     *       contraseña nueva se conserva la que ya tenía.</li>
     *   <li>Al terminar se invalida la caché de permisos del usuario, y si cambió el rol
     *       se deja una entrada aparte {@code CAMBIO_ROL} en la auditoría.</li>
     * </ul>
     *
     * @param usuario       datos a guardar
     * @param passwordNuevo contraseña en texto; se guarda solo su hash BCrypt. Vacía o null
     *                      al editar para no cambiarla
     * @param usuarioActual quien realiza la operación (administrador)
     * @return el usuario guardado
     * @throws SinPermisoException      si el usuario actual no tiene el permiso USUARIOS_GESTION
     * @throws IllegalArgumentException si falla una validación o hay duplicados
     * @throws IllegalStateException    si intenta cambiar su propio rol o el de alguien con caja abierta
     * @throws SQLException             si falla el guardado
     */
    public Usuario save(Usuario usuario, String passwordNuevo, Usuario usuarioActual) throws SQLException {
        exigirGestionUsuarios(usuarioActual, "crear o editar usuarios");
        // Normalización
        usuario.setUsername(usuario.getUsername().trim().toLowerCase());
        if (usuario.getEmail() != null)
            usuario.setEmail(usuario.getEmail().trim().toLowerCase());
        
        // Formato
        validarFormato(usuario, passwordNuevo);
        
        // Reglas de cambio de rol (solo aplican al editar un usuario existente)
        boolean cambiandoRol = validarCambioDeRol(usuario, usuarioActual);

        // Duplicados
        validarDuplicados(usuario);

        // Destildar "Activo" en la ficha es desactivar: mismas reglas que el botón de baja.
        if (usuario.getId() != null && !usuario.isActivo()) {
            Usuario enBase = usuarioDAO.findById(usuario.getId());
            if (enBase != null && enBase.isActivo()) validarQueSePuedaDesactivar(usuario.getId(), usuarioActual);
        }
        
        // Hash de contraseña: nunca se guarda el texto, solo su hash BCrypt
        boolean esNuevo = usuario.getId() == null;
        asignarHashDeContrasenia(usuario, passwordNuevo, esNuevo);

        // En una edición, Logs dice qué cambió (diagnóstico R2-15). La contraseña nunca se muestra.
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(usuarioDAO.findById(usuario.getId()));
        usuarioDAO.save(usuario);

        // Los permisos se guardan en una caché por unos minutos; se invalida para que un
        // cambio de rol o de datos rija de inmediato.
        GestorDePermisos.instancia().olvidarPermisosDe(usuario.getId());

        auditoriaService.registrarAccion(usuarioActual,
            esNuevo ? AccionAuditoria.CREAR_USUARIO : AccionAuditoria.EDITAR_USUARIO,
            "usuarios", AuditoriaService.detalleConCambios(
                "Usuario: " + usuario.getUsername(), antes, datosParaAuditoria(usuario)));

        // Si cambió el rol, registrar
        if (cambiandoRol) {
            auditoriaService.registrarAccion(usuarioActual, AccionAuditoria.CAMBIO_ROL,
                "usuarios", "Usuario " + usuario.getUsername() + " cambió de rol.");
        }

        return usuario;
    }

    /**
     * Al editar: nadie cambia su propio rol, y no se cambia el rol de quien tiene la caja abierta.
     *
     * @return {@code true} si el rol guardado es distinto del nuevo (para auditarlo)
     * @throws IllegalStateException si el cambio de rol no está permitido
     */
    private boolean validarCambioDeRol(Usuario usuario, Usuario usuarioActual) throws SQLException {
        boolean cambiandoRol = false;
        
        if (usuario.getId() != null) {
            // No puede cambiar su propio rol
            if (usuario.getId().equals(usuarioActual.getId())) {
                Usuario original = usuarioDAO.findById(usuario.getId());
                if (original != null && 
                    !original.getRol().getId().equals(usuario.getRol().getId())) {
                    throw new IllegalStateException("No podés cambiar tu propio rol.");
                }
            }
            
            // Verificar si está cambiando el rol, comparando con el rol guardado
            Usuario original = usuarioDAO.findById(usuario.getId());
            if (original != null && 
                !original.getRol().getId().equals(usuario.getRol().getId())) {
                cambiandoRol = true;
                
                // Verificar si el usuario afectado tiene caja abierta
                CajaTurno turnoAbierto = cajaService.getTurnoActivo();
                if (turnoAbierto != null && turnoAbierto.getUsuario() != null &&
                    turnoAbierto.getUsuario().getId().equals(usuario.getId())) {
                    throw new IllegalStateException(
                        "No se puede cambiar el rol: el usuario tiene una caja abierta. " +
                        "Debe cerrar la caja primero.");
                }
            }
        }
        return cambiandoRol;
    }

    /**
     * Pone el hash BCrypt de la contraseña nueva o, al editar sin contraseña nueva, conserva el
     * que ya estaba guardado. Nunca se guarda el texto de la contraseña.
     *
     * @throws IllegalArgumentException si es un usuario nuevo sin contraseña
     */
    private void asignarHashDeContrasenia(Usuario usuario, String passwordNuevo, boolean esNuevo)
            throws SQLException {
        if (esNuevo) {
            // Nuevo usuario: contraseña obligatoria
            if (passwordNuevo == null || passwordNuevo.isEmpty())
                throw new IllegalArgumentException(
                    "La contraseña es obligatoria para usuarios nuevos.");
            usuario.setPasswordHash(PasswordUtils.hashear(passwordNuevo));
            // La contraseña inicial la eligió el administrador: el usuario la cambia en su primer
            // ingreso, así después solo él la conoce (decisión de Sofia, igual que tras un reset).
            usuario.setDebeCambiarPassword(true);
            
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
    }

    /**
     * Cambio de la PROPIA contraseña: verifica la vigente y la reemplaza.
     *
     * NO exige USUARIOS_GESTION a propósito: es la única operación sobre usuarios que
     * no lo hace. Quien opera es el dueño de la cuenta cambiando lo suyo, y un vendedor
     * obligado a renovar su contraseña temporal quedaría trabado si se le exigiera
     * permiso de administración. Lo que autoriza la operación es conocer la contraseña
     * actual, que se verifica contra el hash antes de tocar nada.
     *
     * Deja debe_cambiar_password en false: es justamente el acto que levanta esa marca.
     *
     * <p>Validaciones: se exige la contraseña actual y que sea correcta, la nueva cumple
     * {@code PasswordPolicy} y es distinta de la actual. Se audita como
     * {@code CAMBIO_PASSWORD_PROPIA}.</p>
     *
     * @param usuario        quien cambia su clave (solo se usa su id)
     * @param passwordActual la contraseña vigente, en texto
     * @param passwordNueva  la contraseña nueva, en texto; se guarda solo su hash
     * @return el usuario releído de la base, ya sin la marca de cambio obligatorio
     * @throws IllegalArgumentException si falta el usuario, la actual es incorrecta o la nueva no es válida
     */
    public Usuario cambiarPasswordPropia(Usuario usuario, String passwordActual,
                                         String passwordNueva) throws SQLException {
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

        PasswordPolicy.validar(passwordNueva, actual.getUsername());
        if (passwordNueva.equals(passwordActual))
            throw new IllegalArgumentException("La contraseña nueva debe ser distinta de la actual.");

        // updatePassword del DAO ya deja debe_cambiar_password en false.
        usuarioDAO.updatePassword(actual.getId(), PasswordUtils.hashear(passwordNueva));

        auditoriaService.registrarAccion(actual, AccionAuditoria.CAMBIO_PASSWORD_PROPIA,
            "usuarios", "Usuario: " + actual.getUsername());

        // Se devuelve el usuario ya actualizado para que el llamador siga con un objeto
        // consistente (debe_cambiar_password en false) y no reabra el diálogo.
        return usuarioDAO.findById(actual.getId());
    }
    
    /**
     * Resetea la contraseña de un usuario generando una temporal. El usuario debe cambiarla
     * al próximo login (queda marcado con debe_cambiar_password). Se audita como
     * {@code RESET_PASSWORD}.
     *
     * @param usuarioId id del usuario cuya clave se resetea
     * @param admin     quien realiza el reseteo
     * @return la contraseña temporal en texto. Es la única vez que se conoce: en la base
     *         queda solo el hash, así que el administrador debe entregársela a la persona
     * @throws SinPermisoException      si el administrador no tiene el permiso USUARIOS_GESTION
     * @throws IllegalArgumentException si el usuario no existe
     */
    public String resetearPassword(Integer usuarioId, Usuario admin) throws SQLException {
        exigirGestionUsuarios(admin, "resetear contraseñas");

        Usuario usuario = usuarioDAO.findById(usuarioId);
        if (usuario == null)
            throw new IllegalArgumentException("Usuario no encontrado.");
        
        // Generar contraseña temporal legible
        String temporal = PasswordUtils.generarTemporal();
        String hash = PasswordUtils.hashear(temporal);
        
        // Guardar hash y marcar para cambio obligatorio.
        //
        // OJO: no sirve setear los campos y llamar a usuarioDAO.save(): en modo UPDATE
        // save() deja password y debe_cambiar_password intactos a propósito, así que la
        // contraseña vieja seguiría funcionando.
        usuarioDAO.updatePassword(usuario.getId(), hash, true);
        
        auditoriaService.registrarAccion(admin, AccionAuditoria.RESET_PASSWORD,
            "usuarios", "Usuario: " + usuario.getUsername());

        // Devuelve la contraseña en texto para que el admin se la dé al usuario
        return temporal;
    }
    
    /**
     * Un usuario en uso no se desactiva: ni uno mismo (se quedaría afuera del sistema) ni quien
     * tiene la caja abierta (su turno quedaría sin poder cerrarse). Vale para el botón y la ficha.
     *
     * @throws IllegalStateException si es el propio usuario o tiene la caja abierta
     */
    private void validarQueSePuedaDesactivar(Integer id, Usuario usuarioActual) throws SQLException {
        if (usuarioActual != null && id.equals(usuarioActual.getId()))
            throw new IllegalStateException("No podés desactivar tu propio usuario.");
        CajaTurno turnoAbierto = cajaService.getTurnoActivo();
        if (turnoAbierto != null && turnoAbierto.getUsuario() != null
                && id.equals(turnoAbierto.getUsuario().getId()))
            throw new IllegalStateException(
                "No se puede desactivar: el usuario tiene la caja abierta. Debe cerrarla primero.");
    }

    /**
     * Activa o desactiva un usuario (baja lógica: no puede ingresar, pero se conserva su
     * historial de ventas y auditoría). Invalida su caché de permisos.
     *
     * @param activo {@code true} para habilitarlo, {@code false} para darlo de baja
     * @throws SinPermisoException si el usuario actual no tiene el permiso USUARIOS_GESTION
     */
    public void cambiarEstado(Integer id, boolean activo, Usuario usuarioActual) throws SQLException {
        exigirGestionUsuarios(usuarioActual, "activar o desactivar usuarios");
        if (!activo) validarQueSePuedaDesactivar(id, usuarioActual);
        usuarioDAO.cambiarEstado(id, activo);
        GestorDePermisos.instancia().olvidarPermisosDe(id);
        Usuario afectado = usuarioDAO.findById(id);
        auditoriaService.registrarAccion(usuarioActual,
            activo ? AccionAuditoria.ACTIVAR_USUARIO : AccionAuditoria.DESACTIVAR_USUARIO, "usuarios",
            afectado != null ? "Usuario: " + afectado.getUsername() : "UsuarioId: " + id);
    }
    
    /**
     * Elimina definitivamente un usuario. Reglas: nadie puede eliminarse a sí mismo (el
     * sistema quedaría sin quien lo administre) y no se elimina a quien tiene operaciones
     * registradas (ventas, compras, caja, stock, fiado o auditoría), porque se perdería quién hizo cada
     * operación; en ese caso corresponde desactivarlo con {@link #cambiarEstado}.
     * Se audita como {@code ELIMINAR_USUARIO}.
     *
     * @throws SinPermisoException   si el usuario actual no tiene el permiso USUARIOS_GESTION
     * @throws IllegalStateException si se intenta borrar a sí mismo o al usuario con historial
     */
    public void delete(Integer usuarioId, Usuario usuarioActual) throws SQLException {
        exigirGestionUsuarios(usuarioActual, "eliminar usuarios");
        // No puede eliminarse a sí mismo
        if (usuarioId.equals(usuarioActual.getId()))
            throw new IllegalStateException("No podés eliminar tu propio usuario.");
        
        // Un usuario con historial no se borra: se desactiva.
        if (usuarioDAO.tieneHistorial(usuarioId))
            throw new IllegalStateException(
                "No se puede eliminar: el usuario tiene operaciones registradas " +
                "(ventas, compras, caja, stock, fiado o auditoría). Desactivalo.");
        
        usuarioDAO.delete(usuarioId);
        GestorDePermisos.instancia().olvidarPermisosDe(usuarioId);
        
        auditoriaService.registrarAccion(usuarioActual, AccionAuditoria.ELIMINAR_USUARIO,
            "usuarios", "UsuarioId: " + usuarioId);
    }
    
    // --- Búsquedas ---
    /** Todos los usuarios, activos e inactivos. */
    public List<Usuario> findAll() throws SQLException {
        return usuarioDAO.findAll();
    }
    
    /** Búsqueda de usuarios por texto libre (la usa el buscador de la pantalla de Usuarios). */
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return usuarioDAO.findByFiltro(filtro);
    }
    
    /**
     * @return el usuario, o null si no existe ese id.
     */
    public Usuario findById(Integer id) throws SQLException {
        return usuarioDAO.findById(id);
    }
    
    /** Roles disponibles para asignar a un usuario (por ejemplo, para el combo de la pantalla). */
    public List<Rol> findAllRoles() throws SQLException {
        return usuarioDAO.findAllRoles();
    }

    /**
     * Indica si el usuario tiene un permiso (constantes de {@code Permisos}) según su rol.
     * Un usuario nulo (sin sesión) nunca tiene permisos. Es la consulta que usan todos los
     * services antes de una operación protegida; la respuesta sale de una caché breve.
     */
    public boolean tienePermiso(Usuario usuario, String permiso) {
        if (usuario == null) return false;
        return GestorDePermisos.instancia().tienePermiso(usuario, permiso);
    }


    /**
     * Corta la operación si el usuario no tiene el permiso. Es la primera línea de cada
     * operación protegida de los services: la regla "quién puede qué" se pide en un solo lugar.
     *
     * @param mensaje lo que ve el usuario, por ejemplo "No tiene permiso para anular ventas."
     * @throws SinPermisoException si no lo tiene
     */
    public void exigirPermiso(Usuario usuario, String permiso, String mensaje) {
        GestorDePermisos.instancia().exigir(usuario, permiso, mensaje);
    }

    /**
     * Deja en Logs que el usuario salió del sistema: con "Cerrar sesión", al cerrar KiosMar o al
     * cambiar de usuario desde la pantalla bloqueada. Así Logs muestra cuándo entró y cuándo salió.
     *
     * @param como cómo salió, por ejemplo "Cerró sesión" o "Cerró KiosMar"
     */
    public void registrarCierreSesion(Usuario usuario, String como) {
        if (usuario == null) return;
        auditoriaService.registrarAccion(usuario, AccionAuditoria.CIERRE_SESION, "usuarios",
            "Usuario: " + usuario.getUsername() + " | " + como);
    }

    /** Los datos del usuario que se muestran en Logs al editarlo (nunca la contraseña). */
    private static java.util.Map<String, String> datosParaAuditoria(Usuario u) {
        java.util.Map<String, String> d = new java.util.LinkedHashMap<>();
        d.put("Usuario", AuditoriaService.oVacio(u.getUsername()));
        d.put("Nombre", AuditoriaService.oVacio(u.getNombre()));
        d.put("Apellido", AuditoriaService.oVacio(u.getApellido()));
        d.put("Email", AuditoriaService.oVacio(u.getEmail()));
        d.put("Rol", u.getRol() == null ? "(sin rol)" : u.getRol().getNombre());
        d.put("Activo", u.isActivo() ? "Sí" : "No");
        return d;
    }
}
