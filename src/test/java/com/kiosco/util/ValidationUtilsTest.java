package com.kiosco.util;

import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Pruebas unitarias de {@code ValidationUtils}, la utilidad que valida los datos de los
 * formularios (nombres, documentos, email, teléfono, CUIT, usuario, longitudes) antes de que
 * lleguen a los services y a la base de datos.
 * <p>
 * Son pruebas puras: llaman a los métodos estáticos con un texto y comprueban el resultado.
 * No hace falta base de datos (ni H2), ni Hibernate, ni pantallas. Todas las validaciones
 * siguen el mismo contrato:
 * <ul>
 *   <li>Si el dato es válido, el método vuelve sin hacer nada.</li>
 *   <li>Si es inválido, lanza {@code IllegalArgumentException} con un mensaje listo para mostrar al usuario.</li>
 * </ul>
 * Por eso cada caso feliz solo llama al método (si lanzara una excepción, JUnit marcaría el
 * test como fallido), y cada caso de error usa {@code @Test(expected = ...)}.
 * <p>
 * CUIT: Clave Única de Identificación Tributaria, el identificador fiscal argentino de 11
 * dígitos (2 de tipo, 8 de documento y 1 verificador). Se valida el formato y el dígito
 * verificador, que se calcula a partir de los otros diez.
 */
public class ValidationUtilsTest {

    /** Un texto con contenido es aceptado como campo obligatorio. */
    @Test
    public void testValidarObligatorio_CampoValido_NoLanzaExcepcion() {
        // Si no lanza excepción, el test pasa.
        ValidationUtils.validarObligatorio("texto", "Campo");
    }

