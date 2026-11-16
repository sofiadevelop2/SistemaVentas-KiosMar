package com.kiosco.util;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.Assert.*;

/** Fechas de los filtros escritas como se escriben: 1/10/2026, 01/10/2026 o 1-10-2026. */
public class FechasTest {

    @Test
    public void aceptaUnoODosDigitosYGuiones() {
        LocalDate esperada = LocalDate.of(2026, 10, 1);
        assertEquals(esperada, Fechas.leerFecha("1/10/2026"));
        assertEquals(esperada, Fechas.leerFecha("01/10/2026"));
        assertEquals(esperada, Fechas.leerFecha(" 1-10-2026 "));
        assertEquals(LocalDate.of(2026, 9, 22), Fechas.leerFecha("22/9/2026"));
    }

    @Test
    public void rechazaFechasQueNoExisten_conUnEjemplo() {
        for (String mala : new String[] {"31/02/2026", "1/13/2026", "hoy", "", "1/10"}) {
            try {
                Fechas.leerFecha(mala);
                fail("Debía rechazar " + mala);
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("1/10/2026"));
            }
        }
        try { Fechas.leerFecha(null); fail(); } catch (IllegalArgumentException e) { /* ok */ }
    }

    @Test
    public void fechaYHora_conUnoODosDigitos() {
        LocalDateTime esperada = LocalDateTime.of(2026, 10, 1, 8, 5);
        assertEquals(esperada, Fechas.leerFechaHora("1/10/2026 8:05"));
        assertEquals(esperada, Fechas.leerFechaHora("01/10/2026  08:05"));
        try { Fechas.leerFechaHora("1/10/2026 25:00"); fail(); } catch (IllegalArgumentException e) { /* ok */ }
    }

    /** Un día que no existe se rechaza, en vez de "corregirlo" al último día del mes (R2-13). */
    @Test
    public void unDiaQueNoExiste_seRechaza() {
        for (String imposible : new String[] {"31/02/2027", "29/02/2027", "31/04/2027"}) {
            try {
                Fechas.leerFecha(imposible);
                fail("Debía rechazar " + imposible);
            } catch (IllegalArgumentException esperado) {
                assertTrue(esperado.getMessage(), esperado.getMessage().contains("Fecha inválida"));
            }
        }
        assertEquals(java.time.LocalDate.of(2028, 2, 29), Fechas.leerFecha("29/02/2028"));
    }
}
