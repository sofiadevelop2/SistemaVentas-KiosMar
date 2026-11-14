package com.kiosco.util;

import java.util.regex.Pattern;

/**
 * Utilidad centralizada para validar campos de formulario (obligatorios, letras, números,
 * email, teléfono, CUIT, usuario, longitudes). Los métodos son estáticos y lanzan
 * IllegalArgumentException con un mensaje listo para mostrar. El CUIT (Clave Única de
 * Identificación Tributaria) es el identificador fiscal argentino, de 11 dígitos con el
 * último como verificador.
 * <p>
 * Las validaciones se escriben una sola vez acá y las usan los services y los diálogos de
 * alta (clientes, proveedores, usuarios, categorías), para que la misma regla valga sin importar
 * desde qué pantalla llegue el dato y no se repitan expresiones regulares por todo el código.
 * <p>
 * Convenciones:
 * <ul>
 *   <li>El parámetro {@code nombreCampo} es el nombre que se muestra en el mensaje de error
 *       (por ejemplo "Teléfono").</li>
 *   <li>Salvo {@code validarObligatorio}, {@code validarCUIT} y {@code validarAlMenosUno}, los
 *       métodos no recortan espacios: reciben el texto ya limpio (un null se rechaza con el
 *       mismo mensaje de formato inválido, sin provocar un NullPointerException). Por eso
 *       existen los métodos combinados {@code validarCampoObligatorio...}, que primero
 *       exigen que haya contenido y luego validan el formato sobre el texto con {@code trim}.</li>
 *   <li>Una expresión regular (regex) es un patrón que describe qué textos son válidos; las
 *       de esta clase se compilan una sola vez.</li>
 * </ul>
 */
public class ValidationUtils {
    
    // Expresiones regulares precompiladas (se compilan una sola vez, por rendimiento).
    // CUIT: prefijo válido + 8 dígitos + 1 verificador, con guiones opcionales.
    private static final Pattern LETRAS_ESPANIOL = Pattern.compile("^[a-zA-ZñÑáéíóúüÁÉÍÓÚÜ'.\\-\\s]+$");
    // Nombre de comercio, proveedor o categoría: además de letras admite números y los signos
    // habituales en una marca o un rótulo ("Coca-Cola", "Arcor S.A.", "Gaseosas 2,25 L", "Pan & Dulce").
    private static final Pattern NOMBRE_COMERCIAL = Pattern.compile("^[a-zA-Z0-9ñÑáéíóúüÁÉÍÓÚÜ\\s.,'&/()%+°\\-]+$");
    private static final Pattern NUMEROS = Pattern.compile("^\\d+$");
    private static final Pattern EMAIL = Pattern.compile("^[\\w.+-]+@([A-Za-z0-9-]+\\.)+[A-Za-z]{2,24}$");
    private static final Pattern TELEFONO = Pattern.compile("^[+]?[0-9\\-\\s\\(\\)]{6,}$");
    private static final Pattern CUIT = Pattern.compile("^(20|23|24|27|30|33|34)[-]?\\d{8}[-]?\\d{1}$");
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");
    // Pesos del algoritmo módulo 11 del CUIT, uno por cada uno de los primeros 10 dígitos.
    private static final int[] CUIT_MULTIPLICADORES = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
    
