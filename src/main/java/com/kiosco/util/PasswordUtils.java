package com.kiosco.util;

import org.mindrot.jbcrypt.BCrypt;

/**
 * Utility class para el manejo seguro de contraseñas usando BCrypt.
 * 
 * BCrypt automáticamente genera y almacena el salt dentro del hash resultante,
 * por lo que no es necesario almacenar el salt por separado.
 */
public final class PasswordUtils {

    private PasswordUtils() {
        // Utility class - no instanciar
    }

    /**
     * Genera un hash BCrypt a partir de una contraseña en texto plano.
     * 
     * @param passwordPlano La contraseña en texto plano
     * @return El hash BCrypt de la contraseña
     */
    public static String hashear(String passwordPlano) {
        if (passwordPlano == null || passwordPlano.isEmpty()) {
            throw new IllegalArgumentException("La contraseña no puede ser null o vacía");
        }
        return BCrypt.hashpw(passwordPlano, BCrypt.gensalt());
    }

    /**
     * Verifica si una contraseña en texto plano coincide con un hash guardado.
     * 
     * @param passwordPlano La contraseña en texto plano ingresada por el usuario
     * @param hashGuardado El hash BCrypt almacenado en la base de datos
     * @return true si coinciden, false en caso contrario
     */
    public static boolean verificar(String passwordPlano, String hashGuardado) {
        if (passwordPlano == null || hashGuardado == null) return false;
        return BCrypt.checkpw(passwordPlano, hashGuardado);
    }
    
    /**
     * Verifica si un hash ya está en formato BCrypt (comienza con $2).
     * Útil para la migración de contraseñas existentes.
     * 
     * @param hash El hash a verificar
     * @return true si es un hash BCrypt válido
     */
    public static boolean esHashBCrypt(String hash) {
        return hash != null && hash.startsWith("$2");
    }
}
