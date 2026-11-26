package com.kiosco.util;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Set;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Las reglas para una contraseña NUEVA (al crear un usuario o al cambiar la propia).
// Ej: "kiosco123" → rechazada (muy común) · "mi perro se llama toto" → aceptada.
//
// Reglas:
// - Al menos 8 caracteres: el largo es lo que más protege.
// - Hasta 72 bytes: BCrypt (la forma de guardar contraseñas) no tiene en cuenta lo que pasa de ahí.
// - No puede ser igual al usuario, ni una muy común (lista COMUNES), ni un solo carácter
//   repetido ("aaaaaaaa").
// A propósito NO pide mayúsculas, números y símbolos: eso hace que la gente la anote en un
// papel pegado al monitor.
//
// Quién lo usa: UsuarioService (la revisión que vale) y UsuarioDialog (para avisar antes). No guarda nada.
//
// PALABRAS QUE VAS A VER ACÁ
// - byte: la unidad de tamaño del texto en la computadora. Una letra común = 1 byte; una tilde = 2.
// - Set.of(...): una lista fija sin repetidos (acá, las contraseñas comunes).
// - toLowerCase(): pasar a minúsculas (para comparar sin importar mayúsculas).
// ═══════════════════════════════════════════════════════════════════════════════
public final class PasswordPolicy {

    // Mínimo de caracteres: 8 (se cuentan letras, no bytes).
    public static final int MINIMO = 8;
    // Máximo: 72 bytes, lo que BCrypt tiene en cuenta. Una letra común ocupa 1 byte; una con tilde o la ñ, 2.
    public static final int MAXIMO_BYTES = 72;

    // Contraseñas demasiado fáciles, en minúscula y sin tildes. Ejemplos: "12345678", "kiosco123", "boca1234".
    private static final Set<String> COMUNES = Set.of(
        "12345678", "123456789", "1234567890", "87654321", "11111111", "00000000", "12341234",
        "password", "password1", "password123", "contrasena", "contrasena1", "contrasena123",
        "qwertyui", "qwerty123", "qwertyuiop", "abc12345", "abcd1234", "admin123", "administrador",
        "kiosco123", "kiosmar123", "kiosco2026", "kiosmar2026", "iloveyou", "letmein1",
        "argentina", "argentina1", "boca1234", "river1234", "bienvenido", "bienvenida1");

    private PasswordPolicy() {}

    // Revisa una contraseña nueva. Si no cumple, lanza un error con el motivo, listo para mostrar.
    // Ejemplo: validar("rocio", "rocio") → "La contraseña debe tener al menos 8 caracteres."
    // 1) Obligatoria.
    // 2) Al menos 8 caracteres.
    // 3) No más de 72 bytes.
    // 4) Se compara sin mayúsculas ni tildes ("Contraseña" = "contrasena"): no igual al usuario.
    // 5) No una común, ni un solo carácter repetido.
    public static void validar(String password, String username) {
        // 1) Obligatoria.
        if (password == null || password.isEmpty())
            throw new IllegalArgumentException("La contraseña es obligatoria.");
        // 2) Mínimo 8.
        if (password.codePointCount(0, password.length()) < MINIMO)
            throw new IllegalArgumentException("La contraseña debe tener al menos " + MINIMO + " caracteres.");
        // 3) Máximo 72 bytes.
        if (password.getBytes(StandardCharsets.UTF_8).length > MAXIMO_BYTES)
            throw new IllegalArgumentException(
                "La contraseña es demasiado larga (máximo " + MAXIMO_BYTES
                + " bytes: una letra común ocupa 1 y las tildes o la ñ ocupan 2).");

        // 4) Sin mayúsculas ni tildes, y distinta del usuario.
        String normal = normalizar(password);
        if (username != null && !username.isBlank() && normal.equals(normalizar(username)))
            throw new IllegalArgumentException("La contraseña no puede ser igual al nombre de usuario.");
        // 5) Ni común ni repetida.
        if (COMUNES.contains(normal) || password.chars().distinct().count() == 1)
            throw new IllegalArgumentException(
                "Esa contraseña es demasiado fácil de adivinar. Elegí otra (una frase larga funciona bien).");
    }

    // La deja en minúscula, sin espacios a los costados y sin tildes, para comparar.
    // Ejemplo: " Contraseña " → "contrasena".
    private static String normalizar(String texto) {
        return Normalizer.normalize(texto.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
