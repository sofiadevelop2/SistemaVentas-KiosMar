package com.kiosco.controller;

import com.kiosco.constants.FormaPago;
import com.kiosco.model.Pago;

import org.junit.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Cómo se convierte lo tipeado en el punto de venta en pagos guardados. El caso que motivó la
 * clase: total $1000 con Fiado $300 y Efectivo $200 se guardaba como Fiado $300 + Efectivo
 * $700 (la caja esperaba $500 que no existían y el cliente debía $500 de menos).
 */
public class ArmadoPagosTest {

    private static Pago pago(String forma, String monto) {
        return new Pago(forma, new BigDecimal(monto));
    }

    private static ArmadoPagos.Resultado armar(String total, Pago... tipeados) {
        return ArmadoPagos.armar(new BigDecimal(total), Arrays.asList(tipeados));
    }

    private static BigDecimal montoDe(List<Pago> pagos, String forma) {
        return pagos.stream().filter(p -> forma.equals(p.getFormaPago()))
            .map(Pago::getMonto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    public void fiadoMasEfectivoQueNoAlcanza_seRechaza_noInventaEfectivo() {
        ArmadoPagos.Resultado r = armar("1000.00",
            pago(FormaPago.CUENTA_CORRIENTE, "300.00"), pago(FormaPago.EFECTIVO, "200.00"));
        assertFalse(r.esValido());
        assertTrue(r.getError(), r.getError().contains("Faltan") && r.getError().contains("500"));
        assertTrue(r.getPagos().isEmpty());
    }

    @Test
    public void soloFiadoPorMenosDelTotal_seRechaza() {
        ArmadoPagos.Resultado r = armar("1000.00", pago(FormaPago.CUENTA_CORRIENTE, "300.00"));
        assertFalse(r.esValido());
        assertTrue(r.getError(), r.getError().contains("700"));
    }

    @Test
    public void fiadoMasEfectivoConVuelto_elEfectivoSoloPorLoQueFalta() {
        ArmadoPagos.Resultado r = armar("1000.00",
            pago(FormaPago.CUENTA_CORRIENTE, "300.00"), pago(FormaPago.EFECTIVO, "1000.00"));
        assertTrue(r.getError(), r.esValido());
        assertEquals(0, new BigDecimal("300.00").compareTo(montoDe(r.getPagos(), FormaPago.CUENTA_CORRIENTE)));
        assertEquals("Entran 700 a la caja; los otros 300 son vuelto",
            0, new BigDecimal("700.00").compareTo(montoDe(r.getPagos(), FormaPago.EFECTIVO)));
    }

    @Test
    public void soloEfectivoConVuelto() {
        ArmadoPagos.Resultado r = armar("850.00", pago(FormaPago.EFECTIVO, "1000.00"));
        assertTrue(r.esValido());
        assertEquals(1, r.getPagos().size());
        assertEquals(0, new BigDecimal("850.00").compareTo(r.getPagos().get(0).getMonto()));
    }

    @Test
    public void transferenciaMasEfectivo_exactos() {
        ArmadoPagos.Resultado r = armar("1000.00",
            pago(FormaPago.TRANSFERENCIA, "600.00"), pago(FormaPago.EFECTIVO, "400.00"));
        assertTrue(r.esValido());
        assertEquals(0, new BigDecimal("600.00").compareTo(montoDe(r.getPagos(), FormaPago.TRANSFERENCIA)));
        assertEquals(0, new BigDecimal("400.00").compareTo(montoDe(r.getPagos(), FormaPago.EFECTIVO)));
    }

    @Test
    public void transferenciaDeMas_seRechaza_noHayVueltoDeTransferencia() {
        ArmadoPagos.Resultado r = armar("1000.00", pago(FormaPago.TRANSFERENCIA, "1500.00"));
        assertFalse(r.esValido());
        assertTrue(r.getError(), r.getError().contains("superan el total"));
    }

    @Test
    public void transferenciaQueYaCubreTodo_elEfectivoNoSeRegistra() {
        ArmadoPagos.Resultado r = armar("1000.00",
            pago(FormaPago.TRANSFERENCIA, "1000.00"), pago(FormaPago.EFECTIVO, "500.00"));
        assertTrue(r.esValido());
        assertEquals(1, r.getPagos().size());
        assertEquals(FormaPago.TRANSFERENCIA, r.getPagos().get(0).getFormaPago());
    }

    @Test
    public void montoEnCero_avisaQueFormaFalta() {
        ArmadoPagos.Resultado r = armar("1000.00",
            pago(FormaPago.TRANSFERENCIA, "0"), pago(FormaPago.EFECTIVO, "1000.00"));
        assertFalse(r.esValido());
        assertTrue(r.getError(), r.getError().contains("Transferencia"));
    }

    @Test
    public void conservaLosDatosExtraDelPago() {
        Pago transf = pago(FormaPago.TRANSFERENCIA, "1000.00");
        transf.setReferencia("MP 123456");
        ArmadoPagos.Resultado r = armar("1000.00", transf);
        assertEquals("MP 123456", r.getPagos().get(0).getReferencia());
    }
}
