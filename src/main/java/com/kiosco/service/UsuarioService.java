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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MANEJA los usuarios: entrar, crear, editar, cambiar contraseña, dar de baja y permisos.
//
// Los usuarios del sistema (las personas que lo usan): entrar, crear, editar, cambiar la
// contraseña, dar de baja y consultar permisos.
// Ejemplo: autenticar("rocio", "mi perro toto") → devuelve a rocio si la contraseña es correcta.
//
// Reglas de seguridad:
// - La contraseña nunca se guarda: se guarda su huella BCrypt (ver PasswordUtils).
// - 5 contraseñas mal seguidas → la cuenta se bloquea 15 minutos (para frenar a quien prueba).
// - Al entrar, el mensaje de error no dice si el usuario existe ("Usuario o contraseña incorrectos").
// - Crear, editar, resetear y dar de baja piden el permiso USUARIOS_GESTION (solo el
//   administrador) y quedan en Logs. Lo único que no lo pide es cambiar la propia contraseña.
// - Cuando cambia algo de un usuario, se olvidan sus permisos guardados (caché), así el
//   cambio rige enseguida.
//
// Mapa del archivo:
// - autenticar (y sus ayudantes): entrar al sistema.
// - save / validarFormato / validarDuplicados / validarCambioDeRol: crear o editar.
// - cambiarPasswordPropia / resetearPassword: contraseñas.
// - cambiarEstado / delete: dar de baja o borrar.
// - findAll / findByFiltro / findById / findAllRoles: buscar.
// - tienePermiso / exigirPermiso: preguntar permisos (los usan todos los services).
// - registrarCierreSesion: dejar en Logs que alguien salió.
//
// Quién lo usa:
//   - pantallas: BloqueoInactividad, CambiarPasswordDialog, CuentasCorrientesFrame, DetalleVentaDialog y otras.
//   - herramientas de consola: CargarDatosDemo.
//   - otros services: BackupService, CategoriaService, ClienteService, CompraService y más.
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
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class UsuarioService {
    
    // Lee y escribe la tabla usuarios (y los roles).
    private final UsuarioDAO usuarioDAO;
    // Deja en Logs cada cambio.
    private final AuditoriaService auditoriaService;

    // Para la regla "no se da de baja ni se cambia el rol a quien tiene la caja abierta".
    private final CajaService cajaService;

    // Molde del nombre de usuario: de 3 a 20 letras, números o _. Ejemplo: "rocio_2".
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");

    // Después de 5 contraseñas mal seguidas, la cuenta se bloquea 15 minutos.
    // Se cuentan en la base (no en memoria), así reiniciar el programa no los borra.
    private static final int MAX_INTENTOS_FALLIDOS = 5;
    private static final int MINUTOS_BLOQUEO = 15;

    // Crea el service con sus ayudantes.
    public UsuarioService() {
        this.usuarioDAO = new UsuarioDAO();
        this.auditoriaService = new AuditoriaService();
        this.cajaService = new CajaService();
    }

    // ─── Entrar al sistema ───
    // Entrar al sistema: revisa el usuario y la contraseña.
    // Ejemplo: autenticar("Rocio ", "mi perro toto") → rocio (no importan mayúsculas ni espacios
    // en el usuario).
    // 1) Busca el usuario. Si no existe o está dado de baja: "Usuario o contraseña incorrectos",
    //    y tarda lo mismo que con uno real (si no, midiendo el tiempo se sabría qué usuarios existen).
    // 2) Si está bloqueado, no deja ni probar la contraseña.
    // 3) Lo guardado tiene que ser una huella BCrypt; si no, hay que restablecer la contraseña.
    // 4) Revisa la contraseña. Si está mal, suma un intento (y al 5.º, bloquea).
    // 5) Si está bien: borra los intentos, lo deja en Logs y, si la huella es vieja, la rehace.
    public Usuario autenticar(String username, String passwordIngresado) throws SQLException {
        if (username == null || username.trim().isEmpty())
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        
        // 1) Buscar el usuario.
        Usuario usuario = usuarioDAO.findByUsername(username.trim().toLowerCase());
        
        if (usuario == null) {
            // Se gasta el mismo tiempo que con un usuario real (ver PasswordUtils).
            PasswordUtils.gastarTiempoDeVerificacion(passwordIngresado);
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        }

        // Dado de baja: el mismo mensaje (decir "está inactivo" confirmaría que existe).
        if (!usuario.isActivo()) {
            PasswordUtils.gastarTiempoDeVerificacion(passwordIngresado);
            throw new IllegalArgumentException("Usuario o contraseña incorrectos.");
        }

        // 2) ¿Bloqueado?
        exigirQueNoEsteBloqueado(usuario);

        // 3) ¿Es una huella BCrypt? (empieza con "$2"; hay variantes $2a$, $2b$, $2y$).
        String hashAlmacenado = usuario.getPasswordHash();

        if (!PasswordUtils.esHashBCrypt(hashAlmacenado))
            throw new IllegalStateException(
                "La contraseña de este usuario debe restablecerse. " +
                "Pedile a un administrador que te asigne una nueva.");

        // 4) La contraseña.
        verificarContrasenia(usuario, passwordIngresado, hashAlmacenado);

        // 5) Bien: intentos a cero, Logs y huella nueva si hace falta.
        usuarioDAO.limpiarIntentosFallidos(usuario.getId());
        auditoriaService.registrarAccion(usuario, AccionAuditoria.INICIO_SESION, "usuarios", "Usuario: " + usuario.getUsername());

        actualizarHashSiEsViejo(usuario, passwordIngresado, hashAlmacenado);
        return usuario;
    }

    // Si la cuenta sigue bloqueada, no deja entrar: "Volvé a intentar en 12 minuto(s)."
    // Si el bloqueo ya pasó, lo borra.
    // Se revisa ANTES de la contraseña: ni la correcta desbloquea antes de tiempo (si no, alguien
    // podría usar eso para saber si acertó).
    private void exigirQueNoEsteBloqueado(Usuario usuario) throws SQLException {
        // ¿Tiene bloqueo?
        if (usuario.getBloqueadoHasta() != null) {
            if (java.time.LocalDateTime.now().isBefore(usuario.getBloqueadoHasta())) {
                long minutosRestantes = java.time.Duration.between(
                        java.time.LocalDateTime.now(), usuario.getBloqueadoHasta()).toMinutes() + 1;
                throw new IllegalStateException(
                    "Cuenta bloqueada por demasiados intentos fallidos. " +
                    "Volvé a intentar en " + minutosRestantes + " minuto(s).");
            }
            // Ya pasó: se borra el bloqueo.
            usuarioDAO.limpiarIntentosFallidos(usuario.getId());
            usuario.setBloqueadoHasta(null);
            usuario.setIntentosFallidos(0);
        }
    }

    // Compara la contraseña con la huella guardada.
    // Si está mal: suma un intento. Si con este llegó a 5, bloquea la cuenta y lo deja en Logs
    // (solo el bloqueo, no cada intento): así el administrador se entera de que alguien estuvo
    // probando contraseñas.
    private void verificarContrasenia(Usuario usuario, String passwordIngresado, String hashAlmacenado)
            throws SQLException {
        // Mal: suma un intento; devuelve hasta cuándo queda bloqueada si llegó a 5 (si no, null).
        if (!PasswordUtils.verificar(passwordIngresado, hashAlmacenado)) {
            java.time.LocalDateTime bloqueoAplicado =
                usuarioDAO.registrarIntentoFallido(usuario.getId(), MAX_INTENTOS_FALLIDOS, MINUTOS_BLOQUEO);
            if (bloqueoAplicado != null) {
                // Llegó a 5: bloqueada, y a Logs.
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

    // Si la huella se hizo con un costo menor al actual, la rehace (ahora que se sabe la contraseña).
    // Si falla, no pasa nada: la huella vieja sigue sirviendo. Se mantiene la marca de "debe
    // cambiar la contraseña".
    private void actualizarHashSiEsViejo(Usuario usuario, String passwordIngresado, String hashAlmacenado) {
        // ¿Huella vieja?
        if (PasswordUtils.necesitaRehash(hashAlmacenado)) {
            try {
                usuarioDAO.updatePassword(usuario.getId(), PasswordUtils.hashear(passwordIngresado),
                    usuario.isDebeCambiarPassword());
            } catch (Exception ignorada) {
                // mejor esfuerzo: si falla, el ingreso sigue igual
            }
        }
    }
    
    // Si no tiene USUARIOS_GESTION (solo el administrador), corta con un error.
    // Las búsquedas no lo piden: las usa la pantalla para listar, y autenticar busca sin que
    // haya nadie adentro todavía.
    private void exigirGestionUsuarios(Usuario usuarioActual, String accion) {
        exigirPermiso(usuarioActual, Permisos.USUARIOS_GESTION, "No tiene permiso para " + accion + ".");
    }

    // ─── Validaciones ───
    // Revisa los campos (sin ir a la base). Si algo está mal, lanza un error con el motivo.
    // Ejemplo: usuario "ro" → "El usuario solo puede contener letras, números y guión bajo (_), entre 3 y 20 caracteres."
    // 1) Usuario obligatorio y con la forma correcta.
    // 2) Nombre, apellido y rol obligatorios.
    // 3) Largos de la base (100) y email válido si se cargó.
    // 4) Si se escribió una contraseña, que cumpla las reglas (PasswordPolicy).
    private void validarFormato(Usuario usuario, String passwordNuevo) {
        // 1) Usuario.
        if (usuario.getUsername() == null || usuario.getUsername().isEmpty())
            throw new IllegalArgumentException("El nombre de usuario es obligatorio.");
        
        if (!USERNAME_PATTERN.matcher(usuario.getUsername()).matches())
            throw new IllegalArgumentException(
                "El usuario solo puede contener letras, números y guión bajo (_), " +
                "entre 3 y 20 caracteres.");
        
        // 2) Nombre, apellido y rol.
        if (usuario.getNombre() == null || usuario.getNombre().trim().isEmpty())
            throw new IllegalArgumentException("El nombre es obligatorio.");
        
        if (usuario.getApellido() == null || usuario.getApellido().trim().isEmpty())
            throw new IllegalArgumentException("El apellido es obligatorio.");
        
        if (usuario.getRol() == null || usuario.getRol().getId() == null)
            throw new IllegalArgumentException("Debe seleccionar un rol.");

        // 3) Largos y email.
        ValidationUtils.validarLongitudMaxima(usuario.getNombre(), "Nombre", 100);
        ValidationUtils.validarLongitudMaxima(usuario.getApellido(), "Apellido", 100);
        ValidationUtils.validarLongitudMaxima(usuario.getEmail(), "Email", 100);
        
        if (usuario.getEmail() != null && !usuario.getEmail().isEmpty())
            ValidationUtils.validarEmail(usuario.getEmail(), "Email");
        
        // 4) Contraseña, si se escribió.
        if (passwordNuevo != null && !passwordNuevo.isEmpty()) {
            PasswordPolicy.validar(passwordNuevo, usuario.getUsername());
        }
    }
    
    // Que no haya otro usuario con el mismo nombre de usuario ni el mismo email (si tiene).
    // Al editar no se cuenta a sí mismo.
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
    
    // ─── Crear y editar ───
    // Crea (si no tiene id) o edita (si tiene id) un usuario.
    // Ejemplo: save(lucía con rol VENDEDOR, "contraseña inicial", admin) → nueva usuaria, que tendrá
    // que cambiar la contraseña la primera vez que entre.
    // 1) Permiso USUARIOS_GESTION.
    // 2) Usuario y email en minúscula y sin espacios ("Juan" y "juan" son el mismo).
    // 3) Revisa los campos.
    // 4) Reglas del rol: nadie cambia su propio rol, ni el de quien tiene la caja abierta.
    // 5) Que no se repita.
    // 6) Si se destildó "Activo", mismas reglas que dar de baja.
    // 7) Contraseña: nuevo → obligatoria; editar sin escribir una → queda la que tenía.
    // 8) Guarda, olvida sus permisos guardados (así rige enseguida) y deja en Logs lo que cambió
    //    (nunca la contraseña). Si cambió el rol, además "Cambió el rol".
    public Usuario save(Usuario usuario, String passwordNuevo, Usuario usuarioActual) throws SQLException {
        // 1) Permiso.
        exigirGestionUsuarios(usuarioActual, "crear o editar usuarios");
        // 2) Minúscula y sin espacios.
        usuario.setUsername(usuario.getUsername().trim().toLowerCase());
        if (usuario.getEmail() != null)
            usuario.setEmail(usuario.getEmail().trim().toLowerCase());
        
        // 3) Campos.
        validarFormato(usuario, passwordNuevo);
        
        // 4) Reglas del rol (solo al editar).
        boolean cambiandoRol = validarCambioDeRol(usuario, usuarioActual);

        // 5) Sin repetir.
        validarDuplicados(usuario);

        // 6) ¿Se destildó "Activo"? Es dar de baja.
        if (usuario.getId() != null && !usuario.isActivo()) {
            Usuario enBase = usuarioDAO.findById(usuario.getId());
            if (enBase != null && enBase.isActivo()) validarQueSePuedaDesactivar(usuario.getId(), usuarioActual);
        }
        
        // 7) Contraseña (solo su huella).
        boolean esNuevo = usuario.getId() == null;
        asignarHashDeContrasenia(usuario, passwordNuevo, esNuevo);

        // 8) Datos de antes, guardar, olvidar permisos y Logs.
        java.util.Map<String, String> antes = esNuevo ? null : datosParaAuditoria(usuarioDAO.findById(usuario.getId()));
        usuarioDAO.save(usuario);

        // Olvidar sus permisos guardados: el cambio rige ya.
        GestorDePermisos.instancia().olvidarPermisosDe(usuario.getId());

        auditoriaService.registrarAccion(usuarioActual,
            esNuevo ? AccionAuditoria.CREAR_USUARIO : AccionAuditoria.EDITAR_USUARIO,
            "usuarios", AuditoriaService.detalleConCambios(
                "Usuario: " + usuario.getUsername(), antes, datosParaAuditoria(usuario)));

        // Si cambió el rol, otra línea en Logs.
        if (cambiandoRol) {
            auditoriaService.registrarAccion(usuarioActual, AccionAuditoria.CAMBIO_ROL,
                "usuarios", "Usuario " + usuario.getUsername() + " cambió de rol.");
        }

        return usuario;
    }

    // Al editar: revisa si cambia el rol y si se puede.
    // Ejemplo: el admin se quiere poner VENDEDOR a sí mismo → "No podés cambiar tu propio rol."
    // 1) Nadie cambia su propio rol (lo tiene que hacer otro administrador).
    // 2) Si cambia, no puede tener la caja abierta (primero la cierra).
    // Devuelve true si el rol cambió (para dejarlo en Logs).
    private boolean validarCambioDeRol(Usuario usuario, Usuario usuarioActual) throws SQLException {
        boolean cambiandoRol = false;
        
        if (usuario.getId() != null) {
            // 1) ¿Su propio rol?
            if (usuario.getId().equals(usuarioActual.getId())) {
                Usuario original = usuarioDAO.findById(usuario.getId());
                if (original != null && 
                    !original.getRol().getId().equals(usuario.getRol().getId())) {
                    throw new IllegalStateException("No podés cambiar tu propio rol.");
                }
            }
            
            // 2) ¿Cambia el rol? Entonces no puede tener la caja abierta.
            Usuario original = usuarioDAO.findById(usuario.getId());
            if (original != null && 
                !original.getRol().getId().equals(usuario.getRol().getId())) {
                cambiandoRol = true;
                
                // ¿Tiene la caja abierta?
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

    // Pone la huella de la contraseña.
    // 1) Usuario nuevo: contraseña obligatoria, y tendrá que cambiarla al entrar (así después solo
    //    la conoce él, no el administrador que la eligió).
    // 2) Editar con contraseña nueva: la nueva.
    // 3) Editar sin contraseña nueva: queda la que tenía.
    private void asignarHashDeContrasenia(Usuario usuario, String passwordNuevo, boolean esNuevo)
            throws SQLException {
        if (esNuevo) {
            // 1) Nuevo: obligatoria.
            if (passwordNuevo == null || passwordNuevo.isEmpty())
                throw new IllegalArgumentException(
                    "La contraseña es obligatoria para usuarios nuevos.");
            usuario.setPasswordHash(PasswordUtils.hashear(passwordNuevo));
            // La cambia en su primer ingreso.
            usuario.setDebeCambiarPassword(true);
            
        } else if (passwordNuevo != null && !passwordNuevo.isEmpty()) {
            // 2) Editar con contraseña nueva.
            usuario.setPasswordHash(PasswordUtils.hashear(passwordNuevo));
            usuario.setDebeCambiarPassword(false);
        } else {
            // 3) Sin contraseña nueva: la de antes.
            Usuario original = usuarioDAO.findById(usuario.getId());
            if (original != null) {
                usuario.setPasswordHash(original.getPasswordHash());
                usuario.setDebeCambiarPassword(original.isDebeCambiarPassword());
            }
        }
    }

    // Cambiar la propia contraseña. No pide USUARIOS_GESTION: lo que autoriza es saber la actual.
    // (Si lo pidiera, una vendedora obligada a cambiar su contraseña provisoria quedaría trabada.)
    // Ejemplo: cambiarPasswordPropia(rocio, "K7XM3PQA", "mi perro toto") → listo; ya no se le pide cambiarla.
    // 1) Vuelve a leer al usuario de la base (el de la sesión puede tener la huella vieja).
    // 2) La actual es obligatoria y tiene que ser correcta.
    // 3) La nueva cumple las reglas y es distinta de la actual.
    // 4) Guarda la huella nueva (y saca la marca de "debe cambiarla") y lo deja en Logs.
    // Devuelve el usuario leído de nuevo, ya sin la marca.
    public Usuario cambiarPasswordPropia(Usuario usuario, String passwordActual,
                                         String passwordNueva) throws SQLException {
        if (usuario == null || usuario.getId() == null)
            throw new IllegalArgumentException("No hay usuario para cambiar la contraseña.");

        // 1) Leer de nuevo.
        Usuario actual = usuarioDAO.findById(usuario.getId());
        if (actual == null)
            throw new IllegalArgumentException("Usuario no encontrado.");

        // 2) La actual.
        if (passwordActual == null || passwordActual.isEmpty())
            throw new IllegalArgumentException("Ingresá tu contraseña actual.");
        if (!PasswordUtils.verificar(passwordActual, actual.getPasswordHash()))
            throw new IllegalArgumentException("La contraseña actual no es correcta.");

        // 3) La nueva.
        PasswordPolicy.validar(passwordNueva, actual.getUsername());
        if (passwordNueva.equals(passwordActual))
            throw new IllegalArgumentException("La contraseña nueva debe ser distinta de la actual.");

        // 4) Guardar (ya saca la marca) y Logs.
        usuarioDAO.updatePassword(actual.getId(), PasswordUtils.hashear(passwordNueva));

        auditoriaService.registrarAccion(actual, AccionAuditoria.CAMBIO_PASSWORD_PROPIA,
            "usuarios", "Usuario: " + actual.getUsername());

        // Se devuelve leído de nuevo, así la pantalla no vuelve a pedir el cambio.
        return usuarioDAO.findById(actual.getId());
    }
    
    // El administrador le da una contraseña provisoria a alguien que se olvidó la suya.
    // Ejemplo: resetearPassword(lucía, admin) → "K7XM3PQA". Lucía entra con esa y tiene que cambiarla.
    // Es la única vez que se ve en texto (en la base queda solo la huella): el administrador se la
    // tiene que dar a la persona.
    // 1) Permiso USUARIOS_GESTION, y que el usuario exista.
    // 2) Genera la provisoria.
    // 3) Guarda su huella con la marca de "debe cambiarla". (No sirve save(): al editar no toca la
    //    contraseña, y la vieja seguiría andando.)
    // 4) Logs y devuelve la provisoria.
    public String resetearPassword(Integer usuarioId, Usuario admin) throws SQLException {
        // 1) Permiso y usuario.
        exigirGestionUsuarios(admin, "resetear contraseñas");

        Usuario usuario = usuarioDAO.findById(usuarioId);
        if (usuario == null)
            throw new IllegalArgumentException("Usuario no encontrado.");
        
        // 2) La provisoria.
        String temporal = PasswordUtils.generarTemporal();
        String hash = PasswordUtils.hashear(temporal);
        
        // 3) Guardar con la marca de "debe cambiarla".
        usuarioDAO.updatePassword(usuario.getId(), hash, true);
        
        // 4) Logs.
        auditoriaService.registrarAccion(admin, AccionAuditoria.RESET_PASSWORD,
            "usuarios", "Usuario: " + usuario.getUsername());

        // Se devuelve para que el administrador se la dé.
        return temporal;
    }
    
    // Un usuario en uso no se da de baja.
    // 1) Uno mismo no (se quedaría afuera del sistema).
    // 2) Quien tiene la caja abierta tampoco (nadie podría cerrar su turno).
    private void validarQueSePuedaDesactivar(Integer id, Usuario usuarioActual) throws SQLException {
        // 1) ¿Uno mismo?
        if (usuarioActual != null && id.equals(usuarioActual.getId()))
            throw new IllegalStateException("No podés desactivar tu propio usuario.");
        // 2) ¿Caja abierta?
        CajaTurno turnoAbierto = cajaService.getTurnoActivo();
        if (turnoAbierto != null && turnoAbierto.getUsuario() != null
                && id.equals(turnoAbierto.getUsuario().getId()))
            throw new IllegalStateException(
                "No se puede desactivar: el usuario tiene la caja abierta. Debe cerrarla primero.");
    }

    // Activa (activo = true) o da de baja (false) a un usuario. Dado de baja no puede entrar, pero
    // se guardan sus ventas y su historia en Logs.
    // 1) Permiso USUARIOS_GESTION. Para dar de baja: ni uno mismo ni quien tiene la caja abierta.
    // 2) Cambia, olvida sus permisos guardados y lo deja en Logs.
    public void cambiarEstado(Integer id, boolean activo, Usuario usuarioActual) throws SQLException {
        // 1) Permiso y reglas.
        exigirGestionUsuarios(usuarioActual, "activar o desactivar usuarios");
        if (!activo) validarQueSePuedaDesactivar(id, usuarioActual);
        // 2) Cambiar, olvidar permisos y Logs.
        usuarioDAO.cambiarEstado(id, activo);
        GestorDePermisos.instancia().olvidarPermisosDe(id);
        Usuario afectado = usuarioDAO.findById(id);
        auditoriaService.registrarAccion(usuarioActual,
            activo ? AccionAuditoria.ACTIVAR_USUARIO : AccionAuditoria.DESACTIVAR_USUARIO, "usuarios",
            afectado != null ? "Usuario: " + afectado.getUsername() : "UsuarioId: " + id);
    }
    
    // Borra un usuario de la base, sin vuelta atrás.
    // 1) Permiso USUARIOS_GESTION.
    // 2) Nadie se borra a sí mismo.
    // 3) Si hizo algo (ventas, compras, caja, stock, fiado o Logs), no se borra: se perdería quién
    //    hizo cada cosa. En ese caso, darlo de baja.
    // 4) Borra, olvida sus permisos y lo deja en Logs.
    public void delete(Integer usuarioId, Usuario usuarioActual) throws SQLException {
        // 1) Permiso.
        exigirGestionUsuarios(usuarioActual, "eliminar usuarios");
        // 2) ¿Uno mismo?
        if (usuarioId.equals(usuarioActual.getId()))
            throw new IllegalStateException("No podés eliminar tu propio usuario.");
        
        // 3) ¿Hizo algo?
        if (usuarioDAO.tieneHistorial(usuarioId))
            throw new IllegalStateException(
                "No se puede eliminar: el usuario tiene operaciones registradas " +
                "(ventas, compras, caja, stock, fiado o auditoría). Desactivalo.");
        
        // 4) Borrar, olvidar permisos y Logs.
        usuarioDAO.delete(usuarioId);
        GestorDePermisos.instancia().olvidarPermisosDe(usuarioId);
        
        auditoriaService.registrarAccion(usuarioActual, AccionAuditoria.ELIMINAR_USUARIO,
            "usuarios", "UsuarioId: " + usuarioId);
    }
    
    // ─── Buscar y permisos ───
    // Todos los usuarios, activos e inactivos.
    public List<Usuario> findAll() throws SQLException {
        return usuarioDAO.findAll();
    }
    
    // Busca usuarios por texto (el buscador de la pantalla Usuarios). Ejemplo: "ro" → [rocio].
    public List<Usuario> findByFiltro(String filtro) throws SQLException {
        return usuarioDAO.findByFiltro(filtro);
    }
    
    // El usuario con ese id, o null si no existe.
    public Usuario findById(Integer id) throws SQLException {
        return usuarioDAO.findById(id);
    }
    
    // Los roles que se pueden asignar (para la lista de la pantalla). Ejemplo: [ADMINISTRADOR, VENDEDOR].
    public List<Rol> findAllRoles() throws SQLException {
        return usuarioDAO.findAllRoles();
    }

    // ¿El usuario tiene este permiso según su rol? Sin usuario → false.
    // Ejemplo: tienePermiso(rocio, Permisos.VENTAS_ANULAR) → false.
    public boolean tienePermiso(Usuario usuario, String permiso) {
        if (usuario == null) return false;
        return GestorDePermisos.instancia().tienePermiso(usuario, permiso);
    }


    // Si el usuario no tiene el permiso, corta con un error (y queda en Logs como intento sin permiso).
    // Es la primera línea de cada operación protegida.
    // Ejemplo: exigirPermiso(rocio, Permisos.VENTAS_ANULAR, "No tiene permiso para anular ventas.").
    public void exigirPermiso(Usuario usuario, String permiso, String mensaje) {
        GestorDePermisos.instancia().exigir(usuario, permiso, mensaje);
    }

    // Deja en Logs que alguien salió: con "Cerrar sesión", al cerrar KiosMar o al cambiar de usuario
    // desde la pantalla bloqueada. Ejemplo: registrarCierreSesion(rocio, "Cerró sesión").
    public void registrarCierreSesion(Usuario usuario, String como) {
        if (usuario == null) return;
        auditoriaService.registrarAccion(usuario, AccionAuditoria.CIERRE_SESION, "usuarios",
            "Usuario: " + usuario.getUsername() + " | " + como);
    }

    // Los datos del usuario que se comparan en Logs al editarlo (nunca la contraseña).
    // Ejemplo: {Usuario: rocio, Nombre: Rocío, Apellido: Gómez, Email: , Rol: VENDEDOR, Activo: Sí}.
    private static java.util.Map<String, String> datosParaAuditoria(Usuario usuario) {
        java.util.Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("Usuario", AuditoriaService.oVacio(usuario.getUsername()));
        datos.put("Nombre", AuditoriaService.oVacio(usuario.getNombre()));
        datos.put("Apellido", AuditoriaService.oVacio(usuario.getApellido()));
        datos.put("Email", AuditoriaService.oVacio(usuario.getEmail()));
        datos.put("Rol", usuario.getRol() == null ? "(sin rol)" : usuario.getRol().getNombre());
        datos.put("Activo", usuario.isActivo() ? "Sí" : "No");
        return datos;
    }
}
