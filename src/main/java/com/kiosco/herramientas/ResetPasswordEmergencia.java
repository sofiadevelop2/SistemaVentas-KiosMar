package com.kiosco.herramientas;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.util.PasswordUtils;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Recuperación de emergencia (herramienta de línea de comandos, es decir, un programa que
 * se ejecuta desde la consola y no tiene pantalla propia): devuelve el acceso a una cuenta cuando NADIE con permiso de
 * administrar usuarios puede entrar (el dueño olvidó su contraseña, está de viaje y el resto del
 * personal no tiene ese permiso, o la cuenta quedó bloqueada).
 *
 * POR QUÉ ES SEGURO QUE EXISTA: no es una puerta del sistema. Para correrla hace falta estar
 * en la computadora donde está instalado el sistema, con acceso a su carpeta de configuración
 * ({@code ~/.kiosco-sistema/.env}, donde están las credenciales de la base) — es decir, quien
 * ya tiene control de la máquina y de la base de datos. Nadie que sólo vea la pantalla de login
 * puede usarla.
 *
 * QUÉ HACE: genera una contraseña temporal (se muestra una sola vez), la deja como obligatoria
 * de cambiar en el próximo ingreso, levanta el bloqueo por intentos fallidos y deja registro en
 * la auditoría (RESET_PASSWORD_EMERGENCIA). NO reactiva usuarios desactivados: eso es una decisión
 * del dueño, desde la pantalla de Usuarios.
 *
 * Colabora con {@code UsuarioDAO} (busca la cuenta, guarda el nuevo hash y limpia los
 * intentos fallidos), {@link PasswordUtils} (genera y hashea la contraseña) y
 * {@code AuditoriaService} (deja la constancia).
 *
 * CÓMO: desde la carpeta del sistema, con el .jar compilado:
 *   java -cp target/sistema-ventas-1.0.0-jar-with-dependencies.jar ^
 *        com.kiosco.herramientas.ResetPasswordEmergencia nombre_de_usuario
 */
public final class ResetPasswordEmergencia {

    private ResetPasswordEmergencia() {}

    /**
     * Resultado del reseteo. {@code temporal} es la contraseña en texto plano (es la única vez
     * que existe así: en la base queda sólo su hash). {@code cuentaInactiva} avisa que la
     * cuenta sigue desactivada, para que quien ejecuta la herramienta sepa que igual no podrá
     * entrar hasta que se reactive.
     */
    public static final class Resultado {
        public final String temporal;
        public final boolean cuentaInactiva;
        Resultado(String temporal, boolean cuentaInactiva) {
            this.temporal = temporal;
            this.cuentaInactiva = cuentaInactiva;
        }
    }

    /**
     * Lógica del reseteo, separada de {@code main} y sin tocar la consola, para poder
     * probarla desde un test pasándole un DAO y un servicio de auditoría.
     * <p>
     * Pasos:
     * <ol>
     *   <li>Valida que se indicó un nombre de usuario y que existe (se normaliza con
     *       {@code trim} y minúsculas, igual que el login).</li>
     *   <li>Genera una contraseña temporal y guarda su hash BCrypt con la marca de
     *       "debe cambiarla" en true.</li>
     *   <li>Limpia el contador de intentos fallidos y el bloqueo de la cuenta.</li>
     *   <li>Registra la acción {@code RESET_PASSWORD_EMERGENCIA} en la auditoría.</li>
     * </ol>
     * No reactiva usuarios desactivados; sólo informa el estado en el resultado.
     *
     * @param username    nombre de la cuenta a recuperar
     * @param usuarioDAO  acceso a la tabla de usuarios
     * @param auditoria   servicio donde se deja registro del reseteo
     * @return la contraseña temporal y si la cuenta sigue inactiva
     * @throws IllegalArgumentException si el nombre está vacío o el usuario no existe
     * @throws Exception                si falla la base de datos al guardar
     */
    public static Resultado resetear(String username, UsuarioDAO usuarioDAO, AuditoriaService auditoria)
            throws Exception {
        // 1) Validar el nombre y buscar la cuenta.
        if (username == null || username.trim().isEmpty())
            throw new IllegalArgumentException("Indicá el nombre de usuario.");
        Usuario u = usuarioDAO.findByUsername(username.trim().toLowerCase());
        if (u == null)
            throw new IllegalArgumentException("No existe el usuario '" + username.trim() + "'.");

        // 2) La temporal se hashea antes de guardar; "true" obliga a cambiarla al ingresar.
        String temporal = PasswordUtils.generarTemporal();
        usuarioDAO.updatePassword(u.getId(), PasswordUtils.hashear(temporal), true);
        // 3) Levanta el bloqueo por intentos fallidos (si lo había).
        usuarioDAO.limpiarIntentosFallidos(u.getId());
        // 4) Constancia: el reseteo queda registrado a nombre de la cuenta afectada.
        auditoria.registrarAccion(u, AccionAuditoria.RESET_PASSWORD_EMERGENCIA, "usuarios",
            "Usuario: " + u.getUsername() + " (reseteo por línea de comandos en el equipo)");
        return new Resultado(temporal, !u.isActivo());
    }

    /**
     * Punto de entrada de la consola. Recibe exactamente un argumento (el nombre de usuario),
     * llama a {@link #resetear} con el DAO y la auditoría reales e imprime la contraseña
     * temporal una sola vez. Si algo falla informa el motivo y termina con código 1.
     */
    public static void main(String[] args) {
        // Se fuerza UTF-8 para que tildes y ñ se vean bien en consolas de Windows.
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        if (args.length != 1) {
            System.err.println("Uso: ResetPasswordEmergencia <nombre_de_usuario>");
            System.exit(1);
            return;
        }
        try {
            Resultado r = resetear(args[0], new UsuarioDAO(), new AuditoriaService());
            System.out.println();
            System.out.println("========================================================");
            System.out.println(" Contraseña de '" + args[0].trim() + "' restablecida.");
            System.out.println();
            System.out.println(" Contraseña temporal:  " + r.temporal);
            System.out.println();
            System.out.println(" Se muestra UNA sola vez. El sistema va a pedir cambiarla");
            System.out.println(" en el próximo ingreso. Se levantó el bloqueo de la cuenta.");
            if (r.cuentaInactiva)
                System.out.println(" OJO: la cuenta está DESACTIVADA; no podrá entrar hasta que se reactive en Usuarios.");
            System.out.println("========================================================");
        } catch (Exception e) {
            System.err.println("No se pudo restablecer: " + e.getMessage());
            System.exit(1);
        }
    }
}
