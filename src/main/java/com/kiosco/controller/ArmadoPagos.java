package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.Pago;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Convierte lo que se tipeó en cada forma de pago del punto de venta en los pagos que se
 * guardan. Es lógica pura (sin pantalla ni base) para poder probarla caso por caso.
 *
 * Regla: se respeta lo tipeado y nunca se inventa plata.
 * - Los medios que no dan vuelto (transferencia, fiado) se toman por lo tipeado. Si entre
 *   ellos superan el total, se rechaza: no hay vuelto de una transferencia ni deuda de más.
 * - El efectivo (el medio que pasa por la caja) se registra solo por lo que falta cubrir;
 *   lo que el cliente dio de más es vuelto y no entra a la caja.
 * - Si lo tipeado no llega al total, se rechaza diciendo cuánto falta, también con fiado:
 *   antes, con fiado activo, el efectivo se anotaba por todo lo que faltaba aunque el
 *   cliente hubiera dado menos, y la caja no cerraba.
 */
public final class ArmadoPagos {

    private ArmadoPagos() {}

    /** Pagos listos para guardar, o el motivo por el que no se puede cobrar. */
    public static final class Resultado {
        private final List<Pago> pagos;
        private final String error;

        private Resultado(List<Pago> pagos, String error) {
            this.pagos = pagos;
            this.error = error;
        }

        /** Los pagos a registrar (vacío si hay error). */
        public List<Pago> getPagos() { return pagos; }

        /** Por qué no se puede cobrar, o null si se puede. */
        public String getError() { return error; }

        public boolean esValido() { return error == null; }
    }

    /**
     * @param total total a cobrar
     * @param tipeados un pago por cada forma activa, con el monto que se tipeó (los de efectivo
     * con lo que entregó el cliente). Los datos extra (referencia, etc.) se
     * conservan en el pago que se devuelve.
     */
    public static Resultado armar(BigDecimal total, List<Pago> tipeados) {
        List<Pago> pagos = new ArrayList<>();
        List<Pago> efectivos = new ArrayList<>();
        BigDecimal sinVuelto = BigDecimal.ZERO;

        for (Pago pago : tipeados) {
            if (pago.getMonto() == null || pago.getMonto().signum() <= 0)
                return error("Ingresá el monto de " + etiqueta(pago) + ".");
            if (MedioPago.afectaCaja(pago.getFormaPago())) {
                efectivos.add(pago);
            } else {
                pagos.add(pago);
                sinVuelto = sinVuelto.add(pago.getMonto());
            }
        }
        if (sinVuelto.compareTo(total) > 0)
            return error("Los pagos sin efectivo (" + moneda(sinVuelto) + ") superan el total ("
                + moneda(total) + "): una transferencia o un fiado no dan vuelto.");

        BigDecimal falta = total.subtract(sinVuelto);
        for (Pago efectivo : efectivos) {
            BigDecimal registrado = efectivo.getMonto().min(falta);
            if (registrado.signum() > 0) {
                efectivo.setMonto(registrado);
                pagos.add(efectivo);
                falta = falta.subtract(registrado);
            }
        }
        if (falta.signum() > 0)
            return error("Faltan " + moneda(falta) + " para cubrir el total.");
        return new Resultado(Collections.unmodifiableList(pagos), null);
    }

    private static Resultado error(String mensaje) {
        return new Resultado(Collections.emptyList(), mensaje);
    }

    private static String etiqueta(Pago pago) {
        return com.kiosco.constants.FormaPago.etiqueta(pago.getFormaPago());
    }

    private static String moneda(BigDecimal monto) {
        return com.kiosco.util.Formato.moneda(monto);
    }
}
