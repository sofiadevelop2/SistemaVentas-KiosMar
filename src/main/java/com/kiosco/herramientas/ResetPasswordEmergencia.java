package com.kiosco.herramientas;

import com.kiosco.constants.AccionAuditoria;
import com.kiosco.util.PasswordUtils;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Usuario;
import com.kiosco.service.AuditoriaService;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DA una contraseña provisoria cuando nadie puede entrar a administrar usuarios (emergencia).
//
// Para emergencias: le da una contraseña provisoria a una cuenta cuando NADIE que pueda
// administrar usuarios puede entrar (el dueño se olvidó la suya, o quedó bloqueada).
// Ejemplo, en Windows desde la carpeta del sistema:
//   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.ResetPasswordEmergencia admin
//   → muestra la contraseña provisoria (por ejemplo K7XM3PQA) una sola vez.
//
// ¿Es seguro que exista? Sí: no se puede usar desde la pantalla del programa. Hace falta estar
// en la PC del kiosco y tener su configuración (~/.kiosco-sistema/.env, con la contraseña de la
// base): quien tiene eso ya tiene la base entera.
//
// Qué hace: contraseña provisoria (con la marca de "cambiarla al entrar"), saca el bloqueo y lo
// deja en Logs. NO reactiva un usuario dado de baja: eso lo decide el dueño desde Usuarios.
//
// Quién lo usa: se corre a mano desde la consola, solo en una emergencia (ver el ejemplo de arriba).
//
// PALABRAS QUE VAS A VER ACÁ
// - main(String[] args): por donde arranca un programa de consola. args = lo que se escribe después del nombre (ej. "admin" o "--hasta-ayer").
// - System.out.println: escribir un texto en la consola (la ventana negra).
// - System.exit(n): terminar el programa (0 = terminó bien; otro número = hubo un problema).
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - auditoriaService.registrar...: anotar la acción en Logs (quién hizo qué).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class ResetPasswordEmergencia {

    private ResetPasswordEmergencia() {}

    // Lo que devuelve: la contraseña provisoria en texto (la única vez que existe así; en la base
    // queda su huella) y si la cuenta sigue dada de baja (entonces igual no va a poder entrar).
    public static final class Resultado {
        public final String temporal;
        public final boolean cuentaInactiva;
        Resultado(String temporal, boolean cuentaInactiva) {
            this.temporal = temporal;
            this.cuentaInactiva = cuentaInactiva;
        }
    }

    // El reseteo (separado de main para poder probarlo con un test).
    // Ejemplo: resetear("admin", dao, auditoria) → Resultado("K7XM3PQA", false).
    // 1) El usuario tiene que existir (sin espacios y en minúscula, como en el login).
    // 2) Contraseña provisoria; se guarda su huella con la marca "cambiarla al entrar".
    // 3) Saca el bloqueo por intentos fallidos.
    // 4) Logs: RESET_PASSWORD_EMERGENCIA.
    public static Resultado resetear(String username, UsuarioDAO usuarioDAO, AuditoriaService auditoria)
            throws Exception {
        // 1) Validar el nombre y buscar la cuenta.
        if (username == null || username.trim().isEmpty())
            throw new IllegalArgumentException("Indicá el nombre de usuario.");
        Usuario usuario = usuarioDAO.findByUsername(username.trim().toLowerCase());
        if (usuario == null)
            throw new IllegalArgumentException("No existe el usuario '" + username.trim() + "'.");

        // 2) La temporal se hashea antes de guardar; "true" obliga a cambiarla al ingresar.
        String temporal = PasswordUtils.generarTemporal();
        usuarioDAO.updatePassword(usuario.getId(), PasswordUtils.hashear(temporal), true);
        // 3) Levanta el bloqueo por intentos fallidos (si lo había).
        usuarioDAO.limpiarIntentosFallidos(usuario.getId());
        // 4) Constancia: el reseteo queda registrado a nombre de la cuenta afectada.
        auditoria.registrarAccion(usuario, AccionAuditoria.RESET_PASSWORD_EMERGENCIA, "usuarios",
            "Usuario: " + usuario.getUsername() + " (reseteo por línea de comandos en el equipo)");
        return new Resultado(temporal, !usuario.isActivo());
    }

    // Lo que corre la consola. Recibe un solo dato (el usuario), hace el reseteo y muestra la
    // contraseña provisoria una vez. Si algo falla, dice por qué y termina con código 1.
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
            Resultado resultado = resetear(args[0], new UsuarioDAO(), new AuditoriaService());
            System.out.println();
            System.out.println("========================================================");
            System.out.println(" Contraseña de '" + args[0].trim() + "' restablecida.");
            System.out.println();
            System.out.println(" Contraseña temporal:  " + resultado.temporal);
            System.out.println();
            System.out.println(" Se muestra UNA sola vez. El sistema va a pedir cambiarla");
            System.out.println(" en el próximo ingreso. Se levantó el bloqueo de la cuenta.");
            if (resultado.cuentaInactiva)
                System.out.println(" OJO: la cuenta está DESACTIVADA; no podrá entrar hasta que se reactive en Usuarios.");
            System.out.println("========================================================");
        } catch (Exception e) {
            System.err.println("No se pudo restablecer: " + e.getMessage());
            System.exit(1);
        }
    }
}
