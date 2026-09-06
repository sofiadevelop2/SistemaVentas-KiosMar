package com.kiosco.util;

import java.util.regex.Pattern;

/**
 * Utilidad centralizada para validaciones de campos de formulario
 * Proporciona métodos estáticos para validar diferentes tipos de datos
 */
public class ValidationUtils {
    
    // Patrones regex precompilados para mejor rendimiento
    private static final Pattern LETRAS_ESPANIOL = Pattern.compile("^[a-zA-ZñÑáéíóúÁÉÍÓÚ\\s]+$");
    private static final Pattern NUMEROS = Pattern.compile("^\\d+$");
    private static final Pattern EMAIL = Pattern.compile("^[\\w-\\.]+@([\\w-]+\\.)+[\\w-]{2,4}$");
    private static final Pattern TELEFONO = Pattern.compile("^[+]?[0-9\\-\\s\\(\\)]{6,}$");
    private static final Pattern CUIT = Pattern.compile("^(20|23|24|27|30|33|34)[-]?\\d{8}[-]?\\d{1}$");
    private static final Pattern ALFANUMERICO = Pattern.compile("^[a-zA-Z0-9\\s]+$");
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");
    private static final int[] CUIT_MULTIPLICADORES = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
    
    /**
     * Valida que un campo no sea nulo ni vacío después de hacer trim
     */
    public static void validarObligatorio(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || valor.trim().isEmpty()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " es obligatorio.");
        }
    }
    
    /**
     * Valida que el campo contenga solo letras (incluye caracteres españoles y espacios)
     */
    public static void validarSoloLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!LETRAS_ESPANIOL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo letras.");
        }
    }
    
    /**
     * Valida que el campo contenga solo números
     */
    public static void validarSoloNumeros(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!NUMEROS.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo números.");
        }
    }
    
    /**
     * Valida que el campo contenga solo números y tenga una longitud exacta
     */
    public static void validarSoloNumerosLongitud(String valor, String nombreCampo, int longitud) throws IllegalArgumentException {
        validarSoloNumeros(valor, nombreCampo);
        if (valor.length() != longitud) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener exactamente " + longitud + " números.");
        }
    }
    
    /**
     * Valida formato de email
     */
    public static void validarEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!EMAIL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es incorrecto.");
        }
    }
    
    /**
     * Valida formato de teléfono (internacional permitido)
     */
    public static void validarTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!TELEFONO.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es inválido. Use números, +, -, (), espacios.");
        }
    }
    
    /**
     * Valida formato de CUIT argentino con dígito verificador
     */
    public static void validarCUIT(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || valor.trim().isEmpty())
            throw new IllegalArgumentException("El campo " + nombreCampo + " es obligatorio.");
        
        if (!CUIT.matcher(valor).matches())
            throw new IllegalArgumentException(
                "El " + nombreCampo + " inválido. Formato: XX-XXXXXXXX-X (ej: 20-12345678-6).");
        
        String limpio = valor.replaceAll("[-]", "");
        if (limpio.length() != 11)
            throw new IllegalArgumentException("El " + nombreCampo + " debe tener 11 dígitos.");
        
        if (!verificarDigitoCUIT(limpio))
            throw new IllegalArgumentException(
                "El " + nombreCampo + " inválido. El dígito verificador no coincide.");
    }
    
    /**
     * Verifica el dígito verificador del CUIT argentino
     */
    private static boolean verificarDigitoCUIT(String cuit) {
        int suma = 0;
        for (int i = 0; i < 10; i++)
            suma += Character.getNumericValue(cuit.charAt(i)) * CUIT_MULTIPLICADORES[i];
        
        int resto = suma % 11;
        int digitoEsperado = resto == 0 ? 0 : resto == 1 ? 9 : 11 - resto;
        
        return digitoEsperado == Character.getNumericValue(cuit.charAt(10));
    }
    
    /**
     * Normaliza CUIT al formato XX-XXXXXXXX-X
     */
    public static String normalizarCUIT(String cuit) {
        if (cuit == null) return null;
        String limpio = cuit.replaceAll("[-]", "");
        if (limpio.length() != 11) return cuit; // No se puede normalizar
        return limpio.substring(0, 2) + "-" + limpio.substring(2, 10) + "-" + limpio.substring(10);
    }
    
    /**
     * Valida que el campo contenga solo caracteres alfanuméricos
     */
    public static void validarAlfanumerico(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!ALFANUMERICO.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo letras y números.");
        }
    }
    
    /**
     * Valida formato de username (3-20 caracteres, letras, números y guión bajo)
     */
    public static void validarUsername(String valor, String nombreCampo) throws IllegalArgumentException {
        if (!USERNAME.matcher(valor).matches()) {
            throw new IllegalArgumentException("El " + nombreCampo + " debe tener entre 3 y 20 caracteres, solo letras, números y _");
        }
    }
    
    /**
     * Valida longitud mínima de un campo
     */
    public static void validarLongitudMinima(String valor, String nombreCampo, int longitudMinima) throws IllegalArgumentException {
        if (valor.length() < longitudMinima) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener al menos " + longitudMinima + " caracteres.");
        }
    }
    
    /**
     * Valida longitud máxima de un campo
     */
    public static void validarLongitudMaxima(String valor, String nombreCampo, int longitudMaxima) throws IllegalArgumentException {
        if (valor.length() > longitudMaxima) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " no debe superar los " + longitudMaxima + " caracteres.");
        }
    }
    
    /**
     * Valida que dos campos sean iguales (útil para confirmación de contraseñas)
     */
    public static void validarCamposIguales(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if (!valor1.equals(valor2)) {
            throw new IllegalArgumentException("Los campos " + nombreCampo1 + " y " + nombreCampo2 + " deben ser iguales.");
        }
    }
    
    /**
     * Valida que al menos uno de los dos campos no esté vacío
     */
    public static void validarAlMenosUno(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if ((valor1 == null || valor1.trim().isEmpty()) && 
            (valor2 == null || valor2.trim().isEmpty())) {
            throw new IllegalArgumentException("Debe completar al menos uno de los campos: " + nombreCampo1 + " o " + nombreCampo2);
        }
    }
    
    /**
     * Método combinado para validar campos obligatorios de tipo letras
     */
    public static void validarCampoObligatorioLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarSoloLetras(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar campos obligatorios de tipo numérico
     */
    public static void validarCampoObligatorioNumerico(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarSoloNumeros(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar email obligatorio
     */
    public static void validarCampoObligatorioEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarEmail(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar teléfono obligatorio
     */
    public static void validarCampoObligatorioTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarTelefono(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar CUIT obligatorio
     */
    public static void validarCampoObligatorioCUIT(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarCUIT(valor.trim(), nombreCampo);
    }
}
