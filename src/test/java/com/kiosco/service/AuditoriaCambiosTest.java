package com.kiosco.service;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

import static org.junit.Assert.*;

/** El texto de "qué cambió" en una edición: solo los campos distintos, en orden, antes → ahora. */
public class AuditoriaCambiosTest {

    private static Map<String, String> datos(String precio, String stock, String activo) {
        Map<String, String> d = new LinkedHashMap<>();
        d.put("Precio venta", precio);
        d.put("Stock", stock);
        d.put("Activo", activo);
        return d;
    }

    @Test
    public void soloLoQueCambio_enOrden() {
        assertEquals("Precio venta: $1.600,00 → $1.700,00 · Activo: Sí → No",
            AuditoriaService.describirCambios(datos("$1.600,00", "10", "Sí"), datos("$1.700,00", "10", "No")));
    }

    @Test
    public void sinCambios_daVacio() {
        assertEquals("", AuditoriaService.describirCambios(datos("$1,00", "1", "Sí"), datos("$1,00", "1", "Sí")));
    }
}
