package com.kiosco.util;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code CsvUtil}, que arma los archivos CSV (valores separados por comas) de las
 * exportaciones y reportes para abrirlos en Excel. Se verifica que:
 *
 * <ul>
 *   <li>una celda que Excel interpretaría como fórmula ({@code = + - @}) se neutraliza con un
 *       apóstrofe, porque un nombre de cliente o producto malicioso podría ejecutar código al abrir el archivo;</li>
 *   <li>comas, comillas y saltos de línea se escapan sin romper las columnas;</li>
 *   <li>los números negativos legítimos no se alteran;</li>
 *   <li>el archivo se guarda en UTF-8 con BOM (marca de bytes inicial) para que Excel muestre las tildes.</li>
 * </ul>
 *
 * No usa base de datos ni pantalla: son pruebas sobre texto.
 */
public class CsvUtilTest {

    /** Un dato ausente (null) o vacío se exporta como celda vacía, nunca como la palabra "null". */
    @Test
    public void celda_nullYVacio_sonCeldaVacia() {
        assertEquals("", CsvUtil.celda(null));
        assertEquals("", CsvUtil.celda(""));
    }

    /** Los textos y números comunes no se modifican: el escapado sólo actúa cuando hace falta. */
    @Test
    public void celda_textoNormal_quedaIgual() {
        assertEquals("Coca Cola 1.5L", CsvUtil.celda("Coca Cola 1.5L"));
        assertEquals("Categoría", CsvUtil.celda("Categoría"));
        assertEquals("1500.00", CsvUtil.celda(new java.math.BigDecimal("1500.00")));
    }

    /**
     * Todo texto que empiece con {@code = + - @} o tabulación recibe un apóstrofe al inicio, para
     * que Excel lo lea como texto y no lo ejecute (inyección de fórmulas).
     */
    @Test
    public void celda_quePareceFormula_seNeutralizaConApostrofe() {
        assertEquals("'=1+1", CsvUtil.celda("=1+1"));
        // lleva coma y comillas: además de neutralizarse, se entrecomilla y duplica las comillas
        assertEquals("\"'=HYPERLINK(\"\"http://x\"\",\"\"clic\"\")\"",
            CsvUtil.celda("=HYPERLINK(\"http://x\",\"clic\")"));
        assertEquals("'+cmd|' /C calc'!A0", CsvUtil.celda("+cmd|' /C calc'!A0"));
        assertEquals("'@SUM(A1:A9)", CsvUtil.celda("@SUM(A1:A9)"));
        assertEquals("'-2+3", CsvUtil.celda("-2+3"));
        assertEquals("'\t=1+1", CsvUtil.celda("\t=1+1"));
    }

    /** Un salto de línea inicial no sirve para esquivar la defensa: el resultado no puede empezar con "=". */
    @Test
    public void celda_formulaConSaltoDeLineaAlInicio_tambienSeNeutraliza() {
        // el salto se convierte en espacio; lo que importa es que no quede "=" ejecutable
        String c = CsvUtil.celda("\n=1+1");
        assertFalse("No debe empezar con =", c.startsWith("="));
    }

    /** Un importe negativo (por ejemplo una diferencia de caja) se exporta como número: con apóstrofe Excel no podría sumarlo. */
    @Test
    public void celda_numerosNegativosLegitimos_noSePrefijan() {
        assertEquals("-5", CsvUtil.celda("-5"));
        assertEquals("-1500.00", CsvUtil.celda("-1500.00"));
        assertEquals("\"-1.234,56\"", CsvUtil.celda("-1.234,56")); // solo se entrecomilla por la coma
        assertEquals("-0.50", CsvUtil.celda(new java.math.BigDecimal("-0.50")));
    }

    /** Los separadores y las comillas se resuelven entrecomillando (y duplicando las comillas); los saltos pasan a espacio para mantener una fila por línea. */
    @Test
    public void celda_separadoresComillasYSaltos_seEscapan() {
        assertEquals("\"a,b\"", CsvUtil.celda("a,b"));
        assertEquals("\"a;b\"", CsvUtil.celda("a;b"));
        assertEquals("\"dijo \"\"hola\"\"\"", CsvUtil.celda("dijo \"hola\""));
        assertEquals("linea1 linea2", CsvUtil.celda("linea1\nlinea2"));
        assertEquals("a  b", CsvUtil.celda("a\r\nb")); // \r y \n pasan a un espacio cada uno
    }

    /** Una fila une las celdas con coma y termina en salto de línea, aplicando el escapado a cada celda. */
    @Test
    public void fila_unePorSeparadorYTerminaEnSalto() {
        assertEquals("ID,Nombre,Precio\n", CsvUtil.fila("ID", "Nombre", "Precio"));
        assertEquals("1,,\"x,y\"\n", CsvUtil.fila(1, null, "x,y"));
        assertEquals("1,'=2+2\n", CsvUtil.fila(1, "=2+2"));
    }

    /** El archivo empieza con los tres bytes del BOM y el resto es UTF-8: sin ellos Excel mostraría mal "Categoría" o "Ñandú". */
    @Test
    public void escribir_guardaUtf8ConBom() throws Exception {
        // Archivo temporal que se borra en el finally.
        Path tmp = Files.createTempFile("csvutil", ".csv");
        try {
            CsvUtil.escribir(tmp, "Categoría,Ñandú\n");
            byte[] b = Files.readAllBytes(tmp);
            assertEquals((byte) 0xEF, b[0]);
            assertEquals((byte) 0xBB, b[1]);
            assertEquals((byte) 0xBF, b[2]);
            String texto = new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
            assertEquals("Categoría,Ñandú\n", texto);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Un teléfono internacional no se marca como fórmula; una fórmula que empieza con "+" sí. */
    @Test
    public void celda_telefonoInternacional_noLlevaApostrofe() {
        assertEquals("+54 376 4123456", CsvUtil.celda("+54 376 4123456"));
        assertEquals("+5493764123456", CsvUtil.celda("+5493764123456"));
        assertEquals("'+54-376-412", CsvUtil.celda("+54-376-412"));
        assertEquals("'+1+1", CsvUtil.celda("+1+1"));
    }
}