    /** Un texto vacío se rechaza: un formulario no puede guardarse con un dato obligatorio en blanco. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarObligatorio_CampoVacio_LanzaExcepcion() {
        ValidationUtils.validarObligatorio("", "Campo");
    }

    /** Un valor nulo (campo que nunca se cargó) se trata igual que vacío y se rechaza, sin provocar un error inesperado. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarObligatorio_CampoNulo_LanzaExcepcion() {
        ValidationUtils.validarObligatorio(null, "Campo");
    }

    /** Acepta letras con tildes, eñes y espacios, porque los nombres y apellidos en español los llevan. */
    @Test
    public void testValidarSoloLetras_TextoValido_NoLanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan Pérez", "Nombre");
        ValidationUtils.validarSoloLetras("María González", "Apellido");
        ValidationUtils.validarSoloLetras("Álvaro Ñañez", "Nombre");
    }

    /** Rechaza nombres con dígitos, que casi siempre son un error de tipeo. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloLetras_TextoConNumeros_LanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan123", "Nombre");
    }

    /** Rechaza símbolos como la arroba dentro de un nombre. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloLetras_TextoConCaracteresEspeciales_LanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan@", "Nombre");
    }

    /** Un documento formado solo por dígitos es aceptado. */
    @Test
    public void testValidarSoloNumeros_NumeroValido_NoLanzaExcepcion() {
        ValidationUtils.validarSoloNumeros("12345678", "Documento");
    }

    /** Una letra mezclada con los dígitos hace que el documento se rechace. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloNumeros_TextoConLetras_LanzaExcepcion() {
        ValidationUtils.validarSoloNumeros("12345678A", "Documento");
    }

    /** Un DNI de 8 dígitos es aceptado. */
    @Test
    public void testValidarDni_OchoDigitos_NoLanzaExcepcion() {
        ValidationUtils.validarDni("12345678", "Documento");
    }

    /** Un DNI de 7 dígitos (los más antiguos) es válido. */
    @Test
    public void testValidarDni_SieteDigitos_NoLanzaExcepcion() {
        ValidationUtils.validarDni("5123456", "Documento");
    }

    /** Menos de 7 o más de 8 dígitos se rechaza. */
    @Test
    public void testValidarDni_LargoFueraDeRango_LanzaExcepcion() {
        for (String dni : new String[] {"123456", "123456789"}) {
            try {
                ValidationUtils.validarDni(dni, "Documento");
                fail("Debería rechazar " + dni);
            } catch (IllegalArgumentException e) {
                assertEquals("El campo Documento debe tener 7 u 8 números.", e.getMessage());
            }
        }
    }

    /** Vacío o con solo espacios: el mensaje dice que es obligatorio, no que "debe contener números". */
    @Test
    public void testValidarDni_Vacio_DiceQueEsObligatorio() {
        try {
            ValidationUtils.validarDni("   ", "Documento");
            fail("Debería rechazar el documento vacío");
        } catch (IllegalArgumentException e) {
            assertEquals("El campo Documento es obligatorio.", e.getMessage());
        }
    }

    /** Con puntos (como se escribe en el papel) se rechaza y el mensaje lo aclara. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarDni_ConPuntos_LanzaExcepcion() {
        ValidationUtils.validarDni("12.345.678", "Documento");
    }

    /** Acepta emails con dominio simple y con subdominio, y con punto en la parte local. */
    @Test
    public void testValidarEmail_EmailValido_NoLanzaExcepcion() {
        ValidationUtils.validarEmail("usuario@dominio.com", "Email");
        ValidationUtils.validarEmail("test.email@sub.dominio.org", "Email");
    }

    /** Rechaza un email cuyo dominio no tiene punto (falta la terminación, como ".com"). */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarEmail_EmailInvalido_LanzaExcepcion() {
        ValidationUtils.validarEmail("email@invalido", "Email");
    }

    /** Rechaza un email sin arroba, que no puede identificar un buzón. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarEmail_SinArroba_LanzaExcepcion() {
        ValidationUtils.validarEmail("emaildominio.com", "Email");
    }

    /** Acepta los formatos habituales: solo dígitos, con prefijo internacional "+54 9", y con paréntesis y guiones. */
    @Test
    public void testValidarTelefono_TelefonoValido_NoLanzaExcepcion() {
        ValidationUtils.validarTelefono("541123456789", "Teléfono");
        ValidationUtils.validarTelefono("+54 9 11 1234-5678", "Teléfono");
        ValidationUtils.validarTelefono("(011) 1234-5678", "Teléfono");
    }

    /** Rechaza un teléfono demasiado corto (el formato exige al menos 6 caracteres válidos). */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarTelefono_TelefonoInvalido_LanzaExcepcion() {
        ValidationUtils.validarTelefono("123", "Teléfono");
    }

    /** Rechaza letras: el teléfono solo admite dígitos, "+", "-", paréntesis y espacios. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarTelefono_ConLetras_LanzaExcepcion() {
        ValidationUtils.validarTelefono("ABC-DEF-GHI", "Teléfono");
    }

    /** Acepta un CUIT con dígito verificador correcto, escrito con o sin guiones. */
    @Test
    public void testValidarCUIT_CUITValido_NoLanzaExcepcion() {
        // 20-12345678-6: el dígito verificador correcto para 2012345678 es 6.
        ValidationUtils.validarCUIT("20123456786", "CUIT");
        ValidationUtils.validarCUIT("20-12345678-6", "CUIT");
        // CUIT real y público (AFIP), como contraste con un número armado a mano:
        ValidationUtils.validarCUIT("33-69345023-9", "CUIT");
    }

    /** Rechaza un CUIT de 10 dígitos: no tiene la longitud de 11 que exige el formato. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCUIT_CUITInvalido_LanzaExcepcion() {
        ValidationUtils.validarCUIT("2012345678", "CUIT");
    }

    /**
     * Verifica que se rechace un CUIT de once dígitos con dígito verificador
     * incorrecto: es lo único que lo distingue de cualquier número de esa longitud.
     * Protege contra errores de tipeo al cargar el CUIT de un proveedor o cliente.
     */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCUIT_DigitoVerificadorIncorrecto_LanzaExcepcion() {
        ValidationUtils.validarCUIT("20-12345678-9", "CUIT"); // el correcto es 6
    }

    /** Acepta nombres de usuario con letras, números y guión bajo. */
    @Test
    public void testValidarUsername_UsernameValido_NoLanzaExcepcion() {
        ValidationUtils.validarUsername("usuario123", "Usuario");
        ValidationUtils.validarUsername("user_name", "Usuario");
    }

    /** Rechaza un usuario de menos de 3 caracteres. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarUsername_UsernameCorto_LanzaExcepcion() {
        ValidationUtils.validarUsername("us", "Usuario");
    }

    /** Rechaza un usuario de más de 20 caracteres (el ejemplo tiene 30). */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarUsername_UsernameLargo_LanzaExcepcion() {
        ValidationUtils.validarUsername("usuario_muy_largo_para_validar", "Usuario");
    }

    /** Un texto de 3 caracteres con tope de 5 es aceptado. */
    @Test
    public void testValidarLongitudMaxima_LongitudValida_NoLanzaExcepcion() {
        ValidationUtils.validarLongitudMaxima("123", "Campo", 5);
    }

    /** Un texto de 6 caracteres con tope de 5 se rechaza, para no exceder el largo de la columna en la base. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarLongitudMaxima_LongitudInvalida_LanzaExcepcion() {
        ValidationUtils.validarLongitudMaxima("123456", "Campo", 5);
    }

    /** Contraseña y confirmación idénticas son aceptadas. */
    @Test
    public void testValidarCamposIguales_CamposIguales_NoLanzaExcepcion() {
        ValidationUtils.validarCamposIguales("password", "password", "Contraseña", "Confirmación");
    }

    /** Contraseña y confirmación distintas se rechazan: evita guardar una clave mal tipeada. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCamposIguales_CamposDiferentes_LanzaExcepcion() {
        ValidationUtils.validarCamposIguales("password1", "password2", "Contraseña", "Confirmación");
    }

    /** Basta con completar uno de los dos datos de contacto (teléfono o email), o ambos. */
    @Test
    public void testValidarAlMenosUno_UnCampoCompleto_NoLanzaExcepcion() {
        ValidationUtils.validarAlMenosUno("telefono", "", "Teléfono", "Email");
        ValidationUtils.validarAlMenosUno("", "email@dominio.com", "Teléfono", "Email");
        ValidationUtils.validarAlMenosUno("telefono", "email@dominio.com", "Teléfono", "Email");
    }

    /** Si los dos datos de contacto están vacíos se rechaza: debe quedar al menos una forma de contactar a la persona. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarAlMenosUno_AmbosCamposVacios_LanzaExcepcion() {
        ValidationUtils.validarAlMenosUno("", "", "Teléfono", "Email");
    }

    /** El método combinado acepta un texto no vacío formado solo por letras. */
    @Test
    public void testValidarCampoObligatorioLetras_CampoValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("Juan Pérez", "Nombre");
    }

    /** El método combinado rechaza el vacío por la regla de obligatorio. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioLetras_CampoVacio_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("", "Nombre");
    }

    /** El método combinado rechaza un texto con dígitos por la regla de solo letras. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioLetras_CampoConNumeros_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("Juan123", "Nombre");
    }

    /** El método combinado acepta un valor no vacío formado solo por dígitos. */
    /** El método combinado acepta un email completo y bien formado. */
    @Test
    public void testValidarCampoObligatorioEmail_EmailValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioEmail("usuario@dominio.com", "Email");
    }

    /** El método combinado rechaza un email sin terminación de dominio. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioEmail_EmailInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioEmail("email@invalido", "Email");
    }

    /** El método combinado acepta un teléfono con formato válido. */
    @Test
    public void testValidarCampoObligatorioTelefono_TelefonoValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioTelefono("541123456789", "Teléfono");
    }

    /** El método combinado rechaza un teléfono demasiado corto. */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioTelefono_TelefonoInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioTelefono("123", "Teléfono");
    }

    /** El método combinado acepta un CUIT con guiones y dígito verificador correcto. */
    @Test
    public void testValidarCampoObligatorioCUIT_CUITValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioCUIT("20-12345678-6", "CUIT");
    }

    /** El método combinado rechaza un CUIT incompleto (10 dígitos). */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioCUIT_CUITInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioCUIT("2012345678", "CUIT");
    }

    /** Nombres reales con apóstrofe, guion, punto y diéresis se aceptan como apellidos válidos. */
    @Test
    public void testValidarSoloLetras_ApostrofeGuionYDieresis_NoLanzaExcepcion() {
        ValidationUtils.validarSoloLetras("D'Angelo", "Apellido");
        ValidationUtils.validarSoloLetras("Pérez-Gómez", "Apellido");
        ValidationUtils.validarSoloLetras("Güemes", "Apellido");
    }

    /** Un nombre de comercio o categoría puede llevar números y signos de marca. */
    @Test
    public void testValidarNombreComercial_ConNumerosYSignos_NoLanzaExcepcion() {
        ValidationUtils.validarNombreComercial("Gaseosas 2,25 L", "Nombre");
        ValidationUtils.validarNombreComercial("Arcor S.A.", "Nombre");
        ValidationUtils.validarNombreComercial("Pan & Dulce (500g)", "Nombre");
    }

    /** Un nombre comercial vacío o con símbolos raros (@, #, <) se rechaza. */
    @Test
    public void testValidarNombreComercial_VacioOSimbolos_LanzaExcepcion() {
        for (String malo : new String[] {"", "   ", null, "Lácteos@", "<b>x</b>", "a#b"}) {
            try {
                ValidationUtils.validarNombreComercial(malo, "Nombre");
                fail("Debía rechazar: " + malo);
            } catch (IllegalArgumentException esperado) {
                // correcto
            }
        }
    }

    /** Un null en los validadores de formato da el error de validación normal, no un NullPointerException. */
    @Test
    public void testValidadoresDeFormato_Null_LanzanIllegalArgument() {
        Runnable[] casos = {
            () -> ValidationUtils.validarSoloLetras(null, "X"),
            () -> ValidationUtils.validarSoloNumeros(null, "X"),
            () -> ValidationUtils.validarDni(null, "X"),
            () -> ValidationUtils.validarEmail(null, "X"),
            () -> ValidationUtils.validarTelefono(null, "X"),
            () -> ValidationUtils.validarUsername(null, "X"),
        };
        for (Runnable caso : casos) {
            try {
                caso.run();
                fail("Debía lanzar IllegalArgumentException");
            } catch (IllegalArgumentException esperado) {
                // correcto
            }
        }
    }

    /** Longitud máxima y comparación de campos toleran null sin romperse. */
    @Test
    public void testLongitudMaximaYCamposIguales_Null_NoRompen() {
        ValidationUtils.validarLongitudMaxima(null, "X", 10);
        ValidationUtils.validarCamposIguales(null, null, "A", "B");
    }

    /** Emails reales con "+" en el usuario o dominios largos/con subdominio se aceptan. */
    @Test
    public void testValidarEmail_FormasReales_NoLanzaExcepcion() {
        ValidationUtils.validarEmail("ana+kiosco@gmail.com", "Email");
        ValidationUtils.validarEmail("ventas@empresa.com.ar", "Email");
        ValidationUtils.validarEmail("info@museo.museum", "Email");
    }

    /** Siguen rechazados los formatos sin dominio, con espacios o con dominio de una letra. */
    @Test
    public void testValidarEmail_FormasInvalidas_LanzaExcepcion() {
        for (String malo : new String[] {"ana@", "ana@x", "ana @x.com", "@x.com", "ana@x.c"}) {
            try {
                ValidationUtils.validarEmail(malo, "Email");
                fail("Debía rechazar: " + malo);
            } catch (IllegalArgumentException esperado) {
                // correcto
            }
        }
    }
}
