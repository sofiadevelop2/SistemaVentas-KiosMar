package com.kiosco.herramientas;

import com.kiosco.util.PasswordUtils;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Usuario;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Prepara la cuenta "admin" en una instalación nueva.
// schema.sql trae a admin con una huella que no corresponde a ninguna contraseña: nadie puede
// entrar como admin hasta correr esto UNA vez.
// Ejemplo, en Windows desde la carpeta del proyecto:
//   java -cp target\sistema-ventas-1.0.0-jar-with-dependencies.jar com.kiosco.herramientas.SetupAdminInicial
//   → muestra la contraseña (por ejemplo K7XM3PQA) una sola vez; al entrar hay que cambiarla.
// Cuándo: una sola vez, recién instalado, después de cargar schema.sql.
// Si admin ya tiene una contraseña real, no hace nada (no sirve para "resetear" al admin: para
// eso está ResetPasswordEmergencia).
//
// Quién lo usa: se corre a mano UNA vez, después de instalar (ver README, "Puesta en marcha").
//
// PALABRAS QUE VAS A VER ACÁ
// - main(String[] args): por donde arranca un programa de consola. args = lo que se escribe después del nombre (ej. "admin" o "--hasta-ayer").
// - System.out.println: escribir un texto en la consola (la ventana negra).
// - System.exit(n): terminar el programa (0 = terminó bien; otro número = hubo un problema).
// - null: "nada" (no hay valor).
// - XDAO: la clase que lee y guarda esa tabla en la base (el service le pide los datos).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class SetupAdminInicial {

    private SetupAdminInicial() {}

    // La huella "de mentira" que trae schema.sql. Si la guardada no es exactamente esta, la cuenta
    // ya se configuró y no se toca.
    private static final String HASH_PLACEHOLDER_SCHEMA =
        "$2a$10$Evt3hdWGPuekGHVAIVs33eMNoKq2hoMlMfxeH/298CFdHJlnwfs9e";

    // Lo que corre la consola (sin datos).
    // 1) Busca a admin; si no está, seguramente no se cargó schema.sql.
    // 2) Si su huella no es la de schema.sql, no la toca.
    // 3) Genera una contraseña provisoria, guarda su huella con la marca "cambiarla al entrar" y la
    //    muestra una vez.
    public static void main(String[] args) {
        // UTF-8 para que las tildes y la ñ se vean bien en la consola de Windows.
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));

        UsuarioDAO usuarioDAO = new UsuarioDAO();
        try {
            Usuario admin = usuarioDAO.findByUsername("admin");
            if (admin == null) {
                System.err.println("No se encontró el usuario 'admin'. ¿Se aplicó database/schema.sql?");
                System.exit(1);
                return;
            }

            if (!HASH_PLACEHOLDER_SCHEMA.equals(admin.getPasswordHash())) {
                System.err.println(
                    "La cuenta admin ya tiene una contraseña puesta (no es el placeholder de " +
                    "instalación de schema.sql). No se tocó nada — esta herramienta es solo " +
                    "para la primera vez. Si necesitás resetearla, usá la pantalla de Usuarios " +
                    "estando logueada con otra cuenta de administrador.");
                System.exit(1);
                return;
            }

            String temporal = PasswordUtils.generarTemporal();
            String hash = PasswordUtils.hashear(temporal);
            usuarioDAO.updatePassword(admin.getId(), hash, true); // debe_cambiar_password queda en TRUE

            System.out.println();
            System.out.println("========================================================");
            System.out.println(" Cuenta admin habilitada.");
            System.out.println();
            System.out.println(" Usuario:     admin");
            System.out.println(" Contraseña:  " + temporal);
            System.out.println();
            System.out.println(" Esta contraseña se muestra UNA sola vez y no queda guardada");
            System.out.println(" en ningún archivo. El sistema va a pedir cambiarla en el");
            System.out.println(" primer ingreso.");
            System.out.println("========================================================");
        } catch (Exception e) {
            System.err.println("Error al habilitar la cuenta admin: " + e.getMessage());
            System.exit(1);
        }
    }
}
