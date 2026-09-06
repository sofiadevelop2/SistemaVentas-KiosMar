package com.kiosco.util;

import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Clase de prueba para ValidationUtils
 * Verifica que todas las validaciones funcionen correctamente
 */
public class ValidationUtilsTest {

    @Test
    public void testValidarObligatorio_CampoValido_NoLanzaExcepcion() {
        // No debería lanzar excepción
        ValidationUtils.validarObligatorio("texto", "Campo");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarObligatorio_CampoVacio_LanzaExcepcion() {
        ValidationUtils.validarObligatorio("", "Campo");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarObligatorio_CampoNulo_LanzaExcepcion() {
        ValidationUtils.validarObligatorio(null, "Campo");
    }

    @Test
    public void testValidarSoloLetras_TextoValido_NoLanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan Pérez", "Nombre");
        ValidationUtils.validarSoloLetras("María González", "Apellido");
        ValidationUtils.validarSoloLetras("Álvaro Ñañez", "Nombre");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloLetras_TextoConNumeros_LanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan123", "Nombre");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloLetras_TextoConCaracteresEspeciales_LanzaExcepcion() {
        ValidationUtils.validarSoloLetras("Juan@", "Nombre");
    }

    @Test
    public void testValidarSoloNumeros_NumeroValido_NoLanzaExcepcion() {
        ValidationUtils.validarSoloNumeros("12345678", "Documento");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloNumeros_TextoConLetras_LanzaExcepcion() {
        ValidationUtils.validarSoloNumeros("12345678A", "Documento");
    }

    @Test
    public void testValidarSoloNumerosLongitud_NumeroValido_NoLanzaExcepcion() {
        ValidationUtils.validarSoloNumerosLongitud("12345678", "Documento", 8);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarSoloNumerosLongitud_LongitudIncorrecta_LanzaExcepcion() {
        ValidationUtils.validarSoloNumerosLongitud("1234567", "Documento", 8);
    }

    @Test
    public void testValidarEmail_EmailValido_NoLanzaExcepcion() {
        ValidationUtils.validarEmail("usuario@dominio.com", "Email");
        ValidationUtils.validarEmail("test.email@sub.dominio.org", "Email");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarEmail_EmailInvalido_LanzaExcepcion() {
        ValidationUtils.validarEmail("email@invalido", "Email");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarEmail_SinArroba_LanzaExcepcion() {
        ValidationUtils.validarEmail("emaildominio.com", "Email");
    }

    @Test
    public void testValidarTelefono_TelefonoValido_NoLanzaExcepcion() {
        ValidationUtils.validarTelefono("541123456789", "Teléfono");
        ValidationUtils.validarTelefono("+54 9 11 1234-5678", "Teléfono");
        ValidationUtils.validarTelefono("(011) 1234-5678", "Teléfono");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarTelefono_TelefonoInvalido_LanzaExcepcion() {
        ValidationUtils.validarTelefono("123", "Teléfono");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarTelefono_ConLetras_LanzaExcepcion() {
        ValidationUtils.validarTelefono("ABC-DEF-GHI", "Teléfono");
    }

    @Test
    public void testValidarCUIT_CUITValido_NoLanzaExcepcion() {
        // 20-12345678-6: el dígito verificador correcto para 2012345678 es 6.
        // Antes acá decía -9, copiado del ejemplo del mensaje de error, que
        // también estaba mal: el algoritmo lo rechazaba con razón.
        ValidationUtils.validarCUIT("20123456786", "CUIT");
        ValidationUtils.validarCUIT("20-12345678-6", "CUIT");
        // CUIT real y público, como contraste contra un número construido:
        ValidationUtils.validarCUIT("33-69345023-9", "CUIT"); // AFIP
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCUIT_CUITInvalido_LanzaExcepcion() {
        ValidationUtils.validarCUIT("2012345678", "CUIT");
    }

    /**
     * El dígito verificador es lo único que distingue un CUIT de once dígitos
     * cualesquiera, y hasta ahora ningún test lo ejercitaba: el caso "inválido"
     * fallaba por longitud, antes de llegar al cálculo.
     */
    @Test(expected = IllegalArgumentException.class)
    public void testValidarCUIT_DigitoVerificadorIncorrecto_LanzaExcepcion() {
        ValidationUtils.validarCUIT("20-12345678-9", "CUIT"); // el correcto es 6
    }

    @Test
    public void testValidarUsername_UsernameValido_NoLanzaExcepcion() {
        ValidationUtils.validarUsername("usuario123", "Usuario");
        ValidationUtils.validarUsername("user_name", "Usuario");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarUsername_UsernameCorto_LanzaExcepcion() {
        ValidationUtils.validarUsername("us", "Usuario");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarUsername_UsernameLargo_LanzaExcepcion() {
        ValidationUtils.validarUsername("usuario_muy_largo_para_validar", "Usuario");
    }

    @Test
    public void testValidarLongitudMinima_LongitudValida_NoLanzaExcepcion() {
        ValidationUtils.validarLongitudMinima("1234", "Campo", 4);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarLongitudMinima_LongitudInvalida_LanzaExcepcion() {
        ValidationUtils.validarLongitudMinima("123", "Campo", 4);
    }

    @Test
    public void testValidarLongitudMaxima_LongitudValida_NoLanzaExcepcion() {
        ValidationUtils.validarLongitudMaxima("123", "Campo", 5);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarLongitudMaxima_LongitudInvalida_LanzaExcepcion() {
        ValidationUtils.validarLongitudMaxima("123456", "Campo", 5);
    }

    @Test
    public void testValidarCamposIguales_CamposIguales_NoLanzaExcepcion() {
        ValidationUtils.validarCamposIguales("password", "password", "Contraseña", "Confirmación");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCamposIguales_CamposDiferentes_LanzaExcepcion() {
        ValidationUtils.validarCamposIguales("password1", "password2", "Contraseña", "Confirmación");
    }

    @Test
    public void testValidarAlMenosUno_UnCampoCompleto_NoLanzaExcepcion() {
        ValidationUtils.validarAlMenosUno("telefono", "", "Teléfono", "Email");
        ValidationUtils.validarAlMenosUno("", "email@dominio.com", "Teléfono", "Email");
        ValidationUtils.validarAlMenosUno("telefono", "email@dominio.com", "Teléfono", "Email");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarAlMenosUno_AmbosCamposVacios_LanzaExcepcion() {
        ValidationUtils.validarAlMenosUno("", "", "Teléfono", "Email");
    }

    @Test
    public void testValidarCampoObligatorioLetras_CampoValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("Juan Pérez", "Nombre");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioLetras_CampoVacio_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("", "Nombre");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioLetras_CampoConNumeros_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioLetras("Juan123", "Nombre");
    }

    @Test
    public void testValidarCampoObligatorioNumerico_CampoValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioNumerico("12345678", "Documento");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioNumerico_CampoVacio_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioNumerico("", "Documento");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioNumerico_CampoConLetras_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioNumerico("12345678A", "Documento");
    }

    @Test
    public void testValidarCampoObligatorioEmail_EmailValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioEmail("usuario@dominio.com", "Email");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioEmail_EmailInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioEmail("email@invalido", "Email");
    }

    @Test
    public void testValidarCampoObligatorioTelefono_TelefonoValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioTelefono("541123456789", "Teléfono");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioTelefono_TelefonoInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioTelefono("123", "Teléfono");
    }

    @Test
    public void testValidarCampoObligatorioCUIT_CUITValido_NoLanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioCUIT("20-12345678-6", "CUIT");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testValidarCampoObligatorioCUIT_CUITInvalido_LanzaExcepcion() {
        ValidationUtils.validarCampoObligatorioCUIT("2012345678", "CUIT");
    }
}
