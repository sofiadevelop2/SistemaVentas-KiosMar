package com.kiosco.util;

import java.util.regex.Pattern;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REVISA los campos de los formularios: obligatorio, solo letras, DNI, email, teléfono, CUIT,
// usuario y largo. Si un campo está mal, corta con un error y el mensaje listo para mostrar.
// Ej: validarDni("12.345.678", "DNI") → "El campo DNI debe contener solo números, sin puntos."
//
// nombreCampo = cómo se llama el campo en el mensaje. Ej: "Teléfono".
// Los validarCampoObligatorio... primero exigen que haya algo y después revisan la forma.
//
// Quién lo usa: los services y los formularios (clientes, proveedores, usuarios, categorías).
// Así la misma regla vale venga de donde venga el dato.
//
// PALABRAS QUE VAS A VER ACÁ
// - Pattern (expresión regular): un "molde" de texto que dice qué vale. Ej: "^\d+$" = solo dígitos.
// - matcher(...).matches(): ¿el texto encaja en el molde?
// - trim(): sacar los espacios de los costados.
// - CUIT: el número de impuestos de Argentina, 11 dígitos; el último es un "dígito verificador" que detecta errores de tipeo.
// - throw new IllegalArgumentException("..."): cortar con el mensaje para el usuario.
// ═══════════════════════════════════════════════════════════════════════════════
public class ValidationUtils {
    
    // Molde de nombres y apellidos: letras con tildes y ñ, espacios, ' . y -. Ejemplo: "D'Angelo Pérez-Gómez".
    private static final Pattern LETRAS_ESPANIOL = Pattern.compile("^[a-zA-ZñÑáéíóúüÁÉÍÓÚÜ'.\\-\\s]+$");
    // Molde de comercios: letras, números y signos de marcas. Ejemplo: "Arcor S.A.", "Gaseosas 2,25 L".
    private static final Pattern NOMBRE_COMERCIAL = Pattern.compile("^[a-zA-Z0-9ñÑáéíóúüÁÉÍÓÚÜ\\s.,'&/()%+°\\-]+$");
    // Molde: solo dígitos. Ejemplo: "12345678".
    private static final Pattern NUMEROS = Pattern.compile("^\\d+$");
    // Molde: algo@dominio.algo. Ejemplo: "ana@gmail.com".
    private static final Pattern EMAIL = Pattern.compile("^[\\w.+-]+@([A-Za-z0-9-]+\\.)+[A-Za-z]{2,24}$");
    // Molde: un + opcional y al menos 6 entre dígitos, -, ( ) y espacios. Ejemplo: "376 412-3456".
    private static final Pattern TELEFONO = Pattern.compile("^[+]?[0-9\\-\\s\\(\\)]{6,}$");
    // Molde: empieza con 20, 23, 24, 27, 30, 33 o 34, 8 dígitos y 1 más. Ejemplo: "20-12345678-6".
    private static final Pattern CUIT = Pattern.compile("^(20|23|24|27|30|33|34)[-]?\\d{8}[-]?\\d{1}$");
    // Molde: de 3 a 20 letras, números o _. Ejemplo: "rocio_2".
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");
    // Los números por los que se multiplica cada dígito del CUIT para calcular el último (ver verificarDigitoCUIT).
    private static final int[] CUIT_MULTIPLICADORES = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
    
    // ─── Reglas de a una ───

