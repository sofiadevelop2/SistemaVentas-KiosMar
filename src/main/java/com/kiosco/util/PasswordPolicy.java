package com.kiosco.util;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Set;

/**
 * Reglas para las contraseñas NUEVAS (alta de usuario y cambio de la propia).
 *
 * <ul>
 *   <li><b>Mínimo 8 caracteres.</b> El largo es lo que más pesa contra un ataque de fuerza bruta.</li>
 *   <li><b>Máximo 72 bytes</b> (UTF-8): BCrypt ignora en silencio todo lo que pasa de 72 bytes, así que
 *       permitir más daría la falsa impresión de que una frase larga entera cuenta. Con 72 caben
 *       frases largas, que son fáciles de recordar. BCrypt es el algoritmo de hash con
 *       sal pensado para guardar contraseñas.</li>
 *   <li><b>No puede ser el nombre de usuario</b> ni una de las contraseñas más comunes (lista corta,
 *       incluye las que se le ocurrirían a alguien de un kiosco), ni un mismo carácter repetido.</li>
 * </ul>
 *
 * Deliberadamente NO exige mezclar mayúsculas, números y símbolos: obliga a escribir
 * "Kiosco2026!" en un papel pegado al monitor. Las contraseñas ya existentes no se
 * validan con estas reglas: siguen funcionando hasta que su dueño las cambie.
 *
 * Las reglas se comprueban en {@code UsuarioService} (al crear un usuario y al cambiar la propia
 * contraseña), que es la que cuenta, y también en {@code UsuarioDialog} para avisar antes de enviar el formulario.
 * Esta clase no guarda ni cifra nada: sólo acepta o rechaza el texto.
 */
public final class PasswordPolicy {

    /** Cantidad mínima de caracteres (se cuentan letras, no bytes). */
    public static final int MINIMO = 8;
    /** Tope en bytes UTF-8: es lo máximo que BCrypt tiene en cuenta (una letra con tilde ocupa 2 bytes). */
    public static final int MAXIMO_BYTES = 72;

    // Contraseñas demasiado típicas, en minúscula y sin tildes (se compara contra el texto normalizado).
    private static final Set<String> COMUNES = Set.of(
        "12345678", "123456789", "1234567890", "87654321", "11111111", "00000000", "12341234",
        "password", "password1", "password123", "contrasena", "contrasena1", "contrasena123",
        "qwertyui", "qwerty123", "qwertyuiop", "abc12345", "abcd1234", "admin123", "administrador",
        "kiosco123", "kiosmar123", "kiosco2026", "kiosmar2026", "iloveyou", "letmein1",
        "argentina", "argentina1", "boca1234", "river1234", "bienvenido", "bienvenida1");

    private PasswordPolicy() {}

    /**
     * Valida una contraseña nueva contra las reglas de la clase.
     *
     * @param password la contraseña propuesta (en texto plano)
     * @param username usuario al que se le asigna, para rechazar "igual al usuario"; puede ser null
     * @throws IllegalArgumentException con el motivo, listo para mostrar. Se rechaza si está vacía,
     *         tiene menos de {@link #MINIMO} caracteres, pasa de {@link #MAXIMO_BYTES} bytes, es igual
     *         al usuario o a una contraseña común, o repite un único carácter
     */
    public static void validar(String password, String username) {
        if (password == null || password.isEmpty())
            throw new IllegalArgumentException("La contraseña es obligatoria.");
        if (password.codePointCount(0, password.length()) < MINIMO)
            throw new IllegalArgumentException("La contraseña debe tener al menos " + MINIMO + " caracteres.");
        if (password.getBytes(StandardCharsets.UTF_8).length > MAXIMO_BYTES)
            throw new IllegalArgumentException(
                "La contraseña es demasiado larga (máximo " + MAXIMO_BYTES
                + " bytes: una letra común ocupa 1 y las tildes o la ñ ocupan 2).");

        // Para comparar con el usuario y la lista de comunes se ignoran mayúsculas, tildes y
        // espacios de los extremos: "Contraseña" y "contrasena" se consideran la misma.
        String normal = normalizar(password);
        if (username != null && !username.isBlank() && normal.equals(normalizar(username)))
            throw new IllegalArgumentException("La contraseña no puede ser igual al nombre de usuario.");
        if (COMUNES.contains(normal) || password.chars().distinct().count() == 1)
            throw new IllegalArgumentException(
                "Esa contraseña es demasiado fácil de adivinar. Elegí otra (una frase larga funciona bien).");
    }

    /** Pasa a minúscula, quita espacios de los extremos y elimina las tildes (descompone con NFD y descarta las marcas). */
    private static String normalizar(String s) {
        return Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
