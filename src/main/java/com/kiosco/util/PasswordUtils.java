package com.kiosco.util;

import java.security.SecureRandom;
import org.mindrot.jbcrypt.BCrypt;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Guarda y revisa contraseñas de forma segura, con BCrypt.
// Ej: hashear("mi perro toto") → "$2a$12$Xy..." (eso es lo que se guarda en la base).
//
// En la base NUNCA se guarda la contraseña, sino su HASH: una "huella" de la que no se puede
// volver al texto original. Para revisar un ingreso, se calcula la huella de lo que se escribió
// y se compara con la guardada.
//
// Quién lo usa: UsuarioService, SetupAdminInicial y ResetPasswordEmergencia.
//
// PALABRAS QUE VAS A VER ACÁ
// - hash (huella): lo que se guarda en vez de la contraseña. No se puede "dar vuelta".
// - BCrypt: la forma de calcular la huella. Es lenta A PROPÓSITO: así probar millones de contraseñas tarda años.
// - sal: un dato al azar que se mezcla antes, para que dos personas con la misma contraseña no tengan la misma huella.
// - costo (12): qué tan lenta es BCrypt. Más alto = más seguro y más lento.
// - SecureRandom: números al azar "de verdad" (para generar contraseñas provisorias).
// ═══════════════════════════════════════════════════════════════════════════════
public final class PasswordUtils {

    // Qué tan lento es calcular la huella: 12 (BCrypt repite 2^12 veces).
    // Al entrar casi no se nota (unos 0,3 segundos), pero a alguien que robe una huella y pruebe
    // millones de contraseñas le cuesta muchísimo más. Las huellas viejas con un número menor se
    // rehacen solas al próximo ingreso correcto.
    public static final int COSTO = 12;

    private PasswordUtils() {
        // Clase de utilidades: no se instancia
    }

    // Una huella falsa, de una contraseña que nadie tiene (señuelo = algo para despistar).
    // Se calcula recién la primera vez que se usa, porque tarda unos décimos de segundo.
    private static final class Senuelo {
        static final String HASH = BCrypt.hashpw("senuelo-sin-dueno", BCrypt.gensalt(COSTO));
    }

    // Se usa cuando el usuario no existe: hace la misma cuenta contra la huella falsa y descarta
    // el resultado. Así la respuesta tarda lo mismo que con un usuario real.
    // ¿Por qué? Si tardara menos, alguien podría adivinar qué usuarios existen midiendo el tiempo.
    public static void gastarTiempoDeVerificacion(String passwordPlano) {
        if (passwordPlano != null) BCrypt.checkpw(passwordPlano, Senuelo.HASH);
    }

    // ¿La huella se hizo con un COSTO menor al actual? Entonces conviene rehacerla al próximo
    // ingreso correcto (es el único momento en que se tiene la contraseña).
    // Ejemplo: "$2a$10$..." → true (10 es menor que 12); "$2a$12$..." → false.
    // El costo está escrito en la huella: son los caracteres 4 y 5. Si no es BCrypt → false.
    public static boolean necesitaRehash(String hash) {
        if (!esHashBCrypt(hash) || hash.length() < 7 || hash.charAt(3) != '$') return false;
        try {
            return Integer.parseInt(hash.substring(4, 6)) < COSTO;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // Convierte una contraseña en su huella BCrypt (con la sal y el costo adentro).
    // Ejemplo: hashear("mi perro toto") → "$2a$12$...".
    // Cada vez da una huella distinta (la sal es al azar), por eso se compara con verificar y
    // nunca con equals. Vacía o null → error.
    public static String hashear(String passwordPlano) {
        if (passwordPlano == null || passwordPlano.isEmpty()) {
            throw new IllegalArgumentException("La contraseña no puede ser null o vacía");
        }
        return BCrypt.hashpw(passwordPlano, BCrypt.gensalt(COSTO));
    }

    // ¿La contraseña tipeada corresponde a la huella guardada?
    // Ejemplo: verificar("mi perro toto", huellaDeRocio) → true; verificar("otra", huellaDeRocio) → false.
    // Toma la sal y el costo de la huella, vuelve a calcular y compara. Si falta alguno → false.
    public static boolean verificar(String passwordPlano, String hashGuardado) {
        if (passwordPlano == null || hashGuardado == null) return false;
        return BCrypt.checkpw(passwordPlano, hashGuardado);
    }

    // ¿Es una huella BCrypt? Lo son las que empiezan con "$2". Ejemplo: "$2a$12$..." → true; null → false.
    public static boolean esHashBCrypt(String hash) {
        return hash != null && hash.startsWith("$2");
    }

    // Una contraseña provisoria de 8 caracteres al azar. Ejemplo: "K7XM3PQA".
    // Usa SecureRandom (azar seguro), no Random, que se puede predecir.
    // No usa letras que se confunden (O y 0, I, 1 y L), porque se dicta o se anota en un papel.
    // Al usarla, la persona tiene que cambiarla en el próximo ingreso.
    public static String generarTemporal() {
        String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++)
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        return sb.toString();
    }
}
