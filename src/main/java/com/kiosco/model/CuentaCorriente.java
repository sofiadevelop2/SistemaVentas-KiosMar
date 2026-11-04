package com.kiosco.model;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.Hibernate;

/**
 * Cuenta corriente (CC) de un cliente: es el "fiado". El kiosco le permite llevarse
 * mercadería sin pagarla en el momento, hasta un límite de crédito, y la cuenta lleva
 * cuánto debe hoy (saldo de deuda) y hasta cuándo tiene para pagar (vencimiento).
 *
 * <ul>
 *   <li>Entidad JPA (Java Persistence API: guarda objetos Java como filas de tabla)
 *       mapeada a {@code cuentas_corrientes}. Colabora con {@link Cliente}, {@link Usuario}
 *       y {@link CcMovimiento} (cada deuda o pago queda como un movimiento de historial).</li>
 *   <li>El saldo no se modifica a mano: lo actualiza {@code CuentaCorrienteService} al
 *       registrar una deuda o un pago, dentro de una transacción (todo o nada), junto con el
 *       movimiento de historial. Ese service también controla que una deuda nueva no
 *       supere el límite y exige el permiso de gestión de cuentas corrientes.</li>
 *   <li>El límite por defecto de una cuenta nueva es 10000 y arranca activa y sin deuda.</li>
 *   <li>Los importes son {@code BigDecimal} (decimales exactos) para no perder centavos.</li>
 *   <li>El estado que se muestra (AL DÍA, CON DEUDA, VENCIDA, EXCEDIDA, BLOQUEADA) no se
 *       guarda: se calcula en {@link #getEstado()} a partir del resto de los datos.</li>
 * </ul>
 */
@Entity
@Table(name = "cuentas_corrientes")
public class CuentaCorriente {

    // Clave primaria; la genera la base (autoincremental, IDENTITY).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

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

    // Fecha y hora de la última vez que se le fió algo al cliente.
    @Column(name = "fecha_ultima_compra")
    private LocalDateTime fechaUltimaCompra;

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

    // Momento en que la base insertó la fila; la completa la base y JPA nunca la escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /** Cuenta nueva: límite 10000, sin deuda y activa. */
    public CuentaCorriente() {
        this.limiteCredito = new BigDecimal("10000.00");
        this.saldoDeuda = BigDecimal.ZERO;
        this.activa = true;
    }

    /** Indica si el saldo de deuda es mayor que cero (un saldo nulo cuenta como sin deuda). */
    public boolean tieneDeuda() {
        return saldoDeuda != null && saldoDeuda.compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Si la cuenta tiene un tope de fiado. Un límite vacío o en cero significa "sin tope": así
     * nace la cuenta de todo cliente, y así lo entiende la venta al fiar.
     */
    public boolean tieneTope() {
        return limiteCredito != null && limiteCredito.compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Crédito que le queda al cliente: límite menos deuda (negativo si se excedió). Sin tope
     * devuelve null, porque no hay un número que mostrar. Un saldo nulo se toma como cero.
     */
    public BigDecimal getCreditoDisponible() {
        if (!tieneTope()) return null;
        return limiteCredito.subtract(saldoDeuda != null ? saldoDeuda : BigDecimal.ZERO);
    }

    /**
     * Estado de la cuenta para mostrar en pantalla. No se guarda: se calcula cada vez, por
     * orden de prioridad (el primero que se cumple gana):
     * <ul>
     *   <li>BLOQUEADA: la cuenta está inactiva (o sin marca de activa).</li>
     *   <li>EXCEDIDA: tiene tope y la deuda es mayor que el límite (crédito disponible negativo).</li>
     *   <li>VENCIDA: tiene deuda y la fecha de vencimiento ya pasó (hoy es posterior a esa fecha).</li>
     *   <li>CON DEUDA: tiene deuda dentro del plazo.</li>
     *   <li>AL DÍA: no debe nada.</li>
     * </ul>
     */
    public String getEstado() {
        if (activa == null || !activa) return "BLOQUEADA";
        if (tieneTope() && getCreditoDisponible().compareTo(BigDecimal.ZERO) < 0) return "EXCEDIDA";
        if (tieneDeuda()) {
            if (fechaVencimiento != null && LocalDate.now().isAfter(fechaVencimiento)) return "VENCIDA";
            return "CON DEUDA";
        }
        return "AL DÍA";
    }

    /**
     * Fecha de vencimiento que corresponde después de un cambio de saldo. La deuda "arranca"
     * cuando la cuenta pasa de no deber nada a deber: ahí se fija {@code hoy + plazoDias}. Mientras
     * siga debiendo, la fecha no se mueve (los fiados nuevos y los pagos parciales no la corren,
     * porque la antigüedad la define la deuda más vieja que sigue impaga). Cuando la cuenta
     * queda saldada, la fecha se borra. Si debe pero no tiene fecha (deuda anterior a esta regla),
     * se completa con {@code hoy + plazoDias}.
     *
     * @param saldoAnterior    saldo antes del movimiento
     * @param saldoNuevo       saldo después del movimiento
     * @param vencimientoActual fecha guardada hasta ahora (puede ser null)
     * @param plazoDias        días de plazo de fiado de la configuración
     * @return la fecha que debe quedar guardada (null si la cuenta no debe nada)
     */
    public static LocalDate vencimientoTrasMovimiento(BigDecimal saldoAnterior, BigDecimal saldoNuevo,
                                                      LocalDate vencimientoActual, int plazoDias) {
        if (saldoNuevo == null || saldoNuevo.signum() <= 0) return null;
        boolean empiezaDeuda = saldoAnterior == null || saldoAnterior.signum() <= 0;
        if (empiezaDeuda || vencimientoActual == null) return LocalDate.now().plusDays(plazoDias);
        return vencimientoActual;
    }

    /**
     * Recalcula la fecha de vencimiento de esta cuenta con el saldo que tiene ahora, según
     * {@link #vencimientoTrasMovimiento}. Se llama justo después de cambiar {@code saldoDeuda}.
     *
     * @param saldoAnterior saldo que tenía la cuenta antes del movimiento
     * @param plazoDias     días de plazo de fiado de la configuración
     */
    public void actualizarVencimiento(BigDecimal saldoAnterior, int plazoDias) {
        this.fechaVencimiento = vencimientoTrasMovimiento(saldoAnterior, this.saldoDeuda, this.fechaVencimiento, plazoDias);
    }

    // --- Getters / Setters ---

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Cliente getCliente() { return cliente; }
    public void setCliente(Cliente cliente) { this.cliente = cliente; }

    public BigDecimal getLimiteCredito() { return limiteCredito; }
    public void setLimiteCredito(BigDecimal limiteCredito) { this.limiteCredito = limiteCredito; }

    public BigDecimal getSaldoDeuda() { return saldoDeuda; }
    public void setSaldoDeuda(BigDecimal saldoDeuda) { this.saldoDeuda = saldoDeuda; }

    public void setFechaUltimaCompra(LocalDateTime fechaUltimaCompra) { this.fechaUltimaCompra = fechaUltimaCompra; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    /** Sin marca (NULL en la base) se considera inactiva. */
    public boolean isActiva() { return activa != null && activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    /** Nombre completo del cliente, o "Cuenta #id" si todavía no tiene cliente asignado. */
    @Override
    public String toString() {
        return cliente != null ? cliente.getNombreCompleto() : "Cuenta #" + id;
    }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((CuentaCorriente) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return CuentaCorriente.class.hashCode();
    }
}
