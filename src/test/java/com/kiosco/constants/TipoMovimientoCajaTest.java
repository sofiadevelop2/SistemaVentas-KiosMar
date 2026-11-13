package com.kiosco.constants;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Qué movimientos meten o sacan plata del cajón está definido en un solo lugar
 * (TipoMovimientoCaja.ENTRAN / SALEN): lo usan el efectivo esperado del cierre, la grilla de
 * movimientos, el reporte de caja y los colores de la pantalla.
 */
public class TipoMovimientoCajaTest {

    @Test
    public void ventasEIngresosEntran_retirosEgresosYPagosSalen() {
        assertTrue(TipoMovimientoCaja.entra(TipoMovimientoCaja.VENTA_EFECTIVO));
        assertTrue(TipoMovimientoCaja.entra(TipoMovimientoCaja.INGRESO));
        assertTrue(TipoMovimientoCaja.sale(TipoMovimientoCaja.RETIRO));
        assertTrue(TipoMovimientoCaja.sale(TipoMovimientoCaja.EGRESO));
        assertTrue(TipoMovimientoCaja.sale(TipoMovimientoCaja.PAGO_PROVEEDOR));
    }

    /** La apertura es el punto de partida y el cierre una constancia: ni entran ni salen. */
    @Test
    public void aperturaYCierre_niEntranNiSalen() {
        for (String tipo : new String[] {TipoMovimientoCaja.APERTURA, TipoMovimientoCaja.CIERRE, null}) {
            assertFalse(TipoMovimientoCaja.entra(tipo));
            assertFalse(TipoMovimientoCaja.sale(tipo));
        }
    }
}
