package com.kiosco.herramientas;

import com.kiosco.util.PasswordUtils;
import com.kiosco.dao.UsuarioDAO;
import com.kiosco.model.Usuario;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Herramienta de línea de comandos para habilitar la cuenta admin en una
 * instalación recién hecha desde database/schema.sql.
 *
 * POR QUÉ EXISTE: schema.sql no trae una contraseña inicial conocible. El hash que
 * incluye no corresponde a ninguna contraseña real, así que nadie puede loguearse como
 * admin hasta que se corra esta herramienta UNA vez.
 *
 * CUÁNDO CORRERLA: una sola vez, recién instalado el sistema en la máquina
 * del cliente, después de aplicar schema.sql y antes de entregarle el
 * sistema. Se niega a correr si la cuenta ya tiene una contraseña real
 * (ver comprobación más abajo), para no pisarla por accidente ni usarla como
 * forma de "resetear" el admin.
 *
 * CÓMO CORRERLA (desde la raíz del proyecto, con el .jar ya compilado):
 *   java -cp target/sistema-ventas-1.0.0-jar-with-dependencies.jar ^
 *        com.kiosco.herramientas.SetupAdminInicial
 *
 * Imprime la contraseña generada UNA sola vez por consola — no queda
 * guardada en ningún archivo. Copiarla y dársela a quien va a usar el
 * sistema; el login ya la va a obligar a cambiarla en el primer ingreso
 * (debe_cambiar_password queda en TRUE).
 *
 * Colabora con {@code UsuarioDAO} (lee la cuenta admin y le guarda el hash) y con
 * {@link PasswordUtils} (genera la contraseña temporal y calcula su hash BCrypt, un
 * algoritmo que convierte la contraseña en un texto del que no se puede recuperar el
 * original). Si algo falla informa el error y termina con código 1.
 */
public final class SetupAdminInicial {

    private SetupAdminInicial() {}

    // Mismo valor que el hash del placeholder (marcador de posición) en database/schema.sql. Si el hash
    // guardado no es exactamente este, la cuenta ya se configuró (o se cambió a
    // mano) y esta herramienta se niega a tocarla.
    private static final String HASH_PLACEHOLDER_SCHEMA =
        "$2a$10$Evt3hdWGPuekGHVAIVs33eMNoKq2hoMlMfxeH/298CFdHJlnwfs9e";

    /**
     * Punto de entrada de la consola; no recibe argumentos.
     * <ol>
     *   <li>Busca el usuario {@code admin}; si no existe, avisa que probablemente no se aplicó
     *       schema.sql.</li>
     *   <li>Si su hash no es el placeholder de schema.sql, se niega a tocarla.</li>
     *   <li>Genera una contraseña temporal, guarda su hash con la marca de "debe cambiarla" y
     *       la imprime una sola vez.</li>
     * </ol>
     */
    public static void main(String[] args) {
        // System.out usa la codificación por defecto del sistema operativo, que en Windows
        // puede no ser UTF-8 (depende de la página de códigos de la consola); sin esto, las
        // tildes y la ñ de los mensajes podrían verse como "?". Se fuerza UTF-8 para no
        // depender de que quien instale el sistema ejecute "chcp 65001" antes.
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
