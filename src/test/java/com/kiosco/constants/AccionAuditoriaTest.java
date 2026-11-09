package com.kiosco.constants;

import org.junit.Test;

import static org.junit.Assert.*;

/** Frases de la auditoría para la pantalla de Logs. No necesita base de datos. */
public class AccionAuditoriaTest {

    @Test
    public void accionConocida_daSuFrase() {
        assertEquals("abrió la caja", AccionAuditoria.fraseDe("ABRIR_CAJA", "caja_turnos"));
        assertEquals("abrió la caja", AccionAuditoria.fraseDe("  abrir_caja ", null));
    }

    @Test
    public void accionGenericaVieja_nombraLaTabla() {
        assertEquals("modificó un registro en ventas", AccionAuditoria.fraseDe("UPDATE", "ventas"));
        assertEquals("modificó un registro", AccionAuditoria.fraseDe("UPDATE", ""));
    }

    @Test
    public void accionDesconocida_seMuestraLegible() {
        assertEquals("ajuste raro en productos", AccionAuditoria.fraseDe("AJUSTE_RARO", "productos"));
        assertEquals("hizo una acción sin identificar", AccionAuditoria.fraseDe(null, null));
    }

    @Test
    public void todaAccion_tieneFrase() {
        for (AccionAuditoria accion : AccionAuditoria.values()) {
            assertFalse(accion.name() + " sin frase", accion.frase(null).isBlank());
        }
    }
}
