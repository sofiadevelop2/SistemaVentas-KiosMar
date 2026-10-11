package com.kiosco.util;

import static org.junit.Assert.*;

import org.junit.Test;

/**
 * Pruebas de {@code PasswordPolicy}, las reglas que debe cumplir una contraseña nueva (alta de
 * usuario o cambio de la propia): mínimo de 8 caracteres, máximo de 72 bytes (límite de BCrypt,
 * el algoritmo que guarda la clave como hash), distinta del nombre de usuario y no demasiado
 * común ni formada por un solo carácter repetido. También se verifica que se acepten frases
 * largas con tildes y espacios, ya que la política no exige mezclar símbolos. No usa base de datos.
 */
public class PasswordPolicyTest {

    /** Verifica que {@code validar} lance IllegalArgumentException y que el mensaje contenga el fragmento esperado. */
    private static void rechaza(String pass, String user, String fragmento) {
        try {
            PasswordPolicy.validar(pass, user);
            fail("Debía rechazar: " + pass);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(fragmento));
        }
    }

    /** Una clave de 8 o más caracteres que no es común ni igual al usuario es válida. */
    @Test public void aceptaOchoCaracteresNoComunes() { PasswordPolicy.validar("verde-luna", "ana"); }

    /** Las frases con espacios y tildes se aceptan: son fáciles de recordar y largas. */
    @Test public void aceptaFraseConTildesYEspacios() { PasswordPolicy.validar("el kiosco abre a las ocho", "ana"); }

    /** Sin clave (null o vacía) falla por obligatoria; con menos de 8 caracteres, por corta. */
    @Test public void rechazaVaciaNulaYCorta() {
        rechaza(null, "ana", "obligatoria");
        rechaza("", "ana", "obligatoria");
        rechaza("abc1234", "ana", "al menos 8");
    }

    /**
     * El tope se mide en bytes UTF-8, no en caracteres, porque BCrypt ignora lo que pasa de 72 bytes:
     * una "ñ" ocupa 2 bytes, así que 37 "ñ" ya superan el límite.
     */
    @Test public void rechazaMasDe72Bytes() {
        PasswordUtilsLimite.ok();
        rechaza("a1".repeat(36) + "b", "ana", "demasiado larga");              // 73 bytes
        rechaza("ñ".repeat(37), "ana", "demasiado larga");                    // 37 caracteres pero 74 bytes
    }

    /** Comparar con el usuario ignora mayúsculas y tildes, para que no se pueda burlar la regla cambiando una letra de caso. */
    @Test public void rechazaIgualAlUsuarioSinImportarMayusculasNiTildes() {
        rechaza("Mariela_01", "mariela_01", "igual al nombre de usuario");
        rechaza("PEREZJUAN", "perezjuan", "igual al nombre de usuario");
    }

    /** Las claves de la lista de comunes (también con otra capitalización) y las de un solo carácter repetido se rechazan por fáciles de adivinar. */
    @Test public void rechazaComunesYRepetidas() {
        rechaza("12345678", "ana", "fácil de adivinar");
        rechaza("Password1", "ana", "fácil de adivinar");
        rechaza("Contraseña123", "ana", "fácil de adivinar");
        rechaza("aaaaaaaaaa", "ana", "fácil de adivinar");
    }

    /** Exactamente 72 bytes sigue siendo válida (es el límite real de BCrypt). */
    private static final class PasswordUtilsLimite {
        static void ok() { PasswordPolicy.validar("xy".repeat(36), "ana"); }
    }
}
