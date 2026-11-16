package com.kiosco.constants;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * En el historial del cliente, un PAGO que es la reversa de una anulación o de una devolución no
 * se muestra como un cobro (diagnóstico R2-02). Los comienzos de las descripciones son los que
 * escribe VentaService.
 */
public class TipoMovimientoCCTest {

    @Test
    public void cadaMovimientoSeMuestraComoLoQueEs() {
        assertEquals("Deuda", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.DEUDA, "Fiado en Venta #V-00000001"));
        assertEquals("Cobro", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.PAGO, "Pago de Deuda (Efectivo)"));
        assertEquals("Cobro", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.PAGO,
            TipoMovimientoCC.DESC_COBRO_DEUDA_PREVIA + "V-00000002"));
        assertEquals("Anulación", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.PAGO,
            TipoMovimientoCC.DESC_ANULACION + "V-00000082"));
        assertEquals("Devolución", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.PAGO,
            TipoMovimientoCC.DESC_DEVOLUCION + "V-00000090"));
        assertEquals("Cobro", TipoMovimientoCC.paraMostrar(TipoMovimientoCC.PAGO, null));
    }
}
