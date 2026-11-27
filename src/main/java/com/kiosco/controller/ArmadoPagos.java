package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.Pago;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// CONVIERTE lo que el cajero escribió en cada forma de pago en los pagos que se guardan.
// Reglas:
// - Transferencia y fiado NO dan vuelto: se guardan tal cual. Si entre los dos pasan el total → error.
// - El efectivo se guarda solo por lo que falta; lo que sobra es vuelto.
// - Si no se llega al total → error que dice cuánto falta.

// Quién lo usa: PointOfSaleFrame, al apretar COBRAR.

public final class ArmadoPagos {

    private ArmadoPagos() {}

    // La RESPUESTA de armar(): o los pagos listos para guardar, o por qué no se puede cobrar.

    public static final class Resultado {
        private final List<Pago> pagos;
        private final String error;

        private Resultado(List<Pago> pagos, String error) {
            this.pagos = pagos;
            this.error = error;
        }

        // Los pagos a guardar (vacío si hubo error).
        public List<Pago> getPagos() { return pagos; }

        // Por qué no se puede cobrar, o null si está todo bien.
        public String getError() { return error; }

        // ¿Se puede cobrar? Sí, si no hay error.
        public boolean esValido() { return error == null; }
    }

    // Arma los pagos a guardar.
    public static Resultado armar(BigDecimal total, List<Pago> tipeados) {
        List<Pago> pagos = new ArrayList<>();          // los que se van a guardar
        List<Pago> efectivos = new ArrayList<>();      // el efectivo, aparte (es el único que da vuelto)
        BigDecimal sinVuelto = BigDecimal.ZERO;        // suma de transferencia + fiado

        // 1) Revisar cada pago y separarlos.
        //    Ej: efectivos = [EFECTIVO $1.000] · pagos = [TRANSFERENCIA $400] · sinVuelto = $400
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
        // 2) Lo que no da vuelto no puede pasar el total. Ej: $400 no pasa $1.000 → sigue.
        if (sinVuelto.compareTo(total) > 0)
            return error("Los pagos sin efectivo (" + moneda(sinVuelto) + ") superan el total ("
                + moneda(total) + "): una transferencia o un fiado no dan vuelto.");

        // 3) El efectivo cubre SOLO lo que falta. Ej: falta $1.000 − $400 = $600
        //    → el efectivo se guarda por $600 (de los $1.000 que dio, $400 son vuelto).
        BigDecimal falta = total.subtract(sinVuelto);
        for (Pago efectivo : efectivos) {
            BigDecimal registrado = efectivo.getMonto().min(falta);   // lo que dio o lo que falta: el menor
            if (registrado.signum() > 0) {
                efectivo.setMonto(registrado);
                pagos.add(efectivo);
                falta = falta.subtract(registrado);
            }
        }
        // 4) ¿Falta algo? Ej: falta $0 → se puede cobrar: [TRANSFERENCIA $400, EFECTIVO $600].
        if (falta.signum() > 0)
            return error("Faltan " + moneda(falta) + " para cubrir el total.");
        return new Resultado(Collections.unmodifiableList(pagos), null);
    }

    // Un resultado con error y sin pagos.
    private static Resultado error(String mensaje) {
        return new Resultado(Collections.emptyList(), mensaje);
    }

    // Cómo se llama la forma de pago en pantalla. Ej: "EFECTIVO" → "Efectivo".
    private static String etiqueta(Pago pago) {
        return com.kiosco.constants.FormaPago.etiqueta(pago.getFormaPago());
    }

    // El importe con formato. Ej: 1000 → "$1.000,00".
    private static String moneda(BigDecimal monto) {
        return com.kiosco.util.Formato.moneda(monto);
    }
}
