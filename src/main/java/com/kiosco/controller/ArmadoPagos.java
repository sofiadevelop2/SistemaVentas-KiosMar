package com.kiosco.controller;

import com.kiosco.constants.MedioPago;
import com.kiosco.model.Pago;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Convierte lo que se tipeó en cada forma de pago en los pagos que se guardan.
// ej: total $1.000, $400 por transferencia y $1.000 en efectivo → transferencia $400 y efectivo $600.
//
// Reglas:
// - Transferencia y fiado no dan vuelto: se toman por lo tipeado. Si entre ellos pasan el total, se rechaza.
// - El efectivo se guarda solo por lo que falta cubrir; lo de más es vuelto.
// - Si no se llega al total, se rechaza diciendo cuánto falta.
//
// Quién lo usa: PointOfSaleFrame, al cobrar.
//
// PALABRAS QUE VAS A VER ACÁ
// - constructor privado: nadie crea objetos de esta clase; se usan sus valores directo.
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class ArmadoPagos {

    private ArmadoPagos() {}

    // La respuesta de armar: los pagos listos para guardar, o el motivo por el que no se puede cobrar.
    // Ejemplo de motivo: "Faltan $200,00 para cubrir el total."
    public static final class Resultado {
        private final List<Pago> pagos;
        private final String error;

        private Resultado(List<Pago> pagos, String error) {
            this.pagos = pagos;
            this.error = error;
        }

        // Los pagos a guardar (vacío si hay error).
        public List<Pago> getPagos() { return pagos; }

        // Por qué no se puede cobrar, o null si se puede.
        public String getError() { return error; }

        // true si se puede cobrar (no hay error).
        public boolean esValido() { return error == null; }
    }

    // Arma los pagos a guardar a partir de lo tipeado (en efectivo, lo que entregó el cliente).
    // Ejemplo: armar(1000, [efectivo 2000]) → [efectivo 1000].
    // 1) Revisa cada pago: todos con monto mayor a cero. Separa el efectivo del resto.
    // 2) Transferencia + fiado no pueden pasar el total (no dan vuelto).
    // 3) El efectivo cubre solo lo que falta; lo de más es vuelto.
    // 4) Si todavía falta algo, se rechaza diciendo cuánto.
    public static Resultado armar(BigDecimal total, List<Pago> tipeados) {
        List<Pago> pagos = new ArrayList<>();
        List<Pago> efectivos = new ArrayList<>();
        BigDecimal sinVuelto = BigDecimal.ZERO;

        // 1) Revisar y separar.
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
        // 2) Sin vuelto no pueden pasar el total.
        if (sinVuelto.compareTo(total) > 0)
            return error("Los pagos sin efectivo (" + moneda(sinVuelto) + ") superan el total ("
                + moneda(total) + "): una transferencia o un fiado no dan vuelto.");

        // 3) El efectivo cubre lo que falta.
        BigDecimal falta = total.subtract(sinVuelto);
        for (Pago efectivo : efectivos) {
            BigDecimal registrado = efectivo.getMonto().min(falta);
            if (registrado.signum() > 0) {
                efectivo.setMonto(registrado);
                pagos.add(efectivo);
                falta = falta.subtract(registrado);
            }
        }
        // 4) ¿Falta algo?
        if (falta.signum() > 0)
            return error("Faltan " + moneda(falta) + " para cubrir el total.");
        return new Resultado(Collections.unmodifiableList(pagos), null);
    }

    // Un resultado con error y sin pagos.
    private static Resultado error(String mensaje) {
        return new Resultado(Collections.emptyList(), mensaje);
    }

    // Cómo se llama la forma de pago en pantalla. Ejemplo: "EFECTIVO" → "Efectivo".
    private static String etiqueta(Pago pago) {
        return com.kiosco.constants.FormaPago.etiqueta(pago.getFormaPago());
    }

    // El importe con formato. Ejemplo: 1000 → "$1.000,00".
    private static String moneda(BigDecimal monto) {
        return com.kiosco.util.Formato.moneda(monto);
    }
}
