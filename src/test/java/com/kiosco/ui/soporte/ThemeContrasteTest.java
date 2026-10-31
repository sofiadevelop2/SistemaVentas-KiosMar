package com.kiosco.ui.soporte;

import static org.junit.Assert.assertTrue;

import java.awt.Color;
import org.junit.Test;

/**
 * Verifica que la paleta de colores de {@code Theme} cumpla los contrastes mínimos de accesibilidad
 * de WCAG 2.1 (Pautas de Accesibilidad para el Contenido Web) nivel AA, para que las pantallas
 * sean legibles también para personas con poca visión.
 * <p>
 * Es una prueba pura de cálculo: no abre ventanas, no usa base de datos ni Hibernate. Toma los
 * colores definidos como constantes en {@code Theme} y calcula la relación de contraste entre
 * cada par (color de texto contra color de fondo). Si alguien cambia un color de la paleta y
 * queda poco legible, la prueba falla y avisa qué color y sobre qué fondo.
 * <ul>
 *   <li>Texto normal: relación mínima 4,5 a 1.</li>
 *   <li>Bordes de campos de entrada (elemento gráfico): relación mínima 3 a 1.</li>
 * </ul>
 * La relación de contraste va de 1 (colores iguales) a 21 (negro sobre blanco); cuanto más alta,
 * más fácil de leer.
 */
public class ThemeContrasteTest {

    /**
     * Calcula la luminancia relativa de un color (qué tan "claro" lo percibe el ojo), entre 0
     * (negro) y 1 (blanco), con la fórmula de WCAG 2.1.
     * <p>
     * Pasos: 1) pasa cada canal RGB de 0-255 a 0-1; 2) corrige la curva gamma de la pantalla
     * (tramo lineal para valores muy oscuros y potencia 2,4 para el resto); 3) pondera los
     * canales según la sensibilidad del ojo: el verde pesa mucho más que el azul.
     */
    private static double luz(Color c) {
        double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    /**
     * Relación de contraste entre dos colores según WCAG: {@code (más claro + 0,05) / (más oscuro + 0,05)}.
     * El resultado no depende del orden de los parámetros, porque siempre se divide el más claro
     * por el más oscuro. El 0,05 evita dividir por cero con el negro puro.
     */
    private static double ratio(Color a, Color b) {
        double x = luz(a), y = luz(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /** Todos los fondos sobre los que la aplicación puede dibujar texto (pantalla, tarjetas, campos, filas alternas). */
    private static final Color[] FONDOS = {
        Color.WHITE, Theme.PAGE_BACKGROUND, Theme.CARD_BACKGROUND, Theme.INPUT_FILL,
        Theme.COOL_CREAM, Theme.ROW_ALT_BACKGROUND
    };

    /**
     * Los tres colores de texto (principal, secundario e inactivo) deben tener contraste de al
     * menos 4,5 a 1 sobre cada uno de los fondos. Importa porque el texto inactivo suele ser el
     * más apagado y es el primero que deja de leerse; se prueba contra todos los fondos para que
     * ninguna combinación posible en pantalla quede ilegible.
     */
    @Test
    public void textosCumplenAA_4_5() {
        // Se prueba cada texto contra cada fondo (producto cartesiano); el mensaje indica el par que falla.
        Color[] textos = {Theme.TEXT_PRIMARY, Theme.TEXT_SECONDARY, Theme.TEXT_INACTIVE};
        for (Color t : textos)
            for (Color f : FONDOS)
                assertTrue("texto " + Integer.toHexString(t.getRGB()) + " sobre " + Integer.toHexString(f.getRGB()),
                    ratio(t, f) >= 4.5);
    }

    /**
     * Cada etiqueta de estado (badge: activo, peligro, advertencia, neutro, info) debe cumplir
     * 4,5 a 1 entre su color de texto y su propio color de fondo. A diferencia del resto, estos
     * textos siempre se dibujan sobre su fondo de color, por eso se prueban en pares fijos y no
     * contra la lista de fondos generales.
     */
    @Test
    public void badgesCumplenAA_4_5() {
        // Cada par es {texto, fondo} de un mismo tipo de badge.
        Color[][] pares = {
            {Theme.BADGE_ACTIVE_TEXT, Theme.BADGE_ACTIVE_BG}, {Theme.BADGE_DANGER_TEXT, Theme.BADGE_DANGER_BG},
            {Theme.BADGE_WARNING_TEXT, Theme.BADGE_WARNING_BG}, {Theme.BADGE_NEUTRAL_TEXT, Theme.BADGE_NEUTRAL_BG},
            {Theme.BADGE_INFO_TEXT, Theme.BADGE_INFO_BG}, {Theme.BTN_LILA_TEXT, Theme.BTN_LILA_BG},
            {Theme.BTN_PELIGRO_TEXT, Theme.BTN_PELIGRO_BG}, {Theme.BTN_INFO_TEXT, Theme.BTN_INFO_BG},
            {Theme.BTN_AVISO_TEXT, Theme.BTN_AVISO_BG}, {Theme.BTN_POSITIVO_TEXT, Theme.BTN_POSITIVO_BG}
        };
        for (Color[] p : pares) assertTrue(Integer.toHexString(p[0].getRGB()), ratio(p[0], p[1]) >= 4.5);
    }

    /**
     * El borde de los campos de entrada debe contrastar al menos 3 a 1 con los fondos donde se
     * dibujan los campos. Es el mínimo que WCAG pide para elementos gráficos: sin borde visible,
     * quien tiene poca visión no distingue dónde hay que escribir.
     */
    @Test
    public void bordeDeCamposCumple3_1() {
        // Solo los fondos donde se dibujan campos (no se incluyen {@code COOL_CREAM} ni el fondo de filas alternas).
        Color[] fondosDeCampos = {Color.WHITE, Theme.PAGE_BACKGROUND, Theme.CARD_BACKGROUND, Theme.INPUT_FILL};
        for (Color f : fondosDeCampos)
            assertTrue("borde sobre " + Integer.toHexString(f.getRGB()), ratio(Theme.BORDER_INPUT, f) >= 3.0);
    }
}
