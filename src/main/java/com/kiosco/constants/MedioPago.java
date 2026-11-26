package com.kiosco.constants;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// DICE qué hace cada forma de pago: si entra al cajón, si suma deuda, si pide cliente...
//
// EFECTIVO entra al cajón; FIADO no entra al cajón y el cliente queda debiendo.
//
// Es como una tabla con una fila por forma de pago y una columna por cada "sí o no":
// ¿entra al cajón?, ¿suma deuda?, ¿pide cliente?, ¿se ofrece al vender?...
// El resto del programa le pregunta a esta tabla, en vez de comparar palabras.
// Ej: MedioPago.afectaCaja("EFECTIVO") → sí.
//
// Para agregar una forma nueva, se agrega una fila. No cambiar la palabra de
// una que ya existe: las ventas viejas la tienen guardada.
//
// Mapa del archivo:
// - La tabla de formas de pago.
// - Las columnas de la tabla.
// - Las preguntas a cada forma (afectaCaja, generaDeuda...).
// - desdeCodigo: buscar la forma por su palabra.
// - paraVentas, paraCobrarDeuda, paraCompras: cuáles se ofrecen en cada
// pantalla.
//
// Quién lo usa: todo el programa (services, DAO y pantallas) usa estas palabras fijas.
//
// PALABRAS QUE VAS A VER ACÁ
// - enum: una lista FIJA de opciones (no se pueden inventar otras).
// - values(): todas las opciones de la lista.
// - List: una lista de cosas, en orden.
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public enum MedioPago {

    // ─── LA TABLA ───
    // Cada línea de abajo es UNA forma de pago. Entre paréntesis van 8 datos, siempre en este orden:
    //   1) la palabra que se guarda en la base
    //   2) el nombre que se ve en pantalla
    //   3) ¿la plata entra al cajón?
    //   4) ¿suma deuda al cliente?
    //   5) ¿hay que elegir un cliente?
    //   6) ¿se puede anotar el número de operación?
    //   7) ¿aparece al vender?
    //   8) ¿aparece al comprar?
    // (true = sí, false = no)
    //
    // Lo mismo, leído como tabla:
    //                    3) cajón   4) deuda   5) cliente   6) nro. op.   7) vender   8) comprar
    //   EFECTIVO           sí         no          no           no            sí          sí
    //   TRANSFERENCIA      no         no          no           sí            sí          sí
    //   FIADO              no         sí          sí           no            sí          no
    //
    // Ej: FIADO no entra al cajón, suma deuda, pide cliente, se ofrece al vender pero no al comprar.
    EFECTIVO(FormaPago.EFECTIVO, "Efectivo", true, false, false, false, true, true),  // entra al cajón; al vender y al comprar
    TRANSFERENCIA(FormaPago.TRANSFERENCIA, "Transferencia / QR", false, false, false, true, true, true),  // no pasa por el cajón; se puede anotar el nro. de operación
    FIADO(FormaPago.CUENTA_CORRIENTE, "Fiado", false, true, true, false, true, false);  // suma deuda, pide cliente; solo al vender

    // La palabra que se guarda. Ej: "CUENTA_CORRIENTE".
    private final String codigo;

    // Lo que se ve en pantalla. Ej: "Fiado".
    private final String etiqueta;

    // si la plata entra al cajón (o sale, si se devuelve).
    private final boolean afectaCaja;

    // el cliente queda debiendo.
    private final boolean generaDeuda;

    // hay que elegir un cliente.
    private final boolean requiereCliente;

    // se puede anotar el número de operación.
    private final boolean pideReferencia;

    // aparece en el Punto de Venta.
    private final boolean enVentas;

    // aparece en Nueva Compra.
    private final boolean enCompras;

    // Llena las columnas de cada fila, en el mismo orden de la tabla.
    MedioPago(String codigo, String etiqueta, boolean afectaCaja, boolean generaDeuda,
            boolean requiereCliente, boolean pideReferencia, boolean enVentas, boolean enCompras) {
        this.codigo = codigo;
        this.etiqueta = etiqueta;
        this.afectaCaja = afectaCaja;
        this.generaDeuda = generaDeuda;
        this.requiereCliente = requiereCliente;
        this.pideReferencia = pideReferencia;
        this.enVentas = enVentas;
        this.enCompras = enCompras;
    }

    // La palabra que se guarda. Ej: "EFECTIVO".
    public String getCodigo() {
        return codigo;
    }

    // El nombre en pantalla. Ej: "Transferencia / QR".
    public String getEtiqueta() {
        return etiqueta;
    }

    // ¿Mueve plata del cajón? Entra al vender; sale al comprar o devolver.
    public boolean afectaCaja() {
        return afectaCaja;
    }

    // el cliente queda debiendo.
    public boolean generaDeuda() {
        return generaDeuda;
    }

    // ¿Hace falta elegir un cliente?
    public boolean requiereCliente() {
        return requiereCliente;
    }

    // ¿Se puede anotar el número de operación? (es opcional)
    public boolean pideReferencia() {
        return pideReferencia;
    }

    // Busca la forma de pago por su palabra.
    // Ej: "EFECTIVO" → EFECTIVO; "BITCOIN" → nada (no existe).
    // 1) Sin palabra → nada.
    // 2) La busca en la tabla (sin importar mayúsculas).
    // 3) Si no está → nada.
    public static MedioPago desdeCodigo(String codigo) {
        // 1) Sin código.
        if (codigo == null)
            return null;
        // 2) Buscarlo.
        for (MedioPago medio : values()) {
            if (medio.codigo.equalsIgnoreCase(codigo))
                return medio;
        }
        // 3) No está.
        return null;
    }

    // Si un pago con ese código mueve la caja. Ej: "EFECTIVO" → true;
    // "CUENTA_CORRIENTE" → false.
    public static boolean afectaCaja(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.afectaCaja;
    }

    // Si un pago con ese código suma deuda. Ej: "CUENTA_CORRIENTE" → true;
    // "EFECTIVO" → false.
    public static boolean generaDeuda(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.generaDeuda;
    }

    // Si un pago con ese código exige elegir cliente. Ej: "CUENTA_CORRIENTE" →
    // true.
    public static boolean requiereCliente(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.requiereCliente;
    }

    // Los que se ofrecen al vender: Efectivo, Transferencia / QR y Fiado.
    public static List<MedioPago> paraVentas() {
        return Arrays.stream(values()).filter(medio -> medio.enVentas).collect(Collectors.toList());
    }

    // Con qué puede pagar un cliente su fiado: Efectivo y Transferencia / QR (no se
    // paga fiado con fiado).
    public static List<MedioPago> paraCobrarDeuda() {
        return Arrays.stream(values()).filter(medio -> medio.enVentas && !medio.generaDeuda)
                .collect(Collectors.toList());
    }

    // Con qué se le puede pagar a un proveedor: Efectivo y Transferencia / QR.
    public static List<MedioPago> paraCompras() {
        return Arrays.stream(values()).filter(medio -> medio.enCompras).collect(Collectors.toList());
    }
}
