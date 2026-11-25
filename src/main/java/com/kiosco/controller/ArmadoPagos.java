package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.Pago;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Convierte lo que se escribió en cada forma de pago en los pagos que se guardan.
 * Ejemplo: total $1.000, el cliente da $2.000 en efectivo → se guarda $1.000 en efectivo (lo otro
 * es vuelto).
 *
 * Reglas (nunca se inventa plata):
 * - Transferencia y fiado no dan vuelto: si pasan el total, error.
 * - El efectivo se guarda solo por lo que falta; lo de más es vuelto.
 * - Si no se llega al total, error con cuánto falta.
 */
public final class ArmadoPagos {

    private ArmadoPagos() {}

    /** La respuesta: los pagos para guardar, o por qué no. Ejemplo: "Faltan $200,00 para cubrir el total." */
    public static final class Resultado {
        private final List<Pago> pagos;
        private final String error;

        private Resultado(List<Pago> pagos, String error) {
            this.pagos = pagos;
            this.error = error;
        }

        /** Los pagos a guardar (vacío si hay error). */
        public List<Pago> getPagos() { return pagos; }

        /** Por qué no se puede cobrar, o null si se puede. */
        public String getError() { return error; }

        /** ¿Se puede cobrar? (sí, si no hay error) */
        public boolean esValido() { return error == null; }
    }

    /**
     * Arma los pagos a guardar. Ejemplo: armar(1000, [efectivo 2000]) → [efectivo 1000].
     * 1) Revisa que cada monto sea mayor a cero y separa el efectivo.
     * 2) Transferencia + fiado no pueden pasar el total.
     * 3) El efectivo cubre lo que falta.
     * 4) Si todavía falta algo, error.
     */
    public static Resultado armar(BigDecimal total, List<Pago> tipeados) {
        List<Pago> pagos = new ArrayList<>();
        List<Pago> efectivos = new ArrayList<>();
        BigDecimal sinVuelto = BigDecimal.ZERO;

        // 1)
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
        // 2)
        if (sinVuelto.compareTo(total) > 0)
            return error("Los pagos sin efectivo (" + moneda(sinVuelto) + ") superan el total ("
                + moneda(total) + "): una transferencia o un fiado no dan vuelto.");

        // 3)
        BigDecimal falta = total.subtract(sinVuelto);
        for (Pago efectivo : efectivos) {
            BigDecimal registrado = efectivo.getMonto().min(falta);
            if (registrado.signum() > 0) {
                efectivo.setMonto(registrado);
                pagos.add(efectivo);
                falta = falta.subtract(registrado);
            }
        }
        // 4)
        if (falta.signum() > 0)
            return error("Faltan " + moneda(falta) + " para cubrir el total.");
        return new Resultado(Collections.unmodifiableList(pagos), null);
    }

    /** Un resultado con error y sin pagos. */
    private static Resultado error(String mensaje) {
        return new Resultado(Collections.emptyList(), mensaje);
    }

    /** Cómo se llama la forma de pago en pantalla. Ejemplo: "EFECTIVO" → "Efectivo". */
    private static String etiqueta(Pago pago) {
        return com.kiosco.constants.FormaPago.etiqueta(pago.getFormaPago());
    }

    /** El importe con formato. Ejemplo: 1000 → "$1.000,00". */
    private static String moneda(BigDecimal monto) {
        return com.kiosco.util.Formato.moneda(monto);
    }
}
