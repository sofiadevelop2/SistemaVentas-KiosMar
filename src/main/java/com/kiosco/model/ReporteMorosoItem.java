package com.kiosco.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fila del reporte de morosos: un cliente con deuda en su cuenta corriente, con el
 * saldo adeudado, la fecha de vencimiento y los días de atraso.
 *
 * <p>Cuenta corriente (CC, también "fiado") = el cliente se lleva la mercadería y paga
 * después; queda un saldo de deuda a su nombre. Moroso = cliente que mantiene deuda.
 *
 * <p>DTO (Data Transfer Object: objeto que sólo transporta datos, sin lógica ni tabla
 * propia). Lo arma {@code ReporteDAO.topMorosos}, que toma las cuentas activas con
 * saldo mayor a cero ordenadas de mayor a menor deuda, y lo muestra {@code ReportesFrame}.
 * No es una entidad JPA, no se guarda en la base.
 */
public class ReporteMorosoItem {
    // Id de la cuenta corriente (tabla cuentas_corrientes), no del cliente.
    private Integer cuentaId;
    // Nombre y apellido del cliente, tomados de la tabla clientes.
    private String cliente;
    // Deuda actual de la cuenta. BigDecimal para trabajar con dinero sin errores de redondeo.
    private BigDecimal saldoDeuda;
    // Fecha límite de pago; null si la cuenta no tiene vencimiento cargado.
    private LocalDate fechaVencimiento;
    // Días transcurridos desde el vencimiento hasta hoy (los calcula la base). Es null si
    // no hay vencimiento; cero o negativo significa que todavía no venció.
    private Integer diasVencidos;

    public Integer getCuentaId() { return cuentaId; }
    public void setCuentaId(Integer cuentaId) { this.cuentaId = cuentaId; }

    public String getCliente() { return cliente; }
    public void setCliente(String cliente) { this.cliente = cliente; }

    public BigDecimal getSaldoDeuda() { return saldoDeuda; }
    public void setSaldoDeuda(BigDecimal saldoDeuda) { this.saldoDeuda = saldoDeuda; }

    public LocalDate getFechaVencimiento() { return fechaVencimiento; }
    public void setFechaVencimiento(LocalDate fechaVencimiento) { this.fechaVencimiento = fechaVencimiento; }

    public Integer getDiasVencidos() { return diasVencidos; }
    public void setDiasVencidos(Integer diasVencidos) { this.diasVencidos = diasVencidos; }
}
