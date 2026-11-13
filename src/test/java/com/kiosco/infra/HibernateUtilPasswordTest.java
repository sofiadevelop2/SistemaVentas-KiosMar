package com.kiosco.infra;

import java.nio.file.Path;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * La app no arranca si el .env tiene la contraseña de ejemplo del repositorio (COMPLETAR o
 * CAMBIAR_ESTA_PASSWORD), y el mensaje dice qué cambiar y en qué archivo.
 */
public class HibernateUtilPasswordTest {

    private static final Path ARCHIVO = Path.of("/home/cajero/.kiosco-sistema/.env");

    @Test
    public void passwordDeEjemplo_seRechazaConUnMensajeClaro() {
        for (String ejemplo : new String[] {"COMPLETAR", "CAMBIAR_ESTA_PASSWORD", " COMPLETAR "}) {
            try {
                HibernateUtil.exigirPasswordPropia(ejemplo, ARCHIVO);
                fail("Debía rechazar la contraseña de ejemplo " + ejemplo);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("sigue siendo la de ejemplo"));
                assertTrue(e.getMessage(), e.getMessage().contains(ARCHIVO.toString()));
            }
        }
    }

    @Test
    public void passwordPropia_seAcepta() {
        HibernateUtil.exigirPasswordPropia("Kiosco-Propia-2026", ARCHIVO);
        HibernateUtil.exigirPasswordPropia("", ARCHIVO);   // root sin contraseña (WAMP recién instalado)
        HibernateUtil.exigirPasswordPropia(null, ARCHIVO);
    }
}
