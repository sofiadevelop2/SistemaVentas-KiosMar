package com.kiosco.constants;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Medios de pago que el sistema ofrece hoy, cada uno con su comportamiento.
 *
 * <p>Es el único lugar que sabe qué hace cada medio: si el dinero entra o sale de la caja,
 * si genera deuda del cliente, si pide elegir un cliente y en qué pantallas se ofrece. Los
 * services y las pantallas le preguntan al medio en lugar de comparar textos con
 * {@code if}/{@code switch}.</p>
 *
 * <p><b>Agregar un medio nuevo</b> (por ejemplo "Mercado Pago" separado de la transferencia)
 * es agregar una constante acá: aparece en el punto de venta y/o en compras, cobra, mueve
 * (o no) la caja y sale en reportes sin tocar nada más. El {@code codigo} es el texto que se
 * guarda en la columna {@code forma_pago}; no cambiarlo en un medio existente, porque las
 * ventas ya guardadas lo usan.</p>
 *
 * <p>Los códigos viejos que pueden figurar en ventas o compras anteriores (DEBITO, CREDITO,
 * TARJETA, OTRO...) no están acá: ya no se ofrecen, pero se siguen mostrando con
 * {@link FormaPago#etiqueta(String)}.</p>
 */
public enum MedioPago {

    //            código BD                    etiqueta              caja   deuda  cliente refer. ventas compras
    EFECTIVO     (FormaPago.EFECTIVO,         "Efectivo",           true,  false, false,  false, true,  true),
    TRANSFERENCIA(FormaPago.TRANSFERENCIA,    "Transferencia / QR", false, false, false,  true,  true,  true),
    FIADO        (FormaPago.CUENTA_CORRIENTE, "Fiado",              false, true,  true,   false, true,  false);

    private final String codigo;
    private final String etiqueta;
    private final boolean afectaCaja;
    private final boolean generaDeuda;
    private final boolean requiereCliente;
    private final boolean pideReferencia;
    private final boolean enVentas;
    private final boolean enCompras;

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

    /** Texto que se guarda en la columna {@code forma_pago}. */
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

    /** Devuelve el medio con ese código, o {@code null} si el código es viejo o desconocido. */
    public static MedioPago desdeCodigo(String codigo) {
        if (codigo == null) return null;
        for (MedioPago m : values()) {
            if (m.codigo.equalsIgnoreCase(codigo)) return m;
        }
        return null;
    }

    /** Si el pago con ese código mueve la caja. Un código viejo o desconocido no la mueve. */
    public static boolean afectaCaja(String codigo) {
        MedioPago m = desdeCodigo(codigo);
        return m != null && m.afectaCaja;
    }

    /** Si el pago con ese código suma deuda al cliente. Un código viejo o desconocido no. */
    public static boolean generaDeuda(String codigo) {
        MedioPago m = desdeCodigo(codigo);
        return m != null && m.generaDeuda;
    }

    /** Si el pago con ese código exige un cliente elegido. */
    public static boolean requiereCliente(String codigo) {
        MedioPago m = desdeCodigo(codigo);
        return m != null && m.requiereCliente;
    }

    /** Medios que se ofrecen al cobrar una venta, en el orden en que se muestran. */
    public static List<MedioPago> paraVentas() {
        return Arrays.stream(values()).filter(m -> m.enVentas).collect(Collectors.toList());
    }

    /** Medios con los que un cliente puede pagar lo que fió: los de venta que no generan deuda. */
    public static List<MedioPago> paraCobrarDeuda() {
        return Arrays.stream(values()).filter(m -> m.enVentas && !m.generaDeuda).collect(Collectors.toList());
    }

    /** Medios con los que se le puede pagar a un proveedor, en el orden en que se muestran. */
    public static List<MedioPago> paraCompras() {
        return Arrays.stream(values()).filter(m -> m.enCompras).collect(Collectors.toList());
    }
}