    /**
     * Valida que un campo no sea nulo ni vacío después de hacer trim (quitar espacios de los extremos).
     * Un texto de sólo espacios cuenta como vacío.
     *
     * @throws IllegalArgumentException "El campo X es obligatorio." si no hay contenido
     */
    public static void validarObligatorio(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || valor.trim().isEmpty()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " es obligatorio.");
        }
    }
    
    /**
     * Valida que el campo contenga solo letras (incluye caracteres españoles y espacios)
     * Acepta ñ, ü y vocales con tilde, y también apóstrofe, guion y punto, que aparecen en
     * nombres y apellidos reales ("D'Angelo", "Pérez-Gómez", "Jr."). Un valor null se rechaza
     * como inválido.
     *
     * @throws IllegalArgumentException si hay números u otros símbolos
     */
    public static void validarSoloLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !LETRAS_ESPANIOL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo letras.");
        }
    }
    
    /**
     * Valida el nombre de una categoría: obligatorio, solo letras y espacios (con acentos y ñ) y
     * al menos 2 letras. Una categoría agrupa productos ("Bebidas", "Golosinas"), así que un
     * nombre como "12345", "x" o "@@##" es casi seguro un error de carga.
     *
     * @throws IllegalArgumentException con el motivo, si no cumple
     */
    public static void validarNombreDeCategoria(String valor, String nombreCampo) throws IllegalArgumentException {
        validarCampoObligatorioLetras(valor, nombreCampo);
        if (valor.replaceAll("[^\\p{L}]", "").length() < 2) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener al menos 2 letras.");
        }
    }

    /**
     * Valida un nombre de comercio, proveedor o categoría: obligatorio y formado por letras,
     * números, espacios y los signos habituales de una marca (. , - ' & / ( ) % + °).
     * A diferencia de {@link #validarSoloLetras}, acepta dígitos, porque "Gaseosas 2L" o
     * "Distribuidora 9 de Julio" son nombres válidos.
     *
     * @throws IllegalArgumentException si está vacío o tiene otros símbolos
     */
    public static void validarNombreComercial(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        if (!NOMBRE_COMERCIAL.matcher(valor.trim()).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo
                + " solo admite letras, números, espacios y los signos . , - ' & / ( ) % + °");
        }
    }
    
    /**
     * Valida que el campo contenga solo números (dígitos del 0 al 9, sin signos ni decimales).
     *
     * @throws IllegalArgumentException si hay otro carácter o el texto está vacío
     */
    public static void validarSoloNumeros(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !NUMEROS.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo números.");
        }
    }
    
    /**
     * Valida un DNI argentino (Documento Nacional de Identidad): obligatorio, solo dígitos y de
     * 7 u 8 dígitos. Los DNI más antiguos tienen 7 dígitos y siguen vigentes. Se escribe sin
     * puntos; los espacios de los costados se ignoran.
     *
     * @throws IllegalArgumentException si está vacío ("es obligatorio"), tiene otros caracteres
     *         o no tiene 7 u 8 dígitos; el mensaje nombra el campo
     */
    public static void validarDni(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        String dni = valor.trim();
        if (!NUMEROS.matcher(dni).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo números, sin puntos.");
        }
        if (dni.length() < 7 || dni.length() > 8) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener 7 u 8 números.");
        }
    }
    
    /**
     * Valida formato de email: texto (admite punto, guion y "+"), una arroba y un dominio con
     * punto, terminado en 2 o más letras (por eso sirven {@code .com.ar} y {@code .museum}). Controla la forma, no que la casilla exista realmente.
     *
     * @throws IllegalArgumentException si el formato es incorrecto o el valor es null
     */
    public static void validarEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !EMAIL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es incorrecto.");
        }
    }
    
    /**
     * Valida formato de teléfono (internacional permitido): un "+" opcional al inicio y luego
     * al menos 6 caracteres entre dígitos, guiones, paréntesis y espacios.
     *
     * @throws IllegalArgumentException si el formato es inválido
     */
    public static void validarTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !TELEFONO.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es inválido. Use números, +, -, (), espacios.");
        }
    }
    
    /**
     * Valida formato de CUIT argentino con dígito verificador
     * <p>
     * Pasos: 1) no puede estar vacío; 2) debe tener el formato {@code XX-XXXXXXXX-X} (los
     * guiones son opcionales) y comenzar con un prefijo válido de persona o empresa (20, 23,
     * 24, 27, 30, 33 o 34); 3) quitados los guiones debe tener 11 dígitos; 4) el último dígito
     * debe coincidir con el calculado por {@code verificarDigitoCUIT}. El dígito verificador
     * detecta errores de tipeo: un número inventado o con un dígito cambiado casi nunca lo
     * cumple.
     *
     * @throws IllegalArgumentException con un mensaje distinto según qué paso falla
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
     * Verifica el dígito verificador del CUIT argentino con el algoritmo módulo 11: cada uno
     * de los primeros 10 dígitos se multiplica por 5, 4, 3, 2, 7, 6, 5, 4, 3, 2; se suman los
     * productos y se toma el resto de dividir por 11. El dígito esperado es 0 si el resto es 0,
     * 9 si el resto es 1, y 11 menos el resto en los demás casos.
     *
     * @param cuit 11 dígitos sin guiones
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
     * Normaliza CUIT al formato XX-XXXXXXXX-X, para guardarlo siempre igual en la base.
     * No valida: si el texto no tiene 11 dígitos tras quitar los guiones, lo devuelve sin
     * cambios; si es null, devuelve null.
     */
    public static String normalizarCUIT(String cuit) {
        if (cuit == null) return null;
        String limpio = cuit.replaceAll("[-]", "");
        if (limpio.length() != 11) return cuit; // No se puede normalizar
        return limpio.substring(0, 2) + "-" + limpio.substring(2, 10) + "-" + limpio.substring(10);
    }
    
    
    /**
     * Valida formato de username (3-20 caracteres, letras, números y guión bajo)
     * Sin espacios ni tildes.
     *
     * @throws IllegalArgumentException si no cumple
     */
    public static void validarUsername(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !USERNAME.matcher(valor).matches()) {
            throw new IllegalArgumentException("El " + nombreCampo + " debe tener entre 3 y 20 caracteres, solo letras, números y _");
        }
    }
    
    
    /**
     * Valida longitud máxima de un campo, para no exceder el tamaño de la columna en la base.
     *
     * @param longitudMaxima cantidad máxima de caracteres permitida
     * @throws IllegalArgumentException si el texto es más largo
     */
    public static void validarLongitudMaxima(String valor, String nombreCampo, int longitudMaxima) throws IllegalArgumentException {
        if (valor != null && valor.length() > longitudMaxima) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " no debe superar los " + longitudMaxima + " caracteres.");
        }
    }
    
    /**
     * Valida que dos campos sean iguales (útil para confirmación de contraseñas).
     * La comparación distingue mayúsculas y minúsculas.
     *
     * @throws IllegalArgumentException si difieren
     */
    public static void validarCamposIguales(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if (!java.util.Objects.equals(valor1, valor2)) {
            throw new IllegalArgumentException("Los campos " + nombreCampo1 + " y " + nombreCampo2 + " deben ser iguales.");
        }
    }
    
    /**
     * Valida que al menos uno de los dos campos no esté vacío
     * (por ejemplo, teléfono o email: alcanza con tener un medio de contacto).
     * Null o sólo espacios cuenta como vacío.
     *
     * @throws IllegalArgumentException si ambos están vacíos
     */
    public static void validarAlMenosUno(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if ((valor1 == null || valor1.trim().isEmpty()) && 
            (valor2 == null || valor2.trim().isEmpty())) {
            throw new IllegalArgumentException("Debe completar al menos uno de los campos: " + nombreCampo1 + " o " + nombreCampo2);
        }
    }
    
    /**
     * Método combinado para validar campos obligatorios de tipo letras:
     * exige contenido y luego que sean sólo letras (ver {@link #validarSoloLetras}).
     */
    public static void validarCampoObligatorioLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarSoloLetras(valor.trim(), nombreCampo);
    }
    
    
    /**
     * Método combinado para validar email obligatorio: exige contenido y luego el formato.
     */
    public static void validarCampoObligatorioEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarEmail(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar teléfono obligatorio: exige contenido y luego el formato.
     */
    public static void validarCampoObligatorioTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarTelefono(valor.trim(), nombreCampo);
    }
    
    /**
     * Método combinado para validar CUIT obligatorio: exige contenido y luego aplica
     * {@link #validarCUIT} sobre el texto sin espacios en los extremos.
     */
    public static void validarCampoObligatorioCUIT(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarCUIT(valor.trim(), nombreCampo);
    }
}
