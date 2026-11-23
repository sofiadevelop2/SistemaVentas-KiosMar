package com.kiosco.constants;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Las formas de pago que el sistema ofrece hoy, y qué hace cada una.
 * Ejemplo: EFECTIVO entra a la caja; FIADO no entra a la caja y suma deuda al cliente.
 *
 * Es el único lugar que sabe esto: los services y las pantallas le preguntan al medio (por
 * ejemplo MedioPago.afectaCaja(codigo)) en lugar de comparar textos.
 *
 * Para agregar un medio nuevo alcanza con agregar una línea en la lista. No cambiar el código
 * de uno que ya existe: las ventas guardadas lo usan.
 *
 * Mapa del archivo:
 * - La lista de medios, con una columna por cada característica.
 * - Los campos y el constructor que guardan esas características.
 * - Los "get" y las preguntas de cada medio (afectaCaja, generaDeuda...).
 * - desdeCodigo: el medio que corresponde a un código guardado.
 * - paraVentas, paraCobrarDeuda, paraCompras: qué medios se ofrecen en cada pantalla.
 */
public enum MedioPago {

    // Cada columna es una característica (en el mismo orden que el constructor):
    // código que se guarda, nombre en pantalla, ¿entra a la caja?, ¿suma deuda?,
    // ¿pide cliente?, ¿pide referencia?, ¿se ofrece al vender?, ¿se ofrece al comprar?
    //            código BD                    etiqueta              caja   deuda  cliente refer. ventas compras
    EFECTIVO     (FormaPago.EFECTIVO,         "Efectivo",           true,  false, false,  false, true,  true),
    TRANSFERENCIA(FormaPago.TRANSFERENCIA,    "Transferencia / QR", false, false, false,  true,  true,  true),
    FIADO        (FormaPago.CUENTA_CORRIENTE, "Fiado",              false, true,  true,   false, true,  false);

    /** Lo que se guarda en la base. Ejemplo: "CUENTA_CORRIENTE". */
    private final String codigo;
    /** Lo que se ve en pantalla. Ejemplo: "Fiado". */
    private final String etiqueta;
    /** true = la plata entra a la caja (o sale, si es un reembolso). */
    private final boolean afectaCaja;
    /** true = no entra plata: suma a la deuda del cliente. */
    private final boolean generaDeuda;
    /** true = hay que elegir un cliente para usarlo. */
    private final boolean requiereCliente;
    /** true = se ofrece un campo para anotar el número de operación. */
    private final boolean pideReferencia;
    /** true = aparece en el Punto de Venta. */
    private final boolean enVentas;
    /** true = aparece en Nueva Compra. */
    private final boolean enCompras;

    /** Guarda las características de cada medio, en el orden de las columnas de la lista. */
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

    /** Texto que se guarda en la columna forma_pago. */
    public String getCodigo() { return codigo; }

    /** Texto que ve el usuario. */
    public String getEtiqueta() { return etiqueta; }

    /** El dinero entra a la caja (venta) o sale de ella (compra, reembolso). */
    public boolean afectaCaja() { return afectaCaja; }

    /** No entra dinero: el importe se suma a la deuda del cliente. */
    public boolean generaDeuda() { return generaDeuda; }

    /** Solo se puede usar con un cliente elegido. */
    public boolean requiereCliente() { return requiereCliente; }

    /** Al cobrar se ofrece un campo opcional de referencia (n.º de operación, alias, etc.). */
    public boolean pideReferencia() { return pideReferencia; }

    /**
     * El medio que corresponde a un código guardado.
     * Ejemplo: desdeCodigo("EFECTIVO") → EFECTIVO; desdeCodigo("BITCOIN") → null (no existe).
     * 1) Sin código → null.
     * 2) Lo busca en la lista (sin importar mayúsculas) y lo devuelve.
     * 3) Si no está → null.
     */
    public static MedioPago desdeCodigo(String codigo) {
        // 1) Sin código.
        if (codigo == null) return null;
        // 2) Buscarlo.
        for (MedioPago medio : values()) {
            if (medio.codigo.equalsIgnoreCase(codigo)) return medio;
        }
        // 3) No está.
        return null;
    }

    /** Si un pago con ese código mueve la caja. Ejemplo: "EFECTIVO" → true; "CUENTA_CORRIENTE" → false. */
    public static boolean afectaCaja(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.afectaCaja;
    }

    /** Si un pago con ese código suma deuda. Ejemplo: "CUENTA_CORRIENTE" → true; "EFECTIVO" → false. */
    public static boolean generaDeuda(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.generaDeuda;
    }

    /** Si un pago con ese código exige elegir cliente. Ejemplo: "CUENTA_CORRIENTE" → true. */
    public static boolean requiereCliente(String codigo) {
        MedioPago medio = desdeCodigo(codigo);
        return medio != null && medio.requiereCliente;
    }

    /** Los que se ofrecen al vender: Efectivo, Transferencia / QR y Fiado. */
    public static List<MedioPago> paraVentas() {
        return Arrays.stream(values()).filter(medio -> medio.enVentas).collect(Collectors.toList());
    }

    /** Con qué puede pagar un cliente su fiado: Efectivo y Transferencia / QR (no se paga fiado con fiado). */
    public static List<MedioPago> paraCobrarDeuda() {
        return Arrays.stream(values()).filter(medio -> medio.enVentas && !medio.generaDeuda).collect(Collectors.toList());
    }

    /** Con qué se le puede pagar a un proveedor: Efectivo y Transferencia / QR. */
    public static List<MedioPago> paraCompras() {
        return Arrays.stream(values()).filter(medio -> medio.enCompras).collect(Collectors.toList());
    }
}
