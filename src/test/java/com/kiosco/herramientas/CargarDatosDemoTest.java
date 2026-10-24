package com.kiosco.herramientas;

import com.kiosco.util.ValidationUtils;

import org.junit.Test;

import static org.junit.Assert.*;

/** Los códigos que arma el cargador de datos de demostración pasan las mismas validaciones que la app. */
public class CargarDatosDemoTest {

    @Test
    public void ean13_calculaElDigitoVerificador() {
        assertEquals("7790895000997", CargarDatosDemo.ean13("779089500099"));
    }

    @Test
    public void cuitValido_pasaLaValidacionDeLaApp() {
        for (int i = 0; i < 50; i++) {
            String cuit = CargarDatosDemo.cuitValido(30, 71234560 + i * 1371);
            ValidationUtils.validarCUIT(cuit, "CUIT"); // lanza si el verificador no es válido
        }
    }
}
