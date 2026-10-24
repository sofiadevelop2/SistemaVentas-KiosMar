package com.kiosco.util;

import java.security.SecureRandom;
import org.mindrot.jbcrypt.BCrypt;

/**
 * Utilidades para el manejo seguro de contraseñas usando BCrypt (algoritmo de hash
 * lento y con sal, pensado para guardar contraseñas).
 * <p>
 * Un hash es una huella de la contraseña que no se puede volver a convertir en el texto
 * original: en la base de datos nunca se guarda la contraseña, sólo su hash. Para
 * comprobar un ingreso se calcula el hash de lo tipeado y se lo compara con el guardado.
 * <p>
 * La sal (salt) es un dato aleatorio que se mezcla con la contraseña antes de calcular el
 * hash, para que dos usuarios con la misma contraseña no tengan el mismo hash. BCrypt
 * genera la sal y la guarda dentro del propio hash resultante, por lo que no hace falta
 * almacenarla por separado.
 * <p>
 * Colaboran con esta clase {@code UsuarioService} (login y cambio de contraseña),
 * {@link com.kiosco.herramientas.SetupAdminInicial} y {@link com.kiosco.herramientas.ResetPasswordEmergencia}.
 */
public final class PasswordUtils {

    /**
     * Costo de BCrypt (2^COSTO rondas). Con 12, calcular un hash es unas 4 veces más lento
     * que con el valor por defecto (10): imperceptible para quien inicia sesión (~0,3 s) pero
     * encarece lo mismo un ataque de fuerza bruta contra un hash robado.
     * Los hashes con costo menor siguen validando y se recalculan solos en el próximo
     * ingreso correcto (ver {@link #necesitaRehash}).
     */
    public static final int COSTO = 12;

    private PasswordUtils() {
        // Clase de utilidades: no se instancia
    }

    /**
     * Hash de una contraseña que nadie tiene, para gastar el mismo tiempo cuando el usuario no existe.
     * Está en una clase interna para que se calcule recién la primera vez que se necesita
     * (calcular un hash de costo 12 tarda unos décimos de segundo) y no al cargar la clase.
     */
    private static final class Senuelo {
        static final String HASH = BCrypt.hashpw("senuelo-sin-dueno", BCrypt.gensalt(COSTO));
    }

    /**
     * Verifica contra un hash señuelo y descarta el resultado. Se llama cuando el usuario no
     * existe (o está inactivo) para que la respuesta tarde lo mismo que con un usuario real:
     * si no, la diferencia de tiempo delata qué nombres de usuario existen.
     *
     * @param passwordPlano lo que tipeó la persona; si es null no se hace nada
     */
    public static void gastarTiempoDeVerificacion(String passwordPlano) {
        if (passwordPlano != null) BCrypt.checkpw(passwordPlano, Senuelo.HASH);
    }

    /**
     * Indica si el hash es BCrypt de un costo menor al vigente ({@link #COSTO}) y por lo tanto
     * hay que recalcularlo en el próximo ingreso correcto, que es cuando se conoce la
     * contraseña en texto plano.
     * <p>
     * El costo está escrito en el propio hash: un hash BCrypt tiene la forma
     * {@code $2a$12$...}, y los caracteres 4 y 5 son el costo. Devuelve false si el texto no
     * es BCrypt, es demasiado corto o el costo no es un número.
     */
    public static boolean necesitaRehash(String hash) {
        if (!esHashBCrypt(hash) || hash.length() < 7 || hash.charAt(3) != '$') return false;
        try {
            return Integer.parseInt(hash.substring(4, 6)) < COSTO;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Genera un hash BCrypt a partir de una contraseña en texto plano.
     * Cada llamada produce un resultado distinto, porque la sal es aleatoria; por eso el
     * resultado se compara siempre con {@link #verificar} y nunca con {@code equals}.
     *
     * @param passwordPlano La contraseña en texto plano
     * @return El hash BCrypt de la contraseña (con la sal y el costo incluidos)
     * @throws IllegalArgumentException si la contraseña es null o vacía
     */
    public static String hashear(String passwordPlano) {
        if (passwordPlano == null || passwordPlano.isEmpty()) {
            throw new IllegalArgumentException("La contraseña no puede ser null o vacía");
        }
        return BCrypt.hashpw(passwordPlano, BCrypt.gensalt(COSTO));
    }

    /**
     * Verifica si una contraseña en texto plano coincide con un hash guardado.
     * Toma la sal y el costo del propio hash guardado, vuelve a calcular y compara.
     *
     * @param passwordPlano La contraseña en texto plano ingresada por el usuario
     * @param hashGuardado El hash BCrypt almacenado en la base de datos
     * @return true si coinciden; false si no coinciden o si alguno de los dos es null
     */
    public static boolean verificar(String passwordPlano, String hashGuardado) {
        if (passwordPlano == null || hashGuardado == null) return false;
        return BCrypt.checkpw(passwordPlano, hashGuardado);
    }

    /**
     * Verifica si un hash está en formato BCrypt (comienza con $2).
     * Sirve para distinguir un hash válido de un valor guardado en otro formato, que no se
     * puede verificar con BCrypt.
     *
     * @param hash El hash a verificar
     * @return true si empieza con {@code $2}; false si es null o tiene otro formato
     */
    public static boolean esHashBCrypt(String hash) {
        return hash != null && hash.startsWith("$2");
    }

    /**
     * Contraseña temporal de 8 caracteres, con SecureRandom (no java.util.Random,
     * que es predecible: conocida o adivinada su semilla, se reproduce la secuencia
     * entera — inaceptable para algo que es literalmente una credencial de acceso).
     * <p>
     * El alfabeto excluye O/0, I/1/L y similares porque esta contraseña se dicta o
     * se escribe en un papel: la confusión visual genera llamados al soporte, no
     * seguridad. Se compensa con 8 caracteres en vez de 6.
     * <p>
     * Se centraliza acá porque la usan UsuarioService, {@link com.kiosco.herramientas.SetupAdminInicial} y
     * {@link com.kiosco.herramientas.ResetPasswordEmergencia} (ver database/schema.sql: el admin nace con un hash
     * inválido a propósito). Las dos herramientas de línea de comandos la dejan marcada como
     * obligatoria de cambiar en el próximo ingreso.
     */
    public static String generarTemporal() {
        String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++)
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        return sb.toString();
    }
}
