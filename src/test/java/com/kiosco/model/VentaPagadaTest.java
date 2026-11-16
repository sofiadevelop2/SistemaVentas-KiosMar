package com.kiosco.model;

import com.kiosco.constants.FormaPago;

import java.math.BigDecimal;

import org.junit.Test;

import static org.junit.Assert.*;

/** Una venta está pagada solo si los pagos dan EXACTO el total (diagnóstico R2-08). */
public class VentaPagadaTest {

    private static Venta ventaDe(String precio) {
        Producto p = new Producto();
        p.setId(1);
        p.setNombre("Producto");
        p.setPrecioVenta(new BigDecimal(precio));
        Venta v = new Venta();
        v.agregarDetalle(p, 1);
        return v;
    }

    @Test
    public void unCentavoDeMenosODeMas_noAlcanza() {
        Venta menos = ventaDe("333.33");
        menos.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("333.32")));
        assertFalse(menos.esPagada());

        Venta mas = ventaDe("333.33");
        mas.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("333.34")));
        assertFalse(mas.esPagada());
    }

    @Test
    public void exacto_conPagoMixto() {
        Venta v = ventaDe("333.33");
        v.agregarPago(new Pago(FormaPago.EFECTIVO, new BigDecimal("300.00")));
        v.agregarPago(new Pago(FormaPago.TRANSFERENCIA, new BigDecimal("33.33")));
        assertTrue(v.esPagada());
    }
}
