package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La cuenta de fiado de un cliente: cuánto debe, su tope y hasta cuándo tiene para pagar.
// Ejemplo: Ana Pérez debe $3.000, tope $10.000, vence el 10/12.
// Lo que debe solo lo cambia CuentaCorrienteService (junto con su movimiento de historial).
// El estado que se muestra (AL DÍA, CON DEUDA, VENCIDA, EXCEDIDA, BLOQUEADA) no se guarda: se
// calcula en getEstado(). Tabla: cuentas_corrientes.
//
// Quién lo usa:
//   - ClienteDAO, CuentaCorrienteDAO, ReporteDAO y otros DAO (lee y guarda en la base).
//   - CuentaCorrienteService, VentaService.
//   - pantallas: CuentasCorrientesFrame, ExportacionFrame, VentaPresenter.
//   - otras clases del modelo: CcMovimiento.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - LAZY: lo relacionado se trae recién cuando se usa (no siempre).
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - BigDecimal: número exacto para la plata (no pierde centavos).
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - Boolean (con mayúscula): sí / no / vacío (null). boolean (minúscula): solo sí / no.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "cuentas_corrientes")
public class CuentaCorriente extends EntidadBase {

    // Cliente dueño de la cuenta. EAGER: se trae con la cuenta para mostrar su nombre en los listados.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "cliente_id", nullable = false)
    private Cliente cliente;

    // Tope de deuda permitido. El service rechaza un movimiento que lo supere; si es nulo o 0 no se controla.
    @Column(name = "limite_credito", precision = 12, scale = 2)
    private BigDecimal limiteCredito;

    // Lo que el cliente debe hoy. Sube con cada deuda y baja con cada pago (nunca queda negativo).
    @Column(name = "saldo_deuda", precision = 12, scale = 2)
    private BigDecimal saldoDeuda;

    // Fecha límite para saldar la deuda; pasada esa fecha, la cuenta con deuda figura VENCIDA.
    @Column(name = "fecha_vencimiento")
    private LocalDate fechaVencimiento;

    // Indica si la cuenta está habilitada; si no, figura como BLOQUEADA.
    @Column(name = "activa")
    private Boolean activa;

    // Usuario que creó o modificó la cuenta (queda para saber quién la gestionó). LAZY: no se trae hasta que se pide.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    // Momento en que la base insertó la fila; la completa la base y Java nunca la escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Cuenta nueva: sin deuda y activa. El tope arranca en 10000, pero al dar de alta un cliente ClienteDAO lo deja en 0 (sin tope).
    public CuentaCorriente() {
        this.limiteCredito = new BigDecimal("10000.00");
        this.saldoDeuda = BigDecimal.ZERO;
        this.activa = true;
    }

    // Indica si el saldo de deuda es mayor que cero (un saldo nulo cuenta como sin deuda).
    public boolean tieneDeuda() {
        return saldoDeuda != null && saldoDeuda.compareTo(BigDecimal.ZERO) > 0;
    }

    // Si la cuenta tiene un tope de fiado. Un límite vacío o en cero significa "sin tope": así
    // nace la cuenta de todo cliente, y así lo entiende la venta al fiar.
    public boolean tieneTope() {
        return limiteCredito != null && limiteCredito.compareTo(BigDecimal.ZERO) > 0;
    }

    // Crédito que le queda al cliente: límite menos deuda (negativo si se excedió). Sin tope
    // devuelve null, porque no hay un número que mostrar. Un saldo nulo se toma como cero.
    public BigDecimal getCreditoDisponible() {
        if (!tieneTope()) return null;
        return limiteCredito.subtract(saldoDeuda != null ? saldoDeuda : BigDecimal.ZERO);
    }

    // Estado de la cuenta para mostrar en pantalla. No se guarda: se calcula cada vez, por
    // orden de prioridad (el primero que se cumple gana):
    // - BLOQUEADA: la cuenta está inactiva (o sin marca de activa).
    // - EXCEDIDA: tiene tope y la deuda es mayor que el límite (crédito disponible negativo).
    // - VENCIDA: tiene deuda y la fecha de vencimiento ya pasó (hoy es posterior a esa fecha).
    // - CON DEUDA: tiene deuda dentro del plazo.
    // - AL DÍA: no debe nada.
    public String getEstado() {
        if (activa == null || !activa) return "BLOQUEADA";
        if (tieneTope() && getCreditoDisponible().compareTo(BigDecimal.ZERO) < 0) return "EXCEDIDA";
        if (tieneDeuda()) {
            if (fechaVencimiento != null && LocalDate.now().isAfter(fechaVencimiento)) return "VENCIDA";
            return "CON DEUDA";
        }
        return "AL DÍA";
    }

    // Fecha de vencimiento que corresponde después de un cambio de saldo. La deuda "arranca"
    // cuando la cuenta pasa de no deber nada a deber: ahí se fija hoy + plazoDias. Mientras
    // siga debiendo, la fecha no se mueve (los fiados nuevos y los pagos parciales no la corren,
    // porque la antigüedad la define la deuda más vieja que sigue impaga). Cuando la cuenta
    // queda saldada, la fecha se borra. Si debe pero no tiene fecha (deuda anterior a esta regla),
    // se completa con hoy + plazoDias.
    //
    // saldoAnterior = saldo antes del movimiento
    // saldoNuevo = saldo después del movimiento
    // vencimientoActual = fecha guardada hasta ahora (puede ser null)
    // plazoDias = días de plazo de fiado de la configuración
    // Devuelve: la fecha que debe quedar guardada (null si la cuenta no debe nada)
    public static LocalDate vencimientoTrasMovimiento(BigDecimal saldoAnterior, BigDecimal saldoNuevo,
                                                      LocalDate vencimientoActual, int plazoDias) {
        if (saldoNuevo == null || saldoNuevo.signum() <= 0) return null;
        boolean empiezaDeuda = saldoAnterior == null || saldoAnterior.signum() <= 0;
        if (empiezaDeuda || vencimientoActual == null) return LocalDate.now().plusDays(plazoDias);
        return vencimientoActual;
    }

    // Recalcula la fecha de vencimiento de esta cuenta con el saldo que tiene ahora, según
    // vencimientoTrasMovimiento. Se llama justo después de cambiar saldoDeuda.
    //
    // saldoAnterior = saldo que tenía la cuenta antes del movimiento
    // plazoDias = días de plazo de fiado de la configuración
    public void actualizarVencimiento(BigDecimal saldoAnterior, int plazoDias) {
        this.fechaVencimiento = vencimientoTrasMovimiento(saldoAnterior, this.saldoDeuda, this.fechaVencimiento, plazoDias);
    }

    // --- Getters / Setters ---

    public Cliente getCliente() { return cliente; }
    public void setCliente(Cliente cliente) { this.cliente = cliente; }

    public BigDecimal getLimiteCredito() { return limiteCredito; }
    public void setLimiteCredito(BigDecimal limiteCredito) { this.limiteCredito = limiteCredito; }

    public BigDecimal getSaldoDeuda() { return saldoDeuda; }
    public void setSaldoDeuda(BigDecimal saldoDeuda) { this.saldoDeuda = saldoDeuda; }


    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    // Sin marca (NULL en la base) se considera inactiva.
    public boolean isActiva() { return activa != null && activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    // Nombre completo del cliente, o "Cuenta #id" si todavía no tiene cliente asignado.
    @Override
    public String toString() {
        return cliente != null ? cliente.getNombreCompleto() : "Cuenta #" + getId();
    }
}
