package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Venta;
import com.kiosco.model.VentaPago;

import org.junit.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

/** Columna "Pago" y búsqueda del Historial de Ventas. */
public class HistorialVentasFiltroTest {

    private static VentaPago pago(String forma, String monto) {
        VentaPago p = new VentaPago();
        p.setFormaPago(forma);
        p.setMonto(new BigDecimal(monto));
        return p;
    }

    /** Efectivo + transferencia se ve "Mixto", como en Compras; una sola forma, su nombre. */
    @Test
    public void pagoMixto_seVeMixto() {
        assertEquals("Mixto", HistorialVentasFrame.formaPagoParaMostrar(
            List.of(pago(FormaPago.EFECTIVO, "2000"), pago(FormaPago.TRANSFERENCIA, "1200"))));
        assertEquals("Efectivo", HistorialVentasFrame.formaPagoParaMostrar(List.of(pago(FormaPago.EFECTIVO, "500"))));
        assertEquals("-", HistorialVentasFrame.formaPagoParaMostrar(List.of()));
    }

    /** Busca por lo que se ve (también la forma de pago), y no por el id oculto. */
    @Test
    public void buscar_porFormaDePago_yNoPorIdOculto() {
        Venta mixta = new Venta();
        mixta.setId(57);
        mixta.setNumeroVenta("V-00000001");
        mixta.setClienteNombre("Consumidor Final");
        Map<Integer, List<VentaPago>> pagos = new HashMap<>();
        pagos.put(57, List.of(pago(FormaPago.EFECTIVO, "2000"), pago(FormaPago.TRANSFERENCIA, "1200")));

        assertEquals(1, HistorialVentasFrame.filtrar(List.of(mixta), pagos, "mixto").size());
        assertEquals("El id interno no se ve: no se busca por él",
            0, HistorialVentasFrame.filtrar(List.of(mixta), pagos, "57").size());
    }
}
