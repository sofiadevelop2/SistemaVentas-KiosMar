package com.kiosco.util;

import static org.junit.Assert.*;

import java.math.BigDecimal;
import org.junit.Test;

/**
 * Pruebas de {@code Montos}, la validación común de los importes de dinero que reciben los
 * services (capa de lógica de negocio). Se verifica que se rechacen los negativos, el cero
 * cuando no corresponde, más de 2 decimales (que se redondearían en silencio al guardar) y los
 * valores que superan el techo de la columna de la base; y que se acepten los importes válidos.
 * Los importes se representan con BigDecimal (decimal exacto, sin errores de redondeo como los
 * de double). No usa base de datos.
 */
public class MontosTest {

    /** Verifica que {@code validar} lance IllegalArgumentException y que el mensaje contenga el fragmento esperado. */
    private static void rechaza(String monto, boolean permiteCero, String fragmento) {
        try {
            Montos.validar(monto == null ? null : new BigDecimal(monto), "El monto", permiteCero);
            fail("Debía rechazar " + monto);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(fragmento));
        }
    }

    /** Cada caso inválido (vacío, negativo, cero no permitido, exceso de decimales, sobre el techo) falla con un mensaje claro para el usuario. */
    @Test public void rechaza() {
        rechaza(null, true, "obligatorio");
        rechaza("-0.01", true, "negativo");
        rechaza("0", false, "mayor a $0");
        rechaza("0.001", true, "2 decimales");
        rechaza("10.555", true, "2 decimales");
        rechaza("10000000000", true, "máximo");
        rechaza("1E+15", true, "máximo");
    }

    /** Importes válidos pasan: cero si se permite, 10.50, y el máximo exacto de la columna DECIMAL(12,2). */
    @Test public void acepta() {
        Montos.validar(new BigDecimal("0"), "El monto", true);
        Montos.validar(new BigDecimal("10.50"), "El monto", false);
        Montos.validar(new BigDecimal("10.5000"), "El monto", false);   // ceros de más: es 10,50
        Montos.validar(new BigDecimal("9999999999.99"), "El monto", false);
    }

    /** El precio de un producto tiene un techo menor (columna DECIMAL(10,2)): el valor justo en el límite pasa y uno más grande no. */
    @Test public void precioDeProductoTieneTechoMasBajo() {
        Montos.validarEscalaYMaximo(new BigDecimal("99999999.99"), "El precio", Montos.MAXIMO_PRECIO);
        try {
            Montos.validarEscalaYMaximo(new BigDecimal("100000000.00"), "El precio", Montos.MAXIMO_PRECIO);
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("máximo"));
        }
    }

    /** La versión parcial (sólo escala y techo) ignora null, porque de lo obligatorio se encarga otra validación. */
    @Test public void nullSeIgnoraEnLaVersionParcial() {
        Montos.validarEscalaYMaximo(null, "El monto", Montos.MAXIMO);
    }

    @Test
    public void porcentaje_redondeaACentavosHaciaArribaEnLaMitad() {
        assertEquals(new BigDecimal("123.46"), Montos.porcentaje(new BigDecimal("1234.56"), new BigDecimal("10")));
        assertEquals(new BigDecimal("0.01"), Montos.porcentaje(new BigDecimal("0.10"), new BigDecimal("5")));
        assertEquals(new BigDecimal("33.33"), Montos.porcentaje(new BigDecimal("100"), new BigDecimal("33.333")));
    }
}