    // Que no esté vacío (solo espacios cuenta como vacío).
    // Ejemplo: validarObligatorio("  ", "Nombre") → "El campo Nombre es obligatorio."
    public static void validarObligatorio(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || valor.trim().isEmpty()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " es obligatorio.");
        }
    }
    
    // Que tenga solo letras (con tildes y ñ), espacios, ' . y -.
    // Ejemplo: "Pérez-Gómez" → bien; "Ana2" → "El campo Nombre debe contener solo letras."
    public static void validarSoloLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !LETRAS_ESPANIOL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo letras.");
        }
    }
    
    // Nombre de categoría: obligatorio, solo letras y al menos 2.
    // Ejemplo: "Bebidas" → bien; "x" o "12345" → error (casi seguro es un error al cargar).
    public static void validarNombreDeCategoria(String valor, String nombreCampo) throws IllegalArgumentException {
        validarCampoObligatorioLetras(valor, nombreCampo);
        if (valor.replaceAll("[^\\p{L}]", "").length() < 2) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener al menos 2 letras.");
        }
    }

    // Nombre de comercio o proveedor: obligatorio; letras, números, espacios y . , - ' & / ( ) % + °.
    // Ejemplo: "Distribuidora 9 de Julio" → bien; "Kiosco#1" → error.
    public static void validarNombreComercial(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        if (!NOMBRE_COMERCIAL.matcher(valor.trim()).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo
                + " solo admite letras, números, espacios y los signos . , - ' & / ( ) % + °");
        }
    }
    
    // Solo dígitos (sin signos ni decimales). Ejemplo: "123" → bien; "12.3" → error.
    public static void validarSoloNumeros(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !NUMEROS.matcher(valor).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo números.");
        }
    }
    
    // DNI: obligatorio, sin puntos, 7 u 8 dígitos (los DNI viejos tienen 7).
    // Ejemplo: "12345678" → bien; "12.345.678" → error "sin puntos"; "123" → error "7 u 8 números".
    // 1) Obligatorio. 2) Solo números. 3) 7 u 8 dígitos.
    public static void validarDni(String valor, String nombreCampo) throws IllegalArgumentException {
        // 1) Obligatorio.
        validarObligatorio(valor, nombreCampo);
        String dni = valor.trim();
        // 2) Solo números.
        if (!NUMEROS.matcher(dni).matches()) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe contener solo números, sin puntos.");
        }
        // 3) 7 u 8 dígitos.
        if (dni.length() < 7 || dni.length() > 8) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " debe tener 7 u 8 números.");
        }
    }
    
    // Que tenga forma de email. Ejemplo: "ana@gmail.com.ar" → bien; "ana@gmail" → error.
    // Revisa la forma, no que la casilla exista.
    public static void validarEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !EMAIL.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es incorrecto.");
        }
    }
    
    // Que tenga forma de teléfono. Ejemplo: "+54 376 412-3456" → bien; "abc" → error.
    public static void validarTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !TELEFONO.matcher(valor).matches()) {
            throw new IllegalArgumentException("El formato del " + nombreCampo + " es inválido. Use números, +, -, (), espacios.");
        }
    }
    
    // Que el CUIT sea válido. Ejemplo: "20-12345678-6" → bien; "20-12345678-5" → error del dígito.
    // 1) No vacío.
    // 2) Forma XX-XXXXXXXX-X (los guiones son opcionales) y que empiece con 20, 23, 24, 27, 30, 33 o 34.
    // 3) Sin guiones, 11 dígitos.
    // 4) El último dígito tiene que dar la cuenta (verificarDigitoCUIT). Así se detecta un número
    //    mal tipeado o inventado.
    public static void validarCUIT(String valor, String nombreCampo) throws IllegalArgumentException {
        // 1) No vacío.
        if (valor == null || valor.trim().isEmpty())
            throw new IllegalArgumentException("El campo " + nombreCampo + " es obligatorio.");
        
        // 2) Forma y comienzo.
        if (!CUIT.matcher(valor).matches())
            throw new IllegalArgumentException(
                "El " + nombreCampo + " inválido. Formato: XX-XXXXXXXX-X (ej: 20-12345678-6).");
        
        // 3) 11 dígitos.
        String limpio = valor.replaceAll("[-]", "");
        if (limpio.length() != 11)
            throw new IllegalArgumentException("El " + nombreCampo + " debe tener 11 dígitos.");
        
        // 4) Último dígito.
        if (!verificarDigitoCUIT(limpio))
            throw new IllegalArgumentException(
                "El " + nombreCampo + " inválido. El dígito verificador no coincide.");
    }
    
    // ¿El último dígito del CUIT da la cuenta? (cuenta "módulo 11")
    // 1) Multiplica cada uno de los primeros 10 dígitos por 5, 4, 3, 2, 7, 6, 5, 4, 3, 2 y suma todo.
    // 2) Se fija el resto de dividir esa suma por 11.
    // 3) El dígito esperado es: 0 si el resto es 0; 9 si es 1; si no, 11 menos el resto.
    // 4) Lo compara con el último dígito.
    // Recibe los 11 dígitos sin guiones.
    private static boolean verificarDigitoCUIT(String cuit) {
        // 1) Multiplicar y sumar.
        int suma = 0;
        for (int i = 0; i < 10; i++)
            suma += Character.getNumericValue(cuit.charAt(i)) * CUIT_MULTIPLICADORES[i];
        
        // 2) y 3) Resto y dígito esperado.
        int resto = suma % 11;
        int digitoEsperado = resto == 0 ? 0 : resto == 1 ? 9 : 11 - resto;
        
        // 4) Comparar.
        return digitoEsperado == Character.getNumericValue(cuit.charAt(10));
    }
    
    // Deja el CUIT siempre con la misma forma, para guardarlo igual en la base.
    // Ejemplo: "20123456786" → "20-12345678-6". Si no tiene 11 dígitos, lo devuelve como vino.
    public static String normalizarCUIT(String cuit) {
        if (cuit == null) return null;
        String limpio = cuit.replaceAll("[-]", "");
        if (limpio.length() != 11) return cuit; // No se puede normalizar
        return limpio.substring(0, 2) + "-" + limpio.substring(2, 10) + "-" + limpio.substring(10);
    }
    
    
    // Nombre de usuario: de 3 a 20 letras, números o _, sin espacios ni tildes.
    // Ejemplo: "rocio" → bien; "ro" o "rocío" → error.
    public static void validarUsername(String valor, String nombreCampo) throws IllegalArgumentException {
        if (valor == null || !USERNAME.matcher(valor).matches()) {
            throw new IllegalArgumentException("El " + nombreCampo + " debe tener entre 3 y 20 caracteres, solo letras, números y _");
        }
    }
    
    
    // Que no sea más largo que lo que entra en la columna de la base.
    // Ejemplo: validarLongitudMaxima(nombre, "Nombre", 100) con 120 letras → error.
    public static void validarLongitudMaxima(String valor, String nombreCampo, int longitudMaxima) throws IllegalArgumentException {
        if (valor != null && valor.length() > longitudMaxima) {
            throw new IllegalArgumentException("El campo " + nombreCampo + " no debe superar los " + longitudMaxima + " caracteres.");
        }
    }
    
    // Que dos campos sean iguales (por ejemplo, contraseña y repetir contraseña).
    // Distingue mayúsculas: "Toto" y "toto" son distintos.
    public static void validarCamposIguales(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if (!java.util.Objects.equals(valor1, valor2)) {
            throw new IllegalArgumentException("Los campos " + nombreCampo1 + " y " + nombreCampo2 + " deben ser iguales.");
        }
    }
    
    // Que al menos uno de los dos tenga algo. Ejemplo: teléfono o email (alcanza con uno para
    // contactar). Si los dos están vacíos → error.
    public static void validarAlMenosUno(String valor1, String valor2, String nombreCampo1, String nombreCampo2) throws IllegalArgumentException {
        if ((valor1 == null || valor1.trim().isEmpty()) && 
            (valor2 == null || valor2.trim().isEmpty())) {
            throw new IllegalArgumentException("Debe completar al menos uno de los campos: " + nombreCampo1 + " o " + nombreCampo2);
        }
    }
    
    // ─── Obligatorio + forma (las más usadas) ───

    // Obligatorio y solo letras (junta validarObligatorio y validarSoloLetras).
    public static void validarCampoObligatorioLetras(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarSoloLetras(valor.trim(), nombreCampo);
    }
    
    
    // Obligatorio y con forma de email.
    public static void validarCampoObligatorioEmail(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarEmail(valor.trim(), nombreCampo);
    }
    
    // Obligatorio y con forma de teléfono.
    public static void validarCampoObligatorioTelefono(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarTelefono(valor.trim(), nombreCampo);
    }
    
    // Obligatorio y CUIT válido.
    public static void validarCampoObligatorioCUIT(String valor, String nombreCampo) throws IllegalArgumentException {
        validarObligatorio(valor, nombreCampo);
        validarCUIT(valor.trim(), nombreCampo);
    }
}
